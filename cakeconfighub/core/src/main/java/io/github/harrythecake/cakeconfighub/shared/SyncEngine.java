package io.github.harrythecake.cakeconfighub.shared;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The sync rule (Q5, Q7, Q16) as plain logic over a {@link Storage}, the instance's {@link InstanceState} and its
 * {@link LocalSettings}. Per setting (pinned ones and switched-off groups are skipped):
 *
 * <ul>
 * <li>the instance changed it since the last sync (its value differs from the base) and the profile's entry isn't
 * newer than that change → it goes into the profile;
 * <li>else the profile's entry is newer than the one seen at the last sync → it is applied here (not at exit);
 * <li>the profile has no entry → the instance's value goes in;
 * <li>a value that doesn't fit here is left out: the instance keeps its own, the profile keeps its value, the log
 * says why; it isn't tried again until the profile's entry changes.
 * </ul>
 *
 * Values go into the profile under its lock, read again first, newest wins per setting; a value that lost is logged
 * and the newer one arrives at the next sync.
 *
 * <p>A value the game changed when it took an applied value in (GUI scale clamped to the window) is <b>held</b>
 * ({@link #noteHeld}, after the game loaded it): having it here is no change of this instance's, so it isn't put into
 * the profile; the profile keeps its value, and {@link Mode#START} tries it again at the next start.
 */
public final class SyncEngine {
	private SyncEngine() {
	}

	public enum Mode {
		/** Game start: like {@link #FULL}, and a held value (the game couldn't use the profile's) is tried again. */
		START,
		/** Pull now, the first tick after the start run: apply newer profile values, put this instance's changes in. */
		FULL,
		/** Game exit: only put this instance's changes in (applying waits for the next start). */
		PUSH_ONLY,
		/** Joining with "use the profile's settings here": every profile value is applied, missing ones put in. */
		JOIN_USE,
		/** Joining with "put this instance's settings into the profile": every value goes in, as of now. */
		JOIN_PUT
	}

	/** What one sync did, line by line for the sync log. */
	public static final class Result {
		public final List<String> applied = new ArrayList<>();
		public final List<String> pushed = new ArrayList<>();
		public final List<String> notFit = new ArrayList<>();
		public final List<String> lost = new ArrayList<>();
		public final List<String> problems = new ArrayList<>();
		/** Values the game turned into something else here ({@link #noteHeld}). */
		public final List<String> held = new ArrayList<>();
		/** Ids applied here by this sync (for {@link #noteHeld} once the game has taken them in). */
		public final List<String> appliedIds = new ArrayList<>();
		public int unchanged;
		public boolean restartNeeded;
		public String profile;

		/** "3 applied from Main, 1 put into Main, 1 kept here (doesn't fit)", in the game's language (SharedText). */
		public String summary() {
			List<String> parts = new ArrayList<>();
			if (!applied.isEmpty()) {
				parts.add(SharedText.tr("cakeconfighub.log.summary.applied", applied.size(), profile));
			}
			if (!pushed.isEmpty()) {
				parts.add(SharedText.tr("cakeconfighub.log.summary.pushed", pushed.size(), profile));
			}
			if (!notFit.isEmpty()) {
				parts.add(SharedText.tr("cakeconfighub.log.summary.notFit", notFit.size()));
			}
			if (!lost.isEmpty()) {
				parts.add(SharedText.tr("cakeconfighub.log.summary.lost", lost.size(), profile));
			}
			if (!held.isEmpty()) {
				parts.add(SharedText.tr("cakeconfighub.log.summary.held", held.size()));
			}
			if (!problems.isEmpty()) {
				parts.add(SharedText.tr("cakeconfighub.log.summary.problems", problems.size()));
			}
			return parts.isEmpty() ? SharedText.tr("cakeconfighub.log.summary.nothing", profile)
					: String.join(SharedText.tr("cakeconfighub.log.summary.separator"), parts);
		}

		public void addAll(Result r) {
			applied.addAll(r.applied);
			pushed.addAll(r.pushed);
			notFit.addAll(r.notFit);
			lost.addAll(r.lost);
			problems.addAll(r.problems);
			held.addAll(r.held);
			appliedIds.addAll(r.appliedIds);
			unchanged += r.unchanged;
			restartNeeded |= r.restartNeeded;
			profile = r.profile;
		}
	}

	private record Put(String id, Value value, Instant at, boolean device) {
	}

	private record Apply(LocalSettings side, LocalSettings.Local local, Profile.Entry entry) {
	}

	/** Runs one sync; the state's bases, last sync and summary change (the caller saves the state). */
	public static Result run(Mode mode, Storage storage, InstanceState state, List<? extends LocalSettings> sides, Instant now, String by) {
		Result r = new Result();
		r.profile = state.profile;
		now = J5.ms(now);
		String deviceId;
		Profile profile;
		try {
			deviceId = storage.deviceId();
			profile = storage.read(state.profile);
		} catch (ProfileException e) {
			r.problems.add(e.getMessage());
			return r;
		}
		if (profile == null) {
			r.problems.add(SharedText.tr("cakeconfighub.log.noProfileIn", state.profile, storage.describe()));
			return r;
		}
		r.profile = profile.name;
		List<Put> puts = new ArrayList<>();
		List<Apply> applies = new ArrayList<>();
		for (LocalSettings side : sides) {
			for (LocalSettings.Local l : side.list()) {
				if (state.pins.contains(l.id()) || !profile.group(l.group())) {
					continue;
				}
				boolean device = profile.isDeviceOnly(l.id(), l.device());
				Profile.Entry prof = profile.entry(l.id(), deviceId, device);
				InstanceState.Base base = state.synced.get(l.id());
				Instant localAt = l.changedAt() != null ? J5.ms(l.changedAt()) : now;
				switch (mode) {
					case JOIN_PUT -> {
						if (l.value() != null) {
							puts.add(new Put(l.id(), l.value(), now, device));
						}
					}
					case JOIN_USE -> {
						if (prof == null) {
							if (l.value() != null) {
								puts.add(new Put(l.id(), l.value(), localAt, device));
							}
						} else if (prof.value().same(l.value())) {
							state.synced.put(l.id(), new InstanceState.Base(prof.value(), prof.changed()));
							r.unchanged++;
						} else {
							applies.add(new Apply(side, l, prof));
						}
					}
					case START, FULL, PUSH_ONLY -> {
						if (prof == null) {
							if (l.value() != null) {
								puts.add(new Put(l.id(), l.value(), localAt, device));
							}
							continue;
						}
						if (prof.value().same(l.value())) {
							if (base == null || !base.value().same(prof.value()) || !same(base.seen(), prof.changed())) {
								state.synced.put(l.id(), new InstanceState.Base(prof.value(), prof.changed()));
							}
							r.unchanged++;
							continue;
						}
						// the game's own value for an applied one (held) is no change of this instance's
						boolean held = base != null && base.held() != null && l.value() != null && base.held().same(l.value());
						boolean localChanged = l.value() != null && base != null && !base.value().same(l.value()) && !held;
						boolean profNewer = base == null || base.seen() == null || prof.changed() == null || prof.changed().isAfter(base.seen());
						if (held) {
							if (mode == Mode.START && prof.value().same(base.value())) {
								applies.add(new Apply(side, l, prof));  // a new start: maybe the game can use it now
							} else if (profNewer && mode != Mode.PUSH_ONLY) {
								applies.add(new Apply(side, l, prof));
							} else {
								r.unchanged++;
							}
						} else if (localChanged && !profNewer) {
							// changed here after the last sync, and the profile still has what was seen then
							Instant at = prof.changed() != null && !localAt.isAfter(prof.changed()) ? prof.changed().plusMillis(1) : localAt;
							puts.add(new Put(l.id(), l.value(), at, device));
						} else if (localChanged && prof.changed() != null && !localAt.isBefore(prof.changed())) {
							puts.add(new Put(l.id(), l.value(), localAt, device));  // both changed: this instance's change is newer
						} else if (profNewer && mode != Mode.PUSH_ONLY) {
							applies.add(new Apply(side, l, prof));
						}
					}
				}
			}
		}
		apply(applies, state, r);
		push(puts, storage, state, deviceId, by, r);
		state.lastSync = now;
		state.lastSummary = r.summary();
		return r;
	}

	private static void apply(List<Apply> applies, InstanceState state, Result r) {
		Map<LocalSettings, List<Apply>> bySide = new LinkedHashMap<>();
		for (Apply a : applies) {
			bySide.computeIfAbsent(a.side, s -> new ArrayList<>()).add(a);
		}
		for (Map.Entry<LocalSettings, List<Apply>> e : bySide.entrySet()) {
			List<Apply> done = new ArrayList<>();
			for (Apply a : e.getValue()) {
				// a value over a length cap (Limits) is never handed to a side: it doesn't fit, like any other misfit
				String why = Limits.valueProblem(a.entry.value());
				if (why == null) {
					why = a.side.apply(a.local.id(), a.entry.value());
				}
				if (why == null) {
					done.add(a);
				} else {
					r.notFit.add(SharedText.tr("cakeconfighub.log.item.notFit", a.local.id(), a.entry.value().display(), nameOf(a.entry), why,
							display(a.local.value())));
					if (a.local.value() != null) {
						// keep our own and don't try again until the profile's entry changes
						state.synced.put(a.local.id(), new InstanceState.Base(a.local.value(), a.entry.changed()));
					}
				}
			}
			LocalSettings.Finish f = e.getKey().finish();
			r.problems.addAll(f.problems());
			r.restartNeeded |= f.restartNeeded();
			for (Apply a : done) {
				String failed = f.failed().get(a.local.id());
				if (failed != null) {
					r.problems.add(SharedText.tr("cakeconfighub.log.item.notSaved", a.local.id(), failed));
					continue;
				}
				state.synced.put(a.local.id(), new InstanceState.Base(a.entry.value(), a.entry.changed()));
				r.appliedIds.add(a.local.id());
				r.applied.add(SharedText.tr("cakeconfighub.log.item.applied", a.local.id(), display(a.local.value()), a.entry.value().display(),
						nameOf(a.entry)));
			}
		}
	}

	private static void push(List<Put> puts, Storage storage, InstanceState state, String deviceId, String by, Result r) {
		if (puts.isEmpty()) {
			return;
		}
		Map<String, Boolean> won = new LinkedHashMap<>();
		Map<String, Profile.Entry> winners = new LinkedHashMap<>();
		try {
			storage.update(state.profile, p -> {
				won.clear();
				winners.clear();
				for (Put put : puts) {
					boolean device = p.isDeviceOnly(put.id, put.device);
					boolean in = p.put(put.id, new Profile.Entry(put.value, put.at, by), deviceId, device);
					won.put(put.id, in);
					if (!in) {
						winners.put(put.id, p.entry(put.id, deviceId, device));
					}
				}
			});
		} catch (ProfileException e) {
			r.problems.add(SharedText.tr("cakeconfighub.log.item.notPut", e.getMessage()));
			return;
		}
		for (Put put : puts) {
			if (Boolean.TRUE.equals(won.get(put.id))) {
				state.synced.put(put.id, new InstanceState.Base(put.value, put.at));
				r.pushed.add(SharedText.tr("cakeconfighub.log.item.pushed", put.id, put.value.display()));
			} else {
				Profile.Entry w = winners.get(put.id);
				r.lost.add(SharedText.tr("cakeconfighub.log.item.lost", put.id, put.value.display(),
						w == null ? SharedText.tr("cakeconfighub.log.item.value") : w.value().display(),
						w == null ? SharedText.tr("cakeconfighub.log.anotherInstance") : nameOf(w)));
			}
		}
	}

	/**
	 * After the game took applied values in (read again from a fresh side, after the game saved them): an applied value
	 * the game turned into something else is held ({@link InstanceState.Base#held}), so it isn't put into the profile as
	 * this instance's change. {@code ids} = what was applied ({@link Result#appliedIds}).
	 */
	public static void noteHeld(InstanceState state, List<? extends LocalSettings> sides, java.util.Collection<String> ids, Result r) {
		for (LocalSettings side : sides) {
			for (LocalSettings.Local l : side.list()) {
				InstanceState.Base base = state.synced.get(l.id());
				if (!ids.contains(l.id()) || base == null || l.value() == null || base.value().same(l.value())) {
					continue;
				}
				state.synced.put(l.id(), base.withHeld(l.value()));
				r.held.add(SharedText.tr("cakeconfighub.log.item.held", l.id(), base.value().display(), l.value().display()));
			}
		}
	}

	private static String nameOf(Profile.Entry e) {
		return e.by() == null || e.by().isBlank() ? SharedText.tr("cakeconfighub.log.anotherInstance") : SafeText.clip(e.by(), SafeText.SHOWN_CHARS);
	}

	private static String display(Value v) {
		return v == null ? SharedText.tr("cakeconfighub.log.item.none") : v.display();
	}

	private static boolean same(Instant a, Instant b) {
		return a == null ? b == null : a.equals(b);
	}
}
