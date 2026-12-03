package io.github.harrythecake.cakelua.lib;

import io.github.harrythecake.cakelua.json.JValue;
import io.github.harrythecake.cakelua.json.Json5;
import io.github.harrythecake.cakelua.json.Json5Exception;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * One script pack's saved data (Q27): {@code storage.global} (everywhere) and {@code storage.server} (one per server
 * address or single-player world), JSON files in {@code <game>/cakelua/storage/<pack>/global.json} and
 * {@code …/server/<key>.json}. Both count against one {@link #limit} (the global store plus the server store in use).
 * Changes stay in memory until {@link #flush()} (CakeLua flushes every 30 s, on reload and when the game closes);
 * files are replaced atomically.
 */
public final class PackStorage {
	public static final long DEFAULT_LIMIT = 1024 * 1024;
	public static final int KEY_MAX = 128;
	/** A stored file bigger than this isn't read (it can't have been written by CakeLua within the limit). */
	private static final long FILE_MAX = 4 * DEFAULT_LIMIT;
	private static final Pattern UNSAFE = Pattern.compile("[^a-z0-9._-]");

	private final Path dir;
	private final long limit;
	private final Consumer<String> problems;
	private final Store global;
	private @Nullable Store server;

	/**
	 * @param dir      {@code <game>/cakelua/storage/<pack>}.
	 * @param problems Where unreadable files are reported (the file is then left alone and the store starts empty).
	 */
	public PackStorage(Path dir, long limit, Consumer<String> problems) {
		this.dir = dir;
		this.limit = limit;
		this.problems = problems;
		this.global = new Store(dir.resolve("global.json"));
	}

	public Store global() {
		return global;
	}

	/**
	 * The store for this server or world (switching flushes the one before), or null when there is none.
	 *
	 * @param key From the game: {@code server_<address>} or {@code world_<save folder>}; made file-safe here.
	 */
	public @Nullable Store server(@Nullable String key) {
		if (key == null || key.isBlank()) return null;
		String safe = fileKey(key);
		if (server != null && server.key.equals(safe)) return server;
		if (server != null) {
			try {
				server.flush();
			} catch (IOException e) {
				problems.accept("can't save " + server.file + ": " + e.getMessage());
			}
		}
		server = new Store(dir.resolve("server").resolve(safe + ".json"));
		server.key = safe;
		return server;
	}

	/** A file name for a server key: lowercase, unsafe characters → {@code _}, at most 80 characters (+ a hash if cut). */
	static String fileKey(String key) {
		String s = UNSAFE.matcher(key.toLowerCase(java.util.Locale.ROOT)).replaceAll("_");
		if (s.length() > 80 || !s.equals(key)) s = (s.length() > 64 ? s.substring(0, 64) : s) + "-" + Integer.toHexString(key.hashCode());
		return s;
	}

	public long limit() {
		return limit;
	}

	/** Bytes in use: the global store plus the server store in use. */
	public long used() {
		return global.size() + (server == null ? 0 : server.size());
	}

	public void flush() throws IOException {
		global.flush();
		if (server != null) server.flush();
	}

	/** One store: key → plain data ({@link LuaData}). */
	public final class Store {
		private final Path file;
		private String key = "";
		private @Nullable Map<String, Object> values;
		private final Map<String, Long> sizes = new LinkedHashMap<>();
		private long size;
		private boolean dirty;

		private Store(Path file) {
			this.file = file;
		}

		private Map<String, Object> values() {
			if (values != null) return values;
			values = new LinkedHashMap<>();
			if (!Files.isRegularFile(file)) return values;
			try {
				if (Files.size(file) > FILE_MAX) throw new IOException("bigger than " + FILE_MAX + " bytes");
				JValue v = Json5.parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
				if (!(v instanceof JValue.JObject o)) throw new IOException("not an object");
				for (Map.Entry<String, JValue> e : o.map.entrySet()) {
					Object data = LuaData.fromJson(e.getValue());
					if (data == null) continue;
					values.put(e.getKey(), data);
					long s = entrySize(e.getKey(), data);
					sizes.put(e.getKey(), s);
					size += s;
				}
			} catch (IOException | RuntimeException e) {
				problems.accept("can't read " + file + " (" + e.getMessage() + "); it is left as it is and the script pack starts with empty storage");
				values = new LinkedHashMap<>();
				sizes.clear();
				size = 0;
				// keep the broken file: don't overwrite it unless the pack saves something
			}
			return values;
		}

		public long size() {
			values();
			return size;
		}

		public @Nullable Object get(String key) {
			return values().get(key);
		}

		public List<String> keys() {
			return new ArrayList<>(values().keySet());
		}

		/**
		 * Set or (with null) remove a value.
		 *
		 * @throws LuaError when the key is bad or the pack's storage would go over its limit (nothing is changed).
		 */
		public void set(String key, @Nullable Object value) throws LuaError {
			if (key.isEmpty() || key.length() > KEY_MAX) throw new LuaError("storage keys must be 1 to " + KEY_MAX + " characters");
			Map<String, Object> v = values();
			long old = sizes.getOrDefault(key, 0L);
			if (value == null) {
				if (v.remove(key) != null) {
					sizes.remove(key);
					size -= old;
					dirty = true;
				}
				return;
			}
			long now = entrySize(key, value);
			if (used() - old + now > limit) {
				throw new LuaError("storage is full (the limit is " + limit + " bytes for storage.global and storage.server together)");
			}
			v.put(key, value);
			sizes.put(key, now);
			size += now - old;
			dirty = true;
		}

		public void clear() {
			if (values().isEmpty()) return;
			values.clear();
			sizes.clear();
			size = 0;
			dirty = true;
		}

		void flush() throws IOException {
			if (!dirty || values == null) return;
			StringBuilder sb = new StringBuilder("{");
			boolean first = true;
			for (Map.Entry<String, Object> e : values.entrySet()) {
				sb.append(first ? "\n" : ",\n").append("  ");
				first = false;
				LuaData.quote(sb, e.getKey());
				sb.append(": ").append(LuaData.json(e.getValue()));
			}
			sb.append(first ? "}\n" : "\n}\n");
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, sb, StandardCharsets.UTF_8);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			dirty = false;
		}
	}

	private static long entrySize(String key, Object value) {
		StringBuilder sb = new StringBuilder();
		LuaData.quote(sb, key);
		return sb.toString().getBytes(StandardCharsets.UTF_8).length + 1 + LuaData.json(value).getBytes(StandardCharsets.UTF_8).length + 1;
	}
}
