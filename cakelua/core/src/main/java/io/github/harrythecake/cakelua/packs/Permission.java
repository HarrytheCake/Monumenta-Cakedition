package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * A sensitive ability a script pack declares in its manifest (Q15, ADR 0016). Calling something that needs an
 * undeclared permission fails with a Lua error. The pack list shows each pack's permissions; {@link #warn} ones get a
 * warning mark. M1 only checks the declaration; the libraries behind most of them come with M2's client API.
 */
public enum Permission {
	/** The send gate: one command or chat line per player press (ADR 0012). */
	SEND("send", true),
	/** Reading chat lines, titles and the action bar. */
	CHAT_READ("chat.read", false),
	/** The pack's own saved data ({@code storage.global}, {@code storage.server}). */
	STORAGE("storage", false),
	/** Moving the camera (strict mode: within 8 blocks, clipped, input frozen; ADR 0017). */
	CAMERA("camera", false),
	/** Opening the pack's own screens. */
	SCREENS("screens", false),
	/** Keybinds in the Controls screen. */
	KEYS("keys", false);

	public final String id;
	public final boolean warn;

	Permission(String id, boolean warn) {
		this.id = id;
		this.warn = warn;
	}

	public static @Nullable Permission byId(String id) {
		for (Permission p : values()) {
			if (p.id.equals(id)) return p;
		}
		return null;
	}

	public static List<String> ids() {
		return Arrays.stream(values()).map(p -> p.id).toList();
	}

	/** The lang key of its short description ({@code cakelua.permission.chat_read}). */
	public String langKey() {
		return "cakelua.permission." + id.replace('.', '_');
	}
}
