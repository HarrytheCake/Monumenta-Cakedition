package io.github.harrythecake.cakeupdater;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A resource pack downloaded from a plain web address instead of Modrinth (1.9.0): Monumenta's official music pack,
 * which only lives at files.playmonumenta.com, always under the same name. No hash is published, so "is ours the
 * newest?" compares the server's ETag / Last-Modified / size with what we recorded when we downloaded it
 * ({@code config/cakeupdater/music-pack.json}); a copy the player put there by hand counts as the newest when its size
 * equals the server's. Plain Java: the client side (1.20.4 common, {@code MusicPacks}) does the chat, the pack list and
 * the reload.
 */
final class MusicPack {
	/** Monumenta's address; the default only while the packwiz pack is Cakedition's (see {@link Config#musicUrl()}). */
	static final String MONUMENTA_URL = "https://files.playmonumenta.com/resource-packs/MonumentaMusicPack.zip";
	static final String STATE = "music-pack.json";
	static final String OFFER_OFF = "music-offer-off.txt";
	private static final Pattern VERSION = Pattern.compile("v(\\d+(?:\\.\\d+)+)");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	enum Status { MISSING, CURRENT, UPDATE }

	/** What the server says about its file: the ETag and Last-Modified headers (null when not sent) and the size (-1). */
	record Remote(String etag, String lastModified, long size) {
		static Remote of(HttpHeaders headers) {
			return new Remote(headers.firstValue("ETag").orElse(null), headers.firstValue("Last-Modified").orElse(null),
					headers.firstValueAsLong("Content-Length").orElse(-1));
		}

		/** Whole megabytes, rounded (the offer says "161 MB"). */
		long megabytes() {
			return size < 0 ? 0 : Math.round(size / 1_000_000.0);
		}
	}

	/** What we downloaded: the server's identity of it, and our file's size + time (a changed file isn't ours any more). */
	static final class State {
		String url;
		String file;
		String etag;
		String lastModified;
		long size;
		long localSize;
		long localModified;

		static State of(String url, Path local, Remote remote) throws IOException {
			State s = new State();
			s.url = url;
			s.file = local.getFileName().toString();
			s.etag = remote.etag();
			s.lastModified = remote.lastModified();
			s.size = remote.size();
			s.localSize = Files.size(local);
			s.localModified = Files.getLastModifiedTime(local).toMillis();
			return s;
		}

		boolean describes(String url, Path local) {
			try {
				return url.equals(this.url) && local.getFileName().toString().equals(file)
						&& Files.size(local) == localSize && Files.getLastModifiedTime(local).toMillis() == localModified;
			} catch (IOException e) {
				return false;
			}
		}

		/** Same file on the server: the ETag when both have one, else Last-Modified + size, else the size. */
		boolean sameAs(Remote remote) {
			if (etag != null && remote.etag() != null) {
				return etag.equals(remote.etag());
			}
			if (lastModified != null && remote.lastModified() != null) {
				return lastModified.equals(remote.lastModified()) && size == remote.size();
			}
			return remote.size() >= 0 && size == remote.size();
		}
	}

	private MusicPack() {}

	/** {@code fileName} if it's a plain zip name (no folders), else null: it becomes a path in resourcepacks/. */
	static String safeFileName(String fileName) {
		if (fileName == null) {
			return null;
		}
		String name = fileName.trim();
		boolean plain = !name.isEmpty() && name.toLowerCase(Locale.ROOT).endsWith(".zip") && !name.contains("/")
				&& !name.contains("\\") && !name.contains(":") && !name.startsWith(".");
		return plain ? name : null;
	}

	/**
	 * The music pack in {@code packDir}: {@code fileName} if it's there, else the first zip (by name) whose pack.mcmeta
	 * description contains {@code match} (a copy the player got elsewhere, e.g. "MonumentaMusicPack3.7.0.zip"), else null.
	 */
	static Path findLocal(Path packDir, String fileName, String match) {
		Path exact = packDir.resolve(fileName);
		if (Files.isRegularFile(exact)) {
			return exact;
		}
		if (match == null || match.isBlank() || !Files.isDirectory(packDir)) {
			return null;
		}
		List<Path> zips = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(packDir, "*.{zip,ZIP}")) {
			stream.forEach(zips::add);
		} catch (IOException e) {
			return null;
		}
		zips.sort(null);
		String wanted = match.toLowerCase(Locale.ROOT);
		for (Path zip : zips) {
			String description = description(zip);
			if (description != null && description.toLowerCase(Locale.ROOT).contains(wanted)) {
				return zip;
			}
		}
		return null;
	}

	/** pack.mcmeta's description without § formatting codes, or null (not a zip, no pack.mcmeta, a text component). */
	static String description(Path zip) {
		try (ZipFile file = new ZipFile(zip.toFile())) {
			ZipEntry entry = file.getEntry("pack.mcmeta");
			if (entry == null) {
				return null;
			}
			try (InputStream in = file.getInputStream(entry)) {
				JsonObject pack = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
						.getAsJsonObject().getAsJsonObject("pack");
				if (pack == null || !pack.has("description") || !pack.get("description").isJsonPrimitive()) {
					return null;
				}
				return pack.get("description").getAsString().replaceAll("§.", "");
			}
		} catch (Exception e) {
			return null;
		}
	}

	/** "v3.9.0" from the description ("Official Monumenta Music Pack v3.9.0"), or null. */
	static String version(Path zip) {
		String description = description(zip);
		if (description == null) {
			return null;
		}
		Matcher m = VERSION.matcher(description);
		return m.find() ? "v" + m.group(1) : null;
	}

	static Status status(String url, Path local, State state, Remote remote) {
		if (local == null) {
			return Status.MISSING;
		}
		if (state != null && state.describes(url, local)) {
			return state.sameAs(remote) ? Status.CURRENT : Status.UPDATE;
		}
		// Not ours (put there by hand or another launcher): the server only ever serves its newest file.
		try {
			return remote.size() >= 0 && Files.size(local) == remote.size() ? Status.CURRENT : Status.UPDATE;
		} catch (IOException e) {
			return Status.UPDATE;
		}
	}

	static State readState(Path gameDir) {
		Path file = configDir(gameDir).resolve(STATE);
		try {
			return Files.exists(file) ? GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), State.class) : null;
		} catch (Exception e) {
			return null;
		}
	}

	static void writeState(Path gameDir, State state) throws IOException {
		Path file = configDir(gameDir).resolve(STATE);
		Files.createDirectories(file.getParent());
		Files.writeString(file, GSON.toJson(state), StandardCharsets.UTF_8);
	}

	static boolean offerOff(Path gameDir) {
		return Files.exists(configDir(gameDir).resolve(OFFER_OFF));
	}

	static void turnOfferOff(Path gameDir) throws IOException {
		Path file = configDir(gameDir).resolve(OFFER_OFF);
		Files.createDirectories(file.getParent());
		Files.writeString(file, "The join message offering the music pack is off. /cakeupdater music still gets it.\n",
				StandardCharsets.UTF_8);
	}

	private static Path configDir(Path gameDir) {
		return gameDir.resolve("config").resolve(CakeUpdaterMod.MOD_ID);
	}

	/** HEAD: what the server has now, without downloading it. */
	static Remote head(String url) throws IOException, InterruptedException {
		HttpResponse<Void> response = HTTP.send(request(url, Duration.ofSeconds(15))
				.method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
		if (response.statusCode() != 200) {
			throw new IOException("HTTP " + response.statusCode() + " from " + url);
		}
		return Remote.of(response.headers());
	}

	/**
	 * Downloads {@code url} to {@code part} (streamed: the file is too big to hold in memory) and checks it: the size the
	 * server announced, and a zip with a pack.mcmeta. {@code progress} gets the bytes so far. Returns the server's
	 * identity of what it sent. {@code part} is deleted on failure.
	 */
	static Remote download(String url, Path part, LongConsumer progress) throws IOException, InterruptedException {
		try {
			HttpResponse<InputStream> response = HTTP.send(request(url, Duration.ofSeconds(30)).GET().build(),
					HttpResponse.BodyHandlers.ofInputStream());
			Remote remote = Remote.of(response.headers());
			try (InputStream in = response.body()) {
				if (response.statusCode() != 200) {
					throw new IOException("HTTP " + response.statusCode() + " from " + url);
				}
				Files.createDirectories(part.getParent());
				try (OutputStream out = Files.newOutputStream(part)) {
					byte[] buffer = new byte[1 << 16];
					long total = 0;
					for (int n; (n = in.read(buffer)) > 0; ) {
						out.write(buffer, 0, n);
						total += n;
						progress.accept(total);
					}
				}
			}
			check(part, remote.size());
			return remote;
		} catch (IOException | InterruptedException | RuntimeException e) {
			Files.deleteIfExists(part);
			throw e;
		}
	}

	/** A finished download: the announced size (when there was one), and a zip with a pack.mcmeta. */
	static void check(Path file, long expectedSize) throws IOException {
		long size = Files.size(file);
		if (expectedSize >= 0 && size != expectedSize) {
			throw new IOException("download incomplete: " + size + " of " + expectedSize + " bytes");
		}
		try (ZipFile zip = new ZipFile(file.toFile())) {
			if (zip.getEntry("pack.mcmeta") == null) {
				throw new IOException("not a resource pack (no pack.mcmeta)");
			}
		} catch (java.util.zip.ZipException e) {
			throw new IOException("not a zip file: " + e.getMessage(), e);
		}
	}

	private static HttpRequest.Builder request(String url, Duration timeout) {
		return HttpRequest.newBuilder(URI.create(url)).timeout(timeout).header("User-Agent", Net.USER_AGENT);
	}
}
