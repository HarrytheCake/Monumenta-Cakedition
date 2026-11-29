package io.github.harrythecake.cakemap;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.harrythecake.cakemap.core.BuiltinEdits;
import io.github.harrythecake.cakemap.core.RegionData;
import io.github.harrythecake.cakemap.core.StaticCuts;
import io.github.harrythecake.cakemap.core.StaticSamples;
import io.github.harrythecake.cakemap.platform.Services;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Dev mode's map tools for the server being played: the static map's cuts ({@link StaticCuts},
 * {@code <game>/cakemap/<server>/static-cuts.json}) and the built-in waypoint edits ({@link BuiltinEdits},
 * {@code <game>/cakemap/dev/<server>.json}). Writes two packs into {@code <game>/cakemap-export/}: the static
 * pack with the cuts applied (from the static maps loaded now) and a waypoints pack holding the edits.
 * Nothing here runs outside dev mode.
 */
public final class DevMap {
	/** The namespace of the waypoints pack's file (its own, so it never replaces another pack's file). */
	static final String WAYPOINT_NS = "cakemap_extra";
	static final int PACK_FORMAT = 22;

	@Nullable
	private static String cutsServer;
	private static StaticCuts cuts = new StaticCuts();
	@Nullable
	private static String editsServer;
	private static BuiltinEdits edits = new BuiltinEdits();
	public static volatile boolean saving;

	private DevMap() {
	}

	static Path cutsFile(String server) {
		return CakeMap.dataRoot().resolve(server).resolve("static-cuts.json");
	}

	static Path editsFile(String server) {
		return CakeMap.dataRoot().resolve("dev").resolve(server + ".json");
	}

	static Path exportDir() {
		return Services.PLATFORM.gameDir().resolve("cakemap-export");
	}

	/** The cuts of a server (loaded from its file on first use). */
	public static synchronized StaticCuts cuts(String server) {
		if (!server.equals(cutsServer)) {
			cutsServer = server;
			cuts = StaticCuts.load(cutsFile(server));
		}
		return cuts;
	}

	/** The cuts to show on the static map now: dev mode and a session, else null. */
	@Nullable
	static StaticCuts activeCuts() {
		MapSession s = CakeMap.session();
		if (!CakeMap.settings().devMode || s == null) {
			return null;
		}
		StaticCuts c = cuts(s.server);
		return c.isEmpty() ? null : c;
	}

	/** After a cut, crop or undo: saved, and the static map drawn again. Render thread. */
	static void cutsChanged(String server) throws IOException {
		cuts(server).save(cutsFile(server));
		StaticMaps.refresh();
	}

	public static synchronized BuiltinEdits edits(String server) {
		if (!server.equals(editsServer)) {
			editsServer = server;
			edits = BuiltinEdits.load(editsFile(server));
		}
		return edits;
	}

	/** After a built-in waypoint edit: saved, and the waypoints shown again. Render thread. */
	static void editsChanged(String server) throws IOException {
		edits(server).save(editsFile(server), comment(server));
		CakeMap.builtinWaypointsChanged();
	}

	private static String comment(String server) {
		return "CakeMap dev mode: built-in waypoints for " + server + " made before the wiki has them (new: id manual:…), fixes to existing ones "
				+ "by id (_changed) and removed ids (_removed). Merge into the jar's list with tools/wiki_waypoints.py --manual=<this file>.";
	}

	// ---- packs ----

	/** Writes {@code cakemap-export/CakeMap-static-<server>.zip} from the static maps loaded now, cuts applied, on a thread. */
	static void saveStaticPack(String server, Consumer<Component> say) {
		if (saving) {
			return;
		}
		List<StaticMaps.Shard> shards = new ArrayList<>();
		for (StaticMaps.Shard s : StaticMaps.all()) {
			if (s.server().equals(server)) {
				shards.add(s);
			}
		}
		if (shards.isEmpty()) {
			say.accept(Component.translatable("cakemap.dev.pack_none", server));
			return;
		}
		StaticCuts c = cuts(server);
		saving = true;
		say.accept(Component.translatable("cakemap.dev.pack_saving"));
		Thread t = new Thread(() -> {
			try {
				int[] done = writeStaticPack(server, shards, c, exportDir());
				Path zip = exportDir().resolve("CakeMap-static-" + server + ".zip");
				say.accept(Component.translatable("cakemap.dev.pack_saved", zip.toString(), done[0], Files.size(zip) / 1024 / 1024));
			} catch (IOException | RuntimeException e) {
				CakeMap.LOG.error("CakeMap: saving the static pack failed", e);
				say.accept(Component.translatable("cakemap.dev.pack_failed", e.toString()));
			} finally {
				saving = false;
			}
		}, "CakeMap static pack");
		t.setDaemon(true);
		t.start();
	}

	/** {regions written, regions left out}. The previous zip of that name becomes {@code .zip.old}. */
	static int[] writeStaticPack(String server, List<StaticMaps.Shard> shards, StaticCuts c, Path outRoot) throws IOException {
		String packName = "CakeMap-static-" + server;
		Path pack = outRoot.resolve(packName + "-saving");
		StaticExport.deleteTree(pack);
		Path assets = pack.resolve("assets").resolve(CakeMap.MOD_ID).resolve("cakemap").resolve("static");
		int written = 0;
		int dropped = 0;
		for (StaticMaps.Shard shard : shards) {
			String[] dim = shard.dimension().split(":", 2);
			Path out = assets.resolve(dim[0]).resolve(dim[1]);
			StaticSamples samples = new StaticSamples();
			int n = 0;
			for (Map.Entry<Long, ResourceLocation> e : shard.tiles().entrySet()) {
				int rx = (int) (e.getKey() >> 32);
				int rz = (int) (long) e.getKey();
				int[] argb = StaticMaps.read(e.getValue());
				if (argb == null) {
					continue;
				}
				if (c.touches(shard.dimension(), rx, rz) && c.apply(shard.dimension(), rx, rz, argb) == 0) {
					dropped++;
					continue; // all of it cut away
				}
				Files.createDirectories(out);
				try (NativeImage img = new NativeImage(RegionData.SIZE, RegionData.SIZE, false)) {
					for (int z = 0; z < RegionData.SIZE; z++) {
						for (int x = 0; x < RegionData.SIZE; x++) {
							int px = argb[z * RegionData.SIZE + x];
							img.setPixelRGBA(x, z, (px & 0xFF00FF00) | ((px >> 16) & 0xFF) | ((px & 0xFF) << 16));
						}
					}
					img.writeToFile(out.resolve(rx + "_" + rz + ".png"));
				}
				short[] s = shard.samples().get(rx, rz);
				if (s != null) {
					c.applySamples(shard.dimension(), rx, rz, s);
					samples.put(rx, rz, s);
				}
				n++;
			}
			if (n == 0) {
				continue;
			}
			try (OutputStream o = Files.newOutputStream(out.resolve("samples.bin"))) {
				samples.write(o);
			}
			JsonObject meta = new JsonObject();
			meta.addProperty("format", 1);
			meta.addProperty("server", shard.server());
			meta.addProperty("dimension", shard.dimension());
			meta.addProperty("title", shard.title());
			meta.addProperty("regions", n);
			Files.writeString(out.resolve("meta.json"), new GsonBuilder().setPrettyPrinting().create().toJson(meta) + "\n");
			written += n;
		}
		Files.createDirectories(pack);
		Files.writeString(pack.resolve("pack.mcmeta"), packMeta("CakeMap static maps (" + server + ")"));
		Path zip = outRoot.resolve(packName + ".zip");
		if (Files.exists(zip)) {
			Files.move(zip, outRoot.resolve(packName + ".zip.old"), StandardCopyOption.REPLACE_EXISTING);
		}
		StaticExport.zip(pack, zip);
		StaticExport.deleteTree(pack);
		return new int[] {written, dropped};
	}

	/** Writes {@code cakemap-export/CakeMap-waypoints-<server>.zip}: the dev file as a resource pack. Null = nothing to write. */
	@Nullable
	static Path writeWaypointPack(String server) throws IOException {
		BuiltinEdits e = edits(server);
		if (e.isEmpty()) {
			return null;
		}
		Path outRoot = exportDir();
		Files.createDirectories(outRoot);
		Path zip = outRoot.resolve("CakeMap-waypoints-" + server + ".zip");
		Path tmp = outRoot.resolve("CakeMap-waypoints-" + server + ".zip.tmp");
		try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(tmp))) {
			z.putNextEntry(new ZipEntry("pack.mcmeta"));
			z.write(packMeta("CakeMap built-in waypoints (" + server + ")").getBytes(StandardCharsets.UTF_8));
			z.closeEntry();
			z.putNextEntry(new ZipEntry("assets/" + WAYPOINT_NS + "/cakemap/waypoints/" + server + ".json"));
			z.write(e.toJson(comment(server)).getBytes(StandardCharsets.UTF_8));
			z.closeEntry();
		}
		Files.move(tmp, zip, StandardCopyOption.REPLACE_EXISTING);
		return zip;
	}

	private static String packMeta(String description) {
		JsonObject p = new JsonObject();
		p.addProperty("pack_format", PACK_FORMAT);
		p.addProperty("description", description);
		JsonObject root = new JsonObject();
		root.add("pack", p);
		return new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n";
	}

	/** A message to the player (chat, and the world map's line when it is open), from any thread. */
	static void say(Component text) {
		CakeMap.onRender(() -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.screen instanceof WorldMapScreen m) {
				m.showMessage(text);
			}
			mc.gui.getChat().addMessage(Component.literal("[CakeMap] ").append(text));
		});
	}
}
