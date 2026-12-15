package io.github.harrythecake.cakeconfighub.shared;

import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The settings tree of the Shared settings page and the mod pages (UI redesign, author 2026-12-09), loader-free:
 * folders (Minecraft → Key bindings / Video / …, Mods → each mod → its sections) with settings as leaves, and the rules
 * behind its check boxes.
 * <ul>
 * <li><b>Ticked</b> = the setting travels with the profile; <b>unticked</b> = it stays in this instance, which is a
 * {@link InstanceState#pins pin} (same storage, same sync behaviour).</li>
 * <li>A folder's box ({@link #check}) is ticked when every setting inside is, empty when none is, and a dash when some
 * are. Clicking it ({@link #clickTicks}) ticks everything inside unless everything already is, then it unticks all.</li>
 * <li><b>New settings follow their folder</b> ({@link #follow}): a setting that appears later starts unticked only when
 * every setting already seen in its folder is unticked.</li>
 * <li>The <b>This PC</b> column ({@link #showThisPc}) shows once the profile has been used on a second PC (or a cloud
 * storage is on); its folder buttons use the same three looks over the ticked settings inside ({@link #deviceCheck}).</li>
 * </ul>
 */
public final class SettingTree {
	/** The top folders and the vanilla ones (segments of a setting's folder path). */
	public static final String MINECRAFT = "minecraft";
	public static final String MODS = "mods";
	public static final String KEYS = "keys";
	public static final String VIDEO = "video";
	public static final String CONTROLS = "controls";
	public static final String CHAT = "chat";
	public static final String SOUND = "sound";
	public static final String SKIN = "skin";
	public static final String INTERFACE = "interface";
	/** Joins path segments into a folder's id (segments may hold any other character). */
	public static final String SEP = "\u001f";

	/** A folder's box (and a This PC folder button): every setting inside, some, none. */
	public enum Check { ALL, SOME, NONE }

	/** One setting and where it sits: its folders from the top ({@code ["minecraft", "keys", "key.categories.movement"]}). */
	public record Item(String id, List<String> folders) {
		public Item {
			folders = List.copyOf(folders);
		}
	}

	/** A folder (with children) or a setting (a leaf). */
	public static final class Node {
		/** A folder: its path id (segments joined by {@link #SEP}; "" = the root). A leaf: the setting id. */
		public final String id;
		/** A folder: its own segment ("keys"); a leaf: the setting id. */
		public final String name;
		public final Node parent;
		public final boolean leaf;
		public final int depth;
		public final List<Node> children = new ArrayList<>();
		private final Map<String, Node> folders = new LinkedHashMap<>();

		Node(String id, String name, Node parent, boolean leaf) {
			this.id = id;
			this.name = name;
			this.parent = parent;
			this.leaf = leaf;
			this.depth = parent == null ? -1 : parent.depth + 1;
		}

		/** The folder's segments from the top (empty for the root; a leaf: its folder's). */
		public List<String> path() {
			List<String> out = new ArrayList<>();
			for (Node n = leaf ? parent : this; n != null && n.parent != null; n = n.parent) {
				out.add(0, n.name);
			}
			return out;
		}

		/** Every setting id inside (a leaf: itself), in tree order. */
		public List<String> leaves() {
			List<String> out = new ArrayList<>();
			collect(this, out);
			return out;
		}

		private static void collect(Node n, List<String> out) {
			if (n.leaf) {
				out.add(n.id);
				return;
			}
			n.children.forEach(c -> collect(c, out));
		}

		/** The folder at this child segment, or null. */
		public Node folder(String segment) {
			return folders.get(segment);
		}

		@Override
		public String toString() {
			return (leaf ? "leaf " : "folder ") + id;
		}
	}

	private SettingTree() {
	}

	/** The folder id of a path. */
	public static String folderId(List<String> segments) {
		return String.join(SEP, segments);
	}

	/**
	 * Builds the tree; folders and settings keep the order they first appear in (the caller orders the items). A setting
	 * id given twice is kept once (the first).
	 */
	public static Node build(Collection<Item> items) {
		Node root = new Node("", "", null, false);
		Set<String> seen = new HashSet<>();
		for (Item it : items) {
			if (!seen.add(it.id())) {
				continue;
			}
			Node at = root;
			List<String> path = new ArrayList<>();
			for (String seg : it.folders()) {
				path.add(seg);
				Node f = at.folders.get(seg);
				if (f == null) {
					f = new Node(folderId(path), seg, at, false);
					at.folders.put(seg, f);
					at.children.add(f);
				}
				at = f;
			}
			at.children.add(new Node(it.id(), it.id(), at, true));
		}
		return root;
	}

	/** The folder at a path, or null. */
	public static Node find(Node root, List<String> path) {
		Node at = root;
		for (String seg : path) {
			at = at.folder(seg);
			if (at == null) {
				return null;
			}
		}
		return at;
	}

	/** Every folder under {@code n} (not {@code n} itself), parents before children. */
	public static List<Node> folders(Node n) {
		List<Node> out = new ArrayList<>();
		for (Node c : n.children) {
			if (!c.leaf) {
				out.add(c);
				out.addAll(folders(c));
			}
		}
		return out;
	}

	// ---- check boxes ----

	/** A box over the settings inside: ALL ticked, SOME (a dash), NONE. A folder without settings counts as NONE. */
	public static Check check(Node n, Predicate<String> ticked) {
		return checkOf(n.leaves(), ticked);
	}

	/** The look of a set of settings: every one ticked, some, none (an empty set is NONE). */
	public static Check checkOf(Collection<String> ids, Predicate<String> ticked) {
		int on = 0;
		for (String id : ids) {
			if (ticked.test(id)) {
				on++;
			}
		}
		return ids.isEmpty() || on == 0 ? Check.NONE : on == ids.size() ? Check.ALL : Check.SOME;
	}

	/**
	 * What a click on a box does: ticked (ALL) unticks everything inside; empty or dashed ticks everything inside. Returns
	 * the value every setting inside gets.
	 */
	public static boolean clickTicks(Check now) {
		return now != Check.ALL;
	}

	/**
	 * A folder's This PC button over the <b>ticked</b> settings inside (an unticked setting has no This PC button): ALL
	 * device-only, SOME, NONE; null when nothing inside is ticked (the button is hidden).
	 */
	public static Check deviceCheck(Node n, Predicate<String> ticked, Predicate<String> deviceOnly) {
		List<String> on = n.leaves().stream().filter(ticked).toList();
		return on.isEmpty() ? null : checkOf(on, deviceOnly);
	}

	// ---- new settings follow their folder ----

	/**
	 * The new settings (not in {@code seen}) that start unticked: those whose folder's settings already seen are all
	 * unticked (in {@code unticked}). A new setting in a folder with nothing seen yet (a new mod, a new key category)
	 * follows the nearest folder above it that has settings seen; with nothing seen anywhere above it, it starts ticked
	 * (travels, as every setting did before the tree). A dashed folder's new settings start ticked.
	 */
	public static Set<String> follow(Collection<Item> items, Set<String> seen, Set<String> unticked) {
		Node root = build(items);
		Set<String> out = new LinkedHashSet<>();
		for (String id : root.leaves()) {
			if (seen.contains(id)) {
				continue;
			}
			Node leaf = leafOf(root, id);
			for (Node f = leaf == null ? null : leaf.parent; f != null; f = f.parent) {
				List<String> known = f.leaves().stream().filter(seen::contains).toList();
				if (!known.isEmpty()) {
					if (known.stream().allMatch(unticked::contains)) {
						out.add(id);
					}
					break;
				}
			}
		}
		return out;
	}

	private static Node leafOf(Node n, String id) {
		for (Node c : n.children) {
			if (c.leaf) {
				if (c.id.equals(id)) {
					return c;
				}
			} else {
				Node f = leafOf(c, id);
				if (f != null) {
					return f;
				}
			}
		}
		return null;
	}

	// ---- the This PC column ----

	/**
	 * Whether the page shows the This PC column: once the profile has been used on a second PC (a device part from
	 * another device id: every PC that syncs writes one, for the video options that are device-only by default), when a
	 * setting has a device-only mark made by hand (so it can be undone), or when {@code cloud} (signed in to a CakeCloud
	 * server on this PC, or a cloud storage picked in this instance; ADR 0025). Null profile = no.
	 */
	public static boolean showThisPc(Profile p, String deviceId, boolean cloud) {
		if (cloud) {
			return true;
		}
		if (p == null) {
			return false;
		}
		if (!p.deviceOnly.isEmpty()) {
			return true;
		}
		for (Map.Entry<String, Map<String, Profile.Entry>> d : p.device.entrySet()) {
			if (!d.getKey().equals(deviceId) && !d.getValue().isEmpty()) {
				return true;
			}
		}
		for (Map.Entry<String, Map<String, io.github.harrythecake.cakeconfighub.json.JValue>> u : p.unreadable.entrySet()) {
			if (!u.getKey().equals("settings") && !u.getKey().equals(deviceId) && !u.getValue().isEmpty()) {
				return true;
			}
		}
		return false;
	}

	// ---- where a setting sits ----

	/**
	 * The vanilla folder of a section of the built-in {@code minecraft} maps: "Video (this device)" and "Video" → video,
	 * "Controls", "Chat, language and accessibility" (and the hub map's "options.chat.title") → chat, "Sound", "Skin and
	 * hand", the hub map's untitled section → interface. Another title is its own folder.
	 */
	public static String vanillaFolder(String sectionTitle) {
		String t = sectionTitle == null ? "" : sectionTitle.trim().toLowerCase(Locale.ROOT);
		if (t.isEmpty()) {
			return INTERFACE;
		}
		if (t.startsWith("video")) {
			return VIDEO;
		}
		if (t.startsWith("controls")) {
			return CONTROLS;
		}
		if (t.startsWith("chat") || t.equals("options.chat.title")) {
			return CHAT;
		}
		if (t.startsWith("sound") || t.startsWith("music")) {
			return SOUND;
		}
		if (t.startsWith("skin")) {
			return SKIN;
		}
		return sectionTitle.trim();
	}

	/** The folders of a map's option: Minecraft → its vanilla folder, or Mods → the mod → the option's section (if titled). */
	public static List<String> folders(Group group, String modId, ConfigMap map, ConfigMap.Option option) {
		String section = sectionOf(map, option);
		if (group == Group.VANILLA) {
			return List.of(MINECRAFT, vanillaFolder(section));
		}
		return section.isBlank() ? List.of(MODS, modId) : List.of(MODS, modId, section);
	}

	/** The title of the section that holds the option ("" = untitled or none). */
	public static String sectionOf(ConfigMap map, ConfigMap.Option option) {
		for (ConfigMap.Section s : map.sections) {
			for (ConfigMap.Option o : s.options()) {
				if (o == option || o.key.equals(option.key)) {
					return s.title() == null ? "" : s.title();
				}
			}
		}
		return "";
	}

	/** The folders of a cross-mod setting ({@link CrossMod}): Mods → its namespace ("recipeviewer"). */
	public static List<String> crossModFolders(String id) {
		return List.of(MODS, id.substring(0, id.indexOf(':')));
	}

	/** The folders of a key binding: Minecraft → Key bindings → its category (when known). */
	public static List<String> keyFolders(String category) {
		return category == null || category.isBlank() ? List.of(MINECRAFT, KEYS) : List.of(MINECRAFT, KEYS, category);
	}

	/** Which group a top folder belongs to: Minecraft → Key bindings = keys, the rest of Minecraft = vanilla, Mods = mods. */
	public static Group groupOf(List<String> path) {
		if (path.isEmpty()) {
			return null;
		}
		if (path.get(0).equals(MODS)) {
			return Group.MODS;
		}
		if (path.get(0).equals(MINECRAFT) && path.size() > 1) {
			return path.get(1).equals(KEYS) ? Group.KEYS : Group.VANILLA;
		}
		return null;
	}
}
