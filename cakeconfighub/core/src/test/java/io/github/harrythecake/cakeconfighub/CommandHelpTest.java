package io.github.harrythecake.cakeconfighub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@code /cakeconfighub help}: every line under the root, help listed, every text in en_us, zh_cn and zh_tw. */
class CommandHelpTest {
	private static JsonObject lang(String code) throws Exception {
		try (InputStream in = CommandHelpTest.class.getResourceAsStream("/assets/cakeconfighub/lang/" + code + ".json")) {
			assertNotNull(in, code);
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	@Test
	void linesUseTheRoot() {
		String root = "/" + CommandHelp.ROOT;
		assertEquals(root, CommandHelp.LINES.get(0).usage());
		assertTrue(CommandHelp.LINES.stream().anyMatch(l -> l.usage().equals(root + " help")));
		assertEquals(root + " help", CommandHelp.withShared().get(CommandHelp.withShared().size() - 1).usage());
		assertEquals(CommandHelp.LINES.size() + CommandHelp.SHARED_LINES.size(), CommandHelp.withShared().size());
		assertEquals(root + " help", CommandHelp.withOffer().get(CommandHelp.withOffer().size() - 1).usage());
		assertEquals(CommandHelp.withShared().size() + CommandHelp.OFFER_LINES.size(), CommandHelp.withOffer().size());
		assertTrue(CommandHelp.withOffer().containsAll(CommandHelp.withShared()));
		// shared settings from chat (2026-12-09): on every version with shared settings
		for (String sub : new String[] {"sync", "status", "use", "put", "off", "favorite", "profile new|delete", "restore", "shared"}) {
			assertTrue(CommandHelp.withShared().stream().anyMatch(l -> l.usage().startsWith(root + " " + sub)), sub);
		}
		assertTrue(CommandHelp.OFFER_LINES.stream().allMatch(l -> l.usage().startsWith(root + " offer") || l.usage().startsWith(root + " welcome")));
		assertFalse(CommandHelp.withShared().stream().anyMatch(l -> l.usage().startsWith(root + " offer")), "offer only where the offer is built");
		assertFalse(CommandHelp.withOffer().stream().anyMatch(l -> l.usage().contains(" confirm")), "the [Confirm] buttons' command isn't listed");
		// the cloud (ADR 0025): only while it is on; before help
		List<CommandHelp.Line> cloud = CommandHelp.withCloud(CommandHelp.withOffer());
		assertEquals(CommandHelp.withOffer().size() + CommandHelp.CLOUD_LINES.size(), cloud.size());
		assertEquals(root + " help", cloud.get(cloud.size() - 1).usage());
		assertTrue(CommandHelp.CLOUD_LINES.stream().allMatch(l -> l.usage().startsWith(root + " cloud")));
		assertFalse(CommandHelp.withOffer().stream().anyMatch(l -> l.usage().startsWith(root + " cloud")), "cloud lines only while it is on");
		for (String sub : new String[] {"server", "signin", "pair", "sync", "slots", "tick", "untick", "replace", "web", "signout", "delete"}) {
			assertTrue(CommandHelp.CLOUD_LINES.stream().anyMatch(l -> l.usage().contains(sub)), sub);
		}
		for (CommandHelp.Line l : cloud) {
			assertTrue(l.usage().equals(root) || l.usage().startsWith(root + " "), l.usage());
			for (String old : CommandHelp.OLD_ROOTS) {
				assertFalse(l.usage().equals("/" + old) || l.usage().startsWith("/" + old + " "), l.usage());
			}
		}
	}

	@Test
	void everyTextTranslated() throws Exception {
		List<String> keys = new ArrayList<>();
		keys.add(CommandHelp.TITLE);
		CommandHelp.withCloud(CommandHelp.withOffer()).forEach(l -> keys.add(l.key()));
		JsonObject en = lang("en_us");
		for (String code : new String[] {"en_us", "zh_cn", "zh_tw"}) {
			JsonObject lang = lang(code);
			for (String key : keys) {
				assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank(), code + " " + key);
				assertEquals(args(en.get(key).getAsString()), args(lang.get(key).getAsString()), code + " " + key);
			}
		}
	}

	private static int args(String s) {
		int n = 0;
		for (int i = s.indexOf("%s"); i >= 0; i = s.indexOf("%s", i + 2)) {
			n++;
		}
		return n;
	}
}
