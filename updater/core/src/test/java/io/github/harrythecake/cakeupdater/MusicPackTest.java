package io.github.harrythecake.cakeupdater;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The music pack from a plain web address (1.9.0): finding it, "is it the newest?", the download and its checks. */
class MusicPackTest {
	private static final String URL = "https://example.org/MusicPack.zip";

	@TempDir
	Path dir;

	private static byte[] pack(String description, int padding) throws IOException {
		java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			zip.putNextEntry(new ZipEntry("pack.mcmeta"));
			zip.write(("{\"pack\": {\"pack_format\": 22, \"description\": \"" + description + "\"}}").getBytes(StandardCharsets.UTF_8));
			zip.putNextEntry(new ZipEntry("assets/epic/sounds/song.ogg"));
			zip.write(new byte[padding]);
		}
		return bytes.toByteArray();
	}

	private Path write(String name, byte[] data) throws IOException {
		Path file = dir.resolve(name);
		Files.write(file, data);
		return file;
	}

	@Test
	void config() {
		Config c = new Config();
		assertEquals(MusicPack.MONUMENTA_URL, c.musicUrl());  // Cakedition's pack: Monumenta's music pack
		assertEquals("MonumentaMusicPack.zip", c.musicFileName());
		c.packwiz.packUrl = "https://example.org/other/pack.toml";
		assertEquals("", c.musicUrl());  // another modpack: none unless it sets one
		c.musicPack.url = " " + URL + " ";
		assertEquals(URL, c.musicUrl());
		c.musicPack.url = "";
		assertEquals("", c.musicUrl());
		c.musicPack.fileName = "../evil.zip";
		assertNull(c.musicFileName());
	}

	@Test
	void safeFileNames() {
		assertEquals("Music.zip", MusicPack.safeFileName(" Music.zip "));
		assertNull(MusicPack.safeFileName("sub/Music.zip"));
		assertNull(MusicPack.safeFileName("sub\\Music.zip"));
		assertNull(MusicPack.safeFileName("C:Music.zip"));
		assertNull(MusicPack.safeFileName(".zip"));
		assertNull(MusicPack.safeFileName("Music.txt"));
		assertNull(MusicPack.safeFileName(null));
	}

	@Test
	void findsTheExactNameFirstThenByDescription() throws IOException {
		assertNull(MusicPack.findLocal(dir, "MonumentaMusicPack.zip", "Monumenta Music Pack"));
		write("Other.zip", pack("§7Some other pack", 10));
		write("notazip.zip", "hello".getBytes(StandardCharsets.UTF_8));
		Path elsewhere = write("MonumentaMusicPack3.7.0.zip", pack("§7Official Monumenta Music Pack §bv3.7.0", 10));
		assertEquals(elsewhere, MusicPack.findLocal(dir, "MonumentaMusicPack.zip", "monumenta music pack"));
		assertNull(MusicPack.findLocal(dir, "MonumentaMusicPack.zip", ""));
		assertEquals("v3.7.0", MusicPack.version(elsewhere));
		assertEquals("Official Monumenta Music Pack v3.7.0", MusicPack.description(elsewhere));
		Path exact = write("MonumentaMusicPack.zip", pack("no version here", 10));
		assertEquals(exact, MusicPack.findLocal(dir, "MonumentaMusicPack.zip", "Monumenta Music Pack"));
		assertNull(MusicPack.version(exact));
		assertNull(MusicPack.version(dir.resolve("notazip.zip")));
	}

	@Test
	void status() throws IOException {
		Path local = write("MonumentaMusicPack.zip", pack("v1.0.0", 100));
		long size = Files.size(local);
		MusicPack.Remote sameSize = new MusicPack.Remote("\"a\"", "Fri, 04 Sep 2026 23:11:42 GMT", size);
		MusicPack.Remote other = new MusicPack.Remote("\"b\"", "Sat, 05 Sep 2026 10:00:00 GMT", size + 5);

		assertEquals(MusicPack.Status.MISSING, MusicPack.status(URL, null, null, sameSize));
		// a copy we didn't download: the same size as the server's counts as the newest
		assertEquals(MusicPack.Status.CURRENT, MusicPack.status(URL, local, null, sameSize));
		assertEquals(MusicPack.Status.UPDATE, MusicPack.status(URL, local, null, other));
		assertEquals(MusicPack.Status.UPDATE, MusicPack.status(URL, local, null, new MusicPack.Remote(null, null, -1)));

		MusicPack.State state = MusicPack.State.of(URL, local, sameSize);
		assertEquals(MusicPack.Status.CURRENT, MusicPack.status(URL, local, state, sameSize));
		// a new ETag with the same size is a new file
		assertEquals(MusicPack.Status.UPDATE, MusicPack.status(URL, local, state,
				new MusicPack.Remote("\"c\"", sameSize.lastModified(), size)));
		// no ETag: Last-Modified + size
		state.etag = null;
		assertEquals(MusicPack.Status.CURRENT, MusicPack.status(URL, local, state, new MusicPack.Remote(null, sameSize.lastModified(), size)));
		assertEquals(MusicPack.Status.UPDATE, MusicPack.status(URL, local, state, new MusicPack.Remote(null, other.lastModified(), size)));
		// neither: the size
		state.lastModified = null;
		assertEquals(MusicPack.Status.CURRENT, MusicPack.status(URL, local, state, new MusicPack.Remote(null, null, size)));

		// our record is about another address, or the file changed since: judged like a copy we didn't download
		MusicPack.State fresh = MusicPack.State.of(URL, local, other);
		assertEquals(MusicPack.Status.UPDATE, MusicPack.status(URL, local, fresh, sameSize));
		assertEquals(MusicPack.Status.CURRENT, MusicPack.status("https://example.org/elsewhere.zip", local, fresh, sameSize));
		Files.setLastModifiedTime(local, FileTime.fromMillis(fresh.localModified + 60_000));
		assertEquals(MusicPack.Status.CURRENT, MusicPack.status(URL, local, fresh, sameSize));
	}

	@Test
	void stateAndOfferFiles() throws IOException {
		Path local = write("Music.zip", pack("x", 1));
		assertNull(MusicPack.readState(dir));
		MusicPack.writeState(dir, MusicPack.State.of(URL, local, new MusicPack.Remote("\"e\"", null, 42)));
		MusicPack.State read = MusicPack.readState(dir);
		assertNotNull(read);
		assertEquals("\"e\"", read.etag);
		assertEquals(42, read.size);
		assertTrue(read.describes(URL, local));
		assertTrue(Files.exists(dir.resolve("config/cakeupdater/music-pack.json")));
		Files.writeString(dir.resolve("config/cakeupdater/music-pack.json"), "{not json");
		assertNull(MusicPack.readState(dir));

		assertFalse(MusicPack.offerOff(dir));
		MusicPack.turnOfferOff(dir);
		assertTrue(MusicPack.offerOff(dir));
	}

	@Test
	void megabytes() {
		assertEquals(161, new MusicPack.Remote(null, null, 161_492_051).megabytes());
		assertEquals(0, new MusicPack.Remote(null, null, -1).megabytes());
	}

	@Test
	void hashFileMatchesHash() throws IOException {
		byte[] data = pack("hash me", 200_000);
		Path file = write("h.zip", data);
		assertEquals(UpdateCheck.hash("SHA-1", data), UpdateCheck.hashFile("SHA-1", file));
		assertEquals(UpdateCheck.hash("SHA-512", data), UpdateCheck.hashFile("SHA-512", file));
	}

	@Test
	void headAndDownloadFromAServer() throws Exception {
		byte[] good = pack("Official Monumenta Music Pack v9.9.9", 300_000);
		byte[] notAPack = "just text".getBytes(StandardCharsets.UTF_8);
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/good.zip", ex -> {
			ex.getResponseHeaders().add("ETag", "\"v999\"");
			ex.getResponseHeaders().add("Last-Modified", "Fri, 04 Sep 2026 23:11:42 GMT");
			boolean head = "HEAD".equals(ex.getRequestMethod());
			ex.sendResponseHeaders(200, head ? -1 : good.length);
			if (!head) {
				try (OutputStream out = ex.getResponseBody()) {
					out.write(good);
				}
			}
			ex.close();
		});
		server.createContext("/text.zip", ex -> {
			ex.sendResponseHeaders(200, notAPack.length);
			try (OutputStream out = ex.getResponseBody()) {
				out.write(notAPack);
			}
		});
		server.createContext("/missing.zip", ex -> {
			ex.sendResponseHeaders(404, -1);
			ex.close();
		});
		server.start();
		try {
			String base = "http://127.0.0.1:" + server.getAddress().getPort();
			MusicPack.Remote head = MusicPack.head(base + "/good.zip");
			assertEquals("\"v999\"", head.etag());
			assertEquals("Fri, 04 Sep 2026 23:11:42 GMT", head.lastModified());

			Path part = dir.resolve("resourcepacks/Music.zip.part");
			List<Long> progress = new ArrayList<>();
			MusicPack.Remote got = MusicPack.download(base + "/good.zip", part, progress::add);
			assertEquals("\"v999\"", got.etag());
			assertEquals(good.length, got.size());
			assertEquals(good.length, Files.size(part));
			assertEquals(good.length, progress.get(progress.size() - 1));
			assertEquals("v9.9.9", MusicPack.version(part));

			Path bad = dir.resolve("resourcepacks/Bad.zip.part");
			assertThrows(IOException.class, () -> MusicPack.download(base + "/text.zip", bad, n -> {}));
			assertFalse(Files.exists(bad));
			assertThrows(IOException.class, () -> MusicPack.download(base + "/missing.zip", bad, n -> {}));
			assertFalse(Files.exists(bad));
			assertThrows(IOException.class, () -> MusicPack.head(base + "/missing.zip"));
		} finally {
			server.stop(0);
		}
	}

	@Test
	void incompleteDownloadIsRefused() throws IOException {
		Path file = write("short.zip", pack("x", 10));
		assertThrows(IOException.class, () -> MusicPack.check(file, Files.size(file) + 1));
		MusicPack.check(file, -1);  // no size announced: the zip check only
		MusicPack.check(file, Files.size(file));
	}
}
