package io.github.harrythecake.cakemap.core;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dev mode: areas taken out of a server's static map ({@code <game>/cakemap/<server>/static-cuts.json}). A
 * <b>cut</b> erases a rectangle; a <b>crop</b> keeps only a rectangle of its dimension (several crops keep
 * what they have in common). Blocks are inclusive on both corners. Applied to the static map shown in dev
 * mode, to "Save static pack" and to the export from dynamic maps; the shipped pack then simply has those
 * pixels transparent (unknown) and those height samples empty. Pure Java.
 */
public final class StaticCuts {
	public static final String CUT = "cut";
	public static final String CROP = "crop";

	/** One rectangle, corners sorted. */
	public record Cut(String dimension, String op, int x1, int z1, int x2, int z2) {
		public static Cut of(String dimension, String op, int ax, int az, int bx, int bz) {
			if (!op.equals(CUT) && !op.equals(CROP)) {
				throw new IllegalArgumentException("op must be cut or crop: " + op);
			}
			return new Cut(dimension, op, Math.min(ax, bx), Math.min(az, bz), Math.max(ax, bx), Math.max(az, bz));
		}

		public boolean contains(int x, int z) {
			return x >= x1 && x <= x2 && z >= z1 && z <= z2;
		}

		/** Whether the rectangle overlaps region (rx, rz). */
		boolean overlaps(int rx, int rz) {
			int bx = rx * RegionData.SIZE;
			int bz = rz * RegionData.SIZE;
			return x2 >= bx && x1 < bx + RegionData.SIZE && z2 >= bz && z1 < bz + RegionData.SIZE;
		}

		/** Whether the rectangle covers all of region (rx, rz). */
		boolean covers(int rx, int rz) {
			int bx = rx * RegionData.SIZE;
			int bz = rz * RegionData.SIZE;
			return x1 <= bx && x2 >= bx + RegionData.SIZE - 1 && z1 <= bz && z2 >= bz + RegionData.SIZE - 1;
		}

		public long blocks() {
			return (long) (x2 - x1 + 1) * (z2 - z1 + 1);
		}
	}

	/** In the order they were made (Undo takes the newest of a dimension). */
	private final List<Cut> cuts = new ArrayList<>();
	private int revision;

	public synchronized void add(Cut c) {
		cuts.add(c);
		revision++;
	}

	/** Takes back the newest cut or crop of a dimension; null when there is none. */
	public synchronized Cut undo(String dimension) {
		for (int i = cuts.size() - 1; i >= 0; i--) {
			if (cuts.get(i).dimension().equals(dimension)) {
				revision++;
				return cuts.remove(i);
			}
		}
		return null;
	}

	public synchronized List<Cut> of(String dimension) {
		List<Cut> out = new ArrayList<>();
		for (Cut c : cuts) {
			if (c.dimension().equals(dimension)) {
				out.add(c);
			}
		}
		return out;
	}

	public synchronized boolean isEmpty() {
		return cuts.isEmpty();
	}

	/** Changes with every add and undo (cached pictures compare it). */
	public synchronized int revision() {
		return revision;
	}

	/** Whether block (x, z) of a dimension is taken out. */
	public synchronized boolean removed(String dimension, int x, int z) {
		return removed(of(dimension), x, z);
	}

	private static boolean removed(List<Cut> list, int x, int z) {
		for (Cut c : list) {
			if (c.op().equals(CUT) ? c.contains(x, z) : !c.contains(x, z)) {
				return true;
			}
		}
		return false;
	}

	/** Whether any cut or crop touches region (rx, rz) (else it stays exactly as it is). */
	public synchronized boolean touches(String dimension, int rx, int rz) {
		for (Cut c : of(dimension)) {
			if (c.op().equals(CUT) ? c.overlaps(rx, rz) : !c.covers(rx, rz)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Makes the taken-out blocks of a 512 x 512 region transparent (ARGB, index z * 512 + x); returns how many
	 * pixels are left with something on them.
	 */
	public synchronized int apply(String dimension, int rx, int rz, int[] argb) {
		List<Cut> list = of(dimension);
		int left = 0;
		for (int z = 0; z < RegionData.SIZE; z++) {
			for (int x = 0; x < RegionData.SIZE; x++) {
				int i = z * RegionData.SIZE + x;
				if (!list.isEmpty() && removed(list, rx * RegionData.SIZE + x, rz * RegionData.SIZE + z)) {
					argb[i] = 0;
				} else if ((argb[i] >>> 24) != 0) {
					left++;
				}
			}
		}
		return left;
	}

	/** Empties the height samples ({@link StaticSamples}: every 8th block, at +4) of taken-out blocks. */
	public synchronized void applySamples(String dimension, int rx, int rz, short[] samples) {
		List<Cut> list = of(dimension);
		if (list.isEmpty()) {
			return;
		}
		for (int sz = 0; sz < 64; sz++) {
			for (int sx = 0; sx < 64; sx++) {
				if (removed(list, rx * RegionData.SIZE + sx * 8 + 4, rz * RegionData.SIZE + sz * 8 + 4)) {
					samples[sz * 64 + sx] = Short.MIN_VALUE;
				}
			}
		}
	}

	// ---- file ----

	public static StaticCuts load(Path file) {
		StaticCuts s = new StaticCuts();
		if (!Files.isRegularFile(file)) {
			return s;
		}
		try {
			s.read(Files.readString(file, StandardCharsets.UTF_8));
		} catch (IOException | RuntimeException e) {
			io.github.harrythecake.cakemap.CakeMapCore.LOG.warn("CakeMap: {} can't be read: {}", file, e.toString());
		}
		return s;
	}

	synchronized void read(String json) {
		cuts.clear();
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (root.has("cuts")) {
			for (JsonElement e : root.getAsJsonArray("cuts")) {
				JsonObject o = e.getAsJsonObject();
				cuts.add(Cut.of(o.get("dimension").getAsString(), o.get("op").getAsString().toLowerCase(Locale.ROOT),
						o.get("x1").getAsInt(), o.get("z1").getAsInt(), o.get("x2").getAsInt(), o.get("z2").getAsInt()));
			}
		}
		revision++;
	}

	public synchronized String toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("_comment", "CakeMap dev mode: areas taken out of this server's static map (cut = erase inside, crop = keep only inside)");
		JsonArray a = new JsonArray();
		for (Cut c : cuts) {
			JsonObject o = new JsonObject();
			o.addProperty("dimension", c.dimension());
			o.addProperty("op", c.op());
			o.addProperty("x1", c.x1());
			o.addProperty("z1", c.z1());
			o.addProperty("x2", c.x2());
			o.addProperty("z2", c.z2());
			a.add(o);
		}
		root.add("cuts", a);
		return new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n";
	}

	public void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, toJson(), StandardCharsets.UTF_8);
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}
}
