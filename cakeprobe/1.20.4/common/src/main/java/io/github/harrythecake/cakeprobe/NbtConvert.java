package io.github.harrythecake.cakeprobe;

import io.github.harrythecake.cakeprobe.nbt.Nbt;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.StringTagVisitor;
import net.minecraft.nbt.Tag;

/** Minecraft's tags → core's plain {@link Nbt} tree (numbers keep Minecraft's own text, suffix included). */
public final class NbtConvert {
	private NbtConvert() {
	}

	public static Nbt of(Tag tag) {
		if (tag instanceof CompoundTag c) {
			Map<String, Nbt> map = new LinkedHashMap<>();
			for (String k : c.getAllKeys()) {
				Tag v = c.get(k);
				if (v != null) {
					map.put(k, of(v));
				}
			}
			return new Nbt.Compound(map);
		}
		if (tag instanceof ListTag l) {
			List<Nbt> items = new ArrayList<>(l.size());
			for (Tag t : l) {
				items.add(of(t));
			}
			return new Nbt.ListOf(items);
		}
		if (tag instanceof StringTag s) {
			return new Nbt.Str(s.getAsString());
		}
		if (tag instanceof NumericTag n) {
			return new Nbt.Num(new StringTagVisitor().visit(n));
		}
		if (tag instanceof ByteArrayTag b) {
			List<Long> v = new ArrayList<>();
			for (byte x : b.getAsByteArray()) {
				v.add((long) x);
			}
			return new Nbt.Arr('B', v);
		}
		if (tag instanceof IntArrayTag a) {
			List<Long> v = new ArrayList<>();
			for (int x : a.getAsIntArray()) {
				v.add((long) x);
			}
			return new Nbt.Arr('I', v);
		}
		if (tag instanceof LongArrayTag a) {
			List<Long> v = new ArrayList<>();
			for (long x : a.getAsLongArray()) {
				v.add(x);
			}
			return new Nbt.Arr('L', v);
		}
		return new Nbt.Str(tag.getAsString());  // the end tag: never inside a saved stack
	}
}
