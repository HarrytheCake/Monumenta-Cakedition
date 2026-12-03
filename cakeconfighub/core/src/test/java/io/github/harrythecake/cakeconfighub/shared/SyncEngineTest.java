package io.github.harrythecake.cakeconfighub.shared;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sync rule (Q5, Q7, Q15, Q16) between made-up instances and one profile. */
class SyncEngineTest {
	@TempDir
	Path cake;
	FolderStorage storage;
	static final Instant T0 = Instant.parse("2026-12-02T09:00:00Z");

	/** A made-up instance's settings: a value and its change time each. */
	static final class Fake implements LocalSettings {
		final Map<String, Value> values = new LinkedHashMap<>();
		final Map<String, Instant> times = new LinkedHashMap<>();
		final Map<String, Group> groups = new LinkedHashMap<>();
		final Map<String, Boolean> device = new LinkedHashMap<>();
		/** id, value → why it doesn't fit (null = fits). */
		BiFunction<String, Value, String> fits = (id, v) -> null;
		int finishes;

		Fake set(String id, Value v, Instant at) {
			values.put(id, v);
			times.put(id, at);
			groups.putIfAbsent(id, id.startsWith("minecraft:key.") ? Group.KEYS : id.startsWith("minecraft:") ? Group.VANILLA : Group.MODS);
			return this;
		}

		Fake device(String id) {
			device.put(id, true);
			return this;
		}

		@Override
		public List<Local> list() {
			List<Local> out = new ArrayList<>();
			values.forEach((id, v) -> out.add(new Local(id, groups.get(id), v, times.get(id), device.getOrDefault(id, false), id)));
			return out;
		}

		@Override
		public String apply(String id, Value v) {
			String why = fits.apply(id, v);
			if (why == null) {
				values.put(id, v);
			}
			return why;
		}

		@Override
		public Finish finish() {
			finishes++;
			return Finish.OK;
		}
	}

	InstanceState state(String profile) {
		InstanceState s = new InstanceState();
		s.enabled = true;
		s.profile = profile;
		return s;
	}

	SyncEngine.Result run(SyncEngine.Mode mode, InstanceState s, Fake f, Instant now, String by) {
		return SyncEngine.run(mode, storage, s, List.of(f), now, by);
	}

	@BeforeEach
	void profile() throws Exception {
		storage = new FolderStorage(cake);
		storage.create(new Profile("Main"));
	}

	@Test
	void aChangeInOneInstanceReachesTheOther() throws Exception {
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0).set("minecraft:key.jump", Value.key("key.keyboard.space", List.of()), T0);
		Fake b = new Fake().set("minecraft:fov", Value.number(90), T0.minusSeconds(60)).set("minecraft:key.jump", Value.key("key.keyboard.space", List.of()), T0);
		InstanceState sa = state("Main"), sb = state("Main");
		SyncEngine.Result r = run(SyncEngine.Mode.JOIN_PUT, sa, a, T0.plusSeconds(10), "Pack A");
		assertEquals(2, r.pushed.size());
		r = run(SyncEngine.Mode.JOIN_USE, sb, b, T0.plusSeconds(20), "Pack B");
		assertEquals(1, r.applied.size(), r.applied.toString());
		assertTrue(b.values.get("minecraft:fov").same(Value.number(70)));
		// A changes its jump key; at A's exit it goes in, at B's next start it arrives
		a.set("minecraft:key.jump", Value.key("key.keyboard.g", List.of()), T0.plusSeconds(100));
		r = run(SyncEngine.Mode.PUSH_ONLY, sa, a, T0.plusSeconds(110), "Pack A");
		assertEquals(List.of("minecraft:key.jump: key.keyboard.g"), r.pushed);
		r = run(SyncEngine.Mode.FULL, sb, b, T0.plusSeconds(200), "Pack B");
		assertEquals(1, r.applied.size());
		assertTrue(b.values.get("minecraft:key.jump").same(Value.key("key.keyboard.g", List.of())));
		// nothing left to do on either side
		assertTrue(run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(300), "Pack A").summary().startsWith("nothing"));
		assertTrue(run(SyncEngine.Mode.FULL, sb, b, T0.plusSeconds(300), "Pack B").summary().startsWith("nothing"));
		assertEquals("Pack A", storage.read("Main").settings.get("minecraft:key.jump").by());
	}

	@Test
	void newestChangeWinsWhenBothChanged() throws Exception {
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0);
		Fake b = new Fake().set("minecraft:fov", Value.number(70), T0);
		InstanceState sa = state("Main"), sb = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sa, a, T0.plusSeconds(1), "Pack A");
		run(SyncEngine.Mode.JOIN_USE, sb, b, T0.plusSeconds(2), "Pack B");
		a.set("minecraft:fov", Value.number(80), T0.plusSeconds(100));
		b.set("minecraft:fov", Value.number(100), T0.plusSeconds(200));  // B changed it later
		run(SyncEngine.Mode.PUSH_ONLY, sa, a, T0.plusSeconds(300), "Pack A");
		SyncEngine.Result r = run(SyncEngine.Mode.FULL, sb, b, T0.plusSeconds(400), "Pack B");
		assertEquals(1, r.pushed.size(), "B's later change goes in");
		r = run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(500), "Pack A");
		assertTrue(a.values.get("minecraft:fov").same(Value.number(100)), r.applied.toString());

		// the other way round: the profile's change is newer than this instance's
		b.set("minecraft:fov", Value.number(60), T0.plusSeconds(600));
		run(SyncEngine.Mode.PUSH_ONLY, sb, b, T0.plusSeconds(600), "Pack B");
		a.set("minecraft:fov", Value.number(75), T0.plusSeconds(550));  // changed in A before B's change, synced after
		run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(700), "Pack A");
		assertTrue(a.values.get("minecraft:fov").same(Value.number(60)), "the newer profile value is applied");
	}

	@Test
	void anOlderChangeHereYieldsToANewerProfileValue() throws Exception {
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0);
		InstanceState sa = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sa, a, T0.plusSeconds(1), "Pack A");
		a.set("minecraft:fov", Value.number(85), T0.plusSeconds(50));
		storage.update("Main", p -> p.put("minecraft:fov", new Profile.Entry(Value.number(99), T0.plusSeconds(60), "Pack C"), "x", false));
		SyncEngine.Result r = run(SyncEngine.Mode.PUSH_ONLY, sa, a, T0.plusSeconds(70), "Pack A");
		assertTrue(r.pushed.isEmpty());
		r = run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(80), "Pack A");
		assertTrue(a.values.get("minecraft:fov").same(Value.number(99)), r.summary());
	}

	/** Another game writes a newer value between this sync's read and its write: the merge under the lock keeps it. */
	@Test
	void aPutThatLostToAConcurrentWriteIsLoggedAndTheWinnerArrivesNextTime() throws Exception {
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0);
		InstanceState sa = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sa, a, T0.plusSeconds(1), "Pack A");
		a.set("minecraft:fov", Value.number(85), T0.plusSeconds(50));
		Storage racing = new Storage() {
			public String describe() {
				return storage.describe();
			}

			public List<String> list() throws ProfileException {
				return storage.list();
			}

			public Profile read(String name) throws ProfileException {
				Profile before = storage.read(name);
				storage.update(name, p -> p.put("minecraft:fov", new Profile.Entry(Value.number(99), T0.plusSeconds(60), "Pack C"), "x", false));
				return before;
			}

			public Profile update(String name, java.util.function.Consumer<Profile> change) throws ProfileException {
				return storage.update(name, change);
			}

			public void create(Profile profile) throws ProfileException {
				storage.create(profile);
			}

			public void rename(String from, String to) throws ProfileException {
				storage.rename(from, to);
			}

			public void delete(String name) throws ProfileException {
				storage.delete(name);
			}

			public String deviceId() throws ProfileException {
				return storage.deviceId();
			}
		};
		SyncEngine.Result r = SyncEngine.run(SyncEngine.Mode.PUSH_ONLY, racing, sa, List.of(a), T0.plusSeconds(70), "Pack A");
		assertEquals(1, r.lost.size(), r.summary());
		assertTrue(r.lost.get(0).contains("Pack C"));
		assertTrue(storage.read("Main").settings.get("minecraft:fov").value().same(Value.number(99)));
		r = run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(80), "Pack A");
		assertTrue(a.values.get("minecraft:fov").same(Value.number(99)), r.summary());
	}

	@Test
	void pinsAndSwitchedOffGroupsAreLeftAlone() throws Exception {
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0).set("minecraft:key.jump", Value.key("key.keyboard.space", List.of()), T0)
				.set("zoomify:initialZoom", Value.number(4), T0);
		InstanceState sa = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sa, a, T0.plusSeconds(1), "Pack A");
		storage.update("Main", p -> {
			p.put("minecraft:fov", new Profile.Entry(Value.number(110), T0.plusSeconds(10), "Pack B"), "x", false);
			p.put("zoomify:initialZoom", new Profile.Entry(Value.number(8), T0.plusSeconds(10), "Pack B"), "x", false);
			p.groups.put(Group.MODS, false);
		});
		sa.pins.add("minecraft:fov");
		a.set("minecraft:key.jump", Value.key("key.keyboard.g", List.of()), T0.plusSeconds(20));
		sa.pins.add("minecraft:key.jump");
		SyncEngine.Result r = run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(30), "Pack A");
		assertTrue(r.applied.isEmpty() && r.pushed.isEmpty(), r.summary());
		assertTrue(a.values.get("minecraft:fov").same(Value.number(70)));
		assertTrue(a.values.get("zoomify:initialZoom").same(Value.number(4)));
		assertTrue(storage.read("Main").settings.get("minecraft:key.jump").value().same(Value.key("key.keyboard.space", List.of())));
		// unpinning: the profile's newer fov arrives
		sa.pins.remove("minecraft:fov");
		run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(40), "Pack A");
		assertTrue(a.values.get("minecraft:fov").same(Value.number(110)));
	}

	@Test
	void aValueThatDoesNotFitStaysOutAndIsNotRetried() throws Exception {
		Fake a = new Fake().set("somemod:mode", Value.text("FAST"), T0);
		InstanceState sa = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sa, a, T0.plusSeconds(1), "Pack A");
		storage.update("Main", p -> p.put("somemod:mode", new Profile.Entry(Value.text("ULTRA"), T0.plusSeconds(10), "Pack B"), "x", false));
		a.fits = (id, v) -> v.asText().equals("ULTRA") ? "\"ULTRA\" isn't one of this version's choices" : null;
		SyncEngine.Result r = run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(20), "Pack A");
		assertEquals(1, r.notFit.size());
		assertTrue(r.notFit.get(0).contains("isn't one of this version's choices"));
		assertTrue(a.values.get("somemod:mode").same(Value.text("FAST")), "kept its own");
		assertTrue(storage.read("Main").settings.get("somemod:mode").value().same(Value.text("ULTRA")), "the profile keeps its value");
		r = run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(30), "Pack A");
		assertTrue(r.notFit.isEmpty() && r.pushed.isEmpty(), "not tried again, and not pushed over: " + r.summary());
		// a later change here does go in
		a.set("somemod:mode", Value.text("FANCY"), T0.plusSeconds(40));
		r = run(SyncEngine.Mode.FULL, sa, a, T0.plusSeconds(50), "Pack A");
		assertEquals(1, r.pushed.size());
	}

	@Test
	void deviceOnlySettingsStayPerDevice() throws Exception {
		Fake pc1 = new Fake().set("minecraft:renderDistance", Value.number(16), T0).device("minecraft:renderDistance")
				.set("minecraft:fov", Value.number(70), T0);
		InstanceState s1 = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, s1, pc1, T0.plusSeconds(1), "Pack A");
		Profile p = storage.read("Main");
		assertNull(p.settings.get("minecraft:renderDistance"));
		String dev = storage.deviceId();
		assertTrue(p.device.get(dev).get("minecraft:renderDistance").value().same(Value.number(16)));

		// a second PC (another Cake folder's device id, same profile copied over)
		FolderStorage other = new FolderStorage(cake.resolve("pc2"));
		other.create(p);
		Fake pc2 = new Fake().set("minecraft:renderDistance", Value.number(8), T0).device("minecraft:renderDistance")
				.set("minecraft:fov", Value.number(90), T0);
		InstanceState s2 = state("Main");
		SyncEngine.run(SyncEngine.Mode.JOIN_USE, other, s2, List.of(pc2), T0.plusSeconds(5), "Laptop pack");
		assertTrue(pc2.values.get("minecraft:renderDistance").same(Value.number(8)), "the other PC keeps its own");
		assertTrue(pc2.values.get("minecraft:fov").same(Value.number(70)));
		assertEquals(2, other.read("Main").device.size());

		// a mark by hand makes fov device-only too
		storage.update("Main", q -> q.deviceOnly.put("minecraft:fov", true));
		pc1.set("minecraft:fov", Value.number(100), T0.plusSeconds(60));
		run(SyncEngine.Mode.FULL, s1, pc1, T0.plusSeconds(70), "Pack A");
		Profile q = storage.read("Main");
		assertTrue(q.settings.get("minecraft:fov").value().same(Value.number(70)), "the shared fov is untouched");
		assertTrue(q.device.get(dev).get("minecraft:fov").value().same(Value.number(100)));
	}

	@Test
	void joinUseAppliesEverythingAndJoinPutOverridesNewerValues() throws Exception {
		storage.update("Main", p -> p.put("minecraft:fov", new Profile.Entry(Value.number(50), T0.plusSeconds(1000), "Pack B"), "x", false));
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0.plusSeconds(2000)).set("minecraft:gamma", Value.number(0.5), T0);
		InstanceState sa = state("Main");
		SyncEngine.Result r = run(SyncEngine.Mode.JOIN_USE, sa, a, T0.plusSeconds(3000), "Pack A");
		assertTrue(a.values.get("minecraft:fov").same(Value.number(50)), "use = the profile's, even if this one is newer");
		assertEquals(List.of("minecraft:gamma: 0.5"), r.pushed, "settings the profile lacks go in");
		Fake c = new Fake().set("minecraft:fov", Value.number(30), T0);
		run(SyncEngine.Mode.JOIN_PUT, state("Main"), c, T0.plusSeconds(4000), "Pack C");
		assertTrue(storage.read("Main").settings.get("minecraft:fov").value().same(Value.number(30)), "put = this instance's, as of now");
	}

	@Test
	void exitNeverApplies() throws Exception {
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0);
		InstanceState sa = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sa, a, T0.plusSeconds(1), "Pack A");
		storage.update("Main", p -> p.put("minecraft:fov", new Profile.Entry(Value.number(99), T0.plusSeconds(10), "Pack B"), "x", false));
		SyncEngine.Result r = run(SyncEngine.Mode.PUSH_ONLY, sa, a, T0.plusSeconds(20), "Pack A");
		assertTrue(r.applied.isEmpty() && r.pushed.isEmpty());
		assertTrue(a.values.get("minecraft:fov").same(Value.number(70)));
	}

	@Test
	void unknownIdsStayInTheProfile() throws Exception {
		storage.update("Main", p -> p.put("jei:someKey", new Profile.Entry(Value.bool(true), T0, "Tech pack"), "x", false));
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0);
		run(SyncEngine.Mode.JOIN_USE, state("Main"), a, T0.plusSeconds(1), "Pack A");
		assertTrue(storage.read("Main").settings.containsKey("jei:someKey"));
		assertEquals(1, a.values.size());
	}

	/**
	 * CakeCloud's two-PC test (2026-12-03): GUI scale 3 from the profile, clamped to 2 by the game in a small window,
	 * was put back as this instance's change and overwrote 3 for everyone. A value the game changed is held instead.
	 */
	@Test
	void aValueTheGameChangedOnApplyIsHeldNotPutIn() throws Exception {
		Fake big = new Fake().set("minecraft:guiScale", Value.number(3), T0);
		Fake small = new Fake().set("minecraft:guiScale", Value.number(2), T0.minusSeconds(60));
		InstanceState sb = state("Main"), ss = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sb, big, T0.plusSeconds(1), "Big window");
		// the small window's start run applies 3; the game reads it and clamps it to 2 (seen after it saved options.txt)
		SyncEngine.Result r = run(SyncEngine.Mode.JOIN_USE, ss, small, T0.plusSeconds(2), "Small window");
		assertEquals(List.of("minecraft:guiScale"), r.appliedIds);
		small.set("minecraft:guiScale", Value.number(2), T0.plusSeconds(3));
		SyncEngine.noteHeld(ss, List.of(small), r.appliedIds, r);
		assertEquals(1, r.held.size(), r.held.toString());
		assertTrue(ss.synced.get("minecraft:guiScale").held().same(Value.number(2)));
		// Pull now and the exit put nothing in: the profile keeps 3
		assertTrue(run(SyncEngine.Mode.FULL, ss, small, T0.plusSeconds(10), "Small window").pushed.isEmpty());
		assertTrue(run(SyncEngine.Mode.PUSH_ONLY, ss, small, T0.plusSeconds(20), "Small window").pushed.isEmpty());
		assertTrue(storage.read("Main").settings.get("minecraft:guiScale").value().same(Value.number(3)));
		assertEquals("Big window", storage.read("Main").settings.get("minecraft:guiScale").by());
		// the next start tries 3 again (a bigger window may take it); the held mark goes with the new apply
		r = run(SyncEngine.Mode.START, ss, small, T0.plusSeconds(100), "Small window");
		assertEquals(List.of("minecraft:guiScale"), r.appliedIds);
		assertTrue(small.values.get("minecraft:guiScale").same(Value.number(3)));
		assertNull(ss.synced.get("minecraft:guiScale").held());
		// a real change of the player's here (4) still goes in
		SyncEngine.noteHeld(ss, List.of(small), r.appliedIds, r);  // the game took 3 this time: nothing held
		assertNull(ss.synced.get("minecraft:guiScale").held());
		small.set("minecraft:guiScale", Value.number(4), T0.plusSeconds(200));
		r = run(SyncEngine.Mode.PUSH_ONLY, ss, small, T0.plusSeconds(210), "Small window");
		assertEquals(List.of("minecraft:guiScale: 4"), r.pushed);
	}

	@Test
	void aHeldValueYieldsToANewerProfileValueAndSurvivesTheStateFile() throws Exception {
		Fake big = new Fake().set("minecraft:guiScale", Value.number(3), T0);
		Fake small = new Fake().set("minecraft:guiScale", Value.number(2), T0);
		InstanceState sb = state("Main"), ss = state("Main");
		run(SyncEngine.Mode.JOIN_PUT, sb, big, T0.plusSeconds(1), "Big window");
		SyncEngine.Result r = run(SyncEngine.Mode.JOIN_USE, ss, small, T0.plusSeconds(2), "Small window");
		small.set("minecraft:guiScale", Value.number(2), T0.plusSeconds(3));
		SyncEngine.noteHeld(ss, List.of(small), r.appliedIds, r);
		// the held mark is kept in shared.json5
		Path f = cake.resolve("shared.json5");
		ss.write(f);
		InstanceState back = InstanceState.read(f, new ArrayList<>());
		assertTrue(back.synced.get("minecraft:guiScale").held().same(Value.number(2)));
		// another instance sets 1; Pull now applies it (held or not)
		big.set("minecraft:guiScale", Value.number(1), T0.plusSeconds(50));
		run(SyncEngine.Mode.PUSH_ONLY, sb, big, T0.plusSeconds(60), "Big window");
		r = run(SyncEngine.Mode.FULL, back, small, T0.plusSeconds(70), "Small window");
		assertEquals(List.of("minecraft:guiScale"), r.appliedIds);
		assertTrue(small.values.get("minecraft:guiScale").same(Value.number(1)));
	}

	@Test
	void aMissingProfileIsAProblemNotACrash() {
		Fake a = new Fake().set("minecraft:fov", Value.number(70), T0);
		SyncEngine.Result r = run(SyncEngine.Mode.FULL, state("Gone"), a, T0, "Pack A");
		assertEquals(1, r.problems.size());
		assertTrue(r.problems.get(0).contains("Gone"));
	}
}
