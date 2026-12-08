package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.EarlyStart;
import io.github.harrythecake.cakeconfighub.configmap.ConfigDoc;
import io.github.harrythecake.cakeconfighub.configmap.ConfigDocException;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.Format;
import io.github.harrythecake.cakeconfighub.json.Json5;
import io.github.harrythecake.cakeconfighub.json.Json5Exception;
import io.github.harrythecake.cakeconfighub.platform.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Security fixes 2026-12-08: profile content is untrusted (another player's export, a synced folder, a cloud). Nested
 * JSON is a parse error, never a StackOverflowError that crashes the game at start; files over their size cap aren't
 * read and stay on disk as they are; values over their length caps and free text outside a map's pattern don't fit;
 * names and values shown anywhere lose formatting codes and control characters.
 */
class SecurityFixesTest {
	@TempDir
	Path dir;
	Path game;
	Path cake;

	@BeforeEach
	void places() throws Exception {
		game = dir.resolve("game");
		cake = dir.resolve("cake");
		Files.createDirectories(game.resolve("config/cakeconfighub"));
		TestPlatform.game = game;
		System.setProperty(SharedDirs.PROPERTY, cake.toString());
		SharedSettings.forget();
		Storages.reset();
	}

	@AfterEach
	void reset() {
		System.clearProperty(SharedDirs.PROPERTY);
		SharedSettings.forget();
		Storages.reset();
	}

	private static String nested(int depth) {
		return "[".repeat(depth) + "]".repeat(depth);
	}

	/** A profile file ~200 KB of '[' inside a settings entry (the crash file from the review). */
	private static String hostileProfile() {
		return "{ format: 1, name: \"Main\", settings: { \"minecraft:fov\": { type: \"number\", value: " + "[".repeat(200_000) + " } } }";
	}

	private void joined(String profile) throws Exception {
		Files.writeString(game.resolve("config/cakeconfighub/shared.json5"),
				"{ format: 1, enabled: true, profile: \"" + profile + "\", storage: \"folder\", joined: { as: \"use\" } }", StandardCharsets.UTF_8);
	}

	private Path profileFile(String name, String text) throws Exception {
		Path f = cake.resolve("confighub/profiles/" + name + ".json5");
		Files.createDirectories(f.getParent());
		Files.writeString(f, text, StandardCharsets.UTF_8);
		Files.setLastModifiedTime(f, FileTime.from(Instant.parse("2026-12-01T10:00:00Z")));
		return f;
	}

	private static void untouched(Path f, byte[] before) throws Exception {
		assertTrue(Files.isRegularFile(f), f + " still there");
		assertArrayEquals(before, Files.readAllBytes(f), f + " unchanged");
		assertEquals(FileTime.from(Instant.parse("2026-12-01T10:00:00Z")), Files.getLastModifiedTime(f), f + " not rewritten");
	}

	private String log() throws Exception {
		Path f = SharedSettings.logFile();
		return Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8) : "";
	}

	// ---- fix 1: nesting ----

	@Test
	void deepNestingIsAParseErrorNotAStackOverflow() {
		assertDoesNotThrow(() -> Json5.parse(nested(Json5.MAX_DEPTH), "ok.json5"));
		Json5Exception e = assertThrows(Json5Exception.class, () -> Json5.parse(nested(Json5.MAX_DEPTH + 1), "deep.json5"));
		assertTrue(e.problem.contains("nested deeper"), e.problem);
		assertThrows(Json5Exception.class, () -> Json5.parse("{ a: " + "{ b: ".repeat(100_000), "deep.json5"));
		assertThrows(Json5Exception.class, () -> Json5.parse(nested(200_000), "deep.json5"));
		// other mods' JSON files (the config map engine) have their own, larger limit
		assertThrows(ConfigDocException.class, () -> ConfigDoc.parse(Format.JSON, nested(200_000)));
		assertDoesNotThrow(() -> ConfigDoc.parse(Format.JSON, nested(100)));
		// a profile: a ProfileException like any other broken file
		ProfileException p = assertThrows(ProfileException.class, () -> Profile.read(hostileProfile(), "Main.json5"));
		assertTrue(p.getMessage().contains("nested deeper"), p.getMessage());
		assertThrows(ProfileException.class, () -> ProfileTransfer.importText(hostileProfile(), "x.json5"));
	}

	@Test
	void aNestedProfileIsReportedNeverCrashesAndStaysOnDisk() throws Exception {
		joined("Main");
		Path f = profileFile("Main", hostileProfile());
		byte[] before = Files.readAllBytes(f);
		// the start run (EarlyStart: pack defaults, then the shared settings' start sync), as at game start
		assertDoesNotThrow(() -> EarlyStart.run("unit test"));
		assertEquals("unit test", EarlyStart.ranAt());
		assertTrue(log().contains("nested deeper"), log());
		// Pull now / exit / join go through sync and join: problems, no throw, nothing written to the profile
		SyncEngine.Result r = assertDoesNotThrow(() -> SharedSettings.sync(SyncEngine.Mode.FULL, List.of(new SyncEngineTest.Fake()), "pull now"));
		assertFalse(r.problems.isEmpty());
		assertTrue(r.problems.get(0).contains("nested deeper"), r.problems.toString());
		assertDoesNotThrow(() -> SharedSettings.sync(SyncEngine.Mode.PUSH_ONLY, List.of(new SyncEngineTest.Fake()
				.set("minecraft:fov", Value.number(90), Instant.now())), "exit"));
		// status names it
		List<String> status = SharedSettings.status();
		assertTrue(status.stream().anyMatch(l -> l.contains("nested deeper")), status.toString());
		// rows (the page), the join offer and the favorite read it without throwing
		assertDoesNotThrow(() -> SharedSettings.rows(List.of(new SyncEngineTest.Fake())));
		assertDoesNotThrow(() -> SharedSettings.joinOffer());
		assertDoesNotThrow(() -> SharedSettings.favorite(List.of("Main", "Other")));
		untouched(f, before);
		// joining it with "use" or "put" doesn't write it either
		SharedSettings.leave();
		SyncEngine.Result use = SharedSettings.join("Main", true, List.of(new SyncEngineTest.Fake()), List.of());
		assertFalse(use.problems.isEmpty());
		SyncEngine.Result put = SharedSettings.join("Main", false, List.of(new SyncEngineTest.Fake().set("minecraft:fov", Value.number(90), Instant.now())), List.of());
		assertFalse(put.problems.isEmpty());
		untouched(f, before);
	}

	@Test
	void entryPointsCatchStackOverflowAndOutOfMemory() throws Exception {
		joined("Main");
		profileFile("Main", "{ format: 1, name: \"Main\" }");
		// a side that throws the Errors a hostile file could cause somewhere deeper: the sync is skipped and logged
		LocalSettings overflow = throwing(new StackOverflowError());
		LocalSettings oom = throwing(new OutOfMemoryError("made up"));
		SyncEngine.Result a = assertDoesNotThrow(() -> SharedSettings.sync(SyncEngine.Mode.FULL, List.of(overflow), "pull now"));
		assertEquals(List.of(SharedText.tr("cakeconfighub.log.error.tooDeep")), a.problems);
		SyncEngine.Result b = assertDoesNotThrow(() -> SharedSettings.sync(SyncEngine.Mode.PUSH_ONLY, List.of(oom), "exit"));
		assertEquals(List.of(SharedText.tr("cakeconfighub.log.error.tooBig")), b.problems);
		SyncEngine.Result c = assertDoesNotThrow(() -> SharedSettings.join("Main", true, List.of(overflow), List.of()));
		assertFalse(c.problems.isEmpty());
		assertTrue(log().contains(SharedText.tr("cakeconfighub.log.error.tooDeep")), log());
	}

	private static LocalSettings throwing(Error e) {
		return new LocalSettings() {
			@Override
			public List<Local> list() {
				throw e;
			}

			@Override
			public String apply(String id, Value value) {
				throw e;
			}

			@Override
			public Finish finish() {
				return Finish.OK;
			}
		};
	}

	// ---- fix 2: size caps ----

	@Test
	void oversizeFilesAreRefusedAndLeftOnDisk() throws Exception {
		joined("Big");
		String big = "{ format: 1, name: \"Big\" }\n//" + "x".repeat((int) Limits.PROFILE_BYTES);
		Path f = profileFile("Big", big);
		byte[] before = Files.readAllBytes(f);
		FolderStorage st = new FolderStorage(cake);
		ProfileException e = assertThrows(ProfileException.class, () -> st.read("Big"));
		assertInstanceOf(Limits.TooBig.class, e);
		assertThrows(ProfileException.class, () -> st.update("Big", p -> p.settings.clear()));
		assertThrows(ProfileException.class, () -> st.rename("Big", "Small"));
		SyncEngine.Result r = SharedSettings.sync(SyncEngine.Mode.FULL, List.of(new SyncEngineTest.Fake()), "pull now");
		assertTrue(r.problems.get(0).contains("1 MiB"), r.problems.toString());
		untouched(f, before);
		// the same text from another storage (CakeCloud hands text to Profile.read)
		assertThrows(ProfileException.class, () -> Profile.read(big, "Big.json5"));

		// import: refused, nothing made, the picked file stays
		Path pick = dir.resolve("download/huge.json5");
		Files.createDirectories(pick.getParent());
		Files.writeString(pick, big, StandardCharsets.UTF_8);
		List<String> profilesBefore = st.list();
		assertThrows(ProfileException.class, () -> SharedSettings.importProfile(pick));
		assertEquals(profilesBefore, st.list());
		assertEquals(big, Files.readString(pick, StandardCharsets.UTF_8));
		// a file just under the cap imports
		Path ok = dir.resolve("download/ok.json5");
		Files.writeString(ok, "{ format: 1, name: \"Fine\" }", StandardCharsets.UTF_8);
		assertEquals("Fine", SharedSettings.importProfile(ok));

		// device.json5: not read, never written over (the device id can't change)
		Path device = cake.resolve(DeviceFile.NAME);
		String devText = "{ format: 1, id: \"made-up-id\" }\n//" + "x".repeat((int) Limits.DEVICE_BYTES);
		Files.writeString(device, devText, StandardCharsets.UTF_8);
		DeviceFile d = new DeviceFile(cake);
		assertThrows(ProfileException.class, d::read);
		assertThrows(ProfileException.class, d::id);
		assertThrows(ProfileException.class, () -> d.setFavorite("Fine"));
		assertEquals(devText, Files.readString(device, StandardCharsets.UTF_8));

		// shared.json5: off, with the reason
		Path state = game.resolve("config/cakeconfighub/shared.json5");
		Files.writeString(state, "{ format: 1, enabled: true, profile: \"Big\" }\n//" + "x".repeat((int) Limits.STATE_BYTES), StandardCharsets.UTF_8);
		List<String> problems = new ArrayList<>();
		InstanceState s = InstanceState.read(state, problems);
		assertFalse(s.enabled);
		assertEquals(1, problems.size());
		assertTrue(problems.get(0).contains("2 MiB"), problems.toString());
	}

	@Test
	void aProfileWithTooManySettingsIsRefused() throws Exception {
		assertDoesNotThrow(() -> Profile.read(profileWith(Limits.SETTINGS), "Many.json5"));
		ProfileException e = assertThrows(ProfileException.class, () -> Profile.read(profileWith(Limits.SETTINGS + 1), "Many.json5"));
		assertTrue(e.getMessage().contains(String.valueOf(Limits.SETTINGS + 1)), e.getMessage());
		// device parts and unreadable entries count too
		String split = "{ format: 1, settings: { \"a:1\": { type: \"bool\", value: true } }, device: { d: { "
				+ entries(Limits.SETTINGS - 2, "b") + " }, e: { \"x:1\": { type: \"newer\", value: 1 } } } }";
		assertDoesNotThrow(() -> Profile.read(split, "Split.json5"));
		String over = split.replace("\"x:1\": { type: \"newer\", value: 1 }", "\"x:1\": { type: \"newer\", value: 1 }, \"x:2\": { type: \"newer\", value: 2 }");
		assertThrows(ProfileException.class, () -> Profile.read(over, "Split.json5"));
	}

	private static String entries(int n, String ns) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < n; i++) {
			sb.append('"').append(ns).append(':').append(i).append("\": { type: \"number\", value: ").append(i).append(" }, ");
		}
		return sb.toString();
	}

	private static String profileWith(int n) {
		return "{ format: 1, name: \"Many\", settings: { " + entries(n, "mod") + " } }";
	}

	@Test
	void valuesOverTheLengthCapsDontFitAndAreNeverApplied() throws Exception {
		FolderStorage st = new FolderStorage(cake);
		Profile p = new Profile("Main");
		Instant t = Instant.parse("2026-12-08T10:00:00Z");
		p.settings.put("mod:long", new Profile.Entry(Value.text("a".repeat(Limits.TEXT_CHARS + 1)), t, "Other PC"));
		p.settings.put("mod:fine", new Profile.Entry(Value.text("b".repeat(Limits.TEXT_CHARS)), t, "Other PC"));
		p.settings.put("minecraft:key.jump", new Profile.Entry(Value.key("key.keyboard." + "k".repeat(Limits.KEY_CHARS), List.of()), t, "Other PC"));
		st.create(p);
		InstanceState s = new InstanceState();
		s.enabled = true;
		s.profile = "Main";
		Instant old = Instant.parse("2026-12-01T10:00:00Z");
		SyncEngineTest.Fake here = new SyncEngineTest.Fake().set("mod:long", Value.text("x"), old).set("mod:fine", Value.text("y"), old)
				.set("minecraft:key.jump", Value.key("key.keyboard.space", List.of()), old);
		SyncEngine.Result r = SyncEngine.run(SyncEngine.Mode.JOIN_USE, st, s, List.of(here), Instant.now(), "Here");
		assertEquals(Value.text("x"), here.values.get("mod:long"), "a 257-character text isn't applied");
		assertEquals(Value.text("b".repeat(Limits.TEXT_CHARS)), here.values.get("mod:fine"), "256 characters fit");
		assertEquals(Value.key("key.keyboard.space", List.of()), here.values.get("minecraft:key.jump"), "a key name over 64 isn't applied");
		assertEquals(2, r.notFit.size(), r.notFit.toString());
		assertTrue(r.notFit.stream().allMatch(l -> l.contains("characters long")), r.notFit.toString());
		// the log line shows a cut value, not the whole text
		assertTrue(r.notFit.stream().allMatch(l -> l.length() < 400), r.notFit.toString());
		assertNull(Limits.valueProblem(Value.key("key.keyboard.g", List.of("control"))));
	}

	// ---- fix 3: free text ----

	private static ConfigMap.Read map(String options) {
		return ConfigMap.read(Json5.parse("{ mod: \"m\", file: \"config/m.json\", type: \"json\", options: [" + options + "] }", "m.json5"), "m.json5");
	}

	@Test
	void patternFieldAndTheDefaultRuleForStringOptions() {
		ConfigMap.Read ok = map("{ key: \"theme\", type: \"string\", pattern: \"[a-z]+:[a-z_/]+\" }, { key: \"free\", type: \"string\" }");
		assertEquals(List.of(), ok.problems());
		ConfigMap.Option theme = ok.map().option("theme");
		ConfigMap.Option free = ok.map().option("free");
		assertNotNull(theme.pattern);
		assertNull(free.pattern);
		// the pattern matches the whole value, in the hub (allows) and from a profile
		assertTrue(theme.allows("jade:dark"));
		assertFalse(theme.allows("jade:dark\nx"));
		assertFalse(theme.allows("xjade:dark!"));
		assertNull(Convert.fromShared(theme, Value.text("jade:dark")).why());
		assertNotNull(Convert.fromShared(theme, Value.text("Jade Dark")).why());
		// no pattern: the hub takes any text (the player types it), a profile only a plain word of 1-64 characters
		assertTrue(free.allows("any text at all"));
		assertNull(Convert.fromShared(free, Value.text("ease_out-2:x.y")).why());
		assertEquals("cakeconfighub.log.fit.pattern".isEmpty(), false);
		for (String bad : List.of("", "two words", "§cred", "a\nb", "\"quoted\"", "%s", "x".repeat(65), "{json}")) {
			assertNotNull(Convert.fromShared(free, Value.text(bad)).why(), "refused from a profile: " + bad);
		}
		assertNull(Convert.fromShared(free, Value.text("x".repeat(64))).why());
		// a pattern that doesn't compile: the whole map is refused
		ConfigMap.Read broken = map("{ key: \"a\", type: \"bool\" }, { key: \"theme\", type: \"string\", pattern: \"[unclosed\" }");
		assertNull(broken.map());
		assertTrue(broken.problems().stream().anyMatch(p -> p.contains("pattern") && p.contains("doesn't compile")), broken.problems().toString());
		ConfigMap.Read notText = map("{ key: \"theme\", type: \"string\", pattern: 5 }");
		assertNull(notText.map());
		// a pattern on another kind is a problem; the map still loads
		ConfigMap.Read onBool = map("{ key: \"a\", type: \"bool\", pattern: \"x\" }");
		assertNotNull(onBool.map());
		assertEquals(1, onBool.problems().size());
		assertNull(onBool.map().option("a").pattern);
	}

	@Test
	void vanillaLanguageAndSoundDevicePatterns() throws Exception {
		Path common = Path.of("").toAbsolutePath().getParent().resolve("1.20.4/common/src/main/resources/assets/cakeconfighub/configmaps/minecraft-shared.json5");
		ConfigMap m = ConfigMap.read(Json5.parse(Files.readString(common, StandardCharsets.UTF_8), "minecraft-shared.json5"), "minecraft-shared.json5").map();
		ConfigMap.Option lang = m.option("lang");
		for (String good : List.of("en_us", "zh_cn", "zh_tw", "lol_us", "enws", "esan", "tok", "qya_aa")) {
			assertNull(Convert.fromShared(lang, Value.text(good)).why(), good);
		}
		for (String bad : List.of("EN_US", "en_us\nfov:5", "../x", "en_us§c", "zh-cn", "a")) {
			assertNotNull(Convert.fromShared(lang, Value.text(bad)).why(), bad);
		}
		ConfigMap.Option sound = m.option("soundDevice");
		assertNull(Convert.fromShared(sound, Value.text("\"\"")).why());
		assertNull(Convert.fromShared(sound, Value.text("\"OpenAL Soft on Speakers (Made-up Audio)\"")).why());
		assertNotNull(Convert.fromShared(sound, Value.text("\"x\"\nlang:xx")).why());
		assertNotNull(Convert.fromShared(sound, Value.text("unquoted")).why());
	}

	// ---- fix 4: shown text ----

	@Test
	void formattingCodesAndControlCharactersAreStrippedWhereverNamesAreShown() throws Exception {
		assertEquals("Red Name", SafeText.display("§cRed §lName"));
		assertEquals("ab", SafeText.display("a\nb"));
		assertEquals("abc", SafeText.display("a\u202Eb\u2066c"));
		assertEquals("plain", SafeText.display("plain"));
		assertEquals("", SafeText.display((String) null));
		assertEquals("end", SafeText.display("end§"));
		assertEquals(SafeText.display("§4x\u0007y"), JoinOffer.display("§4x\u0007y"));
		// the sync log, status and summaries: arguments of every translated line
		assertEquals("problem: Fake line", SharedText.en("cakeconfighub.log.problem", "§cFake\u0000 line"));
		assertEquals("not joined: Main", SharedText.en("cakeconfighub.log.notJoined", "§aMa\nin"));
		// a line written to the log loses them too (one line per entry, no codes)
		SharedSettings.log("made up §cline\nsecond");
		assertTrue(log().contains("made up linesecond"), log());
		assertFalse(log().contains("§"));
		// a profile's "by" and values in the summary lines
		FolderStorage st = new FolderStorage(cake);
		Profile p = new Profile("§eMain");
		p.settings.put("mod:x", new Profile.Entry(Value.text("v"), Instant.parse("2026-12-08T10:00:00Z"), "§kEvil\nPC"));
		st.create(p);
		InstanceState s = new InstanceState();
		s.enabled = true;
		s.profile = "§eMain";
		SyncEngine.Result r = SyncEngine.run(SyncEngine.Mode.JOIN_USE, st, s, List.of(new SyncEngineTest.Fake().set("mod:x", Value.text("w"),
				Instant.parse("2026-12-01T10:00:00Z"))), Instant.now(), "Here");
		assertEquals(1, r.applied.size());
		assertFalse(r.applied.get(0).contains("§") || r.applied.get(0).contains("\n"), r.applied.get(0));
		assertFalse(r.summary().contains("§"), r.summary());
		// status shows the joined profile's name without codes
		joined("§eMain");
		SharedSettings.forget();
		assertTrue(SharedSettings.status().stream().noneMatch(l -> l.contains("§")), SharedSettings.status().toString());
		assertTrue(Arrays.stream(SharedSettings.status().toArray(String[]::new)).anyMatch(l -> l.contains("Main")));
	}
}
