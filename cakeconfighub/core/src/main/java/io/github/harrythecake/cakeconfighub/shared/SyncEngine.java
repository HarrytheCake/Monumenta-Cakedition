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
 */
public final class SyncEngine {
	private SyncEngine() {
	}

	public enum Mode {
		/** Game start, Pull now: apply newer profile values, put this instance's changes in. */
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
		public int unchanged;
		public boolean restartNeeded;
		public String profile;

		/** "3 applied from Main, 1 put into Main, 1 kept here (doesn't fit)". */
		public String summary() {
			List<String> parts = new ArrayList<>();
			if (!applied.isEmpty()) {
				parts.add(applied.size() + " applied from " + profile);
			}
			if (!pushed.isEmpty()) {
				parts.add(pushed.size() + " put into " + profile);
			}
			if (!notFit.isEmpty()) {
				parts.add(notFit.size() + " kept here (doesn't fit)");
			}
			if (!lost.isEmpty()) {
				parts.add(lost.size() + " newer in " + profile);
			}
			if (!problems.isEmpty()) {
				parts.add(problems.size() + " problem(s)");
			}
			return parts.isEmpty() ? "nothing to do with " + profile : String.join(", ", parts);
		}

		public void addAll(Result r) {
			applied.addAll(r.applied);
			pushed.addAll(r.pushed);
			notFit.addAll(r.notFit);
			lost.addAll(r.lost);
			problems.addAll(r.problems);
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
			r.problems.add("there is no profile \"" + state.profile + "\" in " + storage.describe());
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
					case FULL, PUSH_ONLY -> {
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
						boolean localChanged = l.value() != null && base != null && !base.value().same(l.value());
						boolean profNewer = base == null || base.seen() == null || prof.changed() == null || prof.changed().isAfter(base.seen());
						if (localChanged && !profNewer) {
							// changed here after the last sync, and the profile still has what was seen then
							Instant at = prof.changed() != null && !localAt.isAfter(prof.changed()) ? prof.changed().plusMillis(1) : localAt;
							puts.add(new Put(l.id(), l.value(), at, device));
						} else if (localChanged && prof.changed() != null && !localAt.isBefore(prof.changed())) {
							puts.add(new Put(l.id(), l.value(), localAt, device));  // both changed: this instance's change is newer
						} else if (profNewer && mode == Mode.FULL) {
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
				String why = a.side.apply(a.local.id(), a.entry.value());
				if (why == null) {
					done.add(a);
				} else {
					r.notFit.add(a.local.id() + ": " + a.entry.value().display() + " from " + nameOf(a.entry) + " doesn't fit here (" + why
							+ "); kept " + (a.local.value() == null ? "(none)" : a.local.value().display()));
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
					r.problems.add(a.local.id() + ": not saved (" + failed + ")");
					continue;
				}
				state.synced.put(a.local.id(), new InstanceState.Base(a.entry.value(), a.entry.changed()));
				r.applied.add(a.local.id() + ": " + (a.local.value() == null ? "(none)" : a.local.value().display()) + " -> "
						+ a.entry.value().display() + " (from " + nameOf(a.entry) + ")");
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
			r.problems.add("not put into the profile: " + e.getMessage());
			return;
		}
		for (Put put : puts) {
			if (Boolean.TRUE.equals(won.get(put.id))) {
				state.synced.put(put.id, new InstanceState.Base(put.value, put.at));
				r.pushed.add(put.id + ": " + put.value.display());
			} else {
				Profile.Entry w = winners.get(put.id);
				r.lost.add(put.id + ": " + put.value.display() + " lost to the newer " + (w == null ? "value" : w.value().display())
						+ " from " + (w == null ? "another instance" : nameOf(w)));
			}
		}
	}

	private static String nameOf(Profile.Entry e) {
		return e.by() == null || e.by().isBlank() ? "another instance" : e.by();
	}

	private static boolean same(Instant a, Instant b) {
		return a == null ? b == null : a.equals(b);
	}
}
