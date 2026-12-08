package io.github.harrythecake.cakelua.client;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Key names for a terminal's onKey: "a", "5", "enter", "left", "f1", "numpad3", "left_ctrl" … (GLFW key codes in, never exposed). */
final class KeyNames {
	private KeyNames() {
	}

	static @Nullable String name(int key) {
		if (key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z) return String.valueOf((char) ('a' + key - GLFW.GLFW_KEY_A));
		if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9) return String.valueOf((char) ('0' + key - GLFW.GLFW_KEY_0));
		if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25) return "f" + (key - GLFW.GLFW_KEY_F1 + 1);
		if (key >= GLFW.GLFW_KEY_KP_0 && key <= GLFW.GLFW_KEY_KP_9) return "numpad" + (key - GLFW.GLFW_KEY_KP_0);
		return switch (key) {
			case GLFW.GLFW_KEY_SPACE -> "space";
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "enter";
			case GLFW.GLFW_KEY_BACKSPACE -> "backspace";
			case GLFW.GLFW_KEY_TAB -> "tab";
			case GLFW.GLFW_KEY_DELETE -> "delete";
			case GLFW.GLFW_KEY_INSERT -> "insert";
			case GLFW.GLFW_KEY_HOME -> "home";
			case GLFW.GLFW_KEY_END -> "end";
			case GLFW.GLFW_KEY_PAGE_UP -> "page_up";
			case GLFW.GLFW_KEY_PAGE_DOWN -> "page_down";
			case GLFW.GLFW_KEY_UP -> "up";
			case GLFW.GLFW_KEY_DOWN -> "down";
			case GLFW.GLFW_KEY_LEFT -> "left";
			case GLFW.GLFW_KEY_RIGHT -> "right";
			case GLFW.GLFW_KEY_LEFT_SHIFT -> "left_shift";
			case GLFW.GLFW_KEY_RIGHT_SHIFT -> "right_shift";
			case GLFW.GLFW_KEY_LEFT_CONTROL -> "left_ctrl";
			case GLFW.GLFW_KEY_RIGHT_CONTROL -> "right_ctrl";
			case GLFW.GLFW_KEY_LEFT_ALT -> "left_alt";
			case GLFW.GLFW_KEY_RIGHT_ALT -> "right_alt";
			case GLFW.GLFW_KEY_CAPS_LOCK -> "caps_lock";
			case GLFW.GLFW_KEY_MINUS -> "minus";
			case GLFW.GLFW_KEY_EQUAL -> "equals";
			case GLFW.GLFW_KEY_LEFT_BRACKET -> "left_bracket";
			case GLFW.GLFW_KEY_RIGHT_BRACKET -> "right_bracket";
			case GLFW.GLFW_KEY_BACKSLASH -> "backslash";
			case GLFW.GLFW_KEY_SEMICOLON -> "semicolon";
			case GLFW.GLFW_KEY_APOSTROPHE -> "apostrophe";
			case GLFW.GLFW_KEY_GRAVE_ACCENT -> "grave";
			case GLFW.GLFW_KEY_COMMA -> "comma";
			case GLFW.GLFW_KEY_PERIOD -> "period";
			case GLFW.GLFW_KEY_SLASH -> "slash";
			case GLFW.GLFW_KEY_KP_ADD -> "numpad_add";
			case GLFW.GLFW_KEY_KP_SUBTRACT -> "numpad_subtract";
			case GLFW.GLFW_KEY_KP_MULTIPLY -> "numpad_multiply";
			case GLFW.GLFW_KEY_KP_DIVIDE -> "numpad_divide";
			case GLFW.GLFW_KEY_KP_DECIMAL -> "numpad_decimal";
			default -> null;
		};
	}
}
