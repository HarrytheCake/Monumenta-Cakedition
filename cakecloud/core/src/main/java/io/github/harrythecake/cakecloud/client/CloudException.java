package io.github.harrythecake.cakecloud.client;

/**
 * Why a talk with the server failed. {@link #reason} picks the one message the player sees
 * ({@code cakecloud.error.<reason>}).
 */
public final class CloudException extends Exception {
	public enum Reason {
		/** No server answered (not running, wrong port). */
		UNREACHABLE,
		/** The address isn't one the prototype accepts (http:// on this PC). */
		BAD_ADDRESS,
		/** The token was refused: paired again elsewhere, revoked, or the server's data was reset. */
		UNAUTHORIZED,
		/** The pairing code was wrong, used or expired. */
		BAD_CODE,
		/** Too many wrong codes in a minute. */
		TOO_MANY_ATTEMPTS,
		/** Too big, or too many documents. */
		TOO_LARGE,
		/** Someone else wrote the document first, again and again. */
		CONFLICT,
		/** Not paired yet. */
		NOT_PAIRED,
		/** The server answered something this client doesn't understand. */
		PROTOCOL,
		/** A local file couldn't be read or written. */
		LOCAL,
		/** A profile this CakeCloud can't merge (written by a newer CakeConfighub). */
		NEWER_FORMAT,
		/** Another game is writing the profile right now. */
		BUSY,
		/** CakeConfighub 0.2.0 or newer (shared settings) isn't installed: there are no profiles to sync. */
		NO_CONFIGHUB
	}

	public final Reason reason;
	/** HTTP status, or -1. */
	public final int status;

	public CloudException(Reason reason, String message) {
		this(reason, -1, message, null);
	}

	public CloudException(Reason reason, int status, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
		this.status = status;
	}

	/** The lang key of the player's message. */
	public String key() {
		return "cakecloud.error." + reason.name().toLowerCase(java.util.Locale.ROOT);
	}
}
