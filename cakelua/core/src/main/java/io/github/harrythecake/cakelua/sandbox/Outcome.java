package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import org.jetbrains.annotations.Nullable;

/**
 * How one call into a script pack ended.
 *
 * @param status  See {@link Status}.
 * @param values  What the function returned ({@link Status#DONE} only; otherwise none).
 * @param failure Why it failed ({@link Status#FAILED}), or why the script pack is stopped ({@link Status#REFUSED},
 *                null when it was never started or stopped on request).
 */
public record Outcome(Status status, Varargs values, @Nullable Failure failure) {
	public enum Status {
		/** The function returned. */
		DONE,
		/** It called {@code wait}: it goes on by itself in a later tick. */
		WAITING,
		/** A script error or a limit breach (see {@link #failure}). */
		FAILED,
		/** The script pack isn't running, so nothing ran. */
		REFUSED,
	}

	static Outcome done(Varargs values) {
		return new Outcome(Status.DONE, values, null);
	}

	static Outcome waiting() {
		return new Outcome(Status.WAITING, Constants.NONE, null);
	}

	static Outcome failed(Failure failure) {
		return new Outcome(Status.FAILED, Constants.NONE, failure);
	}

	static Outcome refused(@Nullable Failure stopReason) {
		return new Outcome(Status.REFUSED, Constants.NONE, stopReason);
	}

	public boolean isDone() {
		return status == Status.DONE;
	}

	/** The first returned value, or nil. */
	public LuaValue first() {
		return values.first();
	}

	@Override
	public String toString() {
		return status + (failure != null ? " " + failure : "");
	}
}
