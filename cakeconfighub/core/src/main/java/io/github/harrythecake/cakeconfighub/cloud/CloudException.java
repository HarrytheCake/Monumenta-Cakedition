package io.github.harrythecake.cakeconfighub.cloud;

/**
 * Why a talk with the server failed. {@link #reason} picks the one message the player sees
 * ({@code cakeconfighub.cloud.error.<reason>}).
 */
public final class CloudException extends Exception {
	public enum Reason {
		/** No server answered (down, wrong address, no network). */
		UNREACHABLE,
		/** The address isn't one the client accepts (https://, or http:// on this PC). */
		BAD_ADDRESS,
		/** No server address set yet (no official host yet, nothing typed). */
		NO_SERVER,
		/** The token was refused: revoked, signed in again elsewhere, account deleted or expired. */
		UNAUTHORIZED,
		/** The pairing code was wrong, used or expired. */
		BAD_CODE,
		/** Mojang's session check said no (or the challenge expired). */
		SIGNIN_FAILED,
		/** This sign-in method is off on this server. */
		SIGNIN_OFF,
		/** The game's Minecraft account can't sign in (offline account, or the game's own session check failed). */
		NO_SESSION,
		/** The server or Mojang's session server can't be reached right now. */
		UNAVAILABLE,
		/** Too many requests or sign-ins in a minute. */
		TOO_MANY_REQUESTS,
		/** A profile over the server's size limit. */
		TOO_LARGE,
		/** Someone else wrote the slot first, again and again. */
		CONFLICT,
		/** Not signed in yet. */
		NOT_PAIRED,
		/** The server answered something this client doesn't understand. */
		PROTOCOL,
		/** A local file couldn't be read or written. */
		LOCAL,
		/** A profile this CakeConfighub can't merge (written by a newer CakeConfighub). */
		NEWER_FORMAT,
		/** Another game is writing the profile right now. */
		BUSY
	}

	public final Reason reason;
	/** HTTP status, or -1. */
	public final int status;
	/** The server's error code (cleaned), or null. */
	public final String code;

	public CloudException(Reason reason, String message) {
		this(reason, -1, message, null);
	}

	public CloudException(Reason reason, int status, String message, Throwable cause) {
		this(reason, status, null, message, cause);
	}

	public CloudException(Reason reason, int status, String code, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
		this.status = status;
		this.code = code;
	}

	/** The lang key of the player's message. */
	public String key() {
		return "cakeconfighub.cloud.error." + reason.name().toLowerCase(java.util.Locale.ROOT);
	}
}
