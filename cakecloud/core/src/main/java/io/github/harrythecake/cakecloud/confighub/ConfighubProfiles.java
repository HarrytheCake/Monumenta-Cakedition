package io.github.harrythecake.cakecloud.confighub;

import io.github.harrythecake.cakecloud.client.CloudException;
import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.sync.LocalProfiles;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.Storage;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * {@link LocalProfiles} over CakeConfighub's {@link Storage} (its shared folder: its lock, its atomic writes, its file
 * format). Load this class only after {@link Confighub#available()} said yes: it links against CakeConfighub 0.2.0.
 * <p>
 * Profiles go to {@link io.github.harrythecake.cakecloud.sync.ProfileMerge} as plain maps through the profile's own
 * text ({@link Profile#text()} / {@link Profile#read}), so entries and fields this CakeConfighub can't read (written by a
 * newer one on another PC) still travel unchanged.
 */
public final class ConfighubProfiles implements LocalProfiles {
	private final Storage storage;

	public ConfighubProfiles(Storage storage) {
		this.storage = storage;
	}

	@Override
	public String describe() {
		return storage.describe();
	}

	@Override
	public List<String> names() throws IOException {
		return storage.list();
	}

	@Override
	public String deviceId() throws IOException {
		return storage.deviceId();
	}

	@Override
	public Map<String, Object> read(String name) throws IOException {
		Profile p = storage.read(name);
		return p == null ? null : toMap(p);
	}

	@Override
	public void update(String name, Change change) throws IOException, CloudException {
		Profile there = storage.read(name);
		if (there == null) {
			// a new profile from the server: CakeConfighub's create() takes the lock and refuses when one appeared meanwhile
			Map<String, Object> made = change.apply(null);
			if (made == null) {
				return;
			}
			try {
				storage.create(fromMap(made, name));
			} catch (ProfileException e) {
				if (storage.read(name) != null) {
					throw new Raced(name + ": " + e.getMessage());
				}
				throw e;
			}
			return;
		}
		Abort[] abort = {null};
		try {
			storage.update(name, p -> {
				try {
					Map<String, Object> current = toMap(p);
					Map<String, Object> next = change.apply(current);
					if (next != null && !Json.canonical(next).equals(Json.canonical(current))) {
						p.replaceWith(fromMap(next, p.name));
					}
				} catch (CloudException | ProfileException e) {
					abort[0] = new Abort(e);
					throw abort[0];
				}
			});
		} catch (Abort a) {
			if (a.getCause() instanceof CloudException c) {
				throw c;
			}
			throw (IOException) a.getCause();
		} catch (ProfileException e) {
			if (e.getMessage() != null && e.getMessage().startsWith("there is no profile")) {
				throw new Raced(name + ": deleted meanwhile");
			}
			throw e;
		}
	}

	/** Carries a checked exception out of {@link Storage#update}'s callback; CakeConfighub writes nothing then. */
	private static final class Abort extends RuntimeException {
		Abort(Exception cause) {
			super(cause.getMessage(), cause, false, false);
		}
	}

	static Map<String, Object> toMap(Profile p) {
		return Json.parseObject(p.text(), p.name + ".json5");
	}

	static Profile fromMap(Map<String, Object> m, String name) throws ProfileException {
		Profile p = Profile.read(Json.write(m, true), name + ".json5");
		p.name = name;
		return p;
	}
}
