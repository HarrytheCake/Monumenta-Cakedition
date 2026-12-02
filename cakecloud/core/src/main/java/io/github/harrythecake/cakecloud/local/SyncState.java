package io.github.harrythecake.cakecloud.local;

import io.github.harrythecake.cakecloud.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * What this PC knows from its last sync, {@code <cloud dir>/sync-state.json}: per profile the server's version and
 * a hash of each top-level part (name, groups, …) as it was then, so a later sync can tell which side changed a part
 * that has no time of its own. Belongs to one server + account; another one starts fresh.
 */
public final class SyncState {
	public static final String FILE = "sync-state.json";

	public record Entry(long version, Map<String, String> parts) {
	}

	private String server;
	private String account;
	private final Map<String, Entry> profiles = new TreeMap<>();
	public String lastSync;
	/** The last sync's one-line result (a lang key + args), shown by /cakecloud status. */
	public String lastResult;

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
			if (!server.equals(m.get("server")) || !account.equals(m.get("account"))) {
				return s;
			}
			s.lastSync = Json.str(m.get("lastSync"));
			s.lastResult = Json.str(m.get("lastResult"));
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
					s.profiles.put(e.getKey(), new Entry(Json.num(em.get("version"), 0), parts));
				}
			}
		} catch (IOException | RuntimeException e) {
			// unreadable: start fresh (the next sync merges by time anyway)
		}
		return s;
	}

	public Entry get(String profile) {
		return profiles.get(profile);
	}

	public void put(String profile, long version, Map<String, String> parts) {
		profiles.put(profile, new Entry(version, new TreeMap<>(parts)));
	}

	public void save(Path cloudDir) throws IOException {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("format", 1);
		m.put("server", server);
		m.put("account", account);
		m.put("lastSync", lastSync);
		m.put("lastResult", lastResult);
		Map<String, Object> p = new LinkedHashMap<>();
		profiles.forEach((k, e) -> {
			Map<String, Object> em = new LinkedHashMap<>();
			em.put("version", e.version());
			em.put("parts", new LinkedHashMap<>(e.parts()));
			p.put(k, em);
		});
		m.put("profiles", p);
		Files2.writeAtomic(cloudDir.resolve(FILE), Json.write(m, true));
	}
}
