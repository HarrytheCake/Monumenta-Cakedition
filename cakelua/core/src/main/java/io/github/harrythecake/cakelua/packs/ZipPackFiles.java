package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.sandbox.PackFiles;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * A script pack in a {@code .zip}: read whole into memory when the pack list loads (so the game never holds the file
 * open and the player can replace it), with caps on each file, on the total and on the number of entries (a zip bomb
 * stops at the caps). Entries with unsafe names are skipped. When the zip holds one top folder and the manifest is
 * inside it (a zipped folder), that folder is the pack's root.
 */
public final class ZipPackFiles implements PackFiles {
	public static final int MAX_ENTRIES = 4096;
	public static final long MAX_TOTAL = 16L * 1024 * 1024;

	private final Map<String, byte[]> files;

	private ZipPackFiles(Map<String, byte[]> files) {
		this.files = files;
	}

	public static ZipPackFiles read(Path zip, int maxFileBytes) throws IOException {
		try (InputStream in = Files.newInputStream(zip)) {
			return read(in, maxFileBytes);
		}
	}

	public static ZipPackFiles read(InputStream raw, int maxFileBytes) throws IOException {
		Map<String, byte[]> all = new HashMap<>();
		long total = 0;
		int entries = 0;
		try (ZipInputStream in = new ZipInputStream(raw)) {
			ZipEntry e;
			while ((e = in.getNextEntry()) != null) {
				if (++entries > MAX_ENTRIES) throw new IOException("more than " + MAX_ENTRIES + " files in the zip");
				if (e.isDirectory()) continue;
				String name = PackPaths.fromZip(e.getName());
				if (name == null) continue;
				byte[] bytes = in.readNBytes(maxFileBytes + 1);
				if (bytes.length > maxFileBytes) throw new IOException(name + " is bigger than " + maxFileBytes + " bytes");
				total += bytes.length;
				if (total > MAX_TOTAL) throw new IOException("the zip unpacks to more than " + MAX_TOTAL + " bytes");
				all.put(name, bytes);
			}
		}
		if (!all.containsKey(Manifest.FILE)) {
			String top = null;
			for (String name : all.keySet()) {
				int slash = name.indexOf('/');
				String first = slash < 0 ? "" : name.substring(0, slash);
				if (top == null) top = first;
				else if (!top.equals(first)) {
					top = "";
					break;
				}
			}
			if (top != null && !top.isEmpty() && all.containsKey(top + "/" + Manifest.FILE)) {
				Map<String, byte[]> inner = new HashMap<>();
				String prefix = top + "/";
				all.forEach((k, v) -> inner.put(k.substring(prefix.length()), v));
				all = inner;
			}
		}
		return new ZipPackFiles(all);
	}

	@Override
	public byte @Nullable [] read(String path) {
		if (!PackPaths.isSafe(path)) return null;
		byte[] b = files.get(path);
		return b == null ? null : b.clone();
	}
}
