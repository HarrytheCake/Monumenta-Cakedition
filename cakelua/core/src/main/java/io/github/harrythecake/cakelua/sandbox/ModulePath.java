package io.github.harrythecake.cakelua.sandbox;

import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * The only names {@code require} accepts, and the only files they map to. A module name is dot-separated segments of
 * letters, digits, {@code _} and {@code -}: {@code util.math} → {@code scripts/util/math.lua}. So no {@code ..}, no
 * {@code /} or {@code \}, no drive letters, no absolute paths can ever reach {@link PackFiles}.
 * <p>
 * {@code otherpack:module} names another script pack's {@code exports/} (M1, through {@link ExportResolver}).
 */
public final class ModulePath {
	public static final String SCRIPTS = "scripts/";
	public static final String EXPORTS = "exports/";
	public static final String MAIN = SCRIPTS + "main.lua";

	private static final int MAX_NAME = 128;
	private static final Pattern MODULE = Pattern.compile("[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)*");
	private static final Pattern PACK_ID = Pattern.compile("[a-z0-9_-]{1,64}");

	private ModulePath() {
	}

	/** A parsed module name: {@code pack} is null for the script pack's own modules. */
	public record Name(@Nullable String pack, String module) {
		/** The file inside the owning script pack: {@code scripts/…} for own modules, {@code exports/…} for others. */
		public String file() {
			return (pack == null ? SCRIPTS : EXPORTS) + module.replace('.', '/') + ".lua";
		}
	}

	/**
	 * @return The parsed name, or {@code null} when the name isn't allowed.
	 */
	public static @Nullable Name parse(String name) {
		if (name.isEmpty() || name.length() > MAX_NAME) return null;
		int colon = name.indexOf(':');
		String pack = null;
		String module = name;
		if (colon >= 0) {
			pack = name.substring(0, colon);
			module = name.substring(colon + 1);
			if (!PACK_ID.matcher(pack).matches()) return null;
		}
		if (!MODULE.matcher(module).matches()) return null;
		return new Name(pack, module);
	}

	public static boolean isPackId(String id) {
		return PACK_ID.matcher(id).matches();
	}
}
