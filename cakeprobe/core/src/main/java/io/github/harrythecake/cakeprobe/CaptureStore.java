package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One server's captures: {@code <game>/cakeprobe/<server>/<kind>.jsonl} + {@code index.json} (design Q8).
 * <ul>
 * <li>A new subject's line is queued and appended by the next {@link #flush} (the background writer, every few
 * seconds); it is written once.</li>
 * <li>A known subject only counts a sighting in memory. {@code index.json} holds every subject's
 * {@code [seen, firstMillis, lastMillis]} and per-kind totals; {@link #flush} rewrites it when something changed, at
 * most every {@value #INDEX_EVERY_MS} ms unless forced.</li>
 * <li>{@link #compact} (record stop, leaving, quitting) rewrites the jsonl files so each line's {@code seen} and
 * {@code lastSeen} are current again.</li>
 * <li>{@link #load} reads the lines, then lays the index's newer counts over them.</li>
 * </ul>
 * Thread-safe: the client thread offers captures, the writer thread flushes. File work holds {@code writeLock}
 * first, then the store's own lock only briefly (never the other way round).
 */
public final class CaptureStore {
	private static final Logger LOG = LoggerFactory.getLogger("cakeprobe");
	public static final long INDEX_EVERY_MS = 30_000;

	/** Sightings of one subject. */
	static final class Entry {
		long seen;
		long first;
		long last;

		Entry(long seen, long first, long last) {
			this.seen = seen;
			this.first = first;
			this.last = last;
		}
	}

	private final Path dir;
	private final String serverKey;
	private final Object writeLock = new Object();
	private final Map<Kind, LinkedHashMap<String, Entry>> entries = new EnumMap<>(Kind.class);
	private final List<Capture> pending = new ArrayList<>();
	private boolean indexDirty;
	private boolean linesStale;
	private long lastIndexWrite;

	public CaptureStore(Path dir, String serverKey) {
		this.dir = dir;
		this.serverKey = serverKey;
		for (Kind k : Kind.values()) {
			entries.put(k, new LinkedHashMap<>());
		}
	}

	public Path dir() {
		return dir;
	}

	public String serverKey() {
		return serverKey;
	}

	public Path file(Kind kind) {
		return dir.resolve(kind.fileName());
	}

	public Path indexFile() {
		return dir.resolve("index.json");
	}

	// ---- in memory ----

	public synchronized boolean known(Kind kind, String hash) {
		return entries.get(kind).containsKey(hash);
	}

	/**
	 * A capture: new → queued for writing, true; already known → one more sighting at {@code c.lastSeen()}, false.
	 */
	public synchronized boolean offer(Capture c) {
		Entry e = entries.get(c.kind()).get(c.hash());
		if (e != null) {
			e.seen++;
			e.last = Math.max(e.last, c.lastSeen());
			indexDirty = true;
			linesStale = true;
			return false;
		}
		entries.get(c.kind()).put(c.hash(), new Entry(c.seen(), c.firstSeen(), c.lastSeen()));
		pending.add(c);
		indexDirty = true;
		return true;
	}

	/** One more sighting of a known subject; false when it isn't known. */
	public synchronized boolean bump(Kind kind, String hash, long now) {
		Entry e = entries.get(kind).get(hash);
		if (e == null) {
			return false;
		}
		e.seen++;
		e.last = Math.max(e.last, now);
		indexDirty = true;
		linesStale = true;
		return true;
	}

	/** Distinct subjects of a kind. */
	public synchronized int count(Kind kind) {
		return entries.get(kind).size();
	}

	/** All sightings of a kind. */
	public synchronized long sightings(Kind kind) {
		long n = 0;
		for (Entry e : entries.get(kind).values()) {
			n += e.seen;
		}
		return n;
	}

	public synchronized long seen(Kind kind, String hash) {
		Entry e = entries.get(kind).get(hash);
		return e == null ? 0 : e.seen;
	}

	public synchronized int pendingCount() {
		return pending.size();
	}

	// ---- files ----

	/** Reads the jsonl files and the index (replacing what is in memory). Broken lines are skipped. */
	public void load() {
		synchronized (writeLock) {
			Map<Kind, LinkedHashMap<String, Entry>> loaded = new EnumMap<>(Kind.class);
			for (Kind k : Kind.values()) {
				LinkedHashMap<String, Entry> m = new LinkedHashMap<>();
				loaded.put(k, m);
				Path f = file(k);
				if (!Files.exists(f)) {
					continue;
				}
				try (BufferedReader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
					String line;
					while ((line = r.readLine()) != null) {
						if (line.isBlank()) {
							continue;
						}
						try {
							Capture c = Capture.fromLine(line);
							m.put(c.hash(), new Entry(c.seen(), c.firstSeen(), c.lastSeen()));
						} catch (RuntimeException e) {
							LOG.warn("CakeProbe: skipping a broken line in {}: {}", f, e.toString());
						}
					}
				} catch (IOException e) {
					LOG.warn("CakeProbe: can't read {}: {}", f, e.toString());
				}
			}
			overlayIndex(loaded);
			synchronized (this) {
				entries.putAll(loaded);
				pending.clear();
				indexDirty = false;
				linesStale = false;
			}
		}
	}

	private void overlayIndex(Map<Kind, LinkedHashMap<String, Entry>> loaded) {
		Path f = indexFile();
		if (!Files.exists(f)) {
			return;
		}
		try {
			JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
			JsonObject seen = o.getAsJsonObject("seen");
			if (seen == null) {
				return;
			}
			for (Kind k : Kind.values()) {
				JsonObject m = seen.getAsJsonObject(k.id());
				if (m == null) {
					continue;
				}
				for (Map.Entry<String, JsonElement> e : m.entrySet()) {
					Entry have = loaded.get(k).get(e.getKey());
					JsonArray a = e.getValue().getAsJsonArray();
					if (have == null || a.size() < 3) {
						continue;  // its line was never written: nothing to count
					}
					have.seen = Math.max(have.seen, a.get(0).getAsLong());
					have.first = Math.min(have.first, a.get(1).getAsLong());
					have.last = Math.max(have.last, a.get(2).getAsLong());
				}
			}
		} catch (IOException | RuntimeException e) {
			LOG.warn("CakeProbe: can't read {} ({}); counts come from the lines", f, e.toString());
		}
	}

	/** Appends the queued lines; rewrites the index when it changed and {@code force} or 30 s have passed. */
	public void flush(boolean force) {
		synchronized (writeLock) {
			flushLocked(force, System.currentTimeMillis());
		}
	}

	private void flushLocked(boolean force, long now) {
		List<Capture> batch;
		String index = null;
		synchronized (this) {
			batch = new ArrayList<>(pending);
			pending.clear();
			if (indexDirty && (force || now - lastIndexWrite >= INDEX_EVERY_MS || !batch.isEmpty() && lastIndexWrite == 0)) {
				index = indexJson(now);
				indexDirty = false;
				lastIndexWrite = now;
			}
		}
		if (!batch.isEmpty()) {
			try {
				Files.createDirectories(dir);
				Map<Kind, StringBuilder> byKind = new EnumMap<>(Kind.class);
				for (Capture c : batch) {
					byKind.computeIfAbsent(c.kind(), k -> new StringBuilder()).append(c.toLine()).append('\n');
				}
				for (Map.Entry<Kind, StringBuilder> e : byKind.entrySet()) {
					Files.writeString(file(e.getKey()), e.getValue(), StandardCharsets.UTF_8, StandardOpenOption.CREATE,
							StandardOpenOption.APPEND);
				}
			} catch (IOException e) {
				LOG.warn("CakeProbe: can't write to {}: {} (tries again on the next flush)", dir, e.toString());
				synchronized (this) {
					pending.addAll(0, batch);
					indexDirty = true;
				}
				return;
			}
		}
		if (index != null) {
			try {
				writeAtomically(indexFile(), index);
			} catch (IOException e) {
				LOG.warn("CakeProbe: can't write {}: {}", indexFile(), e.toString());
				synchronized (this) {
					indexDirty = true;
				}
			}
		}
	}

	/**
	 * Writes what is queued, then rewrites every jsonl file whose counts are stale so each line's {@code seen} and
	 * {@code lastSeen} match memory, then the index.
	 */
	public void compact() {
		synchronized (writeLock) {
			long now = System.currentTimeMillis();
			flushLocked(false, now);
			Map<Kind, Map<String, long[]>> snap = new EnumMap<>(Kind.class);
			boolean stale;
			synchronized (this) {
				stale = linesStale;
				for (Kind k : Kind.values()) {
					Map<String, long[]> m = new LinkedHashMap<>();
					entries.get(k).forEach((h, e) -> m.put(h, new long[] {e.seen, e.first, e.last}));
					snap.put(k, m);
				}
			}
			if (stale) {
				for (Kind k : Kind.values()) {
					Path f = file(k);
					if (Files.exists(f)) {
						try {
							rewrite(f, snap.get(k));
						} catch (IOException e) {
							LOG.warn("CakeProbe: can't compact {}: {}", f, e.toString());
							return;
						}
					}
				}
				synchronized (this) {
					linesStale = false;
				}
			}
			String index;
			synchronized (this) {
				index = indexJson(now);
				indexDirty = false;
				lastIndexWrite = now;
			}
			try {
				writeAtomically(indexFile(), index);
			} catch (IOException e) {
				LOG.warn("CakeProbe: can't write {}: {}", indexFile(), e.toString());
			}
		}
	}

	private static void rewrite(Path f, Map<String, long[]> counts) throws IOException {
		Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
		try (BufferedReader r = Files.newBufferedReader(f, StandardCharsets.UTF_8);
				BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
			String line;
			while ((line = r.readLine()) != null) {
				if (line.isBlank()) {
					continue;
				}
				String out = line;
				try {
					JsonObject o = JsonParser.parseString(line).getAsJsonObject();
					long[] c = counts.get(o.get("hash").getAsString());
					if (c != null) {
						// JsonObject keeps a key's place when its value is replaced
						o.addProperty("lastSeen", Capture.time(c[2]));
						o.addProperty("seen", c[0]);
						out = Json.LINE.toJson(o);
					}
				} catch (RuntimeException e) {
					// keep a line we can't read as it is
				}
				w.write(out);
				w.write('\n');
			}
		}
		move(tmp, f);
	}

	private static void writeAtomically(Path f, String text) throws IOException {
		Files.createDirectories(f.getParent());
		Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
		Files.writeString(tmp, text, StandardCharsets.UTF_8);
		move(tmp, f);
	}

	private static void move(Path from, Path to) throws IOException {
		try {
			Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Must hold the store's lock. */
	private String indexJson(long now) {
		JsonObject o = new JsonObject();
		o.addProperty("format", Capture.FORMAT);
		o.addProperty("server", serverKey);
		o.addProperty("updated", Capture.time(now));
		JsonObject kinds = new JsonObject();
		JsonObject seen = new JsonObject();
		for (Kind k : Kind.values()) {
			Map<String, Entry> m = entries.get(k);
			long sightings = 0;
			JsonObject per = new JsonObject();
			for (Map.Entry<String, Entry> e : m.entrySet()) {
				Entry x = e.getValue();
				sightings += x.seen;
				JsonArray a = new JsonArray();
				a.add(x.seen);
				a.add(x.first);
				a.add(x.last);
				per.add(e.getKey(), a);
			}
			JsonObject t = new JsonObject();
			t.addProperty("captures", m.size());
			t.addProperty("sightings", sightings);
			kinds.add(k.id(), t);
			seen.add(k.id(), per);
		}
		o.add("kinds", kinds);
		o.add("seen", seen);
		return Json.PRETTY.toJson(o);
	}
}
