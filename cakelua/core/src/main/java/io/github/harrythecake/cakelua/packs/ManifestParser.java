package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.json.JValue;
import io.github.harrythecake.cakelua.json.Json5;
import io.github.harrythecake.cakelua.json.Json5Exception;
import io.github.harrythecake.cakelua.sandbox.ModulePath;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads and checks a {@code cakelua.json5}. Required: {@code id}, {@code version}, {@code api}. Everything else is
 * optional. Problems name the line; unknown keys are warnings, so a manifest written for a newer CakeLua still loads
 * (its {@code api} number decides whether the pack may run).
 */
public final class ManifestParser {
	/** The biggest manifest file read, in bytes. */
	public static final int MAX_BYTES = 64 * 1024;
	public static final int MAX_SETTINGS = 64;
	public static final int MAX_AUTHORS = 16;
	public static final int MAX_REQUIRES = 32;
	public static final Pattern SETTING_ID = Pattern.compile("[a-z0-9_]{1,32}");
	public static final int MAX_KEYS = 16;
	private static final Pattern KEY_NAME = Pattern.compile("[a-z0-9.]{1,32}");
	private static final Pattern MOD_ID = Pattern.compile("[a-z][a-z0-9_-]{0,63}");
	private static final Pattern PACK_ID = Pattern.compile("[a-z0-9_-]{1,64}");
	private static final Set<String> TOP = Set.of("id", "name", "version", "authors", "description", "api", "requires",
			"permissions", "settings", "keys");

	private final String file;
	private final List<String> warnings = new ArrayList<>();

	private ManifestParser(String file) {
		this.file = file;
	}

	/**
	 * @param file What problems call the file ({@code hello/cakelua.json5}).
	 */
	public static Manifest parse(byte[] bytes, String file) throws ManifestException {
		if (bytes.length > MAX_BYTES) throw new ManifestException(file, -1, "the manifest is bigger than " + MAX_BYTES + " bytes");
		return new ManifestParser(file).read(new String(bytes, StandardCharsets.UTF_8));
	}

	private Manifest read(String text) throws ManifestException {
		JValue root;
		try {
			root = Json5.parse(text, file);
		} catch (Json5Exception e) {
			throw new ManifestException(file, e.line, e.problem);
		}
		if (!(root instanceof JValue.JObject o)) throw problem(root, "the manifest must be an object { … }");
		for (String key : o.map.keySet()) {
			if (!TOP.contains(key)) warnings.add(file + ":" + o.keyLine(key) + ": unknown key '" + cut(key, 64) + "' (ignored)");
		}

		String id = string(o, "id", true, 64);
		if (!ModulePath.isPackId(id)) throw problem(o.get("id"), "id '" + id + "' must be 1–64 lowercase letters, digits, _ or -");
		String name = string(o, "name", false, 64);
		String versionText = string(o, "version", true, 64);
		Version version = Version.parse(versionText);
		if (version == null) throw problem(o.get("version"), "version '" + versionText + "' isn't a version like 1.0.0");
		String description = string(o, "description", false, 1024);

		JValue apiValue = o.get("api");
		if (apiValue == null) throw new ManifestException(file, o.line, "missing 'api' (the CakeLua API version, 1)");
		if (!(apiValue instanceof JValue.JNumber n) || n.value != Math.floor(n.value) || n.value < 1 || n.value > 1000) {
			throw problem(apiValue, "'api' must be a whole number from 1");
		}
		int api = (int) n.value;

		List<String> authors = new ArrayList<>();
		JValue a = o.get("authors");
		if (a instanceof JValue.JString s) {
			authors.add(cut(s.value, 64));
		} else if (a instanceof JValue.JArray arr) {
			if (arr.list.size() > MAX_AUTHORS) throw problem(arr, "at most " + MAX_AUTHORS + " authors");
			for (JValue v : arr.list) {
				if (!(v instanceof JValue.JString s)) throw problem(v, "authors must be text");
				authors.add(cut(s.value, 64));
			}
		} else if (a != null) {
			throw problem(a, "'authors' must be a list of names");
		}

		Map<String, VersionRange> mods = new LinkedHashMap<>();
		Map<String, VersionRange> packs = new LinkedHashMap<>();
		JValue req = o.get("requires");
		if (req instanceof JValue.JObject r) {
			for (String key : r.map.keySet()) {
				switch (key) {
					case "mods" -> ranges(r.get(key), mods, MOD_ID, "mod id");
					case "packs" -> ranges(r.get(key), packs, PACK_ID, "script pack id");
					default -> warnings.add(file + ":" + r.keyLine(key) + ": unknown key 'requires." + cut(key, 64) + "' (ignored)");
				}
			}
			if (packs.containsKey(id)) throw problem(r.get("packs"), "a script pack can't require itself");
		} else if (req != null) {
			throw problem(req, "'requires' must be an object { mods: {…}, packs: {…} }");
		}

		Set<Permission> permissions = EnumSet.noneOf(Permission.class);
		JValue p = o.get("permissions");
		if (p instanceof JValue.JArray arr) {
			for (JValue v : arr.list) {
				if (!(v instanceof JValue.JString s)) throw problem(v, "permissions must be text");
				Permission perm = Permission.byId(s.value);
				if (perm == null) {
					throw problem(v, "unknown permission '" + cut(s.value, 32) + "' (known: " + String.join(", ", Permission.ids()) + ")");
				}
				permissions.add(perm);
			}
		} else if (p != null) {
			throw problem(p, "'permissions' must be a list like [\"storage\"]");
		}

		List<SettingDef> settings = new ArrayList<>();
		JValue st = o.get("settings");
		if (st instanceof JValue.JArray arr) {
			if (arr.list.size() > MAX_SETTINGS) throw problem(arr, "at most " + MAX_SETTINGS + " settings");
			Set<String> seen = new HashSet<>();
			for (JValue v : arr.list) {
				SettingDef def = setting(v);
				if (!seen.add(def.id())) throw problem(v, "setting '" + def.id() + "' appears twice");
				settings.add(def);
			}
		} else if (st != null) {
			throw problem(st, "'settings' must be a list of settings");
		}

		List<KeyDef> keys = new ArrayList<>();
		JValue ks = o.get("keys");
		if (ks instanceof JValue.JArray arr) {
			if (arr.list.size() > MAX_KEYS) throw problem(arr, "at most " + MAX_KEYS + " keys");
			if (!arr.list.isEmpty() && !permissions.contains(Permission.KEYS)) {
				throw problem(arr, "keys need the permission \"keys\" (permissions: [\"keys\"])");
			}
			Set<String> seen = new HashSet<>();
			for (JValue v : arr.list) {
				if (!(v instanceof JValue.JObject ko)) throw problem(v, "a key must be an object { id: …, name: …, default: … }");
				String kid = string(ko, "id", true, 32);
				if (!SETTING_ID.matcher(kid).matches()) throw problem(ko.get("id"), "key id '" + kid + "' must be 1–32 lowercase letters, digits or _");
				if (!seen.add(kid)) throw problem(v, "key '" + kid + "' appears twice");
				String kname = string(ko, "name", false, 64);
				String def = string(ko, "default", false, 48);
				if (def != null) {
					if (def.startsWith("key.keyboard.")) def = def.substring("key.keyboard.".length());
					if (!KEY_NAME.matcher(def).matches()) throw problem(ko.get("default"), "default must be a key name like \"g\", \"f6\" or \"left.shift\"");
				}
				keys.add(new KeyDef(kid, kname == null ? kid : kname, def));
			}
		} else if (ks != null) {
			throw problem(ks, "'keys' must be a list of keys");
		}

		return new Manifest(id, name == null ? id : name, version, List.copyOf(authors), description == null ? "" : description,
				api, Collections2.copy(mods), Collections2.copy(packs), Set.copyOf(permissions), List.copyOf(settings),
				List.copyOf(keys), List.copyOf(warnings));
	}

	private void ranges(JValue v, Map<String, VersionRange> out, Pattern idPattern, String what) throws ManifestException {
		if (!(v instanceof JValue.JObject o)) throw problem(v, "must be an object { id: \">=1.0\" }");
		if (o.map.size() > MAX_REQUIRES) throw problem(o, "at most " + MAX_REQUIRES + " entries");
		for (Map.Entry<String, JValue> e : o.map.entrySet()) {
			if (!idPattern.matcher(e.getKey()).matches()) throw problem(e.getValue(), "'" + cut(e.getKey(), 64) + "' isn't a " + what);
			if (!(e.getValue() instanceof JValue.JString s)) {
				throw problem(e.getValue(), "the version range must be text like \">=1.0\" or \"*\"");
			}
			VersionRange range = VersionRange.parse(s.value);
			if (range == null) throw problem(s, "can't read the version range '" + cut(s.value, 64) + "'");
			out.put(e.getKey(), range);
		}
	}

	private SettingDef setting(JValue v) throws ManifestException {
		if (!(v instanceof JValue.JObject o)) throw problem(v, "a setting must be an object { id: …, type: … }");
		String id = string(o, "id", true, 32);
		if (!SETTING_ID.matcher(id).matches()) throw problem(o.get("id"), "setting id '" + id + "' must be 1–32 lowercase letters, digits or _");
		String typeText = string(o, "type", true, 16);
		SettingDef.Type type = SettingDef.Type.byId(typeText);
		if (type == null) throw problem(o.get("type"), "setting type '" + typeText + "' must be switch, slider, choice or text");
		String name = string(o, "name", false, 64);
		JValue def = o.get("default");
		switch (type) {
			case SWITCH -> {
				if (def != null && !(def instanceof JValue.JBool)) throw problem(def, "a switch's default must be true or false");
				return new SettingDef(id, type, name, def == null ? Boolean.FALSE : ((JValue.JBool) def).value, 0, 0, 0, List.of(), 0);
			}
			case SLIDER -> {
				double min = number(o, "min", 0);
				double max = number(o, "max", 1);
				double step = number(o, "step", 0);
				if (!(max > min)) throw problem(o, "a slider's max must be above its min");
				if (step < 0 || step > max - min) throw problem(o, "a slider's step must be between 0 and max - min");
				double d = def == null ? min : finite(def, "default");
				SettingDef s = new SettingDef(id, type, name, 0.0, min, max, step, List.of(), 0);
				return new SettingDef(id, type, name, s.snap(d), min, max, step, List.of(), 0);
			}
			case CHOICE -> {
				JValue opts = o.get("options");
				if (!(opts instanceof JValue.JArray arr) || arr.list.isEmpty() || arr.list.size() > 32) {
					throw problem(opts == null ? o : opts, "a choice needs 'options': a list of 1–32 option ids");
				}
				List<String> options = new ArrayList<>();
				for (JValue x : arr.list) {
					if (!(x instanceof JValue.JString s) || !SETTING_ID.matcher(s.value).matches()) {
						throw problem(x, "option ids must be 1–32 lowercase letters, digits or _");
					}
					if (options.contains(s.value)) throw problem(x, "option '" + s.value + "' appears twice");
					options.add(s.value);
				}
				String d = options.get(0);
				if (def != null) {
					if (!(def instanceof JValue.JString s) || !options.contains(s.value)) throw problem(def, "the default must be one of the options");
					d = s.value;
				}
				return new SettingDef(id, type, name, d, 0, 0, 0, List.copyOf(options), 0);
			}
			default -> {
				int maxLength = (int) number(o, "maxLength", 64);
				if (maxLength < 1 || maxLength > SettingDef.TEXT_MAX) throw problem(o, "a text's maxLength must be 1–" + SettingDef.TEXT_MAX);
				String d = "";
				if (def != null) {
					if (!(def instanceof JValue.JString s)) throw problem(def, "a text's default must be text");
					d = cut(s.value, maxLength);
				}
				return new SettingDef(id, type, name, d, 0, 0, 0, List.of(), maxLength);
			}
		}
	}

	private double number(JValue.JObject o, String key, double fallback) throws ManifestException {
		JValue v = o.get(key);
		return v == null ? fallback : finite(v, key);
	}

	private double finite(JValue v, String key) throws ManifestException {
		if (!(v instanceof JValue.JNumber n) || !Double.isFinite(n.value)) throw problem(v, "'" + key + "' must be a number");
		return n.value;
	}

	private String string(JValue.JObject o, String key, boolean required, int max) throws ManifestException {
		JValue v = o.get(key);
		if (v == null) {
			if (required) throw new ManifestException(file, o.line, "missing '" + key + "'");
			return null;
		}
		if (!(v instanceof JValue.JString s)) throw problem(v, "'" + key + "' must be text");
		if (s.value.length() > max) throw problem(v, "'" + key + "' is longer than " + max + " characters");
		return s.value;
	}

	private static String cut(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}

	private ManifestException problem(JValue at, String message) {
		return new ManifestException(file, at.line, message);
	}

	/** Insertion-ordered, unmodifiable copies (Map.copyOf would lose the order the manifest lists them in). */
	private static final class Collections2 {
		static <K, V> Map<K, V> copy(Map<K, V> m) {
			return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(m));
		}
	}
}
