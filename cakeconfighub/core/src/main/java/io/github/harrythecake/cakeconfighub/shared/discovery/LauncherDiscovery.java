package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.json.Json5Exception;
import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.Limits;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** One player-requested scan, off the render thread. No persistent index, account files or settings writes. */
public final class LauncherDiscovery {
	/** Layout hints, not proof of which launcher last started a shared directory. */
	public enum Layout { UNKNOWN, VANILLA, PRISM, MULTIMC, CURSEFORGE, MODRINTH, HMCL, PCL2, ISOLATED, ATLAUNCHER, GDLAUNCHER }
	public record Candidate(GameDirectory game, Layout layout, boolean current) {}
	public record Result(List<Candidate> candidates, boolean incomplete, Map<Path, Instant> officialLastUsed) {}

	private final Map<Path, Instant> officialLastUsed = new TreeMap<>();

	private final Map<Path, Candidate> found = new TreeMap<>();
	private final Set<Path> visited = new HashSet<>();
	private Path selection;
	private Path current; // null for a folder picked independently of the running game
	private int remaining = 2048;
	private boolean incomplete;

	private LauncherDiscovery() {}

	/** Includes the running directory exactly once. Its identity comes from the loader, not the layout hint. */
	public static Result discover() {
		return discover(Services.PLATFORM.gameDir(), LauncherLocations.system());
	}

	static Result discover(Path running, LauncherLocations locations) {
		LauncherDiscovery scan = new LauncherDiscovery();
		InstanceDiscovery.Result nearby = InstanceDiscovery.discover(running, 512);
		scan.incomplete = nearby.incomplete();
		scan.current = nearby.current().path();
		scan.add(nearby.current(), Layout.UNKNOWN);
		for (GameDirectory game : nearby.neighbors()) scan.add(game, Layout.UNKNOWN);
		Path current = nearby.current().path();
		Path parent = current.getParent();
		if (named(parent, "versions")) scan.shared(parent.getParent());
		else if (named(current, ".minecraft") || GameDirectory.directory(current.resolve("versions"))) scan.shared(current);
		scan.defaults(locations);
		return scan.result();
	}

	/** A player-selected game, launcher root or arbitrary instances folder. Never follow metadata to other locations here. */
	public static Result browse(Path selected) {
		LauncherDiscovery scan = new LauncherDiscovery();
		Path root = selected.toAbsolutePath().normalize();
		if (!safeDirectory(root)) return new Result(List.of(), true, Map.of());
		scan.selection = root;
		scan.probe(root, named(root, ".minecraft") ? Layout.VANILLA : Layout.UNKNOWN);
		scan.container(root.resolve("versions"), Layout.ISOLATED);
		scan.container(root.resolve(".minecraft/versions"), Layout.ISOLATED);
		scan.container(root.resolve("minecraft/versions"), Layout.ISOLATED);
		scan.container(root.resolve("profiles"), Layout.MODRINTH);
		if (regular(root.resolve("prismlauncher.cfg"))) scan.multi(root, Layout.PRISM);
		else if (regular(root.resolve("multimc.cfg"))) scan.multi(root, Layout.MULTIMC);
		else {
			scan.container(root.resolve("instances"), Layout.UNKNOWN);
			scan.container(root.resolve("Instances"), Layout.UNKNOWN);
		}
		scan.container(root.resolve("minecraft/Instances"), Layout.CURSEFORGE);
		scan.container(root.resolve("data/instances"), Layout.GDLAUNCHER);
		if (scan.found.isEmpty() && scan.visited.isEmpty()) {
			scan.container(root, named(root, "versions") ? Layout.ISOLATED : Layout.UNKNOWN);
		}
		return scan.result();
	}

	private Result result() {
		return new Result(List.copyOf(found.values()), incomplete, Map.copyOf(officialLastUsed));
	}

	private void defaults(LauncherLocations loc) {
		Path data = loc.data();
		shared(loc.vanilla());
		for (String file : List.of("launcher_profiles.json", "launcher_profiles_microsoft_store.json")) {
			officialProfiles(loc.vanilla().resolve(file));
		}
		multi(data.resolve("PrismLauncher"), Layout.PRISM);
		if (loc.linux()) multi(loc.home().resolve(".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher"), Layout.PRISM);
		multi(data.resolve("MultiMC"), Layout.MULTIMC);
		if (loc.linux()) multi(data.resolve("multimc"), Layout.MULTIMC);
		multi(loc.home().resolve("MultiMC"), Layout.MULTIMC);
		container(loc.home().resolve("curseforge/minecraft/Instances"), Layout.CURSEFORGE);
		container(loc.home().resolve("Documents/curseforge/minecraft/Instances"), Layout.CURSEFORGE);
		container(loc.modrinth().resolve("profiles"), Layout.MODRINTH);
		container(data.resolve("com.modrinth.theseus/profiles"), Layout.MODRINTH);
		container(data.resolve("ATLauncher/instances"), Layout.ATLAUNCHER);
		container(data.resolve("gdlauncher_next/instances"), Layout.GDLAUNCHER);
		container(loc.config().resolve("gdlauncher_carbon/data/instances"), Layout.GDLAUNCHER);
	}

	private void shared(Path root) {
		if (!safeDirectory(root)) return;
		probe(root, Layout.VANILLA);
		container(root.resolve("versions"), Layout.ISOLATED);
	}

	private void container(Path dir, Layout hint) {
		if (!safeDirectory(dir) || !visited.add(dir)) return;
		if (!InstanceDiscovery.visit(dir, Math.min(512, remaining), entry -> {
			remaining--;
			probe(entry, hint);
		})) incomplete = true;
	}

	private void probe(Path dir, Layout hint) {
		for (GameDirectory game : GameDirectory.detect(dir)) add(game, hint);
	}

	private void add(GameDirectory game, Layout hint) {
		Path path = game.path();
		Candidate previous = found.get(path);
		// A vanilla profile may point at a more specific launcher layout already found elsewhere.
		if (previous != null && previous.layout() != Layout.UNKNOWN && previous.layout() != Layout.VANILLA) return;
		Layout layout = infer(path, hint);
		if (previous != null && layout == Layout.UNKNOWN) return;
		found.put(path, new Candidate(game, layout, path.equals(current)));
	}

	private Layout infer(Path path, Layout hint) {
		Path parent = path.getParent();
		if (regular(path.resolve("minecraftinstance.json"))) return Layout.CURSEFORGE;
		if (named(parent, "versions") || hint == Layout.ISOLATED) {
			if (GameDirectory.directory(path.resolve("PCL")) && regular(path.resolve("PCL/Setup.ini"))) return Layout.PCL2;
			if (GameDirectory.directory(path.resolve(".hmcl")) || regular(path.resolve("hmclversion.cfg"))
					|| regular(path.resolve("modpack.cfg"))) return Layout.HMCL;
			return Layout.ISOLATED;
		}
		if (regular(path.resolve("instance.json")) && hint != Layout.GDLAUNCHER) return Layout.ATLAUNCHER;
		if (parent == null || path.equals(selection)) return hint;
		if (named(path, "instance") && regular(parent.resolve("instance.json"))) return Layout.GDLAUNCHER;
		if ((named(path, ".minecraft") || named(path, "minecraft"))
				&& regular(parent.resolve("instance.cfg")) && regular(parent.resolve("mmc-pack.json"))) {
			Path packs = parent.getParent();
			Path launcher = packs == null ? null : packs.getParent();
			if (launcher != null && (selection == null || launcher.startsWith(selection))) {
				if (regular(launcher.resolve("prismlauncher.cfg"))) return Layout.PRISM;
				if (regular(launcher.resolve("multimc.cfg"))) return Layout.MULTIMC;
			}
		}
		return hint;
	}

	private void multi(Path root, Layout layout) {
		if (!safeDirectory(root)) return;
		String config = metadata(root.resolve(layout == Layout.PRISM ? "prismlauncher.cfg" : "multimc.cfg"));
		if (config != null) {
			for (var lines = config.lines().iterator(); lines.hasNext();) {
				String line = lines.next();
				if (!line.startsWith("InstanceDir=")) continue;
				String value = line.substring("InstanceDir=".length()).strip();
				if (value.isEmpty()) break;
				Path custom = location(value, root);
				if (custom != null && (selection == null || custom.startsWith(selection)) && safeDirectory(custom)) {
					container(custom, layout);
					return;
				}
				incomplete = true;
				break;
			}
		}
		container(root.resolve("instances"), layout);
	}

	private void officialProfiles(Path file) {
		if (!safeDirectory(file.getParent())) return;
		String json = metadata(file);
		if (json == null) return;
		try {
			if (!(Json5.parse(json, file.getFileName().toString()) instanceof JValue.JObject root)
					|| !(root.get("profiles") instanceof JValue.JObject profiles)) {
				incomplete = true;
				return;
			}
			int count = 0;
			for (JValue item : profiles.map.values()) {
				if (++count > 512) { incomplete = true; break; }
				if (!(item instanceof JValue.JObject profile)) continue;
				Path path = file.getParent();
				if (profile.get("gameDir") instanceof JValue.JString game && !game.value.isBlank()) {
					path = location(game.value, null);
					if (!safeDirectory(path)) continue;
					probe(path, Layout.VANILLA);
				}
				// Multiple installations can share one settings directory. Keep no account or profile identifiers.
				Instant time = LauncherTimes.parse(profile.get("lastUsed"));
				if (found.containsKey(path) && !path.equals(current) && time != null && time.isBefore(PreviousSessions.START)) {
					officialLastUsed.merge(path, time, (a, b) -> a.isAfter(b) ? a : b);
				}
			}
		} catch (Json5Exception malformed) {
			incomplete = true;
		}
	}

	private String metadata(Path file) {
		if (!regular(file)) return null;
		try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
			byte[] bytes = stream.readNBytes((int) Limits.STATE_BYTES + 1);
			if (bytes.length <= Limits.STATE_BYTES) return new String(bytes, StandardCharsets.UTF_8);
		} catch (IOException | SecurityException ignored) {
			// Continue with other launchers. Never log profile contents or paths.
		}
		incomplete = true;
		return null;
	}

	private static Path location(String value, Path base) {
		if (value.length() > 4096 || value.isBlank() || value.startsWith("\\\\") || value.startsWith("//")) return null;
		try {
			Path path = Path.of(value);
			if (!path.isAbsolute() && base != null) path = base.resolve(path);
			path = path.normalize();
			return path.isAbsolute() && path.getParent() != null ? path : null;
		} catch (InvalidPathException invalid) {
			return null;
		}
	}

	static boolean safeDirectory(Path dir) {
		if (dir == null || dir.getParent() == null || dir.toString().startsWith("\\\\")) return false;
		Path prefix = dir.getRoot();
		for (Path part : dir) {
			prefix = prefix.resolve(part);
			if (!GameDirectory.directory(prefix)) return false;
		}
		return true;
	}

	private static boolean regular(Path file) {
		return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS);
	}

	private static boolean named(Path path, String name) {
		return path != null && path.getFileName() != null && name.equalsIgnoreCase(path.getFileName().toString());
	}
}
