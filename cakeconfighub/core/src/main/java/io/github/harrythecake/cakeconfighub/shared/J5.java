package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigDoc;
import io.github.harrythecake.cakeconfighub.json.JValue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Small JSON5 writing and file helpers for the shared-settings files. */
final class J5 {
	private J5() {
	}

	/** A number as JSON5: whole numbers without ".0" (80, not 80.0). */
	static String number(double d) {
		if (d == Math.rint(d) && Math.abs(d) < 1e15) {
			return Long.toString((long) d);
		}
		return ConfigDoc.number(d);
	}

	static String quote(String s) {
		return ConfigDoc.quoted(s);
	}

	/** A key as JSON5: bare when it is a plain name, quoted otherwise. */
	static String key(String k) {
		return k.matches("[A-Za-z_$][A-Za-z0-9_$]*") ? k : quote(k);
	}

	/** Any parsed value written back (for entries kept as they are). */
	static String write(JValue v) {
		if (v instanceof JValue.JString s) {
			return quote(s.value);
		}
		if (v instanceof JValue.JNumber n) {
			return Double.isNaN(n.value) ? "NaN" : Double.isInfinite(n.value) ? (n.value > 0 ? "Infinity" : "-Infinity") : number(n.value);
		}
		if (v instanceof JValue.JBool b) {
			return Boolean.toString(b.value);
		}
		if (v instanceof JValue.JArray a) {
			StringBuilder sb = new StringBuilder("[");
			for (int i = 0; i < a.list.size(); i++) {
				sb.append(i == 0 ? "" : ", ").append(write(a.list.get(i)));
			}
			return sb.append("]").toString();
		}
		if (v instanceof JValue.JObject o) {
			StringBuilder sb = new StringBuilder("{ ");
			Iterator<Map.Entry<String, JValue>> it = o.map.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<String, JValue> e = it.next();
				sb.append(key(e.getKey())).append(": ").append(write(e.getValue())).append(it.hasNext() ? ", " : " ");
			}
			return sb.append("}").toString();
		}
		return "null";
	}

	static String str(JValue.JObject o, String key) {
		return o != null && o.get(key) instanceof JValue.JString s ? s.value : null;
	}

	static boolean bool(JValue.JObject o, String key, boolean fallback) {
		return o != null && o.get(key) instanceof JValue.JBool b ? b.value : fallback;
	}

	static Instant time(JValue.JObject o, String key) {
		String s = str(o, key);
		if (s == null) {
			return null;
		}
		try {
			return Instant.parse(s);
		} catch (DateTimeParseException e) {
			return null;
		}
	}

	/** Times are kept to the millisecond (file times have no more on most systems). */
	static Instant ms(Instant t) {
		return t == null ? null : t.truncatedTo(ChronoUnit.MILLIS);
	}

	/** Writes the file in one step: a temporary file next to it, then moved over it. */
	static void writeAtomically(Path file, String text) throws IOException {
		Files.createDirectories(file.toAbsolutePath().getParent());
		Path tmp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
		Files.writeString(tmp, text, StandardCharsets.UTF_8);
		try {
			for (int attempt = 0; ; attempt++) {
				try {
					Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
					return;
				} catch (AtomicMoveNotSupportedException e) {
					Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
					return;
				} catch (AccessDeniedException e) {
					// Windows: another process is reading the file right now; try again shortly
					if (attempt >= 20) {
						throw e;
					}
					sleep(25);
				}
			}
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
