package io.github.harrythecake.cakedisplay.design;

import io.github.harrythecake.cakedisplay.CakeDisplay;
import io.github.harrythecake.cakedisplay.Config;
import io.github.harrythecake.cakedisplay.Look;
import io.github.harrythecake.cakedisplay.platform.Services;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The design the "CakeUI design" style draws: the player's own (config/cakedisplay/design.json5), else the active
 * CakeUI layout's (cakedisplay/bar.json5 in the layout folder), else Classic as a design. Loaded on first use after
 * {@link #invalidate} (config reload, CakeUI reload, the editor's save). Render thread.
 */
public final class ActiveDesign {
	public static final String PERSONAL = "design.json5";
	public static final String LAYOUT_FILE = "cakedisplay/bar.json5";

	public enum Source { PERSONAL, LAYOUT, BUILT_IN }

	private static boolean loaded;
	private static DesignProgram program;
	private static Design design;
	private static Source source = Source.BUILT_IN;
	private static final MobValues VALUES = new MobValues();

	private ActiveDesign() {
	}

	/** The program to draw with, or null when the config's style isn't "cakeui" or CakeUI isn't ready. */
	public static DesignProgram program(Config c) {
		if (!Look.CAKEUI.equals(c.style) || !CakeUILink.ready()) {
			return null;
		}
		if (!loaded) {
			load();
		}
		return program;
	}

	/** The values the active program reads (fill before {@link DesignProgram#build}). */
	public static MobValues values() {
		return VALUES;
	}

	public static void invalidate() {
		loaded = false;
	}

	public static Source source() {
		if (!loaded && CakeUILink.ready()) {
			load();
		}
		return source;
	}

	/** The design in use (a copy is what the editor starts from). */
	public static Design design() {
		if (!loaded && CakeUILink.ready()) {
			load();
		}
		return design == null ? Designs.fromLook(Look.TEMPLATES.get(Look.CLASSIC)) : design;
	}

	public static Path personalFile() {
		return Services.PLATFORM.configDir().resolve(CakeDisplay.MOD_ID).resolve(PERSONAL);
	}

	/** The layout's design file, or null without a layout. Only with CakeUI ready. */
	public static Path layoutFile() {
		Path folder = CakeUIDesigns.layoutFolder();
		return folder == null ? null : folder.resolve(LAYOUT_FILE);
	}

	private static void load() {
		loaded = true;
		program = null;
		design = null;
		source = Source.BUILT_IN;
		Path file = personalFile();
		if (Files.isRegularFile(file)) {
			source = Source.PERSONAL;
		} else {
			Path layout = layoutFile();
			if (layout != null && Files.isRegularFile(layout)) {
				file = layout;
				source = Source.LAYOUT;
			} else {
				file = null;
			}
		}
		if (file != null) {
			try {
				List<String> problems = new ArrayList<>();
				design = Design.parse(Files.readString(file, StandardCharsets.UTF_8), problems);
				Path read = file;
				problems.forEach(p -> CakeDisplay.LOGGER.warn("CakeDisplay design {}: {}", read, p));
			} catch (Exception e) {
				CakeDisplay.LOGGER.error("CakeDisplay: could not read the design {}: {}", file, e.toString());
				design = null;
				source = Source.BUILT_IN;
			}
		}
		Design d = design();
		Path folder = file != null ? file.getParent() : personalFile().getParent();
		program = CakeUIDesigns.compile(d, VALUES, folder);
		for (Map.Entry<String, String> p : program.problems().entrySet()) {
			CakeDisplay.LOGGER.warn("CakeDisplay design, element {}: {}", p.getKey(), p.getValue());
		}
		CakeDisplay.LOGGER.info("CakeDisplay: design from {} ({} elements{})", source.name().toLowerCase(java.util.Locale.ROOT),
				d.elements.size(), program.dynamic() ? ", worked out every frame" : "");
	}

	/** Saves {@code d} as the player's own design and uses it from now on. */
	public static void savePersonal(Design d) throws java.io.IOException {
		write(personalFile(), d);
	}

	/** Saves {@code d} into the active layout (dev mode), for every player of that layout. */
	public static void saveToLayout(Design d) throws java.io.IOException {
		Path f = layoutFile();
		if (f == null) {
			throw new java.io.IOException("no CakeUI layout is active");
		}
		write(f, d);
	}

	/** Deletes the player's own design (the layout's or Classic is used again). */
	public static void deletePersonal() throws java.io.IOException {
		Files.deleteIfExists(personalFile());
		invalidate();
	}

	private static void write(Path f, Design d) throws java.io.IOException {
		Files.createDirectories(f.getParent());
		Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
		Files.writeString(tmp, d.write(), StandardCharsets.UTF_8);
		Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		invalidate();
	}
}
