package io.github.harrythecake.cakeprobe;

import java.util.Locale;

/**
 * What a capture is of (design Q4): one capturer per kind, one {@code <plural>.jsonl} file per kind in the server
 * folder. Only {@link #ITEM} has a capturer in v1; the rest fix the file names and line shape for later.
 */
public enum Kind {
	ITEM("items"),
	PARTICLE("particles"),
	MOB("mobs"),
	BLOCK("blocks");

	private final String plural;

	Kind(String plural) {
		this.plural = plural;
	}

	/** The id written in a line's {@code kind} field: "item", "particle", … */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String fileName() {
		return plural + ".jsonl";
	}

	public static Kind byId(String id) {
		for (Kind k : values()) {
			if (k.id().equals(id)) {
				return k;
			}
		}
		return null;
	}
}
