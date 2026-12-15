package io.github.harrythecake.cakeconfighub.shared.discovery;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Test jars: entries by name (text or nested jar bytes). */
final class Jars {
	private final Map<String, byte[]> entries = new LinkedHashMap<>();

	static Jars of() {
		return new Jars();
	}

	Jars text(String name, String text) {
		entries.put(name, text.getBytes(StandardCharsets.UTF_8));
		return this;
	}

	Jars data(String name, byte[] bytes) {
		entries.put(name, bytes);
		return this;
	}

	Jars jar(String name, Jars inner) throws IOException {
		entries.put(name, inner.bytes());
		return this;
	}

	/** A Fabric jar declaring the nested jars given (paths inside it). */
	static Jars fabric(String id, String version, String... nested) {
		StringBuilder jars = new StringBuilder();
		for (String n : nested) {
			jars.append(jars.isEmpty() ? "" : ", ").append("{ \"file\": \"").append(n).append("\" }");
		}
		return of().text("fabric.mod.json", "{ \"schemaVersion\": 1, \"id\": \"" + id + "\", \"version\": \"" + version
				+ "\", \"jars\": [" + jars + "] }");
	}

	byte[] bytes() throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			for (Map.Entry<String, byte[]> e : entries.entrySet()) {
				zip.putNextEntry(new ZipEntry(e.getKey()));
				zip.write(e.getValue());
				zip.closeEntry();
			}
		}
		return out.toByteArray();
	}

	Path write(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		return Files.write(file, bytes());
	}
}
