package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The shared folder as a {@link Storage} (ADR 0018):
 *
 * <pre>
 * &lt;Cake folder&gt;/                 %APPDATA%/.cake by default ({@link SharedDirs})
 * ├── device.json5              this PC's random device id
 * └── confighub/profiles/
 *     ├── &lt;name&gt;.json5           one file per profile
 *     └── &lt;name&gt;.lock            locked (an OS file lock) while a game writes the profile
 * </pre>
 *
 * The lock is the operating system's lock on the .lock file, so a game that crashes never leaves it locked. Profiles are
 * written to a temporary file and moved over the old one, so a reader sees the old or the new profile, never half.
 */
public final class FolderStorage implements Storage {
	/** How long a write waits for another game's lock before giving up. */
	static final long LOCK_WAIT_MS = 5000;

	private final Path root;
	private final Path profiles;

	/** {@code root} = the Cake folder (the one holding device.json5 and confighub/). */
	public FolderStorage(Path root) {
		this.root = root.toAbsolutePath().normalize();
		this.profiles = this.root.resolve("confighub").resolve("profiles");
	}

	public Path root() {
		return root;
	}

	public Path profilesFolder() {
		return profiles;
	}

	@Override
	public String describe() {
		return profiles.toString();
	}

	@Override
	public List<String> list() throws ProfileException {
		List<String> names = new ArrayList<>();
		if (!Files.isDirectory(profiles)) {
			return names;
		}
		try (Stream<Path> files = Files.list(profiles)) {
			files.filter(f -> f.getFileName().toString().endsWith(".json5") && Files.isRegularFile(f))
					.forEach(f -> names.add(stem(f)));
		} catch (IOException e) {
			throw new ProfileException("can't list " + profiles + ": " + e.getMessage(), e);
		}
		names.sort(Comparator.comparing((String s) -> s.toLowerCase(Locale.ROOT)).thenComparing(s -> s));
		return names;
	}

	private static String stem(Path f) {
		String n = f.getFileName().toString();
		return n.substring(0, n.length() - ".json5".length());
	}

	/** The profile's file: the one whose name matches, case ignored; else where it would be. */
	private Path file(String name) throws ProfileException {
		Path exact = profiles.resolve(name + ".json5");
		if (Files.isRegularFile(exact)) {
			return exact;
		}
		for (String n : list()) {
			if (n.equalsIgnoreCase(name)) {
				return profiles.resolve(n + ".json5");
			}
		}
		return exact;
	}

	@Override
	public Profile read(String name) throws ProfileException {
		check(name);
		Path f = file(name);
		return readFile(f);
	}

	private static Profile readFile(Path f) throws ProfileException {
		String text;
		try {
			text = Files.readString(f, StandardCharsets.UTF_8);
		} catch (NoSuchFileException e) {
			return null;
		} catch (IOException e) {
			throw new ProfileException("can't read " + f.getFileName() + ": " + e.getMessage(), e);
		}
		Profile p = Profile.read(text, f.getFileName().toString());
		p.name = stem(f);  // the file's name is the profile's name
		return p;
	}

	@Override
	public Profile update(String name, Consumer<Profile> change) throws ProfileException {
		check(name);
		try (Held h = lock(name)) {
			Path f = file(name);
			Profile p = readFile(f);
			if (p == null) {
				throw new ProfileException("there is no profile \"" + name + "\"");
			}
			String before = p.text();
			change.accept(p);
			p.name = stem(f);
			if (!p.text().equals(before)) {
				write(f, p);  // nothing changed: the file (and its time) stays as it is
			}
			return p;
		}
	}

	@Override
	public void create(Profile profile) throws ProfileException {
		check(profile.name);
		try (Held h = lock(profile.name)) {
			if (exists(profile.name)) {
				throw new ProfileException("a profile named \"" + profile.name + "\" exists already");
			}
			write(profiles.resolve(profile.name + ".json5"), profile);
		}
	}

	private boolean exists(String name) throws ProfileException {
		for (String n : list()) {
			if (n.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void rename(String from, String to) throws ProfileException {
		check(from);
		check(to);
		// lock both, always in the same order, so two renames can't wait on each other
		String first = from.toLowerCase(Locale.ROOT).compareTo(to.toLowerCase(Locale.ROOT)) <= 0 ? from : to;
		String second = first == from ? to : from;
		try (Held a = lock(first); Held b = from.equalsIgnoreCase(to) ? null : lock(second)) {
			Path f = file(from);
			Profile p = readFile(f);
			if (p == null) {
				throw new ProfileException("there is no profile \"" + from + "\"");
			}
			if (!from.equalsIgnoreCase(to) && exists(to)) {
				throw new ProfileException("a profile named \"" + to + "\" exists already");
			}
			p.name = to;
			Path target = profiles.resolve(to + ".json5");
			if (from.equalsIgnoreCase(to)) {
				// only the case changes: move it aside first (Windows sees both names as one file)
				Path aside = profiles.resolve(UUID.randomUUID() + ".renaming");
				Files.move(f, aside);
				write(target, p);
				Files.deleteIfExists(aside);
			} else {
				write(target, p);
				Files.deleteIfExists(f);
			}
		} catch (IOException e) {
			throw e instanceof ProfileException pe ? pe : new ProfileException("can't rename \"" + from + "\": " + e.getMessage(), e);
		}
	}

	@Override
	public void delete(String name) throws ProfileException {
		check(name);
		try (Held h = lock(name)) {
			Files.deleteIfExists(file(name));
		} catch (IOException e) {
			throw e instanceof ProfileException pe ? pe : new ProfileException("can't delete \"" + name + "\": " + e.getMessage(), e);
		}
	}

	@Override
	public String deviceId() throws ProfileException {
		Path f = root.resolve("device.json5");
		for (int attempt = 0; attempt < 3; attempt++) {
			try {
				if (Files.isRegularFile(f)) {
					String id = J5.str(Json5.parse(Files.readString(f, StandardCharsets.UTF_8), "device.json5") instanceof JValue.JObject o ? o : null, "id");
					if (id != null && !id.isBlank()) {
						return id;
					}
					throw new ProfileException(f + " has no device id; delete it and CakeConfighub makes a new one");
				}
				Files.createDirectories(root);
				Path tmp = root.resolve("device.json5." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
				Files.writeString(tmp, "// This PC's device id for Cake mods' shared data (random, made once). Device-only shared settings are\n"
						+ "// kept under it inside each profile.\n{ format: 1, id: " + J5.quote(UUID.randomUUID().toString()) + " }\n", StandardCharsets.UTF_8);
				try {
					Files.move(tmp, f);  // never over one another game made a moment ago
				} catch (FileAlreadyExistsException e) {
					Files.deleteIfExists(tmp);
				}
			} catch (ProfileException e) {
				throw e;
			} catch (IOException | RuntimeException e) {
				if (attempt == 2) {
					throw new ProfileException("can't read or make " + f + ": " + e.getMessage(), e);
				}
				J5.sleep(20);
			}
		}
		throw new ProfileException("can't make " + f);
	}

	private void write(Path f, Profile p) throws ProfileException {
		try {
			J5.writeAtomically(f, p.text());
		} catch (IOException e) {
			throw new ProfileException("can't write " + f.getFileName() + ": " + e.getMessage(), e);
		}
	}

	private static void check(String name) throws ProfileException {
		String problem = Storage.nameProblem(name);
		if (problem != null) {
			throw new ProfileException("the profile name \"" + name + "\" " + (problem.equals("empty") ? "is empty" : problem));
		}
	}

	/** A held profile lock; closing it lets the next game in. */
	private static final class Held implements AutoCloseable {
		final FileChannel channel;
		final FileLock lock;

		Held(FileChannel channel, FileLock lock) {
			this.channel = channel;
			this.lock = lock;
		}

		@Override
		public void close() {
			try {
				lock.release();
			} catch (IOException ignored) {
				// the channel's close releases it too
			}
			try {
				channel.close();
			} catch (IOException ignored) {
				// nothing more to do
			}
		}
	}

	private Held lock(String name) throws ProfileException {
		Path lockFile = profiles.resolve(name.toLowerCase(Locale.ROOT) + ".lock");
		long deadline = System.currentTimeMillis() + LOCK_WAIT_MS;
		try {
			Files.createDirectories(profiles);
		} catch (IOException e) {
			throw new ProfileException("can't make " + profiles + ": " + e.getMessage(), e);
		}
		while (true) {
			FileChannel ch = null;
			try {
				ch = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
				FileLock l = ch.tryLock();
				if (l != null) {
					return new Held(ch, l);
				}
			} catch (OverlappingFileLockException e) {
				// another thread of this game holds it: wait like for another game
			} catch (IOException e) {
				// Windows may refuse opening the file for a moment while another game holds it
			}
			if (ch != null) {
				try {
					ch.close();
				} catch (IOException ignored) {
					// nothing more to do
				}
			}
			if (System.currentTimeMillis() > deadline) {
				throw new ProfileException("the profile \"" + name + "\" is busy (another game is writing it); try again");
			}
			J5.sleep(10);
		}
	}
}
