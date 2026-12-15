package io.github.harrythecake.cakeconfighub.shared.discovery;

import io.github.harrythecake.cakeconfighub.shared.CrossMod;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.Limits;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.ProfileTransfer;
import io.github.harrythecake.cakeconfighub.shared.SettingTree;
import io.github.harrythecake.cakeconfighub.shared.SharedText;
import io.github.harrythecake.cakeconfighub.shared.Storage;
import io.github.harrythecake.cakeconfighub.shared.Value;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * First-profile import, M7: what a game folder read by {@link OfflineSettings} would bring (the review screen's tree and
 * counts), and the new profile made from the settings the player kept ticked.
 *
 * <p>The profile is an ordinary one (ADR 0018), the format every sync and CakeCloud read: settings by id, device-only
 * ones (by their maps' default) in this PC's part, each entry's time the source file's (never later than now) and
 * {@code by} the source ("GregTech (Forge)"). A setting this instance doesn't have (a mod that isn't here, another
 * version's binding) goes in all the same: the profile keeps it for the instances that have it. Gameplay options were
 * never read; a value over a {@link Limits} cap is left out. Importing never merges into a profile that exists and never
 * writes to the source folder; using the profile here is the join, a separate step with its backup.
 */
public final class FirstImport {
	/**
	 * One setting the import can bring, where it sits in the tree, whether this instance lists it too, and why this
	 * version can't use its value ({@code misfit}, null = it can: e.g. a GUI scale over this version's range, from a newer
	 * Minecraft). A misfit still goes into the profile when ticked (another instance may take it); the review leaves it
	 * unticked at first.
	 */
	public record Item(LocalSettings.Local local, List<String> folders, boolean here, String misfit) {
		public Item(LocalSettings.Local local, List<String> folders, boolean here) {
			this(local, folders, here, null);
		}

		public String id() {
			return local.id();
		}
	}

	/**
	 * What one folder would bring. {@code source}: its name ({@link InstanceName}); {@code by}: the entries' label;
	 * {@code items} in the read's order (vanilla files, mods' files, key bindings).
	 */
	public record Preview(OfflineSettings.Read read, String source, String by, List<Item> items) {
		public int count() {
			return items.size();
		}

		/** Settings this instance doesn't list (kept in the profile for the others). */
		public int notHere() {
			return (int) items.stream().filter(i -> !i.here()).count();
		}

		public int count(Group g) {
			return (int) items.stream().filter(i -> i.local().group() == g).count();
		}

		public Map<String, Item> byId() {
			Map<String, Item> out = new LinkedHashMap<>();
			items.forEach(i -> out.put(i.id(), i));
			return out;
		}
	}

	/** The profile made: its name, settings in the shared part and in this PC's part, ids left out (over a cap). */
	public record Made(String name, int shared, int device, List<String> left) {
		public int count() {
			return shared + device;
		}
	}

	private FirstImport() {
	}

	/**
	 * {@code hereIds}: the setting ids this instance lists (its maps and key bindings); {@code keyCategory}: a binding
	 * name's category in this game (the folder doesn't say it; null = not known here: Key bindings at the top).
	 */
	public static Preview preview(OfflineSettings.Read read, String source, Set<String> hereIds, Function<String, String> keyCategory) {
		List<Item> items = new ArrayList<>();
		for (LocalSettings.Local l : read.settings()) {
			if (l.value() == null) {
				continue;
			}
			List<String> folders = read.folders().getOrDefault(l.id(), List.of());
			if (l.group() == Group.KEYS && !CrossMod.isCrossMod(l.id())) {
				folders = SettingTree.keyFolders(keyCategory.apply(l.label()));
			}
			items.add(new Item(l, folders, hereIds.contains(l.id()), read.misfits().get(l.id())));
		}
		return new Preview(read, source, by(source, read.mods()), List.copyOf(items));
	}

	/** "GregTech (Forge)": the source's name and its loader when the mod scan could tell. */
	static String by(String source, OfflineMods.Scan mods) {
		if (mods == null || mods.loader() == OfflineMods.Loader.UNKNOWN) {
			return source;
		}
		String loader = switch (mods.loader()) {
			case FABRIC -> "Fabric";
			case QUILT -> "Quilt";
			case FORGE -> "Forge";
			case NEOFORGE -> "NeoForge";
			default -> "";
		};
		return source + " (" + loader + ")";
	}

	/**
	 * The new profile's suggested name: the source's, made a name a profile file can hold (characters a file name can't
	 * hold become spaces), free among {@code taken} ("GregTech (2)"); "Imported" when nothing usable is left.
	 */
	public static String defaultName(String source, List<String> taken) {
		StringBuilder sb = new StringBuilder();
		for (char c : (source == null ? "" : source).toCharArray()) {
			sb.append(c < 0x20 || "<>:\"/\\|?*".indexOf(c) >= 0 ? ' ' : c);
		}
		String name = sb.toString().replaceAll("\\s+", " ").strip();
		if (name.length() > 58) {
			name = name.substring(0, 58).strip();  // room for " (12)"
		}
		while (name.endsWith(".")) {
			name = name.substring(0, name.length() - 1).strip();
		}
		return ProfileTransfer.freeName(name.isEmpty() ? null : name, taken);
	}

	/**
	 * Makes the profile {@code name} from the {@code chosen} settings of the preview and writes it as a new profile
	 * (throws when the name is taken, isn't allowed, or there are more than {@link Limits#SETTINGS}).
	 */
	public static Made create(Storage storage, Preview preview, Collection<String> chosen, String name, Instant now) throws ProfileException {
		String why = Storage.nameProblem(name);
		if (why != null) {
			throw new ProfileException(why);
		}
		Set<String> keep = new HashSet<>(chosen);
		now = now.truncatedTo(java.time.temporal.ChronoUnit.MILLIS);  // as profile times are stored
		Profile p = new Profile(name);
		String device = storage.deviceId();
		int shared = 0, own = 0;
		List<String> left = new ArrayList<>();
		for (Item item : preview.items()) {
			LocalSettings.Local l = item.local();
			if (!keep.contains(l.id())) {
				continue;
			}
			Value v = l.value();
			if (v == null) {
				continue;
			}
			if (Limits.valueProblem(v) != null) {
				left.add(l.id());
				continue;
			}
			Instant at = l.changedAt() == null || l.changedAt().isAfter(now) ? now : l.changedAt();
			p.put(l.id(), new Profile.Entry(v, at, preview.by()), device, l.device());
			if (l.device()) {
				own++;
			} else {
				shared++;
			}
		}
		if (p.settingCount() > Limits.SETTINGS) {
			throw new ProfileException(SharedText.tr("cakeconfighub.log.tooManySettings", name, p.settingCount(), Limits.SETTINGS));
		}
		storage.create(p);
		return new Made(name, shared, own, List.copyOf(left));
	}

	/** For the self-tests and logs: "3 keys, 88 vanilla, 182 mods". */
	public static String counts(Preview p) {
		List<String> parts = new ArrayList<>();
		for (Group g : Group.values()) {
			parts.add(p.count(g) + " " + g.name().toLowerCase(Locale.ROOT));
		}
		return String.join(", ", parts);
	}
}
