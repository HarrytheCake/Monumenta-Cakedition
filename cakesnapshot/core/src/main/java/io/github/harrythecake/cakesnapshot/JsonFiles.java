package io.github.harrythecake.cakesnapshot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reading (lenient: comments, unquoted keys) and writing CakeSnapshot's JSON5 files; a file that can't be read is moved aside to {@code .broken}. */
final class JsonFiles {
	static final Logger LOG = LoggerFactory.getLogger("CakeSnapshot");
	static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private JsonFiles() {
	}

	/** The file's JSON, or null when it is missing; an unreadable file is moved to {@code <name>.broken} and null returned. */
	static JsonElement read(Path file) {
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try {
			JsonReader r = new JsonReader(new StringReader(Files.readString(file, StandardCharsets.UTF_8)));
			r.setLenient(true);
			return JsonParser.parseReader(r);
		} catch (Exception e) {
			LOG.warn("Can't read {} ({}); moved to .broken, starting fresh", file, e.toString());
			moveAside(file);
			return null;
		}
	}

	static void moveAside(Path file) {
		try {
			Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException ignored) {
			// nothing more to do: the next save overwrites it
		}
	}

	static void write(Path file, String header, Object value) {
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			String text = (header == null ? "" : header + "\n") + GSON.toJson(value) + "\n";
			Files.writeString(tmp, text, StandardCharsets.UTF_8);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			LOG.warn("Can't write {}: {}", file, e.toString());
		}
	}
}
