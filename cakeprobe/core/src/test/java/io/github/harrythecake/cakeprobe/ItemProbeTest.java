package io.github.harrythecake.cakeprobe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import io.github.harrythecake.cakeprobe.nbt.Nbt;
import io.github.harrythecake.cakeprobe.nbt.Snbt;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A made-up Monumenta-style item (not a real one). */
class ItemProbeTest {
	static final String SWORD = "{id:\"minecraft:diamond_sword\",Count:1b,tag:{CustomModelData:4242,"
			+ "display:{Name:'{\"text\":\"\",\"extra\":[{\"text\":\"Probe \",\"color\":\"gold\"},{\"text\":\"Blade\"}]}',"
			+ "Lore:['{\"text\":\"Forged for TestCaker\"}','{\"translate\":\"made.up.key\",\"fallback\":\"Fallback text\"}']},"
			+ "Monumenta:{Tier:\"rare\",Region:\"valley\",Location:\"testarea\",Masterwork:\"2\","
			+ "Stock:{Enchantments:{Sharpness:{Level:3}},Attributes:[{AttributeName:\"Attack Damage Add\",Amount:4.0d,Operation:\"add\",Slot:\"mainhand\"}],Lore:[\"stock lore\"]},"
			+ "PlayerModified:{Infusions:{Acumen:{Level:1}}}},"
			+ "plain:{display:{Name:\"Probe Blade\",Lore:[\"Forged for TestCaker\"]}}}}";

	static Nbt.Compound item(String snbt) {
		return (Nbt.Compound) Snbt.parse(snbt);
	}

	@Test
	void hashIgnoresCountAndKeyOrder() {
		Nbt.Compound a = item(SWORD);
		Nbt.Compound b = item(SWORD.replace("Count:1b", "Count:64b"));
		assertEquals(ItemProbe.hash(a), ItemProbe.hash(b));
		assertEquals(32, ItemProbe.hash(a).length());
		Nbt.Compound reordered = item("{Count:1b,tag:{CustomModelData:4242},id:\"minecraft:stick\"}");
		Nbt.Compound other = item("{tag:{CustomModelData:4242},id:\"minecraft:stick\",Count:3b}");
		assertEquals(ItemProbe.hash(reordered), ItemProbe.hash(other));
		assertNotEquals(ItemProbe.hash(a), ItemProbe.hash(other));
	}

	@Test
	void redactedBeforeHashing() {
		Redactor r = new Redactor("TestCaker", List.of());
		Nbt.Compound mine = (Nbt.Compound) r.nbt(item(SWORD));
		Nbt.Compound someoneElse = (Nbt.Compound) new Redactor("OtherCaker", List.of())
				.nbt(item(SWORD.replace("TestCaker", "OtherCaker")));
		assertEquals(ItemProbe.hash(mine), ItemProbe.hash(someoneElse), "the same item for two players is one capture");
	}

	@Test
	void summary() {
		JsonObject s = ItemProbe.summary(item(SWORD));
		assertEquals("minecraft:diamond_sword", s.get("id").getAsString());
		assertEquals(1, s.get("count").getAsInt());
		assertEquals("Probe Blade", s.getAsJsonObject("name").get("plain").getAsString());
		assertTrue(s.getAsJsonObject("name").get("json").getAsString().contains("gold"));
		assertEquals("Fallback text", s.getAsJsonArray("lore").get(1).getAsJsonObject().get("plain").getAsString());
		assertEquals(4242, s.get("customModelData").getAsInt());
		JsonObject m = s.getAsJsonObject("monumenta");
		assertEquals("rare", m.get("tier").getAsString());
		assertEquals("valley", m.get("region").getAsString());
		assertEquals("testarea", m.get("location").getAsString());
		assertEquals(3, m.getAsJsonObject("enchantments").getAsJsonObject("Sharpness").get("Level").getAsInt());
		assertEquals(4.0, m.getAsJsonArray("attributes").get(0).getAsJsonObject().get("Amount").getAsDouble());
		assertEquals(1, m.getAsJsonObject("infusions").getAsJsonObject("Acumen").get("Level").getAsInt());
		assertEquals("Probe Blade", m.get("plainName").getAsString());
		assertEquals("2", m.getAsJsonObject("other").get("Masterwork").getAsString());
		assertEquals("stock lore", m.getAsJsonObject("stockOther").getAsJsonArray("Lore").get(0).getAsString());
	}

	@Test
	void plainItemHasNoMonumentaPart() {
		JsonObject s = ItemProbe.summary(item("{id:\"minecraft:stone\",Count:5b}"));
		assertEquals(5, s.get("count").getAsInt());
		assertFalse(s.has("monumenta"));
		assertFalse(s.has("name"));
	}

	@Test
	void tolerantOfOddMonumentaData() {
		JsonObject s = ItemProbe.summary(item("{id:\"minecraft:stick\",Count:1b,tag:{Monumenta:{tier:3,Stock:\"odd\",PlayerModified:{}}}}"));
		JsonObject m = s.getAsJsonObject("monumenta");
		assertEquals(3, m.get("tier").getAsInt());
		assertFalse(m.has("enchantments"));
	}

	@Test
	void textJson() {
		assertEquals("ab", TextJson.plain("[\"a\",{\"text\":\"b\"}]"));
		assertEquals("key.jump", TextJson.plain("{\"keybind\":\"key.jump\"}"));
		assertEquals("Red", TextJson.plain("§cRed"));
		assertEquals("not json {", TextJson.plain("not json {"));
		assertEquals("plain", TextJson.plain("\"plain\""));
	}
}
