package io.github.harrythecake.cakecloud.server;

import com.sun.net.httpserver.HttpServer;
import io.github.harrythecake.cakecloud.protocol.Api;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * CakeCloud's local test server. Binds to this PC only (127.0.0.1 or ::1; any other address is refused), plain HTTP.
 *
 * <pre>
 * java -jar cakecloud-server-&lt;version&gt;.jar [--port 8253] [--bind 127.0.0.1] [--data run-data]
 *      [--pair "LABEL"[:COUNT]] [--codes-file FILE] [--port-file FILE] [--no-console]
 * </pre>
 * Console commands: {@code pair <label>}, {@code code <account>}, {@code accounts}, {@code revoke <account> [device]},
 * {@code delete <account>}, {@code help}, {@code stop}.
 */
public final class CakeCloudServer implements AutoCloseable {
	private final Store store;
	private final HttpServer http;
	private final ExecutorService pool;
	private final java.util.concurrent.atomic.AtomicBoolean closed = new java.util.concurrent.atomic.AtomicBoolean();

	private CakeCloudServer(Store store, HttpServer http, ExecutorService pool) {
		this.store = store;
		this.http = http;
		this.pool = pool;
	}

	/**
	 * Starts a server. {@code port} 0 = any free port ({@link #port()} tells which).
	 *
	 * @throws IllegalArgumentException when {@code bind} isn't a loopback address
	 */
	public static CakeCloudServer start(String bind, int port, Path data, Clock clock) throws IOException {
		InetAddress address = loopbackOnly(bind);
		Store store = new Store(data, clock);
		HttpServer http;
		try {
			http = HttpServer.create(new InetSocketAddress(address, port), 32);
		} catch (IOException | RuntimeException e) {
			store.close();
			throw e;
		}
		ExecutorService pool = Executors.newFixedThreadPool(4, r -> {
			Thread t = new Thread(r, "cakecloud-http");
			t.setDaemon(true);
			return t;
		});
		http.setExecutor(pool);
		http.createContext("/", new Handler(store, clock));
		http.start();
		return new CakeCloudServer(store, http, pool);
	}

	/** The address to bind, only if it is a loopback literal (or "localhost", taken as 127.0.0.1). */
	static InetAddress loopbackOnly(String bind) throws IOException {
		String b = bind == null ? "" : bind.trim();
		if (b.equalsIgnoreCase("localhost")) {
			b = "127.0.0.1";
		}
		if (!Api.isLoopback(b) || b.equalsIgnoreCase("localhost")) {
			throw new IllegalArgumentException("CakeCloud's test server only binds to this PC (127.0.0.1 or ::1), not \"" + bind + "\"");
		}
		InetAddress a = InetAddress.getByName(b.startsWith("[") ? b.substring(1, b.length() - 1) : b);
		if (!a.isLoopbackAddress()) {
			throw new IllegalArgumentException("not a loopback address: " + bind);
		}
		return a;
	}

	public int port() {
		return http.getAddress().getPort();
	}

	public String baseUrl() {
		InetAddress a = http.getAddress().getAddress();
		String host = a.getHostAddress().contains(":") ? "[" + a.getHostAddress() + "]" : a.getHostAddress();
		return "http://" + host + ":" + port();
	}

	public Store store() {
		return store;
	}

	@Override
	public void close() throws IOException {
		if (!closed.compareAndSet(false, true)) {
			return;
		}
		http.stop(0);
		pool.shutdownNow();
		try {
			pool.awaitTermination(5, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		store.close();
	}

	// ---- command line ----

	public static void main(String[] args) throws Exception {
		String bind = "127.0.0.1";
		int port = Api.DEFAULT_PORT;
		Path data = Path.of("run-data");
		String pair = null;
		Path codesFile = null;
		Path portFile = null;
		boolean console = true;
		for (int i = 0; i < args.length; i++) {
			String a = args[i];
			switch (a) {
				case "--bind" -> bind = args[++i];
				case "--port" -> port = Integer.parseInt(args[++i]);
				case "--data" -> data = Path.of(args[++i]);
				case "--pair" -> pair = args[++i];
				case "--codes-file" -> codesFile = Path.of(args[++i]);
				case "--port-file" -> portFile = Path.of(args[++i]);
				case "--no-console" -> console = false;
				case "--help", "-h" -> {
					usage(System.out);
					return;
				}
				default -> {
					System.err.println("unknown argument: " + a);
					usage(System.err);
					System.exit(2);
					return;
				}
			}
		}
		CakeCloudServer server;
		try {
			server = start(bind, port, data, Clock.systemUTC());
		} catch (IllegalArgumentException e) {
			System.err.println(e.getMessage());
			System.exit(2);
			return;
		}
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			try {
				server.close();
			} catch (IOException ignored) {
				// shutting down anyway
			}
		}));
		System.out.println("CakeCloud test server " + server.baseUrl() + " (data: " + server.store().dir() + ")");
		if (portFile != null) {
			Files.writeString(portFile, Integer.toString(server.port()), StandardCharsets.UTF_8);
		}
		if (pair != null) {
			String label = pair;
			int count = 1;
			int colon = pair.lastIndexOf(':');
			if (colon > 0 && pair.substring(colon + 1).matches("[1-9]")) {
				label = pair.substring(0, colon);
				count = Integer.parseInt(pair.substring(colon + 1));
			}
			Store.Account acc = server.store().createAccount(label);
			List<String> codes = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				codes.add(server.store().newCode(acc.id()));
			}
			System.out.println("account \"" + acc.label() + "\" (" + acc.id() + "), pairing code(s) for " + Api.CODE_MINUTES + " min: " + String.join(" ", codes));
			if (codesFile != null) {
				Files.writeString(codesFile, String.join("\n", codes) + "\n", StandardCharsets.UTF_8);
			}
		}
		if (!console) {
			System.out.println("running without a console; stop it with Ctrl+C");
			Thread.currentThread().join();
			return;
		}
		System.out.println("type \"help\" for commands");
		BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
		String line;
		while ((line = in.readLine()) != null) {
			if (!server.command(line.trim(), System.out)) {
				break;
			}
		}
		server.close();
		System.out.println("stopped");
		System.exit(0);
	}

	/** Runs one console command; false = stop. */
	boolean command(String line, PrintStream out) {
		if (line.isEmpty()) {
			return true;
		}
		String[] p = line.split("\\s+", 2);
		String rest = p.length > 1 ? p[1].trim() : "";
		switch (p[0].toLowerCase(java.util.Locale.ROOT)) {
			case "stop", "quit", "exit" -> {
				return false;
			}
			case "pair" -> {
				if (rest.isEmpty()) {
					out.println("usage: pair <label>   (a name you'll recognise, e.g. \"My PCs\"; nothing else is stored about the person)");
					break;
				}
				Store.Account a = store.createAccount(unquote(rest));
				out.println("account \"" + a.label() + "\" (" + a.id() + ") made. Pairing code, works once for " + Api.CODE_MINUTES + " min: " + store.newCode(a.id()));
			}
			case "code" -> {
				Store.Account a = store.find(unquote(rest));
				if (a == null) {
					out.println("no single account \"" + rest + "\" (use its id from \"accounts\")");
					break;
				}
				out.println("pairing code for \"" + a.label() + "\", works once for " + Api.CODE_MINUTES + " min: " + store.newCode(a.id()));
			}
			case "accounts" -> {
				List<Store.Account> list = store.accounts();
				if (list.isEmpty()) {
					out.println("no accounts yet (pair <label>)");
				}
				for (Store.Account a : list) {
					out.println(a.id() + "  \"" + a.label() + "\"  " + a.devices().size() + " device(s), " + store.list(a.id(), null).size() + " document(s)");
					for (Store.Device d : a.devices()) {
						out.println("    device " + d.device() + "  paired " + d.paired());
					}
				}
			}
			case "revoke" -> {
				String[] r = rest.split("\\s+");
				Store.Account a = rest.isEmpty() ? null : store.find(unquote(r[0]));
				if (a == null) {
					out.println("usage: revoke <account> [device]");
					break;
				}
				out.println("signed out " + store.revoke(a.id(), r.length > 1 ? r[1] : null) + " device(s) of \"" + a.label() + "\"");
			}
			case "delete" -> {
				Store.Account a = rest.isEmpty() ? null : store.find(unquote(rest));
				if (a == null) {
					out.println("usage: delete <account>   (deletes the account, its devices and documents)");
					break;
				}
				store.deleteAccount(a.id());
				out.println("deleted \"" + a.label() + "\" and its documents");
			}
			default -> help(out);
		}
		return true;
	}

	private static String unquote(String s) {
		return s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
	}

	private static void help(PrintStream out) {
		out.println("pair <label>               new account + a one-time pairing code (enter it in CakeCloud's screen)");
		out.println("code <account>             another code for an account (a second PC or instance folder)");
		out.println("accounts                   list accounts and their devices");
		out.println("revoke <account> [device]  sign out every device (or one) of an account");
		out.println("delete <account>           delete an account and all its documents");
		out.println("stop                       stop the server");
	}

	private static void usage(PrintStream out) {
		out.println("CakeCloud test server (binds to this PC only)");
		out.println("  --port N            port (default " + Api.DEFAULT_PORT + ", 0 = any free one)");
		out.println("  --bind ADDRESS      127.0.0.1 (default) or ::1; anything else is refused");
		out.println("  --data DIR          data folder (default run-data)");
		out.println("  --pair LABEL[:N]    make an account at start and print N pairing codes (1-9)");
		out.println("  --codes-file FILE   also write those codes to FILE (for test scripts)");
		out.println("  --port-file FILE    write the port to FILE once listening");
		out.println("  --no-console        don't read commands from the console");
	}
}
