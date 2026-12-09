package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * What this PC knows about one server + account, {@code <cloud dir>/sync-state.json} (another server or account
 * starts fresh):
 * <ul>
 * <li>per profile on the server: its slot, the version this PC last saw and a hash of each top-level part (name,
 * groups, …) as it was then, so a later sync can tell which side changed a part that has no time of its own;</li>
 * <li>the player's ticks: which profiles sync ({@code true}) and which stay on this PC only ({@code false}); a
 * profile without a tick follows the default ({@code Sync});</li>
 * <li>replace choices: a profile that should take another one's slot on the next press (all slots full);</li>
 * <li>what the last press showed: time, result line, kept-until date, slots used and the server's maximum.</li>
 * </ul>
 */
public final class SyncState {
	public static final String FILE = "sync-state.json";

	public record Entry(int slot, long version, Map<String, String> parts) {
	}

	private String server;
	private String account;
	private final Map<String, Entry> profiles = new TreeMap<>();
	private final Map<String, Boolean> ticks = new TreeMap<>();
	private final Map<String, Integer> replace = new TreeMap<>();
	public String lastSync;
	/** The last sync's one-line result (a lang key + args), shown by /cakeconfighub cloud status. */
	public String lastResult;
	/** The account's kept-until time from the last press (as the server sent it, cleaned). */
	public String keptUntil;
	/** Slots in use and the server's slot count after the last press (-1 = unknown). */
	public int used = -1;
	public int max = -1;

	public static SyncState load(Path cloudDir, String server, String account) {
		SyncState s = new SyncState();
		s.server = server;
		s.account = account;
		Path f = cloudDir.resolve(FILE);
		if (!Files.isRegularFile(f)) {
			return s;
		}
		try {
			Map<String, Object> m = Json.parseObject(Files.readString(f, StandardCharsets.UTF_8), FILE);
			if (!server.equals(m.get("server")) || !account.equals(m.get("account")) || Json.num(m.get("format"), 0) != 2) {
				return s;
			}
			s.lastSync = Json.str(m.get("lastSync"));
			s.lastResult = Json.str(m.get("lastResult"));
			s.keptUntil = Json.str(m.get("keptUntil"));
			s.used = (int) Json.num(m.get("used"), -1);
			s.max = (int) Json.num(m.get("max"), -1);
			Map<String, Object> p = Json.obj(m.get("profiles"));
			if (p != null) {
				for (Map.Entry<String, Object> e : p.entrySet()) {
					Map<String, Object> em = Json.obj(e.getValue());
					if (em == null) {
						continue;
					}
					Map<String, String> parts = new TreeMap<>();
					Map<String, Object> pm = Json.obj(em.get("parts"));
					if (pm != null) {
						pm.forEach((k, v) -> {
							if (v instanceof String str) {
								parts.put(k, str);
							}
						});
					}
					long slot = Json.num(em.get("slot"), 0);
					if (slot >= 1 && slot <= 100) {
						s.profiles.put(e.getKey(), new Entry((int) slot, Json.num(em.get("version"), 0), parts));
					}
				}
			}
			Map<String, Object> t = Json.obj(m.get("ticks"));
			if (t != null) {
				t.forEach((k, v) -> {
					if (v instanceof Boolean b) {
						s.ticks.put(k, b);
					}
				});
			}
			Map<String, Object> r = Json.obj(m.get("replace"));
			if (r != null) {
				r.forEach((k, v) -> {
					if (v instanceof Long l && l >= 1 && l <= 100) {
						s.replace.put(k, l.intValue());
					}
				});
			}
		} catch (IOException | RuntimeException e) {
			// unreadable: start fresh (the next sync merges by time anyway)
		}
		return s;
	}

	public Entry get(String profile) {
		return profiles.get(profile);
	}

	public void put(String profile, int slot, long version, Map<String, String> parts) {
		profiles.put(profile, new Entry(slot, version, new TreeMap<>(parts)));
	}

	/** Forgets what this PC knew of the profile on the server (it is no longer there). */
	public void forget(String profile) {
		profiles.remove(profile);
	}

	/** Every profile this PC last saw on the server. */
	public Map<String, Entry> known() {
		return new TreeMap<>(profiles);
	}

	/** The player's tick for the profile, or null when they never chose. */
	public Boolean tick(String profile) {
		return ticks.get(profile);
	}

	public void setTick(String profile, boolean sync) {
		ticks.put(profile, sync);
		if (!sync) {
			replace.remove(profile);
		}
	}

	/** The slot this profile should take on the next press (overwriting the one there), or 0. */
	public int replaceSlot(String profile) {
		return replace.getOrDefault(profile, 0);
	}

	public void setReplace(String profile, int slot) {
		if (slot <= 0) {
			replace.remove(profile);
		} else {
			replace.put(profile, slot);
			ticks.put(profile, true);
		}
	}

	public void save(Path cloudDir) throws IOException {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("format", 2);
		m.put("server", server);
		m.put("account", account);
		m.put("lastSync", lastSync);
		m.put("lastResult", lastResult);
		m.put("keptUntil", keptUntil);
		m.put("used", used);
		m.put("max", max);
		Map<String, Object> p = new LinkedHashMap<>();
		profiles.forEach((k, e) -> {
			Map<String, Object> em = new LinkedHashMap<>();
			em.put("slot", e.slot());
			em.put("version", e.version());
			em.put("parts", new LinkedHashMap<>(e.parts()));
			p.put(k, em);
		});
		m.put("profiles", p);
		m.put("ticks", new LinkedHashMap<>(ticks));
		m.put("replace", new LinkedHashMap<>(replace));
		Files.createDirectories(cloudDir);
		Files2.writeAtomic(cloudDir.resolve(FILE), Json.write(m, true));
	}
}
