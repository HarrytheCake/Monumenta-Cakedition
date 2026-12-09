package io.github.harrythecake.cakeprobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.harrythecake.cakeprobe.nbt.Nbt;
import io.github.harrythecake.cakeprobe.nbt.Snbt;
import org.junit.jupiter.api.Test;

class SnbtTest {
	@Test
	void writesLikeMinecraft() {
		// keys sorted, bare keys where allowed, typed arrays with Minecraft's suffixes
		Nbt n = Snbt.parse("{z:1b,a:\"x\",\"odd key\":[1,2],arr:[I;1,2,3],bytes:[B;1b,2B],longs:[L;5l],f:1.5f,d:2.0d,s:3s,l:4L}");
		assertEquals("{a:\"x\",arr:[I;1,2,3],bytes:[B;1B,2B],d:2.0d,f:1.5f,l:4L,longs:[L;5L],\"odd key\":[1,2],s:3s,z:1b}",
				Snbt.write(n));
	}

	@Test
	void roundTrip() {
		String s = "{Count:1b,id:\"minecraft:diamond_sword\",tag:{CustomModelData:4242,display:{Lore:['{\"text\":\"Line\"}'],Name:'{\"text\":\"Probe Blade\"}'}}}";
		assertEquals(s, Snbt.write(Snbt.parse(s)));
		assertEquals(Snbt.write(Snbt.parse(s)), Snbt.write(Snbt.parse(Snbt.write(Snbt.parse(s)))));
	}

	@Test
	void quotesLikeStringTag() {
		assertEquals("\"plain\"", Snbt.quote("plain"));
		assertEquals("'say \"hi\"'", Snbt.quote("say \"hi\""));
		assertEquals("\"it's\"", Snbt.quote("it's"));
		assertEquals("\"a\\\\b\"", Snbt.quote("a\\b"));
		assertEquals("'both \" and \\''", Snbt.quote("both \" and '"));
		assertEquals("both \" and '", ((Nbt.Str) Snbt.parse(Snbt.quote("both \" and '"))).value());
	}

	@Test
	void typesBareWords() {
		assertEquals(new Nbt.Num("1b"), Snbt.parse("true"));
		assertEquals(new Nbt.Num("0b"), Snbt.parse("false"));
		assertEquals(new Nbt.Num("2.5d"), Snbt.parse("2.5"));
		assertEquals(new Nbt.Num("7"), Snbt.parse("7"));
		assertInstanceOf(Nbt.Str.class, Snbt.parse("minecraft:stone".replace(":", "_")));
		// out of range for an int: kept as a string, like TagParser
		assertInstanceOf(Nbt.Str.class, Snbt.parse("99999999999"));
	}

	@Test
	void rejectsBrokenInput() {
		assertThrows(IllegalArgumentException.class, () -> Snbt.parse("{a:1"));
		assertThrows(IllegalArgumentException.class, () -> Snbt.parse("{a:1} extra"));
		assertThrows(IllegalArgumentException.class, () -> Snbt.parse("\"open"));
	}
}
