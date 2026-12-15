package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Backups of the files shared settings touch (Q6), made before the first apply when an instance joins:
 * {@code config/cakeconfighub/backups/<time>-<reason>/} with the files at their paths under the game folder and a
 * {@code backup.json5} saying when, why and which files. The newest {@link #KEEP} are kept.
 */
public final class Backups {
	public static final int KEEP = 10;
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

	/** One backup: its folder, when it was made, why ("join Main"), and the files (relative to the game folder). */
	public record Backup(Path folder, Instant made, String reason, List<String> files) {
	}

	private final Path gameDir;
	private final Path folder;

	public Backups(Path gameDir, Path folder) {
		this.gameDir = gameDir.toAbsolutePath().normalize();
		this.folder = folder;
	}

	/** Copies the files (those inside the game folder that exist) into a new backup; returns it. */
	public Backup make(List<Path> files, String reason, Instant now) throws IOException {
		String base = STAMP.format(now) + "-" + reason.replaceAll("[^A-Za-z0-9._-]+", "_");
		Path dir = folder.resolve(base);
		for (int i = 2; Files.exists(dir); i++) {
			dir = folder.resolve(base + "-" + i);
		}
		Files.createDirectories(dir);
		List<String> rels = new ArrayList<>();
		for (Path f : files) {
			Path abs = f.toAbsolutePath().normalize();
			if (!abs.startsWith(gameDir) || !Files.isRegularFile(abs)) {
				continue;
			}
			String rel = gameDir.relativize(abs).toString().replace('\\', '/');
			Path to = dir.resolve(rel);
			Files.createDirectories(to.getParent());
			Files.copy(abs, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
			rels.add(rel);
		}
		StringBuilder sb = new StringBuilder("// A CakeConfighub backup: the files below as they were before shared settings changed them.\n{\n  format: 1,\n")
				.append("  made: ").append(J5.quote(J5.ms(now).toString())).append(",\n")
				.append("  reason: ").append(J5.quote(reason)).append(",\n  files: [\n");
		for (String rel : rels) {
			sb.append("    ").append(J5.quote(rel)).append(",\n");
		}
		Files.writeString(dir.resolve("backup.json5"), sb.append("  ],\n}\n").toString(), StandardCharsets.UTF_8);
		prune();
		return new Backup(dir, J5.ms(now), reason, List.copyOf(rels));
	}

	/** Every backup, newest first. */
	public List<Backup> list() {
		List<Backup> out = new ArrayList<>();
		if (!Files.isDirectory(folder)) {
			return out;
		}
		try (Stream<Path> dirs = Files.list(folder)) {
			for (Path d : dirs.filter(Files::isDirectory).toList()) {
				Backup b = read(d);
				if (b != null) {
					out.add(b);
				}
			}
		} catch (IOException e) {
			return out;
		}
		out.sort(Comparator.comparing(Backup::made).reversed().thenComparing(b -> b.folder().getFileName().toString(), Comparator.reverseOrder()));
		return out;
	}

	private static Backup read(Path dir) {
		Path manifest = dir.resolve("backup.json5");
		if (!Files.isRegularFile(manifest)) {
			return null;
		}
		try {
			if (!(Json5.parse(Files.readString(manifest, StandardCharsets.UTF_8), "backup.json5") instanceof JValue.JObject o)) {
				return null;
			}
			Instant made = J5.time(o, "made");
			List<String> files = new ArrayList<>();
			if (o.get("files") instanceof JValue.JArray arr) {
				for (JValue v : arr.list) {
					if (v instanceof JValue.JString s && !s.value.contains("..")) {
						files.add(s.value);
					}
				}
			}
			return made == null ? null : new Backup(dir, made, String.valueOf(J5.str(o, "reason")), List.copyOf(files));
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** Puts a backup's files back; returns the files restored (absolute). */
	public List<Path> restore(Backup b) throws IOException {
		List<Path> done = new ArrayList<>();
		for (String rel : b.files()) {
			Path from = b.folder().resolve(rel).normalize();
			Path to = gameDir.resolve(rel).normalize();
			if (!from.startsWith(b.folder()) || !to.startsWith(gameDir) || !Files.isRegularFile(from)) {
				continue;
			}
			Files.createDirectories(to.getParent());
			Path tmp = to.resolveSibling(to.getFileName() + ".cakeconfighub-tmp");
			Files.copy(from, tmp, StandardCopyOption.REPLACE_EXISTING);
			Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
			done.add(to);
		}
		return done;
	}

	private void prune() {
		List<Backup> all = list();
		for (int i = KEEP; i < all.size(); i++) {
			deleteTree(all.get(i).folder());
		}
	}

	private static void deleteTree(Path dir) {
		try (Stream<Path> walk = Files.walk(dir)) {
			for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(p);
			}
		} catch (IOException ignored) {
			// an old backup left behind is harmless
		}
	}
}
