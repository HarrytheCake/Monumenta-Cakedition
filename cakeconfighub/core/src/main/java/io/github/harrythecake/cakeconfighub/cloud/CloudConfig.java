package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * This PC's CakeCloud settings, {@code <cloud dir>/client.json}: the server address and, once paired, the device
 * token, the account it belongs to and this PC's copy of the account key (the server keeps only a hash of it; the
 * author's choice 2026-12-10: every PC that uses the account keeps a copy and can show it). One file per PC (every instance on the PC uses the same pairing), never in a
 * game folder, never in a profile, never in a (possibly shared) Cake folder ({@link CloudPaths}).
 * The label came from the server: it is cleaned again on load ({@link Api#cleanText}), and a token or account a
 * server should never have sent counts as "not paired".
 */
public final class CloudConfig {
	public static final String FILE = "client.json";

	public String server = Api.defaultServer();
	/** The device token (the server keeps only its hash); null = not paired. */
	public String token;
	public String account;
	/** The account's label, as the server's owner typed it. */
	public String label;
	/** When this PC paired (ISO instant). */
	public String paired;
	/** This PC's copy of the account key, shown in groups ({@link Api#formatKey}); null = none on this PC. */
	public String key;
	/** When the account's key was last made, as the server said (cleaned text), or null. */
	public String keySet;

	public boolean paired() {
		return token != null && !token.isEmpty();
	}

	public static CloudConfig load(Path cloudDir) {
		CloudConfig c = new CloudConfig();
		Path f = cloudDir.resolve(FILE);
		if (!Files.isRegularFile(f)) {
			return c;
		}
		try {
			Map<String, Object> m = Json.parseObject(Files.readString(f, StandardCharsets.UTF_8), FILE);
			String s = Json.str(m.get("server"));
			if (s != null && !s.isBlank()) {
				c.server = s;
			}
			String token = Json.str(m.get("token"));
			String account = Json.str(m.get("account"));
			if (Api.validToken(token) && Api.validAccount(account)) {
				c.token = token;
				c.account = account;
				c.label = Api.cleanText(Json.str(m.get("label")), Api.MAX_SHOWN);
				String paired = Json.str(m.get("paired"));
				c.paired = paired == null ? null : Api.cleanText(paired, Api.MAX_SHOWN);
				String key = Api.normalizeKey(Json.str(m.get("key")), Api.KEY_PREFIX);
				c.key = key == null ? null : Api.formatKey(key);
				String keySet = Json.str(m.get("keySet"));
				c.keySet = keySet == null ? null : Api.cleanText(keySet, Api.MAX_SHOWN);
			}
		} catch (IOException | RuntimeException e) {
			// unreadable: start from the defaults (the player pairs again)
		}
		return c;
	}

	public void save(Path cloudDir) throws IOException {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("format", 1);
		m.put("server", server);
		if (paired()) {
			m.put("token", token);
			m.put("account", account);
			m.put("label", label);
			m.put("paired", paired);
			if (key != null) {
				m.put("key", key);
			}
			if (keySet != null) {
				m.put("keySet", keySet);
			}
		}
		Files.createDirectories(cloudDir);
		Files2.writeAtomic(cloudDir.resolve(FILE), Json.write(m, true));
	}

	public void forget() {
		token = null;
		account = null;
		label = null;
		paired = null;
		key = null;
		keySet = null;
	}
}
