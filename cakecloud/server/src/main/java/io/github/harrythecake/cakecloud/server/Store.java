package io.github.harrythecake.cakecloud.server;

import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.protocol.Api;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The test server's data, all JSON in one folder:
 * <pre>
 * &lt;data&gt;/accounts.json                         accounts, their label and paired devices (token hashes only)
 * &lt;data&gt;/docs/&lt;account&gt;/&lt;kind&gt;/&lt;hex name&gt;.json  one document: name, version, changed, body
 * &lt;data&gt;/server.lock                           held while a server uses the folder
 * </pre>
 * Document file names are the name's UTF-8 bytes in hex, so any allowed name is a safe file name and "Main" and "main"
 * stay two documents on Windows too. Pairing codes live in memory only (one use, {@value Api#CODE_MINUTES} minutes).
 * Every method is synchronized: the server is small and a write is a few milliseconds.
 */
public final class Store implements AutoCloseable {
	/** Thrown for a request the store refuses; {@code error} is the protocol's error word. */
	public static final class Refused extends RuntimeException {
		public final int status;
		public final String error;
		public final long version;

		Refused(int status, String error) {
			this(status, error, -1);
		}

		Refused(int status, String error, long version) {
			super(error);
			this.status = status;
			this.error = error;
			this.version = version;
		}
	}

	public record Device(String device, String tokenHash, String paired) {
	}

	public record Account(String id, String label, String created, List<Device> devices) {
	}

	/** Who a token belongs to. */
	public record Caller(Account account, Device device) {
	}

	public record Doc(String kind, String name, long version, String changed, Map<String, Object> body, int size) {
	}

	private record Code(String account, Instant expires) {
	}

	private final Path dir;
	private final Clock clock;
	private final FileChannel lockChannel;
	private final FileLock lock;
	private final Map<String, Account> accounts = new LinkedHashMap<>();
	private final Map<String, Code> codes = new LinkedHashMap<>();

	public Store(Path dir, Clock clock) throws IOException {
		this.dir = dir.toAbsolutePath().normalize();
		this.clock = clock;
		Files.createDirectories(this.dir.resolve("docs"));
		lockChannel = FileChannel.open(this.dir.resolve("server.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
		FileLock l;
		try {
			l = lockChannel.tryLock();
		} catch (IOException | RuntimeException e) {
			l = null;
		}
		if (l == null) {
			lockChannel.close();
			throw new IOException("another CakeCloud server is using " + this.dir);
		}
		lock = l;
		load();
	}

	public Path dir() {
		return dir;
	}

	@Override
	public synchronized void close() throws IOException {
		try {
			lock.release();
		} finally {
			lockChannel.close();
		}
	}

	// ---- accounts and pairing ----

	/** Makes a new account with this label (what the author typed; nothing else about the person). */
	public synchronized Account createAccount(String label) {
		String clean = cleanLabel(label);
		Account a = new Account(Api.newId(), clean, now().toString(), new ArrayList<>());
		accounts.put(a.id(), a);
		saveAccounts();
		return a;
	}

	/** A one-time pairing code for this account, valid {@value Api#CODE_MINUTES} minutes. */
	public synchronized String newCode(String accountId) {
		if (!accounts.containsKey(accountId)) {
			throw new IllegalArgumentException("no account " + accountId);
		}
		dropExpiredCodes();
		String code;
		do {
			code = Api.newCode();
		} while (codes.containsKey(Api.normalizeCode(code)));
		// kept as compared (no dash, upper case): pair() looks up what the player typed, normalized the same way
		codes.put(Api.normalizeCode(code), new Code(accountId, now().plus(Api.CODE_MINUTES, ChronoUnit.MINUTES)));
		return code;
	}

	/**
	 * Exchanges a pairing code for a device token. The code is used up even when something else is wrong. A device
	 * paired again on the same account gets a new token (the old one stops working).
	 *
	 * @return the token (only this once; the store keeps its hash)
	 */
	public synchronized String pair(String typedCode, String device, Account[] accountOut) {
		dropExpiredCodes();
		Code code = codes.remove(Api.normalizeCode(typedCode == null ? "" : typedCode));
		if (code == null) {
			throw new Refused(403, "bad_code");
		}
		if (!Api.validDevice(device)) {
			throw new Refused(400, "bad_request");
		}
		Account a = accounts.get(code.account());
		if (a == null) {
			throw new Refused(403, "bad_code");
		}
		String token = Api.newToken();
		a.devices().removeIf(d -> d.device().equals(device));
		a.devices().add(new Device(device, Api.hash(token), now().toString()));
		saveAccounts();
		accountOut[0] = a;
		return token;
	}

	/** Finds who a bearer token belongs to, or null. */
	public synchronized Caller caller(String token) {
		if (token == null || token.isEmpty() || token.length() > 200) {
			return null;
		}
		String h = Api.hash(token);
		for (Account a : accounts.values()) {
			for (Device d : a.devices()) {
				if (Api.sameHash(d.tokenHash(), h)) {
					return new Caller(a, d);
				}
			}
		}
		return null;
	}

	public synchronized void unpair(Caller c) {
		Account a = accounts.get(c.account().id());
		if (a != null && a.devices().removeIf(d -> d.device().equals(c.device().device()))) {
			saveAccounts();
		}
	}

	public synchronized List<Account> accounts() {
		return List.copyOf(accounts.values());
	}

	/** An account by id, or by label when exactly one account has it. */
	public synchronized Account find(String idOrLabel) {
		Account a = accounts.get(idOrLabel);
		if (a != null) {
			return a;
		}
		Account found = null;
		for (Account x : accounts.values()) {
			if (x.label().equalsIgnoreCase(idOrLabel)) {
				if (found != null) {
					return null;
				}
				found = x;
			}
		}
		return found;
	}

	/** Signs out every device of the account (or one device); its documents stay. */
	public synchronized int revoke(String accountId, String device) {
		Account a = accounts.get(accountId);
		if (a == null) {
			return 0;
		}
		int before = a.devices().size();
		a.devices().removeIf(d -> device == null || d.device().equals(device));
		int removed = before - a.devices().size();
		if (removed > 0) {
			saveAccounts();
		}
		return removed;
	}

	/** Deletes the account, its devices and all its documents. */
	public synchronized boolean deleteAccount(String accountId) {
		if (accounts.remove(accountId) == null) {
			return false;
		}
		codes.values().removeIf(c -> c.account().equals(accountId));
		saveAccounts();
		deleteTree(dir.resolve("docs").resolve(accountId));
		return true;
	}

	// ---- documents ----

	public synchronized List<Doc> list(String accountId, String kind) {
		List<Doc> out = new ArrayList<>();
		Path root = dir.resolve("docs").resolve(accountId);
		if (!Files.isDirectory(root)) {
			return out;
		}
		try (Stream<Path> kinds = Files.list(root)) {
			for (Path k : kinds.sorted().toList()) {
				if (!Files.isDirectory(k) || (kind != null && !k.getFileName().toString().equals(kind))) {
					continue;
				}
				try (Stream<Path> files = Files.list(k)) {
					for (Path f : files.sorted().toList()) {
						if (f.getFileName().toString().endsWith(".json")) {
							Doc d = readDoc(k.getFileName().toString(), f);
							if (d != null) {
								out.add(d);
							}
						}
					}
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out;
	}

	public synchronized Doc get(String accountId, String kind, String name) {
		Path f = docFile(accountId, kind, name);
		return Files.isRegularFile(f) ? readDoc(kind, f) : null;
	}

	/**
	 * Writes a document if {@code base} is its current version (0 = it doesn't exist yet). Otherwise 409 conflict
	 * with the current version: the client reads it again, merges and retries.
	 */
	public synchronized Doc put(String accountId, String kind, String name, long base, Map<String, Object> body) {
		String text = Json.write(body, false);
		int size = text.getBytes(StandardCharsets.UTF_8).length;
		if (size > Api.MAX_BODY) {
			throw new Refused(413, "too_large");
		}
		Doc current = get(accountId, kind, name);
		long now = current == null ? 0 : current.version();
		if (base != now) {
			throw new Refused(409, "conflict", now);
		}
		if (current == null && list(accountId, null).size() >= Api.MAX_DOCUMENTS) {
			throw new Refused(403, "too_many_documents");
		}
		Doc d = new Doc(kind, name, now + 1, now().toString(), body, size);
		Map<String, Object> file = new LinkedHashMap<>();
		file.put("name", name);
		file.put("version", d.version());
		file.put("changed", d.changed());
		file.put("body", body);
		writeAtomic(docFile(accountId, kind, name), Json.write(file, true));
		return d;
	}

	/** Deletes a document if {@code base} is its current version. */
	public synchronized void delete(String accountId, String kind, String name, long base) {
		Doc current = get(accountId, kind, name);
		if (current == null) {
			throw new Refused(404, "not_found");
		}
		if (base != current.version()) {
			throw new Refused(409, "conflict", current.version());
		}
		try {
			Files.deleteIfExists(docFile(accountId, kind, name));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	// ---- files ----

	private Path docFile(String accountId, String kind, String name) {
		if (!Api.validKind(kind) || !Api.validName(name)) {
			throw new Refused(400, "bad_request");
		}
		String hex = HexFormat.of().formatHex(name.getBytes(StandardCharsets.UTF_8));
		return dir.resolve("docs").resolve(accountId).resolve(kind).resolve(hex + ".json");
	}

	private Doc readDoc(String kind, Path f) {
		try {
			String text = Files.readString(f, StandardCharsets.UTF_8);
			Map<String, Object> m = Json.parseObject(text, f.getFileName().toString());
			Map<String, Object> body = Json.obj(m.get("body"));
			String name = Json.str(m.get("name"));
			if (body == null || name == null) {
				return null;
			}
			int size = Json.write(body, false).getBytes(StandardCharsets.UTF_8).length;
			return new Doc(kind, name, Json.num(m.get("version"), 0), Json.str(m.get("changed")), body, size);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (RuntimeException e) {
			System.err.println("[cakecloud] skipped unreadable document " + f + ": " + e.getMessage());
			return null;
		}
	}

	private void load() throws IOException {
		Path f = dir.resolve("accounts.json");
		if (!Files.isRegularFile(f)) {
			return;
		}
		Map<String, Object> m = Json.parseObject(Files.readString(f, StandardCharsets.UTF_8), "accounts.json");
		Object list = m.get("accounts");
		if (!(list instanceof List<?> l)) {
			return;
		}
		for (Object o : l) {
			Map<String, Object> a = Json.obj(o);
			if (a == null || Json.str(a.get("id")) == null) {
				continue;
			}
			List<Device> devices = new ArrayList<>();
			if (a.get("devices") instanceof List<?> dl) {
				for (Object d : dl) {
					Map<String, Object> dm = Json.obj(d);
					if (dm != null && Json.str(dm.get("device")) != null && Json.str(dm.get("tokenHash")) != null) {
						devices.add(new Device(Json.str(dm.get("device")), Json.str(dm.get("tokenHash")), Json.str(dm.get("paired"))));
					}
				}
			}
			String id = Json.str(a.get("id"));
			accounts.put(id, new Account(id, String.valueOf(a.getOrDefault("label", "")), Json.str(a.get("created")), devices));
		}
	}

	private void saveAccounts() {
		List<Object> list = new ArrayList<>();
		for (Account a : accounts.values()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", a.id());
			m.put("label", a.label());
			m.put("created", a.created());
			List<Object> devices = new ArrayList<>();
			for (Device d : a.devices()) {
				Map<String, Object> dm = new LinkedHashMap<>();
				dm.put("device", d.device());
				dm.put("tokenHash", d.tokenHash());
				dm.put("paired", d.paired());
				devices.add(dm);
			}
			m.put("devices", devices);
			list.add(m);
		}
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("format", 1);
		root.put("accounts", list);
		writeAtomic(dir.resolve("accounts.json"), Json.write(root, true));
	}

	private void dropExpiredCodes() {
		Instant n = now();
		for (Iterator<Code> it = codes.values().iterator(); it.hasNext(); ) {
			if (!it.next().expires().isAfter(n)) {
				it.remove();
			}
		}
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MILLIS);
	}

	static String cleanLabel(String label) {
		StringBuilder sb = new StringBuilder();
		for (char c : (label == null ? "" : label.strip()).toCharArray()) {
			if (!Character.isISOControl(c)) {
				sb.append(c);
			}
		}
		String s = sb.toString();
		if (s.isEmpty()) {
			s = "account";
		}
		return s.length() > 64 ? s.substring(0, 64) : s;
	}

	static void writeAtomic(Path file, String text) {
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, text, StandardCharsets.UTF_8);
			try {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void deleteTree(Path root) {
		if (!Files.exists(root)) {
			return;
		}
		try (Stream<Path> s = Files.walk(root)) {
			for (Path p : s.sorted((a, b) -> b.getNameCount() - a.getNameCount()).toList()) {
				Files.deleteIfExists(p);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
