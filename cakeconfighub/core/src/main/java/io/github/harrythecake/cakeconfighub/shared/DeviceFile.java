package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * This PC's {@code device.json5} (in {@link SharedDirs#deviceRoot}: the system's Cake folder, never a picked one that
 * may be shared between PCs; before 2026-12-09 it was in the Cake folder, {@link #claimFrom} moves it once): this PC's random device id (made once; device-only shared settings are kept
 * under it inside each profile) and, from the join offer (0.2.0), the <b>favorite profile</b>: the profile's name the
 * chat offer suggests in an instance that hasn't joined one (glossary "Favorite profile").
 *
 * <pre>
 * { format: 1, id: "&lt;random&gt;", favorite: "Main", welcome: "done" }
 * </pre>
 *
 * {@code welcome} (0.2.0, first-profile import M8): the welcome offer on this PC is {@code "done"} (a profile existed or
 * was made here) or {@code "off"} (the player pressed "Don't show again"); missing = it may still show ({@link Welcome}).
 *
 * A file without {@code favorite} (every file before the join offer) still reads; fields this version doesn't know are
 * kept when the favorite is written. The id is never changed: a file that can't be read is never written over.
 */
public final class DeviceFile {
	public static final String NAME = "device.json5";
	private static final String HEADER = "// This PC's device id for Cake mods' shared data (random, made once). Device-only shared settings are\n"
			+ "// kept under it inside each profile. favorite = the profile CakeConfighub's join offer suggests;\n"
			+ "// welcome = done/off: CakeConfighub's first-install offer won't show on this PC again.\n";

	private final Path file;

	/** {@code root} = the folder holding the file ({@link SharedDirs#deviceRoot}). */
	public DeviceFile(Path root) {
		this.file = root.toAbsolutePath().normalize().resolve(NAME);
	}

	public Path file() {
		return file;
	}

	/** This PC's device file for a Cake folder, after moving an old one out of that folder ({@link #claimFrom}). */
	public static DeviceFile forCake(SharedDirs.Resolved cake) {
		DeviceFile d = new DeviceFile(SharedDirs.deviceRoot(cake));
		d.claimFrom(cake.root());
		return d;
	}

	/**
	 * Before 2026-12-09 {@code device.json5} lived in the Cake folder, which the player may have moved into a folder
	 * synced between PCs (so they shared one device id). When that old file exists and this PC has none here yet, it is
	 * <b>claimed</b>: renamed away in place first (atomic, so of two PCs sharing the folder only one gets it; the other
	 * then makes a new id), then copied here and the claimed copy deleted. Nothing when the two places are the same.
	 *
	 * @return true when this PC took the old file
	 */
	public boolean claimFrom(Path oldRoot) {
		Path old = oldRoot.toAbsolutePath().normalize().resolve(NAME);
		if (old.equals(file) || !Files.isRegularFile(old) || Files.exists(file)) {
			return false;
		}
		Path claimed = old.resolveSibling(NAME + ".claimed-" + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
		try {
			Files.move(old, claimed, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException | RuntimeException e) {
			return false;  // another PC (or game) took it first, or the folder is read-only
		}
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(NAME + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
			Files.copy(claimed, tmp);
			try {
				Files.move(tmp, file);  // never over one another game made a moment ago
			} catch (FileAlreadyExistsException e) {
				Files.deleteIfExists(tmp);
				Files.move(claimed, old);  // this PC already had one: leave the old file where it was
				return false;
			}
			Files.deleteIfExists(claimed);
			return true;
		} catch (IOException | RuntimeException e) {
			try {
				Files.move(claimed, old);
			} catch (IOException | RuntimeException back) {
				// left as the .claimed file: the id in it is no longer used by this PC
			}
			return false;
		}
	}

	/** What the file holds: the id, the favorite (null = none) and fields this version doesn't know. */
	public record Data(String id, String favorite, Map<String, JValue> extra) {
	}

	/** Reads the file; null when it doesn't exist. Throws when it can't be read or isn't a device file. */
	public Data read() throws ProfileException {
		if (!Files.isRegularFile(file)) {
			return null;
		}
		JValue root;
		try {
			root = Json5.parse(Limits.read(file, Limits.DEVICE_BYTES), NAME);
		} catch (IOException | RuntimeException e) {
			throw new ProfileException("can't read " + file + ": " + e.getMessage(), e);
		} catch (StackOverflowError | OutOfMemoryError e) {
			throw new ProfileException("can't read " + file + ": " + Limits.errorText(e));
		}
		if (!(root instanceof JValue.JObject o)) {
			throw new ProfileException(file + " isn't a device file; delete it and CakeConfighub makes a new one");
		}
		if (o.get("format") instanceof JValue.JNumber n && n.value > 1) {
			throw new ProfileException(file + ": format " + (int) n.value + " is newer than this CakeConfighub");
		}
		String id = J5.str(o, "id");
		String favorite = J5.str(o, "favorite");
		Map<String, JValue> extra = new LinkedHashMap<>();
		o.map.forEach((k, v) -> {
			if (!k.equals("format") && !k.equals("id") && !k.equals("favorite")) {
				extra.put(k, v);
			}
		});
		return new Data(id, favorite == null || favorite.isBlank() ? null : favorite, extra);
	}

	/**
	 * The device id; when there is no file yet, makes one with a new random id (moved in, never over a file another
	 * game made a moment ago).
	 */
	public String id() throws ProfileException {
		for (int attempt = 0; attempt < 3; attempt++) {
			try {
				Data d = read();
				if (d != null) {
					if (d.id() != null && !d.id().isBlank()) {
						return d.id();
					}
					throw new ProfileException(file + " has no device id; delete it and CakeConfighub makes a new one");
				}
				Files.createDirectories(file.getParent());
				Path tmp = file.resolveSibling(NAME + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
				Files.writeString(tmp, text(UUID.randomUUID().toString(), null, Map.of()), StandardCharsets.UTF_8);
				try {
					Files.move(tmp, file);  // never over one another game made a moment ago
				} catch (FileAlreadyExistsException e) {
					Files.deleteIfExists(tmp);
				}
			} catch (ProfileException e) {
				if (attempt == 2 || e.getCause() == null) {
					throw e;
				}
				J5.sleep(20);  // Windows: another game is replacing the file right now
			} catch (IOException | RuntimeException e) {
				if (attempt == 2) {
					throw new ProfileException("can't read or make " + file + ": " + e.getMessage(), e);
				}
				J5.sleep(20);
			}
		}
		throw new ProfileException("can't make " + file);
	}

	/** The favorite profile's name as stored, or null (no file, no favorite, or the file can't be read). Never writes. */
	public String favorite() {
		try {
			Data d = read();
			return d == null ? null : d.favorite();
		} catch (ProfileException e) {
			return null;
		}
	}

	/**
	 * Stores the favorite profile ({@code null} or blank = none). Makes the file (with a new id) when there is none;
	 * keeps the id and every field this version doesn't know; writes only when the favorite changes.
	 */
	public void setFavorite(String name) throws ProfileException {
		String fav = name == null || name.isBlank() ? null : name;
		String id = id();  // throws rather than letting a write lose the id
		Data d = read();
		if (d == null || !id.equals(d.id())) {
			throw new ProfileException(file + " changed while writing the favorite; try again");
		}
		if (java.util.Objects.equals(fav, d.favorite())) {
			return;
		}
		try {
			J5.writeAtomically(file, text(id, fav, d.extra()));
		} catch (IOException e) {
			throw new ProfileException("can't write " + file + ": " + e.getMessage(), e);
		}
	}

	/** The welcome offer's state on this PC: {@link Welcome#DONE}, {@link Welcome#OFF} or null (none, or unreadable). Never writes. */
	public String welcome() {
		try {
			Data d = read();
			return d != null && d.extra().get(Welcome.FIELD) instanceof JValue.JString w ? w.value : null;
		} catch (ProfileException e) {
			return null;
		}
	}

	/**
	 * Stores the welcome offer's state ({@code null} = none: it may show again). Makes the file (with a new id) when
	 * there is none; keeps the id, the favorite and every other field; writes only when it changes.
	 */
	public void setWelcome(String state) throws ProfileException {
		String id = id();
		Data d = read();
		if (d == null || !id.equals(d.id())) {
			throw new ProfileException(file + " changed while writing; try again");
		}
		Map<String, JValue> extra = new LinkedHashMap<>(d.extra());
		JValue now = extra.get(Welcome.FIELD);
		if (state == null ? now == null : now instanceof JValue.JString w && w.value.equals(state)) {
			return;
		}
		if (state == null) {
			extra.remove(Welcome.FIELD);
		} else {
			extra.put(Welcome.FIELD, new JValue.JString(state, NAME, 0));
		}
		try {
			J5.writeAtomically(file, text(id, d.favorite(), extra));
		} catch (IOException e) {
			throw new ProfileException("can't write " + file + ": " + e.getMessage(), e);
		}
	}

	/**
	 * A profile was renamed: when the favorite pointed at its old name (case ignored), it takes the new one. Returns
	 * whether it changed.
	 */
	public boolean followRename(String from, String to) throws ProfileException {
		String fav = favorite();
		if (fav == null || !fav.equalsIgnoreCase(from) || fav.equals(to)) {
			return false;
		}
		setFavorite(to);
		return true;
	}

	private static String text(String id, String favorite, Map<String, JValue> extra) {
		StringBuilder sb = new StringBuilder(HEADER).append("{ format: 1, id: ").append(J5.quote(id));
		if (favorite != null) {
			sb.append(", favorite: ").append(J5.quote(favorite));
		}
		extra.forEach((k, v) -> sb.append(", ").append(J5.key(k)).append(": ").append(J5.write(v)));
		return sb.append(" }\n").toString();
	}
}
