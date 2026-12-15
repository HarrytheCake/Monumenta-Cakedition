package io.github.harrythecake.cakeconfighub.configmap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One mapped config file on disk, opened for reading and writing through its {@link ConfigMap}: typed reads, value-only
 * writes, and a save that replaces the file in one step (written to a temporary file next to it, then moved over it),
 * so a game that dies mid-save never leaves half a file.
 *
 * <p>A file that doesn't exist yet isn't created: the mod writes its own full file on its first start, and CakeConfighub
 * writes into it after that. A file that doesn't parse is left alone ({@link #problem}).
 */
public final class ConfigFile {
	/** Larger files (config, map or pack-defaults) aren't read: no mod's settings come near this. */
	static final long MAX_BYTES = 8L << 20;

	public final ConfigMap map;
	public final Path path;
	private ConfigDoc doc;
	private String original;
	private boolean bom;
	/** Why the file can't be used (missing, unreadable, not valid in its format), or null. */
	public String problem;
	/** The file doesn't exist yet (the mod writes it on its first start, or when its own settings are saved). */
	public boolean missing;

	private ConfigFile(ConfigMap map, Path path) {
		this.map = map;
		this.path = path;
	}

	/** Reads a UTF-8 text file of at most {@link #MAX_BYTES} ({@link io.github.harrythecake.cakeconfighub.shared.Limits#read}). */
	static String readText(Path file) throws IOException {
		return io.github.harrythecake.cakeconfighub.shared.Limits.read(file, MAX_BYTES);
	}

	/** Opens the map's file: only files under config/ and options.txt in the game folder. */
	public static ConfigFile open(ConfigMap map, Path gameDir) {
		Path game = gameDir.toAbsolutePath().normalize();
		ConfigFile f = new ConfigFile(map, game.resolve(map.file).normalize());
		Path config = game.resolve("config");
		if (!(f.path.startsWith(config) && !f.path.equals(config)) && !f.path.equals(game.resolve("options.txt"))) {
			f.problem = map.file + " is not under config/ or options.txt; CakeConfighub only edits those";
			return f;
		}
		if (!Files.isRegularFile(f.path)) {
			f.problem = map.file + " doesn't exist yet (" + map.mod + " writes it on its first start)";
			f.missing = true;
			return f;
		}
		try {
			String text = readText(f.path);
			f.bom = text.startsWith("﻿");
			f.original = f.bom ? text.substring(1) : text;
			f.doc = ConfigDoc.parse(map.type, f.original);
		} catch (IOException e) {
			f.problem = "can't read " + map.file + ": " + e.getMessage();
		} catch (ConfigDocException e) {
			f.problem = map.file + " isn't valid " + map.type.id + " (" + e.getMessage() + "); CakeConfighub leaves it alone";
		} catch (RuntimeException | StackOverflowError e) {
			f.problem = "can't read " + map.file + ": " + e;
		}
		return f;
	}

	/** Whether the file was read and can be edited. */
	public boolean usable() {
		return doc != null;
	}

	/** The option's value as its type (see {@link ConfigMap.Option#read}), or null when missing or unreadable. */
	public Object read(ConfigMap.Option option) {
		return doc == null ? null : option.read(raw(option));
	}

	/**
	 * The option's value as the file holds it ({@link ConfigDoc#get}), or null when missing. A key option whose format
	 * spreads one hotkey over several fields (REI's keyCode + modifier) gives {@link KeyFormat.Fields} with every field
	 * found (null when none is there).
	 */
	public Object raw(ConfigMap.Option option) {
		if (doc == null) {
			return null;
		}
		List<String> fields = option.keyFormat == null ? List.of() : option.keyFormat.fields();
		if (fields.isEmpty()) {
			return doc.get(option.path);
		}
		Map<String, Object> found = new LinkedHashMap<>();
		for (String field : fields) {
			Object v = doc.get(with(option.path, field));
			if (v != null) {
				found.put(field, v);
			}
		}
		return found.isEmpty() ? null : new KeyFormat.Fields(found);
	}

	/** Whether the option's key is in the file at all. */
	public boolean has(ConfigMap.Option option) {
		return raw(option) != null;
	}

	/** Writes a typed value into the text (not to disk yet: {@link #save}). */
	public void write(ConfigMap.Option option, Object typed) {
		if (doc == null) {
			throw new ConfigDocException(0, problem);
		}
		Object v = option.toFile(typed);
		if (v == null) {
			throw new IllegalArgumentException(option.key + ": " + typed + " can't be written in this file");
		}
		if (v instanceof KeyFormat.Fields f) {
			for (Map.Entry<String, Object> e : f.values().entrySet()) {
				doc.set(with(option.path, e.getKey()), e.getValue());
			}
			return;
		}
		doc.set(option.path, v);
	}

	private static List<String> with(List<String> path, String field) {
		List<String> out = new ArrayList<>(path);
		out.add(field);
		return out;
	}

	/** Whether the text differs from what was read. */
	public boolean changed() {
		return doc != null && !doc.text().equals(original);
	}

	/**
	 * Writes the file if anything changed; returns false (with {@link #problem}) if it couldn't be written, or if the
	 * file on disk no longer holds what was read (something else wrote it meanwhile: never overwritten).
	 */
	public boolean save() {
		if (!changed()) {
			return true;
		}
		try {
			if (!readText(path).equals((bom ? "\uFEFF" : "") + original)) {
				problem = map.file + " was changed by something else since CakeConfighub read it; not overwritten (open it again)";
				return false;
			}
		} catch (IOException e) {
			problem = "can't check " + map.file + " before writing: " + e.getMessage();
			return false;
		}
		Path tmp = path.resolveSibling(path.getFileName() + ".cakeconfighub-tmp");
		try {
			Files.writeString(tmp, (bom ? "﻿" : "") + doc.text(), StandardCharsets.UTF_8);
			try {
				Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
			}
			original = doc.text();
			return true;
		} catch (IOException e) {
			problem = "can't write " + map.file + ": " + e.getMessage();
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException ignored) {
				// nothing more to do
			}
			return false;
		}
	}
}
