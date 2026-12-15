package io.github.harrythecake.cakeconfighub.cloud;

import com.sun.net.httpserver.HttpServer;
import io.github.harrythecake.cakeconfighub.json.Json;
import org.junit.jupiter.api.Assumptions;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The real CakeCloud server (the Go program in {@code server/}) for client tests: {@code serve --pairing} on
 * 127.0.0.1 with a free port, data in a test folder, Minecraft sign-in checked against a fake Mojang session server in
 * this process. The binary comes from the build ({@code -Dcakeconfighub.goServer}, made by {@code buildGoServer}); without
 * Go on the PC the tests that need it are skipped. {@link #close} stops the process.
 */
public final class GoServer implements AutoCloseable {
	private static final Pattern AT = Pattern.compile("CakeCloud server \\S+ at (http://127\\.0\\.0\\.1:\\d+)");
	private static final Pattern CODE = Pattern.compile("Pairing code for \"[^\"]*\" \\(([a-z2-7]+)\\): (\\S+)");

	public final Path data;
	private final Path binary;
	private final Process process;
	private final HttpServer mojang;
	/** Fake Mojang: names that have "joined" a serverId (username → serverId). */
	private final Map<String, String> joined = new ConcurrentHashMap<>();
	/** Fake Mojang: names it knows, with their UUIDs. */
	private final Map<String, String> players = new ConcurrentHashMap<>();
	public final String baseUrl;

	public record Code(String account, String code) {
	}

	/** The Go server binary, or the test is skipped. */
	public static Path binary() {
		String p = System.getProperty("cakeconfighub.goServer", "");
		Path b = p.isEmpty() ? null : Path.of(p);
		Assumptions.assumeTrue(b != null && Files.isRegularFile(b), "Go server binary not built (Go not installed?): " + p);
		return b;
	}

	public static GoServer start(Path data, String... extra) throws IOException {
		return new GoServer(binary(), data, extra);
	}

	private GoServer(Path binary, Path data, String... extra) throws IOException {
		this.binary = binary;
		this.data = data;
		mojang = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		mojang.createContext("/session/minecraft/hasJoined", ex -> {
			String q = ex.getRequestURI().getRawQuery();
			String user = param(q, "username");
			String id = param(q, "serverId");
			String uuid = players.get(user);
			byte[] body = new byte[0];
			int status = 204;
			if (uuid != null && id != null && id.equals(joined.remove(user))) {
				status = 200;
				body = Json.write(Map.of("id", uuid, "name", user), false).getBytes(StandardCharsets.UTF_8);
			}
			ex.sendResponseHeaders(status, status == 204 ? -1 : body.length);
			if (body.length > 0) {
				ex.getResponseBody().write(body);
			}
			ex.close();
		});
		mojang.start();
		List<String> cmd = new ArrayList<>(List.of(binary.toString(), "serve", "--data", data.toString(), "--listen", "127.0.0.1:0", "--pairing",
				"--mojang-url", "http://127.0.0.1:" + mojang.getAddress().getPort(), "--sweep-every", "24h"));
		cmd.addAll(List.of(extra));
		process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
		String url = null;
		BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
		StringBuilder seen = new StringBuilder();
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		String line;
		while (url == null && System.nanoTime() < until && (line = out.readLine()) != null) {
			seen.append(line).append('\n');
			Matcher m = AT.matcher(line);
			if (m.find()) {
				url = m.group(1);
			}
		}
		if (url == null) {
			close();
			throw new IOException("the Go server didn't start:\n" + seen);
		}
		baseUrl = url;
		Thread drain = new Thread(() -> {
			try {
				while (out.readLine() != null) {
					// the server's log; not needed
				}
			} catch (IOException ignored) {
				// stopped
			}
		}, "go-server-log");
		drain.setDaemon(true);
		drain.start();
	}

	private static String param(String q, String key) {
		if (q == null) {
			return null;
		}
		for (String kv : q.split("&")) {
			int i = kv.indexOf('=');
			if (i > 0 && kv.substring(0, i).equals(key)) {
				return java.net.URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8);
			}
		}
		return null;
	}

	/** The fake Mojang knows this player (sign-in works for them once they "joined"). */
	public void addPlayer(String name, String uuidHex) {
		players.put(name, uuidHex);
	}

	/** A Mojang session for CloudService: joinServer tells the fake Mojang, as the game tells the real one. */
	public CloudService.MojangSession session(String name) {
		return new CloudService.MojangSession() {
			@Override
			public String username() {
				return name;
			}

			@Override
			public void joinServer(String serverId) {
				joined.put(name, serverId);
			}
		};
	}

	/** A pairing code for a new account ({@code label}) or for an existing one ({@code account}). */
	public Code pairingCode(String label, String account) throws IOException, InterruptedException {
		List<String> cmd = new ArrayList<>(List.of(binary.toString(), "pairing-code", "--data", data.toString()));
		cmd.addAll(account == null ? List.of("--label", label) : List.of("--account", account));
		Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
		String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		if (!p.waitFor(20, TimeUnit.SECONDS) || p.exitValue() != 0) {
			throw new IOException("pairing-code failed: " + text);
		}
		Matcher m = CODE.matcher(text);
		if (!m.find()) {
			throw new IOException("no code in: " + text);
		}
		return new Code(m.group(1), m.group(2));
	}

	/** Signs a device out through the API, as another PC or the web page would (by its device id). */
	public void revoke(String byToken, String deviceOfOther) throws IOException, InterruptedException {
		HttpClient h = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
		HttpResponse<String> list = h.send(HttpRequest.newBuilder(URI.create(baseUrl + "/v1/devices")).header("Authorization", "Bearer " + byToken).build(),
				HttpResponse.BodyHandlers.ofString());
		Object devices = Json.parseObject(list.body(), "devices").get("devices");
		for (Object o : (List<?>) devices) {
			Map<String, Object> d = Json.obj(o);
			if (deviceOfOther.equals(d.get("device"))) {
				HttpResponse<String> r = h.send(HttpRequest.newBuilder(URI.create(baseUrl + "/v1/devices/" + d.get("id")))
						.header("Authorization", "Bearer " + byToken).DELETE().build(), HttpResponse.BodyHandlers.ofString());
				if (r.statusCode() != 200) {
					throw new IOException("revoke: HTTP " + r.statusCode() + " " + r.body());
				}
				return;
			}
		}
		throw new IOException("no such device: " + deviceOfOther);
	}

	@Override
	public void close() {
		if (process != null) {
			process.destroy();
			try {
				if (!process.waitFor(10, TimeUnit.SECONDS)) {
					process.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
				}
			} catch (InterruptedException e) {
				process.destroyForcibly();
				Thread.currentThread().interrupt();
			}
		}
		mojang.stop(0);
	}
}
