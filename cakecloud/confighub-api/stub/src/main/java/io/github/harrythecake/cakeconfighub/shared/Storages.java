package io.github.harrythecake.cakeconfighub.shared;

import java.util.List;

/** COMPILE-ONLY STUB (see {@code CakeConfighubApi}'s stub). Only the self-test reads the page's action list. */
public final class Storages {
	public record Action(String modId, String label, Runnable run) {
	}

	private Storages() {
	}

	public static List<Action> actions() {
		throw new UnsupportedOperationException("stub");
	}
}
