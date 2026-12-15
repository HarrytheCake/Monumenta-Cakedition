package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.shared.Limits;
import io.github.harrythecake.cakeconfighub.shared.SafeText;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * The name a player knows a game folder by, for the import screens and the new profile's default name: the launcher's
 * own name for the instance where it says one (Prism/MultiMC {@code instance.cfg} {@code name=}, CurseForge
 * {@code minecraftinstance.json} {@code name}), else the instance folder's name ({@code .minecraft} and
 * {@code minecraft} are the folder inside it; GDLauncher's {@code instance} too). A {@code .minecraft} that is no
 * launcher's instance (the official launcher's) is "Minecraft". Reads at most 64 KiB, never follows a link; shown as a
 * literal (formatting codes and control characters removed), at most {@link #MAX} characters.
 */
public final class InstanceName {
	public static final int MAX = 64;
	private static final long CAP = 64 * 1024;

	private InstanceName() {
	}

	public static String of(Path game) {
		Path dir = game.toAbsolutePath().normalize();
		Path name = dir.getFileName();
		String n = name == null ? "" : name.toString();
		Path instance = dir;
		if ((n.equals(".minecraft") || n.equals("minecraft") || n.equals("instance")) && dir.getParent() != null) {
			instance = dir.getParent();
		}
		String launcher = launcherName(instance);
		if (launcher == null && instance != dir) {
			launcher = launcherName(dir);
		}
		if (launcher != null) {
			return clean(launcher);
		}
		if (n.equals(".minecraft") && instance != dir && !regular(instance.resolve("instance.cfg"))) {
			return "Minecraft";
		}
		Path shown = instance.getFileName();
		return clean(shown == null ? dir.toString() : shown.toString());
	}

	private static String launcherName(Path folder) {
		Path cfg = folder.resolve("instance.cfg");
		if (regular(cfg)) {
			try {
				for (String line : Limits.read(cfg, CAP).split("\r?\n")) {
					if (line.startsWith("name=")) {
						String v = line.substring(5).strip();
						if (!v.isEmpty()) {
							return v;
						}
					}
				}
			} catch (IOException | SecurityException e) {
				// fall back to the folder's name
			}
		}
		Path cf = folder.resolve("minecraftinstance.json");
		if (regular(cf)) {
			try {
				if (Json5.parse(Limits.read(cf, CAP), cf.getFileName().toString()) instanceof JValue.JObject o
						&& o.get("name") instanceof JValue.JString s && !s.value.isBlank()) {
					return s.value;
				}
			} catch (IOException | RuntimeException e) {  // Json5Exception, SecurityException: runtime
				// fall back to the folder's name
			}
		}
		return null;
	}

	private static boolean regular(Path p) {
		return Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS);
	}

	static String clean(String s) {
		String out = SafeText.display(s).strip();
		return out.isEmpty() ? "Minecraft" : SafeText.clip(out, MAX);
	}
}
