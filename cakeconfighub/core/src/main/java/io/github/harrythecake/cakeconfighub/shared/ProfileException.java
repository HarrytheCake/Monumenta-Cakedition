package io.github.harrythecake.cakeconfighub.shared;

import java.io.IOException;

/** A profile or storage problem, with a message for the player and the log. */
public class ProfileException extends IOException {
	public ProfileException(String message) {
		super(message);
	}

	public ProfileException(String message, Throwable cause) {
		super(message, cause);
	}
}
