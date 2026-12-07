package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.packs.PackDiscovery;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Dev mode for pack authors (M2 question 9): {@code /cakelua dev on|off}, saved in {@code config/cakelua/dev.json5}.
 * While on, a running pack from the packs folder (a folder, not a zip or a mod) starts again when one of its files
 * changes (checked once a second); {@code /cakelua eval} works in the player's own world.
 */
public final class DevMode {
	private static final String FILE = "dev.json5";
	private static final int EVERY_TICKS = 20;
	private static final int MAX_FILES = 2000;

	private static @Nullable Boolean on;
	private static final Map<String, Long> seen = new HashMap<>();
	private static int ticks;

	private DevMode() {
	}

	public static boolean on() {
		if (on == null) {
			PackManager m = CakeLuaClient.manager();
			on = false;
			if (m != null) {
				try {
					String s = Files.readString(m.configDir().resolve(FILE), StandardCharsets.UTF_8);
					on = s.replace(" ", "").contains("devMode:true");
				} catch (IOException e) {
					// no file: off
				}
			}
		}
		return on;
	}

	public static void set(boolean value) {
		on = value;
		seen.clear();
		PackManager m = CakeLuaClient.manager();
		if (m == null) return;
		try {
			Files.createDirectories(m.configDir());
			Files.writeString(m.configDir().resolve(FILE), "{\n\tdevMode: " + value + "\n}\n", StandardCharsets.UTF_8);
		} catch (IOException e) {
			// stays on for this session only
		}
	}

	public static void tick(Minecraft mc) {
		if (++ticks < EVERY_TICKS) return;
		ticks = 0;
		PackManager m = CakeLuaClient.manager();
		if (m == null || !on()) return;
		for (PackManager.Entry e : m.entries()) {
			if (e.state() != PackManager.State.RUNNING || e.candidate().source() != PackDiscovery.Source.FOLDER) continue;
			Path dir = m.packsDir().resolve(e.candidate().location());
			long newest = newest(dir);
			Long before = seen.put(e.id(), newest);
			if (before != null && newest > before) {
				m.restart(e.id());
				if (mc.player != null) {
					mc.player.displayClientMessage(Component.translatable("cakelua.command.dev.reloaded", e.name(CakeLuaClient.language())), false);
				}
			}
		}
		for (Iterator<String> it = seen.keySet().iterator(); it.hasNext(); ) {
			if (m.entry(it.next()) == null) it.remove();
		}
	}

	private static long newest(Path dir) {
		if (!Files.isDirectory(dir)) return 0;
		long[] max = {0};
		try (Stream<Path> files = Files.walk(dir, 8)) {
			files.limit(MAX_FILES).forEach(p -> {
				try {
					max[0] = Math.max(max[0], Files.getLastModifiedTime(p).toMillis());
				} catch (IOException ignored) {
					// gone meanwhile
				}
			});
		} catch (IOException | RuntimeException e) {
			return max[0];
		}
		return max[0];
	}
}
