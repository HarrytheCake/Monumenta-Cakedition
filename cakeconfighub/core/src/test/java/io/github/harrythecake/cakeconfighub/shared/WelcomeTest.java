package io.github.harrythecake.cakeconfighub.shared;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The welcome offer (M8): when it shows, per-PC state in device.json5, and that it never shows with the join offer. */
class WelcomeTest {
	@TempDir
	Path dir;
	private FolderStorage storage;
	private DeviceFile device;

	@BeforeEach
	void setUp() {
		JoinOffer.resetForTest();
		Welcome.resetForTest();
		JoinOffer.setAvailable(true);
		storage = new FolderStorage(dir.resolve("cake"));
		device = new DeviceFile(dir.resolve("pc"));
	}

	@AfterEach
	void tearDown() {
		JoinOffer.resetForTest();
		Welcome.resetForTest();
	}

	private Welcome.Info info(InstanceState s) {
		return Welcome.info(s, () -> storage, device);
	}

	@Test
	void showsOnlyWhenEveryConditionHolds() {
		assertTrue(Welcome.shows(true, false, 0, null, false, false, true));
		assertFalse(Welcome.shows(false, false, 0, null, false, false, true), "no client commands");
		assertFalse(Welcome.shows(true, true, 0, null, false, false, true), "this instance joined a profile");
		assertFalse(Welcome.shows(true, false, 1, null, false, false, true), "profiles exist: the join offer's turn");
		assertFalse(Welcome.shows(true, false, 0, Welcome.DONE, false, false, true), "done on this PC");
		assertFalse(Welcome.shows(true, false, 0, Welcome.OFF, false, false, true), "off on this PC");
		assertFalse(Welcome.shows(true, false, 0, null, true, false, true), "held by another mod (CakeUpdater's setup screen)");
		assertFalse(Welcome.shows(true, false, 0, null, false, true, true), "Set up later this start");
		assertFalse(Welcome.shows(true, false, 0, null, false, false, false), "the storage can't be read");
	}

	@Test
	void aNewPcGetsItAndCheckingWritesNothing() {
		Welcome.Info i = info(new InstanceState());
		assertTrue(i.wouldShow());
		assertEquals(0, i.profileCount());
		assertNull(i.state());
		assertNull(i.problem());
		assertFalse(Welcome.shouldMarkDone(i));
		assertFalse(Files.exists(dir.resolve("cake")), "reading made nothing");
		assertFalse(Files.exists(dir.resolve("pc")), "reading made no device file");
	}

	@Test
	void neverTogetherWithTheJoinOffer() throws Exception {
		InstanceState s = new InstanceState();
		assertTrue(info(s).wouldShow());
		assertFalse(JoinOffer.info(s, () -> storage, device).wouldShow());
		storage.create(new Profile("Main"));
		assertFalse(info(s).wouldShow());
		assertTrue(JoinOffer.info(s, () -> storage, device).wouldShow());
	}

	@Test
	void profilesMarkItDoneSoDeletingTheLastDoesNotBringItBack() throws Exception {
		storage.create(new Profile("Main"));
		Welcome.Info i = info(new InstanceState());
		assertTrue(Welcome.shouldMarkDone(i));
		device.setWelcome(Welcome.DONE);
		storage.delete("Main");
		Welcome.Info after = info(new InstanceState());
		assertEquals(0, after.profileCount());
		assertEquals(Welcome.DONE, after.state());
		assertFalse(after.wouldShow());
		assertFalse(Welcome.shouldMarkDone(after), "already done: no second write");
	}

	@Test
	void aJoinedInstanceMarksItDoneToo() throws Exception {
		storage.create(new Profile("Main"));
		InstanceState s = new InstanceState();
		s.profile = "main";
		s.joinedAs = "use";
		s.enabled = true;
		Welcome.Info i = info(s);
		assertFalse(i.wouldShow());
		assertTrue(i.instanceJoined(), "the profile is there (case ignored)");
		assertTrue(Welcome.shouldMarkDone(i));
	}

	@Test
	void anInstanceJoinedToAMissingProfileStillGetsTheWelcome() {
		// a copied instance (or a moved shared folder): its state names "Main", the storage has no profile at all
		InstanceState s = new InstanceState();
		s.profile = "Main";
		s.joinedAs = "use";
		s.enabled = true;
		Welcome.Info i = info(s);
		assertFalse(i.instanceJoined(), "a missing profile isn't a join here");
		assertTrue(i.wouldShow(), "the welcome shows");
		assertFalse(Welcome.shouldMarkDone(i), "and is never marked done for it");
		assertFalse(Files.exists(dir.resolve("pc")), "nothing written");

		InstanceState turnedOff = new InstanceState();
		turnedOff.profile = "Main";
		turnedOff.joinedAs = "use";
		assertTrue(info(turnedOff).wouldShow(), "also after Turn off (joinedAs kept)");

		InstanceState noName = new InstanceState();
		noName.joinedAs = "use";
		assertTrue(info(noName).wouldShow(), "a joined state without a profile name");
	}

	@Test
	void aMissingProfileBesideOthersIsTheJoinOffersTurn() throws Exception {
		storage.create(new Profile("Tech packs"));
		InstanceState s = new InstanceState();
		s.profile = "Main";
		s.joinedAs = "use";
		Welcome.Info i = info(s);
		assertFalse(i.wouldShow(), "profiles exist: no welcome");
		assertTrue(Welcome.shouldMarkDone(i), "profiles on this PC: done, as before");
	}

	@Test
	void laterHidesItForThisStartOnly() {
		Welcome.later();
		Welcome.Info i = info(new InstanceState());
		assertFalse(i.wouldShow());
		assertTrue(i.later());
		assertNull(i.state(), "nothing stored: it asks again next start");
		Welcome.resetForTest();
		assertTrue(info(new InstanceState()).wouldShow());
	}

	@Test
	void heldWithTheJoinOffersHold() {
		JoinOffer.hold();
		Welcome.Info i = info(new InstanceState());
		assertFalse(i.wouldShow());
		assertTrue(i.held());
	}

	@Test
	void offAndOnAgainKeepTheIdAndFavorite() throws Exception {
		device.setFavorite("Main");
		String id = device.id();
		device.setWelcome(Welcome.OFF);
		assertEquals(Welcome.OFF, device.welcome());
		assertFalse(info(new InstanceState()).wouldShow());
		assertEquals(id, device.id());
		assertEquals("Main", device.favorite());
		device.setWelcome(null);
		assertNull(device.welcome());
		assertEquals(id, device.id());
		assertEquals("Main", device.favorite());
		assertTrue(info(new InstanceState()).wouldShow());
		assertFalse(Files.readString(device.file()).contains("welcome:"), "removed, not written as null");
	}

	@Test
	void theFavoriteKeepsTheWelcomeState() throws Exception {
		device.setWelcome(Welcome.DONE);
		device.setFavorite("Other");
		assertEquals(Welcome.DONE, device.welcome());
		device.setFavorite(null);
		assertEquals(Welcome.DONE, device.welcome());
	}

	@Test
	void writesOnlyWhenItChanges() throws Exception {
		device.setWelcome(Welcome.DONE);
		long before = Files.getLastModifiedTime(device.file()).toMillis();
		Files.setLastModifiedTime(device.file(), java.nio.file.attribute.FileTime.fromMillis(before - 10_000));
		device.setWelcome(Welcome.DONE);
		assertEquals(before - 10_000, Files.getLastModifiedTime(device.file()).toMillis());
	}

	@Test
	void anUnreadableStorageMeansNoWelcome() {
		Welcome.Info i = Welcome.info(new InstanceState(), () -> {
			throw new ProfileException("the cloud mod is missing");
		}, device);
		assertFalse(i.wouldShow());
		assertNotNull(i.problem());
		assertFalse(Welcome.shouldMarkDone(i), "a broken storage isn't a reason to stop offering");
	}

	@Test
	void anUnreadableDeviceFileReadsAsNoState() throws Exception {
		Files.createDirectories(dir.resolve("pc"));
		Files.writeString(device.file(), "{ not json");
		assertNull(device.welcome());
	}
}
