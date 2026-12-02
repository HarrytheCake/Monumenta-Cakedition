package io.github.harrythecake.cakecloud.sync;

import io.github.harrythecake.cakecloud.client.CloudException;
import io.github.harrythecake.cakecloud.client.HttpCloud;
import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.json.Json5Exception;
import io.github.harrythecake.cakecloud.local.SyncState;
import io.github.harrythecake.cakecloud.protocol.Api;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One "Sync now": for every profile on either side, read the server's copy, then under CakeConfighub's lock for that
 * profile: merge it with this PC's ({@link ProfileMerge}), send the result if the server's differs (a put with the
 * version just read), and write this PC's profile if it differs. A conflict (someone else wrote the server's copy
 * meanwhile) or a profile another game made at the same moment: read again, merge again, up to {@value #ATTEMPTS}
 * times.
 * <p>
 * Order of safety: the server's list is read before anything else, so with the server down nothing changes here. A
 * profile's local copy is written only after the server has the merged copy (or already had it). Profile deletions
 * and renames don't travel in the prototype.
 */
public final class Sync {
	static final int ATTEMPTS = 5;

	public record ProfileResult(String name, int pushed, int pulled, boolean newHere, boolean newThere) {
	}

	public record Report(List<ProfileResult> profiles) {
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

	public static Report run(HttpCloud cloud, LocalProfiles local, SyncState state, Clock clock) throws CloudException {
		List<HttpCloud.DocInfo> remote = cloud.list(Api.KIND_PROFILE);
		Set<String> onServer = new LinkedHashSet<>();
		for (HttpCloud.DocInfo d : remote) {
			onServer.add(d.name());
		}
		Set<String> names = new LinkedHashSet<>();
		try {
			names.addAll(local.names());
		} catch (IOException e) {
			throw new CloudException(CloudException.Reason.LOCAL, -1, "can't list " + local.describe() + ": " + e.getMessage(), e);
		}
		for (String n : onServer) {
			// one profile, whatever the case of its name (CakeConfighub's names ignore case, as Windows does)
			if (names.stream().noneMatch(x -> x.equalsIgnoreCase(n))) {
				names.add(n);
			}
		}

		List<ProfileResult> results = new ArrayList<>();
		for (String name : names) {
			if (!Api.validName(name)) {
				continue;  // CakeConfighub's names are stricter than the server's, so this is only a stray file
			}
			String serverName = onServer.stream().filter(n -> n.equalsIgnoreCase(name)).findFirst().orElse(name);
			results.add(syncOne(cloud, local, state, name, serverName, onServer.contains(serverName)));
		}
		state.lastSync = clock.instant().toString();
		return new Report(results);
	}

	private static ProfileResult syncOne(HttpCloud cloud, LocalProfiles local, SyncState state, String name, String serverName, boolean onServer)
			throws CloudException {
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			HttpCloud.Doc doc = onServer || attempt > 0 ? cloud.get(Api.KIND_PROFILE, serverName) : null;
			ProfileResult[] result = {null};
			Object[] seen = {null, null};  // the server's version and the part hashes, recorded once this PC's copy is written
			try {
				local.update(name, here -> {
					SyncState.Entry last = state.get(serverName);
					ProfileMerge.Result m;
					try {
						m = ProfileMerge.merge(here, doc == null ? null : doc.body(), last == null ? null : last.parts());
					} catch (ProfileMerge.NewerFormat e) {
						throw new CloudException(CloudException.Reason.NEWER_FORMAT, -1, name + ": " + e.getMessage(), e);
					}
					long version;
					boolean newThere = false;
					if (doc == null || !Json.canonical(m.shared()).equals(Json.canonical(ProfileMerge.shared(doc.body())))) {
						HttpCloud.Put put = cloud.put(Api.KIND_PROFILE, serverName, doc == null ? 0 : doc.version(), m.shared());
						if (put.conflict()) {
							// someone wrote it between our read and our put: nothing is written here; read again, merge again
							throw new CloudException(CloudException.Reason.CONFLICT, 409, name + ": changed on the server meanwhile", null);
						}
						version = put.version();
						newThere = doc == null;
					} else {
						version = doc.version();
					}
					Map<String, Object> next = ProfileMerge.local(m.shared(), here);
					boolean newHere = here == null;
					seen[0] = version;
					seen[1] = m.parts();
					result[0] = new ProfileResult(name, m.pushed(), m.pulled(), newHere, newThere);  // a new profile counts all its settings
					return here == null || !Json.canonical(next).equals(Json.canonical(here)) ? new LinkedHashMap<>(next) : null;
				});
				@SuppressWarnings("unchecked")
				Map<String, String> parts = (Map<String, String>) seen[1];
				state.put(serverName, (Long) seen[0], parts);
				return result[0];
			} catch (CloudException e) {
				if (e.reason == CloudException.Reason.CONFLICT && e.status == 409) {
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
