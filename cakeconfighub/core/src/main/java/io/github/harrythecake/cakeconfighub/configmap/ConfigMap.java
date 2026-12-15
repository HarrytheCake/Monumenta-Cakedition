package io.github.harrythecake.cakeconfighub.configmap;

import io.github.harrythecake.cakeconfighub.json.JValue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A config map: one JSON5 file describing another mod's config file for CakeConfighub (ADR 0011, glossary "Config map").
 *
 * <pre>
 * {
 *   format: 1,
 *   mod: "zoomify",              // mod id ("minecraft" for options.txt); a list when loaders use different ids
 *   versions: ">=2.13 &lt;3",      // mod versions it fits (VersionRange); others are skipped
 *   file: "config/zoomify.json", // relative to the game folder
 *   type: "json",                // json | json5 | toml | options | properties | ini | css (EMI's emi.css)
 *   reload: "auto",              // auto (the mod's reload hook, else after a restart) | restart
 *   hub: true,                   // false = pack defaults only, not on the hub page
 *   title: "Zoomify",            // text or a translation key
 *   share: true,                 // shared settings (ADR 0018): false = never shared
 *   shareAs: "zoomify",          // the setting ids' namespace (default: the map id)
 *   group: "mods",               // vanilla | mods (default: vanilla for "minecraft", else mods)
 *   device: false,               // true = every option device-only by default (an option's own device wins)
 *   sections: [ { title: "…", options: [ { key: "initialZoom", type: "int", min: 1, max: 10, label: "…" } ] } ],
 * }
 * </pre>
 *
 * Shared settings per option: {@code shareId} (the id's part after the namespace, for a key the mod renamed; a full id
 * with ":" replaces the whole id), {@code share: false}, {@code device: true} (device-only by default),
 * {@code scale}/{@code offset} (numbers: shared value = file value × scale + offset), {@code rename} (enums: the
 * file's value as written in {@code values} → the shared name) and {@code invert} (bools: the file's switch means the
 * opposite of the shared one, e.g. {@code disableWind} sharing as {@code windEnabled}; author 2026-12-09). A map may give {@code keyAliases}
 * ({ "<binding name here>": "<binding name in the profile>" }) for key bindings renamed between versions.
 * {@code gameplay: true} (on the map or on one option; author 2026-12-09) marks a setting that changes how the game or a
 * modpack plays (energy output, recipes, difficulty, …), not a player's preference: it is never shared (never in a
 * profile, never pulled), the pack's own value always stays, and no other map may share the same key of the same file.
 * The hub still shows and edits it, with a marker.
 *
 * Option types: bool, int, float (min, max, step), enum (values: scalars or {value, label}), string (optional
 * {@code pattern}: a Java regex the whole value must match; a map whose pattern doesn't compile is refused), colour
 * (colourAs: "string" = "#RRGGBB" / "#AARRGGBB" with alpha: true, or "int"), key (a mod's own hotkey; {@code format}:
 * vanilla | malilib | rei | emi, see {@link KeyFormat}; shared like a vanilla key binding). Option keys are dotted paths
 * ("overlay.overlayTextScale"; "\." for a dot inside a key) or a list of keys. {@code default} is the option's own
 * default for "Reset this mod" where the pack sets none.
 */
public final class ConfigMap {
	/**
	 * What a string option without {@code pattern} accepts <b>from a shared-settings profile</b> (profiles are untrusted:
	 * another PC, a cloud): a plain word of letters, digits and {@code _ . : -}, 1 to 64 characters. The hub and pack
	 * defaults aren't limited by it (the player and the pack write those themselves).
	 */
	public static final Pattern DEFAULT_SHARED_TEXT = Pattern.compile("[A-Za-z0-9_.:-]{1,64}");

	/** A map that can't be used at all (a pattern that doesn't compile). */
	private static final class BadMap extends RuntimeException {
		BadMap(String message) {
			super(message, null, false, false);
		}
	}

	public final String source;
	/** The first mod id (for messages); {@link #mods} has every id the mod may have. */
	public final String mod;
	public final List<String> mods;
	public final VersionRange versions;
	public final String file;
	public final Format type;
	public final boolean reloadable;
	public final boolean hub;
	public final String title;
	public final List<Section> sections;
	/** Shared settings (ADR 0018): whether this map's options are shared at all. */
	public final boolean share;
	/** The setting ids' namespace, or null for the map id. */
	public final String shareAs;
	/** "vanilla", "mods", or null for the default (vanilla for the "minecraft" mod). */
	public final String group;
	/** Key binding names here → the name the profile uses (bindings renamed between versions). */
	public final Map<String, String> keyAliases;

	public record Section(String title, List<Option> options) {
	}

	public record Choice(Object value, String label) {
	}

	public enum Kind {
		BOOL, INT, FLOAT, ENUM, STRING, COLOUR, KEY;

		static Kind of(String s) {
			return switch (s) {
				case "bool", "boolean" -> BOOL;
				case "int", "integer" -> INT;
				case "float", "number", "double" -> FLOAT;
				case "enum" -> ENUM;
				case "string", "text" -> STRING;
				case "colour", "color" -> COLOUR;
				case "key" -> KEY;
				default -> null;
			};
		}
	}

	private ConfigMap(String source, List<String> mods, VersionRange versions, String file, Format type, boolean reloadable,
			boolean hub, String title, List<Section> sections, boolean share, String shareAs, String group, Map<String, String> keyAliases) {
		this.source = source;
		this.mods = mods;
		this.mod = mods.get(0);
		this.versions = versions;
		this.file = file;
		this.type = type;
		this.reloadable = reloadable;
		this.hub = hub;
		this.title = title;
		this.sections = sections;
		this.share = share;
		this.shareAs = shareAs;
		this.group = group;
		this.keyAliases = keyAliases;
	}

	/** The first of {@link #mods} that is loaded, or null. */
	public String loadedId(java.util.function.Predicate<String> loaded) {
		for (String id : mods) {
			if (loaded.test(id)) {
				return id;
			}
		}
		return null;
	}

	/** Every option, in order. */
	public List<Option> options() {
		List<Option> out = new ArrayList<>();
		for (Section s : sections) {
			out.addAll(s.options);
		}
		return out;
	}

	/** The option with this key (as written in the map), or null. */
	public Option option(String key) {
		for (Section s : sections) {
			for (Option o : s.options) {
				if (o.key.equals(key)) {
					return o;
				}
			}
		}
		return null;
	}

	/** The map, or null when it can't be used; problems name the map's source and line. */
	public record Read(ConfigMap map, List<String> problems) {
	}

	/** Reads a parsed map file; bad options are left out (with a problem), a map without mod/file/type is null. */
	public static Read read(JValue root, String source) {
		List<String> problems = new ArrayList<>();
		if (!(root instanceof JValue.JObject o)) {
			problems.add(source + ": a config map is an object { … }");
			return new Read(null, problems);
		}
		if (o.get("format") instanceof JValue.JNumber n && n.value > 1) {
			problems.add(o.get("format").where() + ": format " + (int) n.value + " is newer than this CakeConfighub (1)");
			return new Read(null, problems);
		}
		List<String> mods = new ArrayList<>();
		if (o.get("mod") instanceof JValue.JArray ids) {
			for (JValue id : ids.list) {
				if (id instanceof JValue.JString s && !s.value.isBlank()) {
					mods.add(s.value);
				}
			}
		} else if (str(o, "mod") != null && !str(o, "mod").isBlank()) {
			mods.add(str(o, "mod"));
		}
		String file = str(o, "file");
		Format type = str(o, "type") == null ? null : Format.of(str(o, "type"));
		if (mods.isEmpty()) {
			problems.add(o.where() + ": missing \"mod\" (the mod id, or a list of ids)");
		}
		if (file == null || file.isBlank() || file.contains("..") || file.startsWith("/") || file.matches("^[A-Za-z]:.*")) {
			problems.add(o.where() + ": \"file\" must be a path inside the game folder, e.g. \"config/zoomify.json\"");
			file = null;
		}
		if (type == null) {
			problems.add(o.where() + ": \"type\" must be one of json, json5, toml, options, properties, ini, css");
		}
		VersionRange versions = VersionRange.ANY;
		if (str(o, "versions") != null) {
			try {
				versions = VersionRange.parse(str(o, "versions"));
			} catch (IllegalArgumentException e) {
				problems.add(o.get("versions").where() + ": " + e.getMessage());
				return new Read(null, problems);
			}
		}
		if (mods.isEmpty() || file == null || type == null) {
			return new Read(null, problems);
		}
		String reload = str(o, "reload");
		if (reload != null && !reload.equals("auto") && !reload.equals("restart")) {
			problems.add(o.get("reload").where() + ": \"reload\" is auto or restart");
		}
		boolean hub = !(o.get("hub") instanceof JValue.JBool b) || b.value;
		boolean mapDevice = o.get("device") instanceof JValue.JBool db && db.value;
		boolean mapGameplay = false;
		if (o.get("gameplay") instanceof JValue.JBool gb) {
			mapGameplay = gb.value;
		} else if (o.get("gameplay") != null) {
			problems.add(o.get("gameplay").where() + ": \"gameplay\" is true or false");
		}
		String title = str(o, "title") != null ? str(o, "title") : mods.get(0);
		List<Section> sections = new ArrayList<>();
		try {
			readSections(o, type, mapDevice, mapGameplay, sections, problems);
		} catch (BadMap e) {
			problems.add(e.getMessage() + "; the map is not used");
			return new Read(null, problems);
		}
		boolean share = !(o.get("share") instanceof JValue.JBool sb) || sb.value;
		if (mapGameplay) {
			if (o.get("share") instanceof JValue.JBool sb && sb.value || o.get("device") != null || o.get("shareAs") != null) {
				problems.add(o.get("gameplay").where() + ": a gameplay map isn't shared; \"share\", \"device\" and \"shareAs\" are ignored");
			}
			share = false;
		}
		String shareAs = str(o, "shareAs");
		if (shareAs != null && (shareAs.isBlank() || shareAs.contains(":"))) {
			problems.add(o.get("shareAs").where() + ": \"shareAs\" is a namespace without \":\"");
			shareAs = null;
		}
		String group = str(o, "group");
		if (group != null && !group.equals("vanilla") && !group.equals("mods")) {
			problems.add(o.get("group").where() + ": \"group\" is vanilla or mods");
			group = null;
		}
		Map<String, String> aliases = new LinkedHashMap<>();
		if (o.get("keyAliases") instanceof JValue.JObject ka) {
			for (Map.Entry<String, JValue> a : ka.map.entrySet()) {
				if (a.getValue() instanceof JValue.JString as && as.value.contains(":")) {
					// a map renames a binding; it never moves one into another namespace (cross-mod ids are CakeConfighub's own)
					problems.add(a.getValue().where() + ": keyAliases: \"" + as.value + "\" is a binding name, without \":\"");
				} else if (a.getValue() instanceof JValue.JString as && !as.value.isBlank()) {
					aliases.put(a.getKey(), as.value);
				} else {
					problems.add(a.getValue().where() + ": keyAliases: \"" + a.getKey() + "\" needs the binding's name in the profile");
				}
			}
		} else if (o.get("keyAliases") != null) {
			problems.add(o.get("keyAliases").where() + ": \"keyAliases\" is { \"<name here>\": \"<name in the profile>\" }");
		}
		return new Read(new ConfigMap(source, List.copyOf(mods), versions, file, type, !"restart".equals(reload), hub, title,
				List.copyOf(sections), share, shareAs, group, Map.copyOf(aliases)), problems);
	}

	private static void readSections(JValue.JObject o, Format type, boolean mapDevice, boolean mapGameplay, List<Section> sections,
			List<String> problems) {
		if (o.get("sections") instanceof JValue.JArray arr) {
			for (JValue sv : arr.list) {
				if (!(sv instanceof JValue.JObject so)) {
					problems.add(sv.where() + ": a section is an object { title, options }");
					continue;
				}
				sections.add(new Section(str(so, "title") != null ? str(so, "title") : "", options(so.get("options"), type, mapDevice, mapGameplay, problems)));
			}
		} else if (o.get("options") != null) {
			sections.add(new Section("", options(o.get("options"), type, mapDevice, mapGameplay, problems)));  // a map with one section
		} else {
			problems.add(o.where() + ": no \"sections\" (or \"options\")");
		}
	}

	private static List<Option> options(JValue v, Format type, boolean mapDevice, boolean mapGameplay, List<String> problems) {
		List<Option> out = new ArrayList<>();
		if (!(v instanceof JValue.JArray arr)) {
			if (v != null) {
				problems.add(v.where() + ": \"options\" is a list");
			}
			return out;
		}
		for (JValue ov : arr.list) {
			Option opt = Option.read(ov, type, mapDevice, mapGameplay, problems);
			if (opt != null) {
				out.add(opt);
			}
		}
		return List.copyOf(out);
	}

	static String str(JValue.JObject o, String key) {
		return o.get(key) instanceof JValue.JString s ? s.value : null;
	}

	/**
	 * How an option is shared (ADR 0018): {@code id} = shareId (null = the key), {@code on} = shared at all,
	 * {@code device} = device-only by default, numbers as file × scale + offset, enum values renamed (file value as
	 * written in the map → shared name), bools inverted ({@code invert}: shared = not file).
	 */
	public record Share(String id, boolean on, boolean device, double scale, double offset, Map<String, String> rename,
			boolean invert, boolean gameplay) {
		public static final Share DEFAULT = new Share(null, true, false, 1, 0, Map.of(), false, false);
		/** A gameplay option: never shared. */
		public static final Share GAMEPLAY = new Share(null, false, false, 1, 0, Map.of(), false, true);
	}

	/** One mapped option of the file. */
	public static final class Option {
		public final String key;
		public final List<String> path;
		public final Kind kind;
		public final Format format;
		public final String label;
		public final Double min;
		public final Double max;
		public final Double step;
		public final List<Choice> choices;
		/** The typed default (as {@link #read} returns), or null. */
		public final Object fallback;
		public final boolean colourAsInt;
		public final boolean alpha;
		public final Share share;
		/** String options: the regex the whole value must match ({@code pattern} in the map), or null for none. */
		public final Pattern pattern;
		/** Key options: how the mod writes the hotkey ({@code format} in the map); null for other kinds. */
		public final KeyFormat keyFormat;

		private Option(String key, List<String> path, Kind kind, Format format, String label, Double min, Double max,
				Double step, List<Choice> choices, Object fallback, boolean colourAsInt, boolean alpha, Share share, Pattern pattern,
				KeyFormat keyFormat) {
			this.key = key;
			this.path = path;
			this.kind = kind;
			this.format = format;
			this.label = label;
			this.min = min;
			this.max = max;
			this.step = step;
			this.choices = choices;
			this.fallback = fallback;
			this.colourAsInt = colourAsInt;
			this.alpha = alpha;
			this.share = share;
			this.pattern = pattern;
			this.keyFormat = keyFormat;
		}

		static Option read(JValue v, Format format, boolean mapDevice, boolean mapGameplay, List<String> problems) {
			if (!(v instanceof JValue.JObject o)) {
				problems.add(v.where() + ": an option is an object { key, type, label }");
				return null;
			}
			String key;
			List<String> path;
			if (o.get("key") instanceof JValue.JArray keys) {
				List<String> parts = new ArrayList<>();
				for (JValue k : keys.list) {
					if (!(k instanceof JValue.JString s)) {
						problems.add(k.where() + ": a key list holds texts");
						return null;
					}
					parts.add(s.value);
				}
				if (parts.isEmpty()) {
					problems.add(o.where() + ": empty \"key\"");
					return null;
				}
				path = List.copyOf(parts);
				key = String.join(".", parts);
			} else if (str(o, "key") != null && !str(o, "key").isEmpty()) {
				key = str(o, "key");
				path = format.flatKeys() ? List.of(key) : ConfigDoc.path(key);
			} else {
				problems.add(o.where() + ": missing \"key\"");
				return null;
			}
			if (format == Format.CSS && path.size() != 2) {
				problems.add(o.where() + ": option " + key + ": a css key is section.key (\"general.help-level\")");
				return null;
			}
			Kind kind = str(o, "type") == null ? null : Kind.of(str(o, "type").toLowerCase(Locale.ROOT));
			if (kind == null) {
				problems.add(o.where() + ": option " + key + ": \"type\" must be bool, int, float, enum, string, colour or key");
				return null;
			}
			Double min = num(o, "min"), max = num(o, "max"), step = num(o, "step");
			List<Choice> choices = new ArrayList<>();
			if (kind == Kind.ENUM) {
				if (!(o.get("values") instanceof JValue.JArray vals) || vals.list.isEmpty()) {
					problems.add(o.where() + ": option " + key + ": an enum needs \"values\"");
					return null;
				}
				for (JValue c : vals.list) {
					if (c instanceof JValue.JObject co) {
						Object cv = scalar(co.get("value"));
						if (cv == null) {
							problems.add(co.where() + ": option " + key + ": a choice needs a \"value\"");
							continue;
						}
						choices.add(new Choice(cv, str(co, "label") != null ? str(co, "label") : String.valueOf(cv)));
					} else {
						Object cv = scalar(c);
						if (cv == null) {
							problems.add(c.where() + ": option " + key + ": a choice is a text, number, true/false or { value, label }");
							continue;
						}
						choices.add(new Choice(cv, display(cv)));
					}
				}
			}
			Pattern pattern = null;
			if (o.get("pattern") != null) {
				if (kind != Kind.STRING) {
					problems.add(o.get("pattern").where() + ": option " + key + ": \"pattern\" is for string options");
				} else if (!(o.get("pattern") instanceof JValue.JString ps) || ps.value.isEmpty()) {
					throw new BadMap(o.get("pattern").where() + ": option " + key + ": \"pattern\" is a regular expression (text)");
				} else {
					try {
						pattern = Pattern.compile(ps.value);
					} catch (PatternSyntaxException e) {
						throw new BadMap(o.get("pattern").where() + ": option " + key + ": \"pattern\" doesn't compile: "
								+ e.getDescription());
					}
				}
			}
			KeyFormat keyFormat = null;
			if (kind == Kind.KEY) {
				keyFormat = KeyFormat.of(str(o, "format"));
				if (keyFormat == null) {
					problems.add(o.where() + ": option " + key + ": a key needs \"format\": " + KeyFormat.ids());
					return null;
				}
				if (!keyFormat.fields().isEmpty() && format.flatKeys()) {
					problems.add(o.where() + ": option " + key + ": format " + keyFormat.id + " keeps a key in several fields of an object;"
							+ " a " + format.id + " file has none");
					return null;
				}
			} else if (o.get("format") != null) {
				problems.add(o.get("format").where() + ": option " + key + ": \"format\" is for key options");
			}
			String colourAs = str(o, "colourAs") != null ? str(o, "colourAs") : str(o, "colorAs");
			boolean alpha = o.get("alpha") instanceof JValue.JBool b && b.value;
			Share share = share(o, key, kind, choices, mapDevice, mapGameplay, problems);
			Option opt = new Option(key, path, kind, format, str(o, "label") != null ? str(o, "label") : key, min, max, step,
					List.copyOf(choices), null, "int".equals(colourAs), alpha, share, pattern, keyFormat);
			Object fallback = o.get("default") == null ? null : opt.read(fileValue(scalar(o.get("default")), format));
			if (o.get("default") != null && fallback == null) {
				problems.add(o.get("default").where() + ": option " + key + ": the default doesn't fit the option's type");
			}
			return fallback == null ? opt : new Option(key, path, kind, format, opt.label, min, max, step, opt.choices,
					fallback, opt.colourAsInt, alpha, share, pattern, keyFormat);
		}

		private static Share share(JValue.JObject o, String key, Kind kind, List<Choice> choices, boolean mapDevice, boolean mapGameplay,
				List<String> problems) {
			boolean gameplay = mapGameplay;
			if (o.get("gameplay") instanceof JValue.JBool g) {
				if (mapGameplay && !g.value) {
					problems.add(g.where() + ": option " + key + ": the map is gameplay; an option can't opt out");
				}
				gameplay = gameplay || g.value;
			} else if (o.get("gameplay") != null) {
				problems.add(o.get("gameplay").where() + ": option " + key + ": \"gameplay\" is true or false");
			}
			if (gameplay) {
				for (String f : List.of("shareId", "share", "device", "scale", "offset", "rename", "invert")) {
					if (o.get(f) != null) {
						problems.add(o.get(f).where() + ": option " + key + ": a gameplay option isn't shared; \"" + f + "\" is ignored");
					}
				}
				return Share.GAMEPLAY;
			}
			if (o.get("shareId") == null && o.get("share") == null && o.get("device") == null && o.get("scale") == null
					&& o.get("offset") == null && o.get("rename") == null && o.get("invert") == null) {
				return mapDevice ? new Share(null, true, true, 1, 0, Map.of(), false, false) : Share.DEFAULT;
			}
			String id = str(o, "shareId");
			if (o.get("shareId") != null && (id == null || id.isBlank())) {
				problems.add(o.get("shareId").where() + ": option " + key + ": \"shareId\" is a text");
				id = null;
			}
			boolean on = !(o.get("share") instanceof JValue.JBool b) || b.value;
			boolean device = o.get("device") instanceof JValue.JBool d ? d.value : mapDevice;
			double scale = 1, offset = 0;
			if (o.get("scale") != null || o.get("offset") != null) {
				if (kind != Kind.INT && kind != Kind.FLOAT) {
					problems.add(o.where() + ": option " + key + ": \"scale\"/\"offset\" are for int and float options");
				} else {
					Double sc = num(o, "scale"), of = num(o, "offset");
					if (sc != null && sc != 0) {
						scale = sc;
					} else if (o.get("scale") != null) {
						problems.add(o.get("scale").where() + ": option " + key + ": \"scale\" is a number other than 0");
					}
					if (of != null) {
						offset = of;
					}
				}
			}
			Map<String, String> rename = new LinkedHashMap<>();
			if (o.get("rename") instanceof JValue.JObject r) {
				if (kind != Kind.ENUM) {
					problems.add(r.where() + ": option " + key + ": \"rename\" is for enum options");
				} else {
					for (Map.Entry<String, JValue> e : r.map.entrySet()) {
						boolean known = choices.stream().anyMatch(c -> display(c.value).equals(e.getKey()));
						if (!known || !(e.getValue() instanceof JValue.JString to) || to.value.isBlank() || rename.containsValue(to.value)) {
							problems.add(e.getValue().where() + ": option " + key + ": rename \"" + e.getKey()
									+ "\" needs one of the values and a new name of its own");
							continue;
						}
						rename.put(e.getKey(), to.value);
					}
				}
			} else if (o.get("rename") != null) {
				problems.add(o.get("rename").where() + ": option " + key + ": \"rename\" is { \"<value>\": \"<shared name>\" }");
			}
			boolean invert = false;
			if (o.get("invert") instanceof JValue.JBool inv) {
				if (kind != Kind.BOOL) {
					problems.add(inv.where() + ": option " + key + ": \"invert\" is for bool options");
				} else {
					invert = inv.value;
				}
			} else if (o.get("invert") != null) {
				problems.add(o.get("invert").where() + ": option " + key + ": \"invert\" is true or false");
			}
			return new Share(id, on, device, scale, offset, Map.copyOf(rename), invert, false);
		}

		/** A choice's value as written in the map (the key {@code rename} uses). */
		public static String choiceText(Object value) {
			return display(value);
		}

		private static Double num(JValue.JObject o, String k) {
			return o.get(k) instanceof JValue.JNumber n ? n.value : null;
		}

		private static Object scalar(JValue v) {
			if (v instanceof JValue.JString s) {
				return s.value;
			}
			if (v instanceof JValue.JNumber n) {
				return n.value;
			}
			if (v instanceof JValue.JBool b) {
				return b.value;
			}
			return null;
		}

		/** A map-file scalar as a file of this format would hold it (line formats hold raw text). */
		private static Object fileValue(Object v, Format format) {
			if (v == null || !format.untyped()) {
				return v;
			}
			return v instanceof Number ? ConfigDoc.number(integral(v)) : String.valueOf(v);
		}

		private static Object integral(Object v) {
			if (v instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15) {
				return d.longValue();
			}
			return v;
		}

		private static String display(Object v) {
			return v instanceof Number ? ConfigDoc.number(integral(v)).replaceAll("\\.0$", "") : String.valueOf(v);
		}

		/** A value written in a map or the pack defaults (a JSON5 scalar) as this option's type, or null. */
		public Object typed(Object mapScalar) {
			return read(fileValue(mapScalar, format));
		}

		/**
		 * A value read from the file ({@link ConfigDoc#get}) as this option's type: Boolean, Long (int, colour),
		 * Double (float), the matching choice's value (enum) or String; null when missing or not readable as that.
		 */
		public Object read(Object raw) {
			if (raw == null || raw == ConfigDoc.OTHER) {
				return null;
			}
			if (raw instanceof ConfigDoc.Repeated) {
				return kind == Kind.KEY ? readKey(raw) : null;  // a key written several times: only a hotkey format reads it
			}
			try {
				switch (kind) {
					case BOOL:
						if (raw instanceof Boolean b) {
							return b;
						}
						return "true".equals(raw) ? Boolean.TRUE : "false".equals(raw) ? Boolean.FALSE : null;
					case INT:
						double i = raw instanceof Number n ? n.doubleValue() : Double.parseDouble(raw.toString().trim());
						return i == Math.rint(i) ? (Object) (long) i : null;
					case FLOAT:
						return raw instanceof Number n ? n.doubleValue() : Double.parseDouble(raw.toString().trim());
					case ENUM:
						for (Choice c : choices) {
							if (ConfigDoc.same(c.value, raw) || (format.untyped() && fileValue(c.value, format).equals(raw))) {
								return c.value;
							}
						}
						return null;
					case STRING:
						return raw instanceof String s ? s : null;
					case KEY:
						return readKey(raw);
					case COLOUR:
						if (raw instanceof Number n) {
							long c = n.longValue() & 0xFFFFFFFFL;
							return alpha ? c : c & 0xFFFFFF;
						}
						String s = raw.toString().trim();
						if (s.startsWith("#")) {
							s = s.substring(1);
						} else if (s.startsWith("0x") || s.startsWith("0X")) {
							s = s.substring(2);
						} else if (colourAsInt) {
							long c = Long.parseLong(s) & 0xFFFFFFFFL;
							return alpha ? c : c & 0xFFFFFF;
						}
						if (s.length() != 6 && s.length() != 8) {
							return null;
						}
						long c = Long.parseLong(s, 16);
						return alpha ? (s.length() == 6 ? 0xFF000000L | c : c) : c & 0xFFFFFF;
					default:
						return null;
				}
			} catch (NumberFormatException e) {
				return null;
			}
		}

		/**
		 * A key option's file value (text, or {@link KeyFormat.Fields}) as canonical text ({@link KeyFormat.Hotkey#text}: a key +
	 * modifiers or a key list), or
		 * null when it is a hotkey the canonical form can't hold or not the format at all. Canonical text itself (typed
		 * on the hub, a pack default, a map's {@code default}) is taken too when the format can write it.
		 */
		private String readKey(Object raw) {
			KeyFormat.Parsed p = keyFormat.parse(raw);
			if (p.status() == KeyFormat.Status.KEY) {
				return p.hotkey().text();
			}
			if (raw instanceof String s) {
				KeyFormat.Hotkey c = KeyFormat.hotkey(s.trim());
				if (c != null && keyFormat.expresses(c)) {
					return c.text();
				}
			}
			return null;
		}

		/**
		 * What a key option's file value is ({@link KeyFormat.Status}): null for other kinds or a missing value. A
		 * {@link KeyFormat.Status#COMBO} is a real hotkey CakeConfighub can't share; it stays the player's own.
		 */
		public KeyFormat.Status keyStatus(Object raw) {
			if (kind != Kind.KEY || raw == null) {
				return null;
			}
			return readKey(raw) != null ? KeyFormat.Status.KEY : keyFormat.parse(raw).status();
		}

		/** A typed value (as {@link #read} returns) in the form {@link ConfigDoc#set} writes for this file. */
		public Object toFile(Object typed) {
			Object v = switch (kind) {
				case BOOL -> (Boolean) typed;
				case INT -> ((Number) typed).longValue();
				case FLOAT -> ((Number) typed).doubleValue();
				case ENUM -> integral(typed);
				case STRING -> (String) typed;
				case KEY -> keyFormat.write(KeyFormat.hotkey((String) typed));
				case COLOUR -> {
					long c = ((Number) typed).longValue() & 0xFFFFFFFFL;
					if (!alpha) {
						c &= 0xFFFFFF;
					}
					if (colourAsInt) {
						yield (long) (int) c;  // signed 32-bit, as Java mods store an int colour
					}
					yield alpha ? String.format("#%08X", c) : String.format("#%06X", c);
				}
			};
			return format.untyped() && v instanceof Boolean b ? b.toString() : v;
		}

		/** Whether a typed value is allowed: in range, one of the choices. */
		public boolean allows(Object typed) {
			if (typed == null) {
				return false;
			}
			return switch (kind) {
				case BOOL -> typed instanceof Boolean;
				case INT, FLOAT -> typed instanceof Number n && (min == null || n.doubleValue() >= min)
						&& (max == null || n.doubleValue() <= max);
				case ENUM -> choices.stream().anyMatch(c -> ConfigDoc.same(c.value, typed));
				case STRING -> typed instanceof String s && (pattern == null || pattern.matcher(s).matches());
				case COLOUR -> typed instanceof Number;
				case KEY -> typed instanceof String s && keyFormat.expresses(KeyFormat.hotkey(s));
			};
		}

		/**
		 * Whether a string option takes this text from a shared-settings profile: it matches the option's
		 * {@code pattern}, or, without one, {@link #DEFAULT_SHARED_TEXT}. Other kinds: true (their checks are their own).
		 */
		public boolean takesSharedText(String text) {
			if (kind != Kind.STRING) {
				return true;
			}
			return text != null && (pattern != null ? pattern.matcher(text).matches() : DEFAULT_SHARED_TEXT.matcher(text).matches());
		}
	}
}
