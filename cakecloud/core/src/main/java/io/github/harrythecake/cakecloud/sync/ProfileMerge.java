package io.github.harrythecake.cakecloud.sync;

import io.github.harrythecake.cakecloud.json.Json;
import io.github.harrythecake.cakecloud.protocol.Api;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Merges this PC's copy of a CakeConfighub profile with the server's (ADR 0018's rule): per setting id, the newer
 * {@code changed} wins (equal times: the larger value in canonical JSON, so both sides pick the same one). Parts
 * without times (name, groups, …) take whichever side changed since the last sync, the server's when both did.
 * <p>
 * What never travels: {@code device} (device-only settings; this PC keeps its own and other PCs' sections untouched,
 * the server never gets any) and {@code pins} (per instance; CakeConfighub keeps them outside the profile, dropped
 * here should one ever appear in a profile). Unknown setting ids and parts are kept as they are.
 */
public final class ProfileMerge {
	/** The profile format this CakeCloud understands. */
	public static final int FORMAT = 1;

	private static final Set<String> NEVER_TRAVELS = Set.of("device", "pins");

	/**
	 * @param shared  the merged profile without device-only values (what the server gets)
	 * @param parts   hash of each top-level part except settings, for the next sync's {@link #merge} call
	 * @param pushed  settings where this PC's value won over a different (or missing) server value
	 * @param pulled  settings where the server's value won over a different (or missing) local value
	 */
	public record Result(Map<String, Object> shared, Map<String, String> parts, int pushed, int pulled) {
	}

	public static final class NewerFormat extends RuntimeException {
		public NewerFormat(long format) {
			super("profile format " + format + " is newer than " + FORMAT);
		}
	}

	private ProfileMerge() {
	}

	/** The part of a profile that goes to the server: everything but {@code device} and {@code pins}. */
	public static Map<String, Object> shared(Map<String, Object> profile) {
		Map<String, Object> out = new LinkedHashMap<>();
		if (profile != null) {
			profile.forEach((k, v) -> {
				if (!NEVER_TRAVELS.contains(k)) {
					out.put(k, v);
				}
			});
		}
		return out;
	}

	/** This PC's file after a sync: the merged shared part plus the local {@code device} (and {@code pins}) unchanged. */
	public static Map<String, Object> local(Map<String, Object> shared, Map<String, Object> localBefore) {
		Map<String, Object> out = new LinkedHashMap<>(shared);
		if (localBefore != null) {
			for (String k : NEVER_TRAVELS) {
				if (localBefore.containsKey(k)) {
					out.put(k, localBefore.get(k));
				}
			}
		}
		return out;
	}

	/**
	 * @param local     this PC's profile, or null when it has none by that name
	 * @param remote    the server's body, or null when the server has none
	 * @param lastParts the part hashes from the last sync of this profile, or null
	 * @throws NewerFormat when either side has a format this CakeCloud doesn't know (nothing is merged)
	 */
	public static Result merge(Map<String, Object> local, Map<String, Object> remote, Map<String, String> lastParts) {
		Map<String, Object> l = shared(local);
		Map<String, Object> r = shared(remote);
		checkFormat(l);
		checkFormat(r);

		Map<String, Object> out = new LinkedHashMap<>();
		Map<String, String> parts = new TreeMap<>();
		Set<String> keys = new LinkedHashSet<>();
		keys.add("format");
		keys.addAll(l.keySet());
		keys.addAll(r.keySet());
		keys.remove("settings");
		for (String k : keys) {
			Object v;
			if (k.equals("format")) {
				v = FORMAT;
			} else if (!r.containsKey(k)) {
				v = l.get(k);
			} else if (!l.containsKey(k)) {
				v = r.get(k);
			} else {
				Object lv = l.get(k);
				Object rv = r.get(k);
				String lc = Json.canonical(lv);
				String rc = Json.canonical(rv);
				String last = lastParts == null ? null : lastParts.get(k);
				// only this PC changed it since the last sync → this PC's; otherwise the server's
				v = !lc.equals(rc) && last != null && Api.sameHash(last, Api.hash(rc)) ? lv : rv;
			}
			out.put(k, v);
			parts.put(k, Api.hash(Json.canonical(v)));
		}

		Map<String, Object> ls = settings(l);
		Map<String, Object> rs = settings(r);
		Map<String, Object> merged = new TreeMap<>();
		int pushed = 0;
		int pulled = 0;
		Set<String> ids = new LinkedHashSet<>(ls.keySet());
		ids.addAll(rs.keySet());
		for (String id : ids) {
			Object lv = ls.get(id);
			Object rv = rs.get(id);
			Object win = newer(lv, rv);
			merged.put(id, win);
			String wc = Json.canonical(win);
			if (lv != null && wc.equals(Json.canonical(lv)) && (rv == null || !wc.equals(Json.canonical(rv)))) {
				pushed++;
			} else if (rv != null && wc.equals(Json.canonical(rv)) && (lv == null || !wc.equals(Json.canonical(lv)))) {
				pulled++;
			}
		}
		out.put("settings", merged);
		return new Result(out, parts, pushed, pulled);
	}

	/** Of two entries for one setting id, the newer; equal times → the larger canonical text (the same on every PC). */
	static Object newer(Object a, Object b) {
		if (a == null) {
			return b;
		}
		if (b == null) {
			return a;
		}
		Instant ta = changed(a);
		Instant tb = changed(b);
		if (ta == null && tb == null) {
			return larger(a, b);
		}
		if (ta == null) {
			return b;
		}
		if (tb == null) {
			return a;
		}
		int c = ta.compareTo(tb);
		return c > 0 ? a : c < 0 ? b : larger(a, b);
	}

	private static Object larger(Object a, Object b) {
		return Json.canonical(a).compareTo(Json.canonical(b)) >= 0 ? a : b;
	}

	/** An entry's {@code changed} time, or null when it has none that parses. */
	static Instant changed(Object entry) {
		Map<String, Object> m = Json.obj(entry);
		String s = m == null ? null : Json.str(m.get("changed"));
		if (s == null) {
			return null;
		}
		try {
			return Instant.parse(s);
		} catch (RuntimeException e) {
			try {
				return OffsetDateTime.parse(s).toInstant();
			} catch (RuntimeException e2) {
				return null;
			}
		}
	}

	private static Map<String, Object> settings(Map<String, Object> profile) {
		Map<String, Object> s = Json.obj(profile.get("settings"));
		return s == null ? Map.of() : s;
	}

	private static void checkFormat(Map<String, Object> profile) {
		Object f = profile.get("format");
		if (f instanceof Number n && n.longValue() > FORMAT) {
			throw new NewerFormat(n.longValue());
		}
	}
}
