package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.platform.Services;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** On-demand local discovery. The current instance is known even before Minecraft writes its first options.txt. */
public final class InstanceDiscovery {
	private static final int MAX_ENTRIES = 512;

	private InstanceDiscovery() {}

	public record Result(GameDirectory current, List<GameDirectory> neighbors, boolean incomplete) {}

	/** Call off the render thread after the player requests discovery, never at startup. */
	public static Result discover() {
		return discover(Services.PLATFORM.gameDir(), MAX_ENTRIES);
	}

	static Result discover(Path gameDir, int limit) {
		Path path = gameDir.toAbsolutePath().normalize();
		GameDirectory current = new GameDirectory(path, Files.isRegularFile(path.resolve("options.txt"), LinkOption.NOFOLLOW_LINKS));
		Path container = containerOf(path);
		if (container == null) return new Result(current, List.of(), false);

		Map<Path, GameDirectory> neighbors = new TreeMap<>();
		boolean complete = visit(container, limit, entry -> {
			for (GameDirectory candidate : GameDirectory.detect(entry)) {
				if (!candidate.path().equals(path)) neighbors.putIfAbsent(candidate.path(), candidate);
			}
		});
		return new Result(current, List.copyOf(neighbors.values()), !complete);
	}

	/** Count all entries, not only matches. False means the listing was interrupted or truncated. */
	static boolean visit(Path container, int limit, Consumer<Path> visitor) {
		try (var entries = Files.newDirectoryStream(container)) {
			int visited = 0;
			for (Path entry : entries) {
				if (++visited > limit) return false;
				visitor.accept(entry);
			}
			return true;
		} catch (IOException | DirectoryIteratorException | SecurityException unavailable) {
			return false;
		}
	}

	// Recognize container/pack and container/pack/{.minecraft,minecraft}. Never enumerate arbitrary parents.
	private static Path containerOf(Path game) {
		Path parent = game.getParent();
		if (parent == null || !GameDirectory.directory(game) || !GameDirectory.directory(parent)) return null;
		if (isContainer(parent)) return parent;
		String name = game.getFileName().toString();
		if (!name.equalsIgnoreCase(".minecraft") && !name.equalsIgnoreCase("minecraft")
				&& !(name.equalsIgnoreCase("instance") && Files.isRegularFile(parent.resolve("instance.json"), LinkOption.NOFOLLOW_LINKS))) return null;
		Path outer = parent.getParent();
		return isContainer(outer) && GameDirectory.directory(outer) ? outer : null;
	}

	private static boolean isContainer(Path path) {
		if (path == null || path.getFileName() == null) return false;
		String name = path.getFileName().toString();
		return name.equalsIgnoreCase("instances") || name.equalsIgnoreCase("profiles");
	}
}
