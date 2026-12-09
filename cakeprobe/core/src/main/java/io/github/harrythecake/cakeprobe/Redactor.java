package io.github.harrythecake.cakeprobe;

import io.github.harrythecake.cakeprobe.nbt.Nbt;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;

/**
 * Takes personal data out of a capture before it is hashed or written (design Q9, ADR "dev tools capture only
 * locally, redacted"):
 * <ul>
 * <li>every known player name (the session's own name, case ignored; the tab list and nearby players, exact case)
 * → {@code <player>}, wherever it stands in a string (lore, JSON text, titles);</li>
 * <li>names in known places → {@code <player>} even when the name isn't known: {@code SkullOwner} (string, or its
 * {@code Name}), a written book's {@code author}, and string values under {@link #NAME_KEYS};</li>
 * <li>every UUID → {@code <uuid>}: int arrays of four (Minecraft's UUID form) except under {@link #NOT_UUID_KEYS}
 * and an item's attribute-modifier ids ({@code AttributeModifiers[].UUID}: no personal data, author 2026-12-09),
 * {@code *UUIDMost}/{@code *UUIDLeast} longs, and UUID strings with or without dashes inside any string;</li>
 * <li>skin texture values (base64 JSON in {@code Properties.textures}): decoded, the same rules plus
 * {@code profileName} applied, encoded again (the skin URL stays); their {@code Signature} → {@code <signature>}.</li>
 * </ul>
 */
public final class Redactor {
	public static final String PLAYER = "<player>";
	public static final String UUID = "<uuid>";
	public static final String SIGNATURE = "<signature>";

	/** Keys whose string value is a player's name (compared with case ignored). */
	static final Set<String> NAME_KEYS = Set.of("author", "owner", "ownername", "player", "playername", "lastplayer",
			"skullowner", "crafter", "creator", "signer", "soulbound", "soulboundto");
	/** Int arrays of four under these keys are not UUIDs (firework colours). */
	static final Set<String> NOT_UUID_KEYS = Set.of("colors", "fadecolors");
	/** List whose entries' {@code UUID} int arrays stay (attribute-modifier ids, not players; author 2026-12-09). */
	static final String KEEP_UUID_PARENT = "attributemodifiers";

	private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
	private static final Pattern UUID_DASHED = Pattern.compile(
			"(?<![0-9A-Za-z])[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(?![0-9A-Za-z])");
	private static final Pattern UUID_COMPACT = Pattern.compile("(?<![0-9A-Za-z])[0-9a-fA-F]{32}(?![0-9A-Za-z])");
	private static final Pattern PROFILE_NAME = Pattern.compile("(\"profileName\"\\s*:\\s*)\"[^\"]*\"");

	private final @Nullable String ownName;
	private final Set<String> names;
	private final @Nullable Pattern pattern;

	public static final Redactor NONE = new Redactor(null, List.of());

	/** @param ownName the session's own name (or null); @param others every other name known now (tab list etc.) */
	public Redactor(@Nullable String ownName, Collection<String> others) {
		this.ownName = valid(ownName) ? ownName : null;
		Set<String> set = new TreeSet<>();
		for (String n : others) {
			if (valid(n) && (this.ownName == null || !n.equalsIgnoreCase(this.ownName))) {
				set.add(n);
			}
		}
		this.names = Set.copyOf(set);
		List<String> alts = new ArrayList<>();
		if (this.ownName != null) {
			alts.add("(?i:" + Pattern.quote(this.ownName) + ")");
		}
		set.stream().sorted(Comparator.comparingInt(String::length).reversed()).map(Pattern::quote).forEach(alts::add);
		// the own name first; Java tries alternatives in order, so the longest of the rest win among themselves
		this.pattern = alts.isEmpty() ? null
				: Pattern.compile("(?<![A-Za-z0-9_])(?:" + String.join("|", alts) + ")(?![A-Za-z0-9_])");
	}

	public static boolean valid(@Nullable String name) {
		return name != null && VALID_NAME.matcher(name).matches();
	}

	/** True when this redactor knows the same names as one made from these (so it needn't be rebuilt). */
	public boolean sameNames(@Nullable String own, Collection<String> others) {
		String o = valid(own) ? own : null;
		if (o == null ? ownName != null : !o.equals(ownName)) {
			return false;
		}
		Set<String> set = others.stream().filter(Redactor::valid).filter(n -> o == null || !n.equalsIgnoreCase(o))
				.collect(Collectors.toCollection(TreeSet::new));
		return set.equals(names);
	}

	/** Every UUID string and known name in a text. */
	public String text(@Nullable String s) {
		if (s == null || s.isEmpty()) {
			return s;
		}
		String r = UUID_DASHED.matcher(s).replaceAll(UUID);
		r = UUID_COMPACT.matcher(r).replaceAll(UUID);
		if (pattern != null) {
			r = pattern.matcher(r).replaceAll(Matcher.quoteReplacement(PLAYER));
		}
		return r;
	}

	/** A redacted copy of the tree. */
	public Nbt nbt(Nbt n) {
		return redact(n, "", "");
	}

	private Nbt redact(Nbt n, String key, String parentKey) {
		String k = key.toLowerCase(Locale.ROOT);
		if (n instanceof Nbt.Str s) {
			if (NAME_KEYS.contains(k) || k.equals("name") && parentKey.equalsIgnoreCase("SkullOwner")) {
				return new Nbt.Str(valid(s.value()) ? PLAYER : text(s.value()));
			}
			if (k.equals("signature")) {
				return new Nbt.Str(SIGNATURE);
			}
			if (k.equals("value")) {
				String tex = textureValue(s.value());
				if (tex != null) {
					return new Nbt.Str(tex);
				}
			}
			return new Nbt.Str(text(s.value()));
		}
		if (n instanceof Nbt.Num num) {
			if (k.endsWith("uuidmost") || k.endsWith("uuidleast")) {
				return new Nbt.Str(UUID);
			}
			return num;
		}
		if (n instanceof Nbt.Arr a) {
			if (a.type() == 'I' && a.values().size() == 4 && !NOT_UUID_KEYS.contains(k)
					&& !(k.equals("uuid") && parentKey.equalsIgnoreCase(KEEP_UUID_PARENT))) {
				return new Nbt.Str(UUID);
			}
			return a;
		}
		if (n instanceof Nbt.ListOf l) {
			List<Nbt> items = new ArrayList<>(l.items().size());
			for (Nbt item : l.items()) {
				items.add(redact(item, key, parentKey));
			}
			return new Nbt.ListOf(items);
		}
		Nbt.Compound c = (Nbt.Compound) n;
		Map<String, Nbt> map = new LinkedHashMap<>();
		for (Map.Entry<String, Nbt> e : c.map().entrySet()) {
			map.put(e.getKey(), redact(e.getValue(), e.getKey(), key));
		}
		return new Nbt.Compound(map);
	}

	/**
	 * A skin texture value: base64 of a JSON object with {@code profileId}/{@code profileName}/{@code textures}.
	 * Returns it decoded, redacted and encoded again, or null when the value isn't one.
	 */
	@Nullable String textureValue(String value) {
		if (value.length() < 8) {
			return null;
		}
		String json;
		try {
			json = new String(Base64.getDecoder().decode(value.trim()), StandardCharsets.UTF_8);
		} catch (IllegalArgumentException e) {
			return null;
		}
		String t = json.trim();
		if (!t.startsWith("{") || !(t.contains("\"textures\"") || t.contains("\"profileName\"") || t.contains("\"profileId\""))) {
			return null;
		}
		String red = PROFILE_NAME.matcher(text(json)).replaceAll("$1\"" + Matcher.quoteReplacement(PLAYER) + "\"");
		return Base64.getEncoder().encodeToString(red.getBytes(StandardCharsets.UTF_8));
	}
}
