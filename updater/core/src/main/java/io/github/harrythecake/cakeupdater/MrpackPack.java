package io.github.harrythecake.cakeupdater;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Rebuilds the packwiz pack from a .mrpack, so packwiz-installer can update from Modrinth exactly as it does from
 * GitHub. Plain Java (it runs in {@link Helper}, outside the game: no Gson).
 *
 * <p>The .mrpack (built by Cakedition's tools/mrpack.py) carries the pack's own files in
 * {@code overrides/config/cakeupdater/packwiz/}: pack.toml, index.toml, every metafile, and files.tsv, which says
 * where every other pack file is: {@code <path>\t<sha256>\tmrpack:<zip entry>} or {@code \turl:<url>} (large files,
 * linked instead of bundled). A linked file that the install already has with the right hash is copied from there;
 * only changed ones are downloaded. Every file is checked against its sha256 before the pack is used.
 */
final class MrpackPack {
	static final String PACKWIZ = "overrides/config/cakeupdater/packwiz/";
	static final String TSV = PACKWIZ + "files.tsv";

	private MrpackPack() {}

	/** Downloads the .mrpack, checks it, and rebuilds the pack in {@code work}; returns its pack.toml. */
	static Path download(String url, String sha512, Path gameDir, Path work, String userAgent)
			throws IOException, InterruptedException {
		return download(url, sha512, gameDir, work, userAgent, "first");
	}

	static Path download(String url, String sha512, Path gameDir, Path work, String userAgent, String github)
			throws IOException, InterruptedException {
		byte[] mrpack = get(url, userAgent);
		if (!hash("SHA-512", mrpack).equalsIgnoreCase(sha512)) {
			throw new IOException("the downloaded pack file doesn't match Modrinth's sha512");
		}
		return rebuild(mrpack, gameDir, work, userAgent, github);
	}

	static Path rebuild(byte[] mrpack, Path gameDir, Path work, String userAgent) throws IOException, InterruptedException {
		return rebuild(mrpack, gameDir, work, userAgent, "first");
	}

	/**
	 * {@code github} (Config.Packwiz.github): where a large file linked from raw.githubusercontent.com is fetched:
	 * "first" GitHub then the GitLab copy, "last" the GitLab copy then GitHub, "never" only the GitLab copy.
	 */
	static Path rebuild(byte[] mrpack, Path gameDir, Path work, String userAgent, String github)
			throws IOException, InterruptedException {
		Map<String, byte[]> entries = new HashMap<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(mrpack))) {
			for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
				if (!e.isDirectory()) {
					entries.put(e.getName(), zip.readAllBytes());
				}
			}
		}
		byte[] tsv = entries.get(TSV);
		if (tsv == null || !entries.containsKey(PACKWIZ + "pack.toml")) {
			throw new IOException("the pack file has no packwiz pack inside (built before Cakedition Updater 1.6.0?)");
		}
		Files.createDirectories(work);
		for (Map.Entry<String, byte[]> e : entries.entrySet()) {
			if (e.getKey().startsWith(PACKWIZ) && !e.getKey().equals(TSV)) {
				write(work, e.getKey().substring(PACKWIZ.length()), e.getValue());
			}
		}
		for (String line : new String(tsv, StandardCharsets.UTF_8).split("\n")) {
			if (line.isBlank()) {
				continue;
			}
			String[] cols = line.split("\t", 3);
			if (cols.length != 3) {
				throw new IOException("bad files.tsv line: " + line);
			}
			String rel = cols[0], sha256 = cols[1], where = cols[2];
			Path target = inside(work, rel);
			if (where.startsWith("mrpack:")) {
				byte[] data = entries.get(where.substring("mrpack:".length()));
				if (data == null) {
					throw new IOException("the pack file is missing " + where);
				}
				check(rel, data, sha256);
				write(work, rel, data);
			} else if (where.startsWith("url:")) {
				Path installed = inside(gameDir, rel);
				if (Files.isRegularFile(installed) && hash("SHA-256", Files.readAllBytes(installed)).equalsIgnoreCase(sha256)) {
					Files.createDirectories(target.getParent());
					Files.copy(installed, target, StandardCopyOption.REPLACE_EXISTING);
				} else {
					byte[] data = null;
					IOException last = null;
					for (String url : linkedUrls(where.substring("url:".length()), github)) {
						try {
							data = get(url, userAgent);
							check(rel, data, sha256);
							break;
						} catch (IOException e) {
							data = null;
							last = e;
						}
					}
					if (data == null) {
						throw last != null ? last : new IOException("no allowed address for " + rel);
					}
					write(work, rel, data);
				}
			} else {
				throw new IOException("bad files.tsv source: " + where);
			}
		}
		return work.resolve("pack.toml");
	}

	/** True for addresses on GitHub (github.com and its download and raw hosts). */
	static boolean isGitHub(String url) {
		// read the host from the text: linked file names may hold spaces, which java.net.URI refuses
		String s = url.trim();
		int start = s.indexOf("://");
		if (start < 0) {
			return false;
		}
		int end = s.indexOf('/', start + 3);
		String host = (end < 0 ? s.substring(start + 3) : s.substring(start + 3, end)).toLowerCase(java.util.Locale.ROOT);
		int at = host.lastIndexOf('@');
		host = host.substring(at + 1).replaceFirst(":\\d+$", "");
		return host.equals("github.com") || host.endsWith(".github.com") || host.endsWith("githubusercontent.com");
	}

	/** {@code urls} with GitHub's addresses as {@code github} says: "first" unchanged, "last" moved to the end, "never" left out. */
	static List<String> orderByGitHub(List<String> urls, String github) {
		if ("never".equals(github)) {
			return urls.stream().filter(u -> !isGitHub(u)).toList();
		}
		if ("last".equals(github)) {
			List<String> out = new ArrayList<>(urls.stream().filter(u -> !isGitHub(u)).toList());
			out.addAll(urls.stream().filter(MrpackPack::isGitHub).toList());
			return out;
		}
		return urls;
	}

	/**
	 * The addresses to fetch a linked file from: a raw.githubusercontent.com link also has its copy on GitLab
	 * (same owner, repository and commit: the pack is pushed to both), ordered by {@code github}.
	 */
	static List<String> linkedUrls(String url, String github) {
		List<String> urls = new ArrayList<>(List.of(url));
		String gitlab = gitlabCopy(url);
		if (gitlab != null) {
			urls.add(gitlab);
		}
		return orderByGitHub(urls, github);
	}

	/** https://raw.githubusercontent.com/OWNER/REPO/REF/PATH → https://gitlab.com/OWNER/REPO/-/raw/REF/PATH, else null. */
	static String gitlabCopy(String url) {
		String prefix = "https://raw.githubusercontent.com/";
		if (!url.startsWith(prefix)) {
			return null;
		}
		String[] parts = url.substring(prefix.length()).split("/", 4);
		if (parts.length < 4 || parts[3].isEmpty()) {
			return null;
		}
		return "https://gitlab.com/" + parts[0] + "/" + parts[1] + "/-/raw/" + parts[2] + "/" + parts[3];
	}

	/** {@code root}/{@code rel}, refusing anything that would land outside {@code root}. */
	static Path inside(Path root, String rel) throws IOException {
		Path base = root.toAbsolutePath().normalize();
		Path p = base.resolve(rel).normalize();
		if (rel.isEmpty() || rel.startsWith("/") || rel.startsWith("\\") || rel.contains(":") || !p.startsWith(base)
				|| p.equals(base)) {
			throw new IOException("unsafe path in the pack file: " + rel);
		}
		return p;
	}

	private static void write(Path root, String rel, byte[] data) throws IOException {
		Path p = inside(root, rel);
		Files.createDirectories(p.getParent());
		Files.write(p, data);
	}

	private static void check(String rel, byte[] data, String sha256) throws IOException {
		if (!hash("SHA-256", data).equalsIgnoreCase(sha256)) {
			throw new IOException(rel + " doesn't match its hash in the pack");
		}
	}

	private static byte[] get(String url, String userAgent) throws IOException, InterruptedException {
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
				.followRedirects(HttpClient.Redirect.NORMAL).build();
		HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(5))
				.header("User-Agent", userAgent).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
		if (r.statusCode() != 200) {
			throw new IOException("HTTP " + r.statusCode() + " from " + url);
		}
		return r.body();
	}

	static String hash(String algorithm, byte[] data) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(data));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/** Deletes the work folder; best effort. */
	static void delete(Path dir) {
		try (var walk = Files.walk(dir)) {
			walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		} catch (IOException ignored) {
			// a temp folder left behind is harmless
		}
	}
}
