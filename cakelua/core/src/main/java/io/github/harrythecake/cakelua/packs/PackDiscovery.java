package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.sandbox.PackFiles;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Finds script packs (Q8, ADR 0016). <b>The only sources:</b> folders and {@code .zip} files in
 * {@code <game>/cakelua/packs/} (what the player installed) and {@code cakelua/packs/<folder>/} inside mod jars
 * (trusted code the player installed). Never resource packs, never anything a server sends: nothing here reads them.
 * <p>
 * Order: mod jars (by mod id), then the packs folder (by file name). When two packs have the same id, the first one
 * found is used and the other is listed with a problem.
 */
public final class PackDiscovery {
	public static final String FOLDER = "packs";

	private PackDiscovery() {
	}

	public enum Source {
		/** Shipped in a mod's jar: trusted, starts on. */
		MOD,
		/** A folder in {@code <game>/cakelua/packs/}. */
		FOLDER,
		/** A {@code .zip} in {@code <game>/cakelua/packs/}. */
		ZIP
	}

	/** Script packs one mod ships: its {@code cakelua/packs/} folder inside the jar. */
	public record ModPacks(String modId, Path dir) {
	}

	/**
	 * One script pack found.
	 *
	 * @param location The folder or file name ({@code hello}, {@code hello.zip}), or {@code <modid>/<folder>}.
	 * @param modId    The mod that ships it ({@link Source#MOD}), else null.
	 * @param files    Its files, or null when it couldn't be read.
	 * @param manifest Its manifest, or null when missing or broken (see {@link #problem}).
	 * @param problem  Why it can't be used at all (no or broken manifest, unreadable, duplicate id), else null.
	 */
	public record Candidate(Source source, String location, @Nullable String modId, @Nullable PackFiles files,
	                        @Nullable Manifest manifest, @Nullable Reason problem) {
		/** The manifest's id, else the location (for listing a broken pack). */
		public String id() {
			return manifest != null ? manifest.id() : location;
		}

		public boolean usable() {
			return manifest != null && problem == null && files != null;
		}

		Candidate withProblem(Reason r) {
			return new Candidate(source, location, modId, files, manifest, r);
		}
	}

	/**
	 * @param packsDir     {@code <game>/cakelua/packs} (need not exist).
	 * @param mods         Every installed mod's {@code cakelua/packs/} folder.
	 * @param maxFileBytes The cap on each file (the script-file cap).
	 */
	public static List<Candidate> discover(@Nullable Path packsDir, List<ModPacks> mods, int maxFileBytes) {
		List<Candidate> found = new ArrayList<>();
		List<ModPacks> sortedMods = new ArrayList<>(mods);
		sortedMods.sort(Comparator.comparing(ModPacks::modId));
		for (ModPacks m : sortedMods) {
			for (Path dir : list(m.dir())) {
				if (!Files.isDirectory(dir)) continue;
				String folder = dir.getFileName().toString().replace("/", "");
				found.add(load(Source.MOD, m.modId() + "/" + folder, m.modId(), new PathPackFiles(dir, maxFileBytes)));
			}
		}
		if (packsDir != null && Files.isDirectory(packsDir)) {
			for (Path p : list(packsDir)) {
				String name = p.getFileName().toString();
				if (name.startsWith(".")) continue;
				if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
					found.add(load(Source.FOLDER, name, null, new PathPackFiles(p, maxFileBytes)));
				} else if (name.toLowerCase(Locale.ROOT).endsWith(".zip") && Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
					try {
						found.add(load(Source.ZIP, name, null, ZipPackFiles.read(p, maxFileBytes)));
					} catch (IOException | RuntimeException e) {
						found.add(new Candidate(Source.ZIP, name, null, null, null, Reason.of("unreadable", message(e))));
					}
				}
			}
		}
		// The same id twice: the first one wins.
		Map<String, Candidate> byId = new HashMap<>();
		for (int i = 0; i < found.size(); i++) {
			Candidate c = found.get(i);
			if (c.manifest() == null) continue;
			Candidate first = byId.putIfAbsent(c.id(), c);
			if (first != null) found.set(i, c.withProblem(Reason.of("duplicate", c.id(), first.location())));
		}
		return found;
	}

	private static Candidate load(Source source, String location, @Nullable String modId, PackFiles files) {
		byte[] bytes;
		try {
			bytes = files.read(Manifest.FILE);
		} catch (IOException e) {
			return new Candidate(source, location, modId, files, null, Reason.of("unreadable", message(e)));
		}
		if (bytes == null) return new Candidate(source, location, modId, files, null, Reason.of("manifest_missing"));
		try {
			Manifest m = ManifestParser.parse(bytes, location + "/" + Manifest.FILE);
			return new Candidate(source, location, modId, files, m, null);
		} catch (ManifestException e) {
			return new Candidate(source, location, modId, files, null, Reason.of("manifest_bad", e.getMessage()));
		}
	}

	private static List<Path> list(Path dir) {
		if (!Files.isDirectory(dir)) return List.of();
		try (Stream<Path> s = Files.list(dir)) {
			return s.sorted(Comparator.comparing(p -> p.getFileName().toString())).limit(1024).toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	private static String message(Exception e) {
		return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
	}
}
