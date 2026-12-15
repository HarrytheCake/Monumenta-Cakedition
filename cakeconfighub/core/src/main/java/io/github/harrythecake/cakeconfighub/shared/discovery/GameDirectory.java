package io.github.harrythecake.cakeconfighub.shared.discovery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

/** Read-only candidate detection. A match is neither evidence of play nor permission to import. */
public record GameDirectory(Path path, boolean hasOptions) {
	/** Check one supplied folder and its conventional game subfolders. Never walk the tree. */
	public static List<GameDirectory> detect(Path folder) {
		Path root = folder.toAbsolutePath().normalize();
		if (!directory(root)) return List.of();
		List<GameDirectory> matches = new ArrayList<>();
		probe(root, matches);
		for (String name : List.of(".minecraft", "minecraft")) {
			Path child = root.resolve(name);
			if (directory(child)) probe(child, matches);
		}
		// GDLauncher Carbon wraps the actual game in <pack>/instance beside instance.json.
		Path carbon = root.resolve("instance");
		if (Files.isRegularFile(root.resolve("instance.json"), LinkOption.NOFOLLOW_LINKS) && directory(carbon)) {
			probe(carbon, matches);
		}
		return List.copyOf(matches);
	}

	private static void probe(Path dir, List<GameDirectory> matches) {
		boolean options = Files.isRegularFile(dir.resolve("options.txt"), LinkOption.NOFOLLOW_LINKS);
		boolean clientFolder = directory(dir.resolve("resourcepacks")) || directory(dir.resolve("saves"))
				|| directory(dir.resolve("screenshots"));
		// A server can have mods, config and logs too. A loose options.txt could just be a backup.
		boolean match = options
				? clientFolder || directory(dir.resolve("logs")) || directory(dir.resolve("config")) || directory(dir.resolve("mods"))
				: clientFolder && directory(dir.resolve("config"));
		if (match) matches.add(new GameDirectory(dir, options));
	}

	static boolean directory(Path path) {
		try {
			BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			return attrs.isDirectory() && !attrs.isOther() && !attrs.isSymbolicLink(); // includes Windows junction guard
		} catch (IOException | SecurityException unavailable) {
			return false;
		}
	}
}
