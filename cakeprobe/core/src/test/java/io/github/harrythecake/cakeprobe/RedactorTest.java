package io.github.harrythecake.cakeprobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.harrythecake.cakeprobe.nbt.Nbt;
import io.github.harrythecake.cakeprobe.nbt.Snbt;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Made-up names and UUIDs only (UUIDs written in upper case; the push scan looks for lower-case dashed ones). */
class RedactorTest {
	static final String UUID_UPPER = "0A1B2C3D-4E5F-6A7B-8C9D-0E1F2A3B4C5D";
	static final Redactor R = new Redactor("TestCaker", List.of("OtherPlayer", "Bob_42"));

	@Test
	void namesInText() {
		assertEquals("Forged for <player>", R.text("Forged for TestCaker"));
		assertEquals("Forged for <player>", R.text("Forged for testcaker"));  // own name: any case
		assertEquals("<player> and <player>", R.text("OtherPlayer and Bob_42"));
		assertEquals("otherplayer", R.text("otherplayer"));  // others: exact case only
		assertEquals("TestCakers", R.text("TestCakers"));  // a longer word is not the name
		assertEquals("{\"text\":\"<player>\"}", R.text("{\"text\":\"TestCaker\"}"));
	}

	@Test
	void uuidStrings() {
		assertEquals("id <uuid> end", R.text("id " + UUID_UPPER + " end"));
		assertEquals("id <uuid>", R.text("id " + UUID_UPPER.toLowerCase(Locale.ROOT)));
		assertEquals("<uuid>", R.text(UUID_UPPER.replace("-", "")));
		// a 64-hex texture hash is not a UUID
		String sha = "AB".repeat(32);
		assertEquals(sha, R.text(sha));
	}

	@Test
	void nbtUuidsAndNamedKeys() {
		Nbt n = Snbt.parse("{Owner:[I;1,2,3,4],Colors:[I;1,2,3,4],Big:[I;1,2,3,4,5],OwnerUUIDMost:5L,OwnerUUIDLeast:6L,"
				+ "author:\"SomeWriter\",title:\"Diary of TestCaker\",SkullOwner:\"MadeUpHero\"}");
		Nbt.Compound c = (Nbt.Compound) R.nbt(n);
		assertEquals(new Nbt.Str("<uuid>"), c.get("Owner"));
		assertEquals(Snbt.parse("[I;1,2,3,4]"), c.get("Colors"));  // firework colours stay
		assertEquals(Snbt.parse("[I;1,2,3,4,5]"), c.get("Big"));
		assertEquals(new Nbt.Str("<uuid>"), c.get("OwnerUUIDMost"));
		assertEquals(new Nbt.Str("<uuid>"), c.get("OwnerUUIDLeast"));
		assertEquals("<player>", c.string("author"));  // unknown name, known place
		assertEquals("Diary of <player>", c.string("title"));
		assertEquals("<player>", c.string("SkullOwner"));
	}

	@Test
	void attributeModifierUuidsStay() {
		Nbt n = Snbt.parse("{AttributeModifiers:[{AttributeName:\"generic.armor\",UUID:[I;1,2,3,4]}],"
				+ "Other:[{UUID:[I;5,6,7,8]}],Owner:[I;9,9,9,9]}");
		Nbt.Compound c = (Nbt.Compound) R.nbt(n);
		Nbt.Compound mod = (Nbt.Compound) ((Nbt.ListOf) c.get("AttributeModifiers")).items().get(0);
		assertEquals(Snbt.parse("[I;1,2,3,4]"), mod.get("UUID"));  // modifier id, not a player (author 2026-12-09)
		Nbt.Compound other = (Nbt.Compound) ((Nbt.ListOf) c.get("Other")).items().get(0);
		assertEquals(new Nbt.Str("<uuid>"), other.get("UUID"));
		assertEquals(new Nbt.Str("<uuid>"), c.get("Owner"));
	}

	@Test
	void skullOwnerWithTexture() {
		String texJson = "{\"timestamp\":1,\"profileId\":\"" + UUID_UPPER.replace("-", "") + "\",\"profileName\":\"MadeUpHero\","
				+ "\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + "CD".repeat(32) + "\"}}}";
		String value = Base64.getEncoder().encodeToString(texJson.getBytes(StandardCharsets.UTF_8));
		Nbt n = Snbt.parse("{SkullOwner:{Name:\"MadeUpHero\",Id:[I;9,8,7,6],Properties:{textures:[{Value:\"" + value
				+ "\",Signature:\"c2lnbmF0dXJl\"}]}}}");
		String out = Snbt.write(R.nbt(n));
		assertFalse(out.contains("MadeUpHero"));
		assertTrue(out.contains("Name:\"<player>\""));
		assertTrue(out.contains("Id:\"<uuid>\""));
		assertTrue(out.contains("Signature:\"<signature>\""));
		Nbt.Compound red = (Nbt.Compound) R.nbt(n);
		Nbt.Str v = (Nbt.Str) ((Nbt.Compound) ((Nbt.ListOf) red.compound("SkullOwner").compound("Properties").get("textures"))
				.items().get(0)).get("Value");
		String decoded = new String(Base64.getDecoder().decode(v.value()), StandardCharsets.UTF_8);
		assertTrue(decoded.contains("\"profileName\":\"<player>\""), decoded);
		assertTrue(decoded.contains("\"profileId\":\"<uuid>\""), decoded);
		assertTrue(decoded.contains("CD".repeat(32)), "the skin URL stays");
	}

	@Test
	void ownNameKeptOutOfOthers() {
		Redactor r = new Redactor("TestCaker", List.of("testcaker", "x", "Valid_Name"));
		assertTrue(r.sameNames("TestCaker", List.of("Valid_Name", "testcaker")));
		assertFalse(r.sameNames("TestCaker", List.of("Valid_Name", "Another")));
		assertEquals("<player> <player>", r.text("TESTCAKER Valid_Name"));
		assertEquals("x", r.text("x"));  // too short to be a name
	}

	@Test
	void noneRedactsOnlyUuids() {
		assertEquals("TestCaker <uuid>", Redactor.NONE.text("TestCaker " + UUID_UPPER));
	}
}
