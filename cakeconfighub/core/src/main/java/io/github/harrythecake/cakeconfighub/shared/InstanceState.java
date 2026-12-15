package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.json.JValue;
import io.github.harrythecake.cakeconfighub.json.Json5;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * One instance's shared-settings state, {@code config/cakeconfighub/shared.json5} (per player: never shipped):
 * whether it joined, which profile in which storage, its label, the picked Cake folder, pins, and per setting the
 * value at the last sync and the profile time it had then (the <b>base</b> the sync rule compares against).
 *
 * <pre>
 * {
 *   format: 1,
 *   enabled: true,
 *   profile: "Main",
 *   storage: "folder",                 // "folder" = the shared folder; other mods (CakeCloud) register more
 *   label: "",                         // "" = the instance folder's name
 *   folder: "",                        // a picked Cake folder ("" = the default)
 *   joined: { as: "use", at: "…" },    // use = the profile's settings came here; put = this instance's went there
 *   pins: ["minecraft:key.jump"],
 *   seen: ["minecraft:fov", "minecraft:key.jump", …],   // every setting id this instance has listed (new ones follow their folder)
 *   lastSync: "…", lastSummary: "…",
 *   joinOffer: false,                  // written only when off: the chat offer to use a profile ("Don't show again")
 *   synced: { "minecraft:fov": { type: "number", value: 80, seen: "…" },
 *             "minecraft:guiScale": { type: "number", value: 3, seen: "…", held: 2 } },   // held: the game's own here
 * }
 * </pre>
 */
public final class InstanceState {
	/**
	 * One setting's base: its value right after the last sync, and the profile entry's time seen then (null = none).
	 * {@code held} (null = none): the value the game turned the applied value into here because it couldn't use it
	 * (GUI scale 3 clamped to 2 in a small window); this instance having it is no change of its own, so it never goes
	 * into the profile, and the next start tries the profile's value again (SyncEngine START).
	 */
	public record Base(Value value, Instant seen, Value held) {
		public Base {
			seen = J5.ms(seen);
		}

		public Base(Value value, Instant seen) {
			this(value, seen, null);
		}

		/** This base with the game's own value for it here. */
		public Base withHeld(Value held) {
			return new Base(value, seen, held);
		}
	}

	public boolean enabled;
	public String profile = "";
	public String storage = "folder";
	public String label = "";
	public String folder = "";
	/** "use" or "put" (how the instance joined; kept after Turn off / Restore), or "" (never joined here). */
	public String joinedAs = "";
	public Instant joinedAt;
	public final TreeSet<String> pins = new TreeSet<>();
	/**
	 * Every setting id this instance has listed while joined (UI redesign 2026-12-09): a setting not in it is new and
	 * starts ticked or unticked like its folder ({@link SettingTree#follow}). Empty in files from before it existed: each
	 * side is then taken as seen once, without the rule.
	 */
	public final TreeSet<String> seen = new TreeSet<>();
	public Instant lastSync;
	public String lastSummary = "";
	public final Map<String, Base> synced = new TreeMap<>();
	/** The chat offer to use a profile (JoinOffer): false once the player pressed "Don't show again" here. */
	public boolean joinOffer = true;

	/** Reads the file; a missing or unreadable file is a fresh state (problems say why). */
	public static InstanceState read(Path file, List<String> problems) {
		InstanceState s = new InstanceState();
		if (!Files.isRegularFile(file)) {
			return s;
		}
		try {
			JValue root = Json5.parse(Limits.read(file, Limits.STATE_BYTES), file.getFileName().toString());
			if (!(root instanceof JValue.JObject o)) {
				problems.add(file.getFileName() + " isn't an object; shared settings are off until it is fixed or deleted");
				return s;
			}
			if (o.get("format") instanceof JValue.JNumber n && n.value > 1) {
				problems.add(file.getFileName() + ": format " + (int) n.value + " is newer than this CakeConfighub; shared settings stay off");
				return s;
			}
			s.enabled = J5.bool(o, "enabled", false);
			s.profile = orEmpty(J5.str(o, "profile"));
			String st = J5.str(o, "storage");
			s.storage = st == null || st.isBlank() ? "folder" : st;
			s.label = orEmpty(J5.str(o, "label"));
			s.folder = orEmpty(J5.str(o, "folder"));
			if (o.get("joined") instanceof JValue.JObject j) {
				s.joinedAs = orEmpty(J5.str(j, "as"));
				s.joinedAt = J5.time(j, "at");
			}
			if (o.get("pins") instanceof JValue.JArray pins) {
				for (JValue p : pins.list) {
					if (p instanceof JValue.JString ps) {
						s.pins.add(ps.value);
					}
				}
			}
			if (o.get("seen") instanceof JValue.JArray seen) {
				for (JValue p : seen.list) {
					if (p instanceof JValue.JString ps) {
						s.seen.add(ps.value);
					}
				}
			}
			s.lastSync = J5.time(o, "lastSync");
			s.lastSummary = orEmpty(J5.str(o, "lastSummary"));
			s.joinOffer = J5.bool(o, "joinOffer", true);
			if (o.get("synced") instanceof JValue.JObject synced) {
				synced.map.forEach((id, v) -> {
					if (v instanceof JValue.JObject b) {
						Value value = Value.read(b.get("value"), J5.str(b, "type"));
						if (value != null) {
							s.synced.put(id, new Base(value, J5.time(b, "seen"), Value.read(b.get("held"), J5.str(b, "type"))));
						}
					}
				});
			}
		} catch (IOException | RuntimeException e) {
			problems.add("can't read " + file.getFileName() + " (" + e.getMessage() + "); shared settings are off until it is fixed or deleted");
			s.enabled = false;
		} catch (StackOverflowError | OutOfMemoryError e) {
			problems.add("can't read " + file.getFileName() + " (" + Limits.errorText(e) + "); shared settings are off until it is fixed or deleted");
			return new InstanceState();
		}
		return s;
	}

	private static String orEmpty(String s) {
		return s == null ? "" : s;
	}

	public String text() {
		StringBuilder sb = new StringBuilder("// CakeConfighub shared settings for this instance (per player, never shipped). Change them on the\n")
				.append("// hub's Shared settings page.\n{\n")
				.append("  format: 1,\n")
				.append("  enabled: ").append(enabled).append(",\n")
				.append("  profile: ").append(J5.quote(profile)).append(",\n")
				.append("  storage: ").append(J5.quote(storage)).append(",\n")
				.append("  label: ").append(J5.quote(label)).append(",\n")
				.append("  folder: ").append(J5.quote(folder)).append(",\n");
		if (!joinedAs.isEmpty()) {
			sb.append("  joined: { as: ").append(J5.quote(joinedAs));
			if (joinedAt != null) {
				sb.append(", at: ").append(J5.quote(joinedAt.toString()));
			}
			sb.append(" },\n");
		}
		sb.append("  pins: [");
		int i = 0;
		for (String p : pins) {
			sb.append(i++ == 0 ? "" : ", ").append(J5.quote(p));
		}
		sb.append("],\n");
		if (!seen.isEmpty()) {
			sb.append("  seen: [");
			i = 0;
			for (String id : seen) {
				sb.append(i == 0 ? "" : i % 4 == 0 ? ",\n    " : ", ").append(J5.quote(id));
				i++;
			}
			sb.append("],\n");
		}
		if (lastSync != null) {
			sb.append("  lastSync: ").append(J5.quote(lastSync.toString())).append(",\n");
		}
		sb.append("  lastSummary: ").append(J5.quote(lastSummary)).append(",\n");
		if (!joinOffer) {
			sb.append("  joinOffer: false,\n");
		}
		sb.append("  synced: {\n");
		synced.forEach((id, b) -> {
			sb.append("    ").append(J5.quote(id)).append(": { type: ").append(J5.quote(b.value().type().id()))
					.append(", value: ").append(b.value().json5());
			if (b.seen() != null) {
				sb.append(", seen: ").append(J5.quote(b.seen().toString()));
			}
			if (b.held() != null) {
				sb.append(", held: ").append(b.held().json5());
			}
			sb.append(" },\n");
		});
		return sb.append("  },\n}\n").toString();
	}

	public void write(Path file) throws IOException {
		J5.writeAtomically(file, text());
	}
}
