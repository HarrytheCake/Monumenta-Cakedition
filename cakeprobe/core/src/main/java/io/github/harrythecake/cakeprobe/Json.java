package io.github.harrythecake.cakeprobe;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** CakeProbe's Gson: no HTML escaping, or {@code <player>} would be written as {@code \u003cplayer\u003e}. */
public final class Json {
	/** One line per object (the jsonl files). */
	public static final Gson LINE = new GsonBuilder().disableHtmlEscaping().create();
	/** Indented (config, index). */
	public static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

	private Json() {
	}
}
