package io.github.harrythecake.caketext.translator;

import java.util.List;

/**
 * The {@code /caketranslator} command's shape (0.4.0): bare = the settings screen, {@code settings}, {@code status},
 * {@code reload}, {@code test <text>}, {@code cache clear}, {@code exchange}, {@code model …}, {@code help}.
 * {@code /caketranslator help} prints {@link #TITLE} and one line per {@link #LINES} entry (usage + the lang key of its
 * short description). Plain Java so a unit test can check every key is translated. The Cake command standard
 * (Cakedition ADR 0015): bare {@code /<mod>} opens the mod's screen, {@code reload} where there is config to
 * re-read, {@code help}.
 */
public final class CommandHelp {
	/** The command's name. {@code /cttranslate} (before 0.4.0) is gone, no alias. */
	public static final String ROOT = "caketranslator";
	/** Roots this mod no longer registers (the dev-client self-test checks they're gone). */
	public static final List<String> OLD_ROOTS = List.of("cttranslate");
	public static final String TITLE = "caketext_translator.command.help.title";

	/** One help line: what to type, and the lang key of what it does. */
	public record Line(String usage, String key) {}

	public static final List<Line> LINES = List.of(
			new Line("/caketranslator", "caketext_translator.command.help.open"),
			new Line("/caketranslator settings", "caketext_translator.command.help.settings"),
			new Line("/caketranslator status", "caketext_translator.command.help.status"),
			new Line("/caketranslator reload", "caketext_translator.command.help.reload"),
			new Line("/caketranslator test <text>", "caketext_translator.command.help.test"),
			new Line("/caketranslator cache clear", "caketext_translator.command.help.cache"),
			new Line("/caketranslator exchange", "caketext_translator.command.help.exchange"),
			new Line("/caketranslator model folder|install|delete", "caketext_translator.command.help.model"),
			new Line("/caketranslator help", "caketext_translator.command.help.help"));

	private CommandHelp() {
	}
}
