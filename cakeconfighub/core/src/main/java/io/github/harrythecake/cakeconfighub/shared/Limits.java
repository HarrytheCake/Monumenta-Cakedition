package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.KeyFormat;
import io.github.harrythecake.cakeconfighub.json.Json5;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The limits on shared-settings input, in one place (security fixes 2026-12-08). Profiles may come from another
 * player's exported file, a synced folder or a cloud server, so their content is untrusted: a file over its size cap
 * isn't read at all, a profile with too many settings is refused as a whole, and a value over its length cap is kept
 * out like any other value that doesn't fit ("why it doesn't fit" in the sync log), never applied. Refused files are
 * left on disk as they are: never written over or deleted.
 */
public final class Limits {
	/** A profile file (and a profile's text from any storage). */
	public static final long PROFILE_BYTES = 1024 * 1024;
	/** A file picked for Import… on the Profiles tab. */
	public static final long IMPORT_BYTES = 1024 * 1024;
	/** The Cake folder's device.json5 (an id and a favorite profile's name: well under 1 KiB). */
	public static final long DEVICE_BYTES = 64 * 1024;
	/** An instance's shared.json5 (one base per shared setting: about 150 bytes each). */
	public static final long STATE_BYTES = 2 * 1024 * 1024;
	/** How deep JSON5 may nest (the reader's own limit). */
	public static final int JSON_DEPTH = Json5.MAX_DEPTH;
	/** Settings in one profile, counting the shared part, every device part and entries kept for newer versions. */
	public static final int SETTINGS = 5000;
	/** A text value's length (characters). */
	public static final int TEXT_CHARS = 256;
	/** A key binding's key name or modifier (characters). */
	public static final int KEY_CHARS = 64;
	/** The most keys a shared key list ({@code keys} value) may hold: {@link KeyFormat#MAX_KEYS}. */
	public static final int KEY_LIST = KeyFormat.MAX_KEYS;
	/**
	 * A profile's {@code keys} entry with more entries than this isn't read at all (kept as it is, like a newer type);
	 * between {@link #KEY_LIST} and this it is read and doesn't fit anywhere.
	 */
	public static final int KEY_LIST_READ = 64;

	private Limits() {
	}

	/** A file over its size cap: not read (the file stays as it is). */
	public static final class TooBig extends ProfileException {
		public TooBig(Path file, long cap) {
			super(SharedText.tr("cakeconfighub.log.tooBig", file.getFileName(), size(cap)));
		}
	}

	/** "1 MiB", "64 KiB". */
	public static String size(long bytes) {
		return bytes % (1024 * 1024) == 0 ? bytes / (1024 * 1024) + " MiB" : bytes % 1024 == 0 ? bytes / 1024 + " KiB" : bytes + " B";
	}

	/**
	 * Reads a UTF-8 text file of at most {@code cap} bytes; a bigger one is refused ({@link TooBig}) without reading it
	 * whole. A missing file throws {@link java.nio.file.NoSuchFileException} like {@link Files#readString}.
	 */
	public static String read(Path file, long cap) throws IOException {
		if (Files.size(file) > cap) {
			throw new TooBig(file, cap);
		}
		try (InputStream in = Files.newInputStream(file)) {
			byte[] b = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, cap + 1));
			if (b.length > cap) {
				throw new TooBig(file, cap);  // it grew while being read
			}
			return new String(b, StandardCharsets.UTF_8);
		}
	}

	/** Why a value from a profile can't be used here (it is over a length cap), or null when it is within them. */
	public static String valueProblem(Value v) {
		if (v == null) {
			return null;
		}
		switch (v.type()) {
			case TEXT:
				if (v.asText().length() > TEXT_CHARS) {
					return SharedText.tr("cakeconfighub.log.fit.tooLong", v.asText().length(), TEXT_CHARS);
				}
				return null;
			case KEY:
				Value.Key k = v.asKey();
				if (k.key().length() > KEY_CHARS) {
					return SharedText.tr("cakeconfighub.log.fit.tooLong", k.key().length(), KEY_CHARS);
				}
				for (String m : k.modifiers()) {
					if (m.length() > KEY_CHARS) {
						return SharedText.tr("cakeconfighub.log.fit.tooLong", m.length(), KEY_CHARS);
					}
				}
				return null;
			case KEYS:
				if (v.asKeys().size() > KEY_LIST) {
					return SharedText.tr("cakeconfighub.log.fit.tooManyKeys", v.asKeys().size(), KEY_LIST);
				}
				for (String name : v.asKeys()) {
					if (name.length() > KEY_CHARS) {
						return SharedText.tr("cakeconfighub.log.fit.tooLong", name.length(), KEY_CHARS);
					}
				}
				return null;
			default:
				return null;
		}
	}

	/**
	 * The problem text for a {@link StackOverflowError} or {@link OutOfMemoryError} caught at a sync entry point (a file
	 * nested too deeply or too big to read), in the game's language; else the exception's own message.
	 */
	public static String errorText(Throwable t) {
		if (t instanceof StackOverflowError) {
			return SharedText.tr("cakeconfighub.log.error.tooDeep");
		}
		if (t instanceof OutOfMemoryError) {
			return SharedText.tr("cakeconfighub.log.error.tooBig");
		}
		return t.getMessage() == null ? t.toString() : t.getMessage();
	}
}
