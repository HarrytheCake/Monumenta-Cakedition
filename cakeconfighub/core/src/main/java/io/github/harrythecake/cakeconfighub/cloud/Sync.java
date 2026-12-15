package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;
import io.github.harrythecake.cakeconfighub.json.Json5Exception;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One "Sync now" against the server's profile slots (protocol v1).
 * <ol>
 * <li>Read the slot list. A profile this PC saw on the server last time and that is gone now was deleted or replaced
 * on another PC or the web page: it is unticked here (it stays on this PC, never deleted here).</li>
 * <li>Profiles the player unticked on this PC are deleted from the server (their local copies stay).</li>
 * <li>Every ticked profile and every profile on the server: read the server's copy, then under CakeConfighub's lock
 * for that profile merge it with this PC's ({@link ProfileMerge}), send the result if the server's differs (a put with
 * the version just read), and write this PC's profile if it differs. A conflict (someone else wrote the slot
 * meanwhile) or a profile another game made at the same moment: read again, merge again, up to {@value #ATTEMPTS}
 * times.</li>
 * <li>A ticked profile not on the server takes a free slot, or the slot the player chose to replace; with no free
 * slot and no choice it waits (the report names it, the screen offers the choice).</li>
 * </ol>
 * Order of safety: the server's list is read before anything else, so with the server down nothing changes here. A
 * profile's local copy is written only after the server has the merged copy (or already had it).
 */
public final class Sync {
	static final int ATTEMPTS = 5;

	public record ProfileResult(String name, int slot, int pushed, int pulled, boolean newHere, boolean newThere) {
	}

	/**
	 * @param profiles        what each synced profile did
	 * @param deleted         profiles removed from the server because they were unticked here
	 * @param goneElsewhere   profiles no longer on the server (deleted or replaced elsewhere), unticked here
	 * @param noRoom          ticked profiles that didn't fit: every slot taken, no replace choice
	 * @param used            slots in use after the press
	 * @param max             the server's slot count
	 * @param keptUntil       the account's kept-until time (cleaned), or null
	 */
	public record Report(List<ProfileResult> profiles, List<String> deleted, List<String> goneElsewhere, List<String> noRoom, int used, int max,
			String keptUntil) {
		public int pushed() {
			return profiles.stream().mapToInt(ProfileResult::pushed).sum();
		}

		public int pulled() {
			return profiles.stream().mapToInt(ProfileResult::pulled).sum();
		}

		public boolean changedHere() {
			return profiles.stream().anyMatch(p -> p.pulled() > 0 || p.newHere());
		}
	}

	private Sync() {
	}

	/**
	 * @param favorite the profile ticked by default (this PC's favorite in CakeConfighub, the one it joins), or null
	 */
	public static Report run(HttpCloud cloud, Api.Limits limits, LocalProfiles local, SyncState state, Clock clock, String favorite)
			throws CloudException {
		HttpCloud.Slots slots = cloud.profiles();
		List<String> localNames;
		try {
			localNames = local.names();
		} catch (IOException e) {
			throw new CloudException(CloudException.Reason.LOCAL, -1, "can't list " + local.describe() + ": " + e.getMessage(), e);
		}

		// 1. gone from the server since this PC's last press: unticked here, kept here
		List<String> gone = new ArrayList<>();
		for (String known : state.known().keySet()) {
			if (find(slots, known) == null) {
				state.forget(known);
				if (!Boolean.FALSE.equals(state.tick(known))) {
					state.setTick(known, false);
					gone.add(known);
				}
			}
		}

		// 2. unticked here: deleted from the server
		List<String> deleted = new ArrayList<>();
		Set<Integer> freed = new HashSet<>();
		for (HttpCloud.Slot s : slots.profiles()) {
			String here = localNames.stream().filter(n -> n.equalsIgnoreCase(s.name())).findFirst().orElse(s.name());
			if (Boolean.FALSE.equals(state.tick(here))) {
				deleteSlot(cloud, s);
				state.forget(here);
				deleted.add(here);
				freed.add(s.slot());
			}
		}

		// 3. what syncs: ticked local profiles (default: the favorite, or any already on the server) + the server's others
		Set<String> names = new LinkedHashSet<>();
		for (String n : localNames) {
			if (wanted(n, slots, state, favorite) && Api.validName(n)) {
				names.add(n);
			}
		}
		for (HttpCloud.Slot s : slots.profiles()) {
			if (!freed.contains(s.slot()) && names.stream().noneMatch(n -> n.equalsIgnoreCase(s.name()))) {
				names.add(s.name());
			}
		}

		Set<Integer> taken = new HashSet<>();
		for (HttpCloud.Slot s : slots.profiles()) {
			if (!freed.contains(s.slot())) {
				taken.add(s.slot());
			}
		}
		List<ProfileResult> results = new ArrayList<>();
		List<String> noRoom = new ArrayList<>();
		for (String name : names) {
			HttpCloud.Slot s = find(slots, name);
			if (s != null && !freed.contains(s.slot())) {
				results.add(syncOne(cloud, limits, local, state, name, s.slot(), true, 0));
				continue;
			}
			// not on the server yet: a free slot, or the one the player chose to replace
			int choice = state.replaceSlot(name);
			HttpCloud.Slot victim = choice >= 1 && choice <= slots.max() && !freed.contains(choice) ? slots.bySlot(choice) : null;
			int slot;
			if (victim != null && !victim.name().equalsIgnoreCase(name)) {
				slot = choice;
			} else {
				slot = 0;
				for (int i = 1; i <= slots.max(); i++) {
					if (!taken.contains(i)) {
						slot = i;
						break;
					}
				}
				victim = null;
			}
			if (slot == 0) {
				noRoom.add(name);
				continue;
			}
			ProfileResult r = syncOne(cloud, limits, local, state, name, slot, false, victim == null ? 0 : victim.version());
			taken.add(slot);
			if (victim != null) {
				// the replaced profile left the server: stays on the PCs that have it, unticked here
				String victimName = victim.name();
				String old = state.known().keySet().stream().filter(n -> n.equalsIgnoreCase(victimName)).findFirst().orElse(victimName);
				state.forget(old);
				state.setTick(old, false);
				state.setReplace(name, 0);
			}
			results.add(r);
		}

		state.lastSync = clock.instant().toString();
		int used = taken.size();
		String kept = cloud.keptUntil() != null ? cloud.keptUntil() : slots.keptUntil();
		state.used = used;
		state.max = slots.max();
		state.keptUntil = kept;
		return new Report(results, deleted, gone, noRoom, used, slots.max(), kept);
	}

	/** Should this local profile sync? The player's tick; without one, yes if it is the favorite or already on the server. */
	public static boolean wanted(String name, HttpCloud.Slots slots, SyncState state, String favorite) {
		Boolean t = state.tick(name);
		if (t != null) {
			return t;
		}
		return (favorite != null && favorite.equalsIgnoreCase(name)) || (slots != null && find(slots, name) != null);
	}

	/** The server's slot holding this name, whatever its case (CakeConfighub's names ignore case, as Windows does). */
	static HttpCloud.Slot find(HttpCloud.Slots slots, String name) {
		return slots.profiles().stream().filter(s -> s.name().equalsIgnoreCase(name)).findFirst().orElse(null);
	}

	private static void deleteSlot(HttpCloud cloud, HttpCloud.Slot s) throws CloudException {
		long base = s.version();
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			HttpCloud.Write w = cloud.delete(s.slot(), base);
			if (w.done()) {
				return;
			}
			base = w.version();  // changed meanwhile: the player's choice (untick) still holds
			if (base == 0) {
				return;
			}
		}
		throw new CloudException(CloudException.Reason.CONFLICT, -1, s.name() + ": the server's copy kept changing", null);
	}

	/**
	 * @param onServer      the slot holds this profile (read it first)
	 * @param overwriteBase the version of another profile in the slot that this one replaces (0 = slot empty)
	 */
	private static ProfileResult syncOne(HttpCloud cloud, Api.Limits limits, LocalProfiles local, SyncState state, String name, int slot,
			boolean onServer, long overwriteBase) throws CloudException {
		boolean readFirst = onServer;
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			HttpCloud.Download doc = readFirst ? cloud.download(slot, limits.profileBytes()) : null;
			if (doc != null && !doc.name().equalsIgnoreCase(name)) {
				throw new CloudException(CloudException.Reason.CONFLICT, 409, name + ": slot " + slot + " holds another profile now", null);
			}
			Map<String, Object> there;
			try {
				there = doc == null ? null : Json.parseObject(new String(doc.json(), StandardCharsets.UTF_8), "profile " + slot);
			} catch (RuntimeException e) {
				throw new CloudException(CloudException.Reason.PROTOCOL, -1, name + ": the server's copy isn't a profile", e);
			}
			String serverName = doc == null ? name : doc.name();
			long base = doc != null ? doc.version() : readFirst ? 0 : overwriteBase;
			ProfileResult[] result = {null};
			Object[] seen = {null, null};  // the server's version and the part hashes, recorded once this PC's copy is written
			try {
				local.update(name, here -> {
					SyncState.Entry last = state.get(name);
					ProfileMerge.Result m;
					try {
						m = ProfileMerge.merge(here, there, last == null || last.slot() != slot ? null : last.parts());
					} catch (ProfileMerge.NewerFormat e) {
						throw new CloudException(CloudException.Reason.NEWER_FORMAT, -1, name + ": " + e.getMessage(), e);
					}
					long version;
					boolean newThere = false;
					if (there == null || !Json.canonical(m.shared()).equals(Json.canonical(ProfileMerge.shared(there)))) {
						byte[] json = Json.write(m.shared(), false).getBytes(StandardCharsets.UTF_8);
						if (json.length > limits.profileBytes()) {
							throw new CloudException(CloudException.Reason.TOO_LARGE, -1, name + ": " + json.length + " bytes, the server takes "
									+ limits.profileBytes(), null);
						}
						HttpCloud.Write put = cloud.upload(slot, base, serverName, Gzip.pack(json));
						if (!put.done() && put.takenBy() != 0) {
							throw new CloudException(CloudException.Reason.CONFLICT, -1, name + ": the server has this name in slot " + put.takenBy(), null);
						}
						if (!put.done()) {
							// someone wrote the slot between our read and our put (or took the name): nothing is written
							// here; read again, merge again
							throw new CloudException(CloudException.Reason.CONFLICT, 409, name + ": changed on the server meanwhile", null);
						}
						version = put.version();
						newThere = there == null;
					} else {
						version = doc.version();
					}
					Map<String, Object> next = ProfileMerge.local(m.shared(), here);
					boolean newHere = here == null;
					seen[0] = version;
					seen[1] = m.parts();
					result[0] = new ProfileResult(name, slot, m.pushed(), m.pulled(), newHere, newThere);  // a new profile counts all its settings
					return here == null || !Json.canonical(next).equals(Json.canonical(here)) ? new LinkedHashMap<>(next) : null;
				});
				@SuppressWarnings("unchecked")
				Map<String, String> parts = (Map<String, String>) seen[1];
				state.put(name, slot, (Long) seen[0], parts);
				return result[0];
			} catch (CloudException e) {
				if (e.reason == CloudException.Reason.CONFLICT && e.status == 409) {
					readFirst = true;  // the slot has something now: read it, merge again
					continue;
				}
				throw e;
			} catch (LocalProfiles.Raced e) {
				continue;
			} catch (IOException | Json5Exception e) {
				String msg = e.getMessage() == null ? e.toString() : e.getMessage();
				boolean busy = msg.contains("is busy");
				throw new CloudException(busy ? CloudException.Reason.BUSY : CloudException.Reason.LOCAL, -1, name + ": " + msg, e);
			}
		}
		throw new CloudException(CloudException.Reason.CONFLICT, -1, name + ": the server's copy kept changing", null);
	}
}
