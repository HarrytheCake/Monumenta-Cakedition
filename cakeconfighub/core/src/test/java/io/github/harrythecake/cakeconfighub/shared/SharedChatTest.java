package io.github.harrythecake.cakeconfighub.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.harrythecake.cakeconfighub.platform.TestPlatform;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Button;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Buttons;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Click;
import io.github.harrythecake.cakeconfighub.shared.ChatReply.Line;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Shared settings from chat (core {@link SharedChat}): each command does what the page's button does, asks with a
 * [Confirm] where the page asks, and its buttons follow the join offer's rules (quoted names, no button for a name a
 * click can't carry, SUGGEST for anything that changes settings, none without a client command). Every lang key the
 * answers use is in en_us, zh_cn and zh_tw with as many arguments as given.
 */
class SharedChatTest {
	@TempDir
	Path dir;
	/** Every key an answer used in this class, with its argument count (checked against the lang files at the end). */
	private static final Map<String, Integer> USED = new TreeMap<>();
	private final List<Line> said = new ArrayList<>();
	private final List<Runnable> later = new ArrayList<>();
	private final SharedChat.Client client = new SharedChat.Client() {
		@Override
		public void later(Runnable r) {
			later.add(r);
		}

		@Override
		public SyncEngine.Result join(String profile, boolean use) {
			return SharedSettings.join(profile, use, List.of(), List.of());
		}

		@Override
		public boolean restore(Backups.Backup backup) throws java.io.IOException {
			SharedSettings.restore(backup);
			return true;
		}
	};

	@BeforeEach
	void places() throws Exception {
		Path game = dir.resolve("game");
		Files.createDirectories(game.resolve("config"));
		TestPlatform.game = game;
		System.setProperty(SharedDirs.PROPERTY, dir.resolve("cake").toString());
		SharedSettings.forget();
		Storages.reset();
		SharedChat.setButtons(() -> Buttons.RUN);
	}

	@AfterEach
	void reset() {
		System.clearProperty(SharedDirs.PROPERTY);
		SharedSettings.forget();
		Storages.reset();
		SharedChat.setButtons(null);
	}

	private void say(Line l) {
		said.add(l);
		l.keys((k, n) -> {
			Integer before = USED.put(k, n);
			assertTrue(before == null || before.equals(n), k + " given " + before + " and " + n + " arguments");
		});
	}

	private void runLater() {
		List<Runnable> now = new ArrayList<>(later);
		later.clear();
		now.forEach(Runnable::run);
	}

	private Line last() {
		return said.get(said.size() - 1);
	}

	private static String confirmCommand(Line l) {
		return l.commands().stream().filter(c -> c.startsWith(SharedChat.ROOT + " confirm ")).findFirst().orElse(null);
	}

	private static String id(String confirmCommand) {
		return confirmCommand.substring((SharedChat.ROOT + " confirm ").length());
	}

	@Test
	void useJoinsOnTheNextFrameAndAnswersWithPageAndStatus() throws Exception {
		SharedSettings.createProfile("My Main");
		assertEquals(1, SharedChat.use("\"my main\"", client, this::say));
		assertFalse(SharedSettings.enabled(), "nothing before the next frame");
		runLater();
		assertTrue(SharedSettings.enabled());
		assertEquals("My Main", SharedSettings.state().profile, "case ignored, the storage's spelling");
		assertEquals("use", SharedSettings.state().joinedAs);
		assertEquals("cakeconfighub.shared.joined", last().key());
		assertEquals(List.of(SharedChat.PAGE_COMMAND, SharedChat.STATUS_COMMAND), last().commands());
		assertTrue(last().buttons().stream().allMatch(b -> b.click() == Click.RUN), "opening the page and status change nothing");
		assertNotNull(SharedChat.lastJoin());
		// on already: refused, [Turn off…] only fills the chat box
		assertEquals(0, SharedChat.use("My Main", client, this::say));
		assertEquals("cakeconfighub.use.already", last().key());
		Button off = last().buttons().get(0);
		assertEquals(SharedChat.OFF_COMMAND, off.command());
		assertEquals(Click.SUGGEST, off.click());
		assertEquals(0, SharedChat.put("My Main", client, this::say));
		assertEquals("cakeconfighub.use.already", last().key());
	}

	@Test
	void unknownProfileListsTheProfilesAsSuggestionsAndNamesACLickCantCarryAsText() throws Exception {
		SharedSettings.createProfile("Alpha");
		SharedSettings.createProfile("Beta two");
		SharedSettings.createProfile("Bad§cname");
		assertEquals(0, SharedChat.use("Gamma", client, this::say));
		assertEquals("cakeconfighub.chat.noProfile", said.get(0).key());
		Line list = last();
		assertEquals("cakeconfighub.chat.profiles", list.key());
		assertEquals(List.of("/cakeconfighub use \"Alpha\"", "/cakeconfighub use \"Beta two\""), list.commands());
		assertTrue(list.buttons().stream().allMatch(b -> b.click() == Click.SUGGEST), "changing settings: SUGGEST only");
		assertTrue(list.toString().contains("Badname"), "the name a click can't carry is shown, stripped: " + list);
		assertFalse(list.toString().contains("§"), list.toString());
		said.clear();
		assertEquals(0, SharedChat.favorite("nope", this::say));
		assertTrue(last().commands().contains("/cakeconfighub favorite \"Alpha\""), last().toString());
		assertEquals(0, SharedChat.deleteProfile("nope", this::say));
		assertTrue(last().commands().contains("/cakeconfighub profile delete \"Alpha\""), last().toString());
		// no profiles at all
		SharedSettings.forget();
		System.setProperty(SharedDirs.PROPERTY, dir.resolve("empty-cake").toString());
		Storages.reset();
		assertEquals(0, SharedChat.use("x", client, this::say));
		assertEquals("cakeconfighub.chat.noProfiles", last().key());
		assertEquals(List.of(SharedChat.PAGE_COMMAND), last().commands());
	}

	@Test
	void manyProfilesAreCutWithACount() throws Exception {
		for (int i = 0; i < SharedChat.PROFILES_SHOWN + 3; i++) {
			SharedSettings.createProfile("P" + i);
		}
		SharedChat.use("zzz", client, this::say);
		assertEquals(SharedChat.PROFILES_SHOWN, last().commands().size());
		assertTrue(last().toString().contains("{cakeconfighub.chat.more|3}"), last().toString());
	}

	@Test
	void usageWithoutAName() {
		assertEquals(0, SharedChat.use("  ", client, this::say));
		assertEquals("cakeconfighub.use.usage", last().key());
		assertEquals(0, SharedChat.put("", client, this::say));
		assertEquals("cakeconfighub.chat.put.usage", last().key());
		assertEquals(0, SharedChat.newProfile("", this::say));
		assertEquals("cakeconfighub.chat.profile.usage", last().key());
		assertEquals(0, SharedChat.deleteProfile("", this::say));
		assertEquals("cakeconfighub.chat.profile.usage", last().key());
		assertTrue(later.isEmpty());
	}

	@Test
	void putIntoAnExistingProfileJoinsAtOnceLikeThePage() throws Exception {
		SharedSettings.createProfile("Main");
		assertEquals(1, SharedChat.put("main", client, this::say));
		runLater();
		assertTrue(SharedSettings.enabled());
		assertEquals("put", SharedSettings.state().joinedAs);
		assertEquals("Main", SharedSettings.state().profile);
		assertEquals(List.of(SharedChat.PAGE_COMMAND, SharedChat.STATUS_COMMAND), last().commands());
	}

	@Test
	void putWithANewNameAsksFirstAndTheConfirmWorksOnce() throws Exception {
		SharedSettings.createProfile("Main");
		assertEquals(1, SharedChat.put("\"Laptop 2\"", client, this::say));
		assertTrue(later.isEmpty(), "nothing done yet");
		assertNull(SharedSettings.profileNamed("Laptop 2"));
		Line ask = said.get(0);
		assertEquals("cakeconfighub.chat.put.new", ask.key());
		String confirm = confirmCommand(ask);
		assertNotNull(confirm, ask.toString());
		assertEquals(Click.RUN, ask.buttons().get(0).click(), "the confirm of what the player asked for runs");
		assertTrue(id(confirm).matches("[a-z2-9]{6}"), confirm);
		assertEquals(List.of("/cakeconfighub put \"Main\""), last().commands(), "the other profiles as suggestions");
		assertEquals(1, SharedChat.confirm(id(confirm), this::say));
		runLater();
		assertTrue(SharedSettings.enabled());
		assertEquals("Laptop 2", SharedSettings.state().profile);
		assertEquals("put", SharedSettings.state().joinedAs);
		assertNotNull(SharedSettings.profileNamed("Laptop 2"));
		assertEquals("cakeconfighub.shared.joined", last().key());
		assertEquals(0, SharedChat.confirm(id(confirm), this::say), "once only");
		assertEquals("cakeconfighub.chat.confirm.gone", last().key());
		assertEquals(0, SharedChat.put("Bad:name", client, this::say), "a name a file can't hold is refused before asking");
		assertEquals("cakeconfighub.use.already", last().key());
		SharedSettings.leave();
		assertEquals(0, SharedChat.put("Bad:name", client, this::say));
		assertEquals("cakeconfighub.shared.problem", last().key());
	}

	@Test
	void offTurnsSharingOffAndOffersTheWayBack() throws Exception {
		assertEquals(0, SharedChat.off(this::say));
		assertEquals("cakeconfighub.shared.off", last().key());
		assertEquals(List.of(SharedChat.PAGE_COMMAND), last().commands());
		SharedSettings.createProfile("Main");
		SharedChat.use("Main", client, this::say);
		runLater();
		assertTrue(SharedSettings.enabled());
		assertEquals(1, SharedChat.off(this::say));
		assertFalse(SharedSettings.enabled());
		assertEquals("cakeconfighub.shared.left", last().key());
		assertEquals(List.of(SharedChat.PAGE_COMMAND, SharedChat.RESTORE_COMMAND), last().commands());
		assertTrue(last().buttons().stream().allMatch(b -> b.click() == Click.RUN), "both only open or list");
	}

	@Test
	void favoriteShowsAndSetsThisPcsFavorite() throws Exception {
		SharedSettings.createProfile("Main");
		SharedSettings.createProfile("Other one");
		assertEquals(1, SharedChat.favorite("", this::say));
		assertEquals("cakeconfighub.chat.favorite.usage", last().key());
		assertEquals(1, SharedChat.favorite("other ONE", this::say));
		assertEquals("cakeconfighub.shared.favorite.made", last().key());
		assertEquals("Other one", SharedSettings.device().favorite());
		said.clear();
		SharedChat.favorite("", this::say);
		assertTrue(said.get(0).toString().contains("{cakeconfighub.shared.favorite|★ Other one}"), said.get(0).toString());
	}

	@Test
	void newProfileIsThePagesNewAndOffersPut() throws Exception {
		assertEquals(1, SharedChat.newProfile("\"Desk PC\"", this::say));
		assertNotNull(SharedSettings.profileNamed("Desk PC"));
		assertEquals("cakeconfighub.shared.made", last().key());
		assertEquals(List.of("/cakeconfighub put \"Desk PC\""), last().commands());
		assertEquals(Click.SUGGEST, last().buttons().get(0).click());
		assertEquals(0, SharedChat.newProfile("Desk PC", this::say), "exists already");
		assertEquals("cakeconfighub.shared.problem", last().key());
		assertEquals(0, SharedChat.newProfile("a/b", this::say));
		assertEquals("cakeconfighub.shared.problem", last().key());
	}

	@Test
	void deleteAsksFirst() throws Exception {
		SharedSettings.createProfile("Old");
		assertEquals(1, SharedChat.deleteProfile("old", this::say));
		assertNotNull(SharedSettings.profileNamed("Old"), "not before the confirm");
		Line ask = last();
		assertEquals("cakeconfighub.shared.delete.confirm", ask.key());
		assertTrue(ask.toString().contains("cakeconfighub.shared.delete.confirm2"));
		assertEquals(1, SharedChat.confirm(id(confirmCommand(ask)).toUpperCase(), this::say), "case ignored");
		assertNull(SharedSettings.profileNamed("Old"));
		assertEquals("cakeconfighub.shared.deleted", last().key());
	}

	@Test
	void restoreListsAsksAndPutsBack() throws Exception {
		assertEquals(0, SharedChat.restore(null, client, this::say));
		assertEquals("cakeconfighub.chat.restore.none", last().key());
		Path options = TestPlatform.game.resolve("options.txt");
		Files.writeString(options, "fov:0.0\n");
		SharedSettings.backups().make(List.of(options), "join Main", Instant.now().minusSeconds(60));
		Files.writeString(options, "fov:1.0\n");
		SharedSettings.createProfile("Main");
		SharedChat.use("Main", client, this::say);
		runLater();
		assertTrue(SharedSettings.enabled());
		said.clear();
		int n = SharedChat.restore(null, client, this::say);
		assertEquals(2, n, "the join made a second backup");
		assertEquals("cakeconfighub.chat.restore.title", said.get(0).key());
		assertEquals(List.of(SharedChat.RESTORE_COMMAND + " 1"), said.get(1).commands());
		assertEquals(List.of(SharedChat.RESTORE_COMMAND + " 2"), said.get(2).commands());
		assertEquals(Click.RUN, said.get(1).buttons().get(0).click(), "[Restore] only asks");
		assertEquals(0, SharedChat.restore(3, client, this::say));
		assertEquals("cakeconfighub.chat.restore.noSuch", last().key());
		assertEquals(1, SharedChat.restore(2, client, this::say));
		assertEquals("fov:1.0\n", Files.readString(options), "nothing before the confirm");
		String confirm = confirmCommand(last());
		assertEquals("cakeconfighub.shared.restore.confirm", last().key());
		SharedChat.confirm(id(confirm), this::say);
		assertEquals("fov:1.0\n", Files.readString(options), "on the next frame");
		runLater();
		assertEquals("fov:0.0\n", Files.readString(options));
		assertFalse(SharedSettings.enabled(), "Restore turns shared settings off here");
		assertEquals("cakeconfighub.shared.restored", last().key());
	}

	@Test
	void manyBackupsPointToThePage() throws Exception {
		for (int i = 0; i < SharedChat.BACKUPS_SHOWN + 2; i++) {
			SharedSettings.backups().make(List.of(), "join X" + i, Instant.now().minusSeconds(100 - i));
		}
		SharedChat.restore(null, client, this::say);
		assertEquals("cakeconfighub.chat.restore.more", last().key());
		assertEquals(List.of(SharedChat.PAGE_COMMAND), last().commands());
	}

	@Test
	void buttonModes() throws Exception {
		SharedSettings.createProfile("Old");
		SharedChat.setButtons(() -> Buttons.SUGGEST);  // Forge 1.20.1: a click would reach the server
		SharedChat.deleteProfile("Old", this::say);
		Button b = last().buttons().get(0);
		assertEquals(Click.SUGGEST, b.click(), "every button only fills the chat box");
		assertEquals("cakeconfighub.chat.suggest.hover", b.hover().key());
		SharedChat.off(this::say);
		assertTrue(last().buttons().stream().allMatch(x -> x.click() == Click.SUGGEST));
		SharedChat.setButtons(() -> Buttons.NONE);  // /cakeconfighub isn't a client command now
		SharedChat.deleteProfile("Old", this::say);
		assertTrue(last().buttons().isEmpty());
		assertTrue(last().toString().contains("{cakeconfighub.chat.confirm.type|/cakeconfighub confirm "), "says what to type: " + last());
		SharedChat.use("nope", client, this::say);
		assertTrue(last().buttons().isEmpty());
		SharedChat.setButtons(() -> {
			throw new IllegalStateException("broken check");
		});
		assertEquals(Buttons.NONE, SharedChat.buttons());
	}

	@Test
	void syncAnswersAndUnknown() {
		SyncEngine.Result r = new SyncEngine.Result();
		r.profile = "Main§k";
		r.restartNeeded = true;
		say(SharedChat.pulled(r));
		assertEquals(List.of(SharedChat.PAGE_COMMAND, SharedChat.STATUS_COMMAND), last().commands());
		assertTrue(last().toString().contains("cakeconfighub.shared.restartNeeded"));
		assertFalse(last().toString().contains("§"), last().toString());
		say(SharedChat.syncOff());
		assertEquals(0, SharedChat.unknown("frobnicate \"x\"", this::say));
		assertEquals("cakeconfighub.chat.unknown", last().key());
		assertEquals(List.of("/cakeconfighub help"), last().commands());
	}

	@Test
	void confirmsExpireAndStayFew() {
		Instant[] now = {Instant.parse("2026-12-09T10:00:00Z")};
		SharedChat.Confirms c = new SharedChat.Confirms(new Random(1), () -> now[0]);
		int[] ran = {0};
		String a = c.add(o -> ran[0]++);
		String b = c.add(o -> ran[0]++);
		assertNotEquals(a, b);
		now[0] = now[0].plusSeconds(59);
		assertNotNull(c.take(a));
		now[0] = now[0].plusSeconds(2);
		assertNull(c.take(b), "older than 60 s");
		assertNull(c.take(null));
		assertNull(c.take("nosuch"));
		for (int i = 0; i < SharedChat.Confirms.MAX + 5; i++) {
			c.add(o -> { });
		}
		assertEquals(SharedChat.Confirms.MAX, c.size());
	}

	/** Runs last-ish: the keys collected by the other tests (and a sweep of every answer here) are in all three files. */
	@Test
	void everyKeyTranslatedWithItsArguments() throws Exception {
		syncAnswersAndUnknown();
		SharedChat.setButtons(() -> Buttons.RUN);
		SharedChat.restore(null, client, this::say);
		SharedSettings.createProfile("Main");
		SharedChat.put("New one", client, this::say);
		SharedChat.restore(1, client, this::say);
		SharedChat.restore(0, client, this::say);
		SharedChat.favorite("", this::say);
		SharedChat.setButtons(() -> Buttons.NONE);
		SharedChat.deleteProfile("Main", this::say);
		check(USED);
	}

	@AfterAll
	static void allKeysUsedAnywhereInThisClass() throws Exception {
		check(USED);
		for (String k : List.of("cakeconfighub.chat.backups", "cakeconfighub.chat.turnOn", "cakeconfighub.chat.new.put",
				"cakeconfighub.chat.restore.button", "cakeconfighub.chat.confirm", "cakeconfighub.chat.noProfiles")) {
			assertTrue(USED.containsKey(k), k + " seen by some test");
		}
	}

	private static final Pattern ARG = Pattern.compile("%(?:\\d+\\$)?s");

	private static void check(Map<String, Integer> used) throws Exception {
		for (String code : new String[] {"en_us", "zh_cn", "zh_tw"}) {
			JsonObject lang;
			try (InputStream in = SharedChatTest.class.getResourceAsStream("/assets/cakeconfighub/lang/" + code + ".json")) {
				assertNotNull(in, code);
				lang = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
			}
			for (Map.Entry<String, Integer> e : used.entrySet()) {
				assertTrue(lang.has(e.getKey()), code + " lacks " + e.getKey());
				Matcher m = ARG.matcher(lang.get(e.getKey()).getAsString());
				int n = 0;
				while (m.find()) {
					n++;
				}
				assertEquals(e.getValue(), n, code + " " + e.getKey() + " arguments");
			}
		}
	}
}
