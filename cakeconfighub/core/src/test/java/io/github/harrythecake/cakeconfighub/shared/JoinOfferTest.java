package io.github.harrythecake.cakeconfighub.shared;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The join offer: when it shows, which profile is the favorite, the commands behind its buttons. */
class JoinOfferTest {
	@TempDir
	Path dir;
	private FolderStorage storage;
	private DeviceFile device;

	@BeforeEach
	void setUp() {
		JoinOffer.resetForTest();
		JoinOffer.setAvailable(true);
		storage = new FolderStorage(dir.resolve("cake"));
		device = new DeviceFile(dir.resolve("cake"));
	}

	@AfterEach
	void tearDown() {
		JoinOffer.resetForTest();
	}

	private JoinOffer.Info info(InstanceState s) {
		return JoinOffer.info(s, () -> storage, device);
	}

	private static Profile withEntry(String name, String at) {
		Profile p = new Profile(name);
		p.put("minecraft:fov", new Profile.Entry(Value.number(80), Instant.parse(at), "Pack A (Fabric 1.20.4)"), "", false);
		return p;
	}

	@Test
	void showsOnlyWhenEveryConditionHolds() {
		assertTrue(JoinOffer.shows(true, false, 1, false, false));
		assertFalse(JoinOffer.shows(false, false, 1, false, false), "no client commands: a click would reach the server");
		assertFalse(JoinOffer.shows(true, true, 1, false, false), "this instance joined");
		assertFalse(JoinOffer.shows(true, false, 0, false, false), "no profiles");
		assertFalse(JoinOffer.shows(true, false, 1, true, false), "turned off here");
		assertFalse(JoinOffer.shows(true, false, 1, false, true), "held by another mod");
	}

	@Test
	void noProfilesNoOffer() {
		JoinOffer.Info i = info(new InstanceState());
		assertFalse(i.wouldShow());
		assertEquals(0, i.profileCount());
		assertNull(i.favorite());
		assertNull(i.problem());
		assertFalse(Files.exists(dir.resolve("cake")), "reading made nothing");
	}

	@Test
	void aFreshInstanceWithAProfileGetsTheOffer() throws Exception {
		storage.create(new Profile("Main"));
		JoinOffer.Info i = info(new InstanceState());
		assertTrue(i.wouldShow());
		assertEquals("Main", i.favorite(), "the only profile");
		assertEquals(1, i.profileCount());
		assertFalse(i.offerOff());
		assertFalse(i.instanceJoined());
		assertFalse(i.held());
		assertFalse(Files.exists(dir.resolve("cake/device.json5")), "reading the favorite made no device file");
	}

	@Test
	void eachConditionHidesIt() throws Exception {
		storage.create(new Profile("Main"));
		InstanceState joined = new InstanceState();
		joined.enabled = true;
		joined.profile = "Main";
		joined.joinedAs = "use";
		assertFalse(info(joined).wouldShow());
		assertTrue(info(joined).instanceJoined());

		InstanceState turnedOffLater = new InstanceState();
		turnedOffLater.joinedAs = "put";  // joined once, then Turn off / Restore
		assertFalse(info(turnedOffLater).wouldShow(), "a player who used a profile here isn't offered one again");

		InstanceState off = new InstanceState();
		off.joinOffer = false;
		JoinOffer.Info i = info(off);
		assertFalse(i.wouldShow());
		assertTrue(i.offerOff());

		JoinOffer.setAvailable(false);
		assertFalse(info(new InstanceState()).wouldShow(), "no client commands");
		JoinOffer.setAvailable(true);

		JoinOffer.hold();
		i = info(new InstanceState());
		assertFalse(i.wouldShow());
		assertTrue(i.held());
	}

	@Test
	void aStorageThatCantBeReadIsNoOffer() {
		JoinOffer.Info i = JoinOffer.info(new InstanceState(), () -> {
			throw new ProfileException("the storage \"cloud\" isn't installed");
		}, device);
		assertFalse(i.wouldShow());
		assertEquals(0, i.profileCount());
		assertTrue(i.problem().contains("isn't installed"));
	}

	@Test
	void offerOffIsKeptInTheInstanceState() throws Exception {
		Path f = dir.resolve("config/cakeconfighub/shared.json5");
		InstanceState s = new InstanceState();
		assertTrue(s.joinOffer, "on by default");
		s.write(f);
		assertFalse(Files.readString(f).contains("joinOffer"), "written only when off");
		s.joinOffer = false;
		s.write(f);
		List<String> problems = new ArrayList<>();
		InstanceState back = InstanceState.read(f, problems);
		assertEquals(List.of(), problems);
		assertFalse(back.joinOffer);
		assertEquals(s.text(), back.text());
		storage.create(new Profile("Main"));
		assertFalse(info(back).wouldShow(), "stays off after a restart");
		back.joinOffer = true;
		back.write(f);
		assertTrue(info(InstanceState.read(f, problems)).wouldShow(), "on again");
		// a state file from before the join offer: the offer is on
		Files.writeString(f, "{ format: 1, enabled: false, profile: \"\", pins: [], synced: {} }");
		assertTrue(InstanceState.read(f, problems).joinOffer);
	}

	@Test
	void favoriteStoredFallbackAndOnlyProfile() {
		Map<String, Instant> times = Map.of("Combat", Instant.parse("2026-12-01T10:00:00Z"), "Tech packs", Instant.parse("2026-12-05T10:00:00Z"));
		List<String> two = List.of("Combat", "Tech packs");
		assertEquals("Combat", JoinOffer.pickFavorite("combat", two, times::get), "the stored one, the storage's spelling");
		assertEquals("Tech packs", JoinOffer.pickFavorite("Deleted", two, times::get), "stored one gone: most recently changed");
		assertEquals("Tech packs", JoinOffer.pickFavorite(null, two, times::get), "none stored: most recently changed");
		assertNull(JoinOffer.pickFavorite(null, two, n -> null), "no times: can't tell");
		assertEquals("Combat", JoinOffer.pickFavorite(null, List.of("Combat", "Empty"), n -> n.equals("Combat") ? Instant.EPOCH : null));
		assertEquals("Only", JoinOffer.pickFavorite("Deleted", List.of("Only"), n -> null), "exactly one profile: that one");
		assertNull(JoinOffer.pickFavorite("Main", List.of(), n -> null));
		assertEquals("Combat", JoinOffer.pickFavorite(null, two, n -> {
			if (n.equals("Tech packs")) {
				throw new IllegalStateException("unreadable");
			}
			return Instant.EPOCH;
		}), "an unreadable profile has no time");
	}

	@Test
	void infoUsesTheDeviceFileThenTheNewestProfile() throws Exception {
		storage.create(withEntry("Combat", "2026-12-01T10:00:00Z"));
		storage.create(withEntry("Tech packs", "2026-12-05T10:00:00Z"));
		assertEquals("Tech packs", info(new InstanceState()).favorite(), "nothing stored: most recently changed");
		device.setFavorite("Combat");
		assertEquals("Combat", info(new InstanceState()).favorite());
		storage.delete("Combat");
		storage.create(new Profile("Empty"));
		assertEquals("Tech packs", info(new InstanceState()).favorite(), "the stored favorite was deleted");
		assertEquals(2, info(new InstanceState()).profileCount());
	}

	@Test
	void lastChangedLooksAtEveryDevicePart() {
		Profile p = withEntry("Main", "2026-12-01T10:00:00Z");
		assertEquals(Instant.parse("2026-12-01T10:00:00Z"), p.lastChanged());
		p.put("minecraft:renderDistance", new Profile.Entry(Value.number(12), Instant.parse("2026-12-03T10:00:00Z"), "PC B"), "other-device", true);
		assertEquals(Instant.parse("2026-12-03T10:00:00Z"), p.lastChanged());
		assertNull(new Profile("Empty").lastChanged());
	}

	@Test
	void renameMovesTheFavorite() throws Exception {
		storage.create(new Profile("Old name"));
		device.setFavorite("Old name");
		String id = device.id();
		storage.rename("Old name", "Neuer Name 新的");
		assertTrue(device.followRename("old NAME", "Neuer Name 新的"));
		assertEquals("Neuer Name 新的", device.favorite());
		assertEquals(id, device.id(), "the device id stays");
		assertFalse(device.followRename("Something else", "Other"), "another profile's rename leaves it");
		assertEquals("Neuer Name 新的", device.favorite());
		assertEquals("Neuer Name 新的", info(new InstanceState()).favorite());
	}

	@Test
	void commandsCarryNamesWithSpacesAndAnyLetters() {
		assertEquals("/cakeconfighub use \"Main\"", JoinOffer.useCommand("Main"));
		assertEquals("/cakeconfighub use \"Tech packs 科技 ÄÖ\"", JoinOffer.useCommand("Tech packs 科技 ÄÖ"));
		assertNull(JoinOffer.useCommand("Bad§name"), "Minecraft strips § from click commands");
		assertNull(JoinOffer.useCommand(null));
		assertEquals("Tech packs 科技 ÄÖ", JoinOffer.profileArgument("\"Tech packs 科技 ÄÖ\""));
		assertEquals("Tech packs 科技 ÄÖ", JoinOffer.profileArgument("  Tech packs 科技 ÄÖ "), "unquoted: the rest of the line");
		assertEquals("Main", JoinOffer.profileArgument("Main"));
		assertEquals("", JoinOffer.profileArgument("\"\""));
		assertEquals("\"half", JoinOffer.profileArgument("\"half"), "one quote alone stays (no profile has it)");
		// untrusted names: Brigadier-quoted, so nothing in the name ends the argument or adds another command
		String odd = "Raid; /op 测试 \"x\" \\y";
		assertEquals("/cakeconfighub use \"Raid; /op 测试 \\\"x\\\" \\\\y\"", JoinOffer.useCommand(odd));
		assertEquals(odd, JoinOffer.profileArgument(JoinOffer.useCommand(odd).substring("/cakeconfighub use ".length())));
		assertEquals("Tech; packs 科技", JoinOffer.profileArgument(JoinOffer.quote("Tech; packs 科技")));
		assertEquals("\"a\" b\"", JoinOffer.profileArgument("\"a\" b\""), "a quoted part followed by more: as typed");
		// shown in chat as a literal without formatting codes
		assertEquals("Red name", JoinOffer.display("§cRed §lname"));
		assertEquals("ab", JoinOffer.display("a\nb"));
		assertEquals("", JoinOffer.display(null));
		// the button's argument gives back the name it was made from
		String name = "Mein Profil 第二";
		String cmd = JoinOffer.useCommand(name);
		assertEquals(name, JoinOffer.profileArgument(cmd.substring("/cakeconfighub use ".length())));
		assertEquals("Tech packs", JoinOffer.findProfile("tech PACKS", List.of("Main", "Tech packs")));
		assertEquals("main", JoinOffer.findProfile("main", List.of("Main", "main")), "an exact match first");
		assertNull(JoinOffer.findProfile("Combat", List.of("Main")));
		assertEquals("/cakeconfighub shared", JoinOffer.CHOOSE_COMMAND);
		assertEquals("/cakeconfighub offer off", JoinOffer.OFF_COMMAND);
	}

	@Test
	void aFavoriteAChatClickCantCarryDropsTheUseButton() throws Exception {
		storage.create(new Profile("Odd§name"));
		JoinOffer.Info i = info(new InstanceState());
		assertTrue(i.wouldShow(), "the other two buttons still show");
		assertNull(i.favorite());
		assertNotNull(JoinOffer.useCommand("Odd name"));
	}
}
