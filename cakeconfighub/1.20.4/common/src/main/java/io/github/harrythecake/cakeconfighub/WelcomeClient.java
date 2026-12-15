package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.Welcome;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The welcome offer in the running game (core {@link Welcome}; first-profile import M8, author 2026-12-16): on the
 * first world/server join of a game start, on a PC with no profiles yet, a local chat line offers to set shared
 * settings up. [Set up…] opens the {@link WelcomeScreen} ({@code /cakeconfighub welcome}), [Don't show again] turns it
 * off on this PC ({@code welcome off}). Only added to the player's own chat, never sent; nothing is searched until a
 * press (ADR 0012). Checked once per game start, at the same moment as the join offer (they never both show).
 */
public final class WelcomeClient {
	private static boolean checked;
	private static int inWorld;
	private static Component lastShown;

	private WelcomeClient() {
	}

	/** Every client tick (from {@link CakeConfighubClient#endClientTick}). */
	static void tick(Minecraft mc) {
		if (checked) {
			return;
		}
		if (mc.player == null || mc.level == null) {
			inWorld = 0;
			return;
		}
		if (++inWorld < JoinOfferClient.DELAY_TICKS) {
			return;
		}
		checked = true;
		maybeShow(mc);
	}

	/** Adds the line when core says it shows (else marks this PC's welcome done once a profile exists); true when shown. */
	public static boolean maybeShow(Minecraft mc) {
		Welcome.Info info = SharedSettings.welcome();
		if (Welcome.shouldMarkDone(info)) {
			SharedSettings.markWelcomeDone();
		}
		if (!info.wouldShow()) {
			return false;
		}
		Component line = line();
		mc.gui.getChat().addMessage(line);
		lastShown = line;
		CakeConfighub.LOGGER.info("CakeConfighub welcome offer shown (no profiles on this PC yet)");
		return true;
	}

	/** The line: prefix, text, [Set up…], [Don't show again]. */
	static MutableComponent line() {
		MutableComponent c = Component.literal("[CakeConfighub] ").withStyle(ChatFormatting.GOLD)
				.append(Component.translatable("cakeconfighub.welcome.text").withStyle(ChatFormatting.YELLOW));
		c.append(" ").append(button(Component.translatable("cakeconfighub.welcome.setUp"), Component.translatable("cakeconfighub.welcome.setUp.hover"),
				Welcome.OPEN_COMMAND, ChatFormatting.GREEN));
		c.append(" ").append(button(Component.translatable("cakeconfighub.welcome.off"), Component.translatable("cakeconfighub.welcome.off.hover"),
				Welcome.OFF_COMMAND, ChatFormatting.GRAY));
		return c;
	}

	private static MutableComponent button(MutableComponent label, Component hover, String command, ChatFormatting color) {
		return label.withStyle(style -> style.withColor(color).withUnderlined(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
	}

	// ---- the commands ----

	/** {@code /cakeconfighub welcome off|on} (this PC). */
	static int set(boolean on, Consumer<Component> out) {
		try {
			SharedSettings.setWelcome(on);
		} catch (ProfileException e) {
			out.accept(Component.translatable("cakeconfighub.shared.problem", String.valueOf(e.getMessage())).withStyle(ChatFormatting.RED));
			return 0;
		}
		out.accept(Component.translatable(on ? "cakeconfighub.welcome.turnedOn" : "cakeconfighub.welcome.turnedOff").withStyle(ChatFormatting.GRAY));
		return 1;
	}

	/** {@code /cakeconfighub welcome test}: the line now whatever the conditions, then whether it would show on its own. */
	static int test(Consumer<Component> out) {
		Welcome.Info info = SharedSettings.welcome();
		out.accept(line());
		out.accept(testNote(info).withStyle(ChatFormatting.GRAY));
		CakeConfighub.LOGGER.info("CakeConfighub welcome offer shown by /cakeconfighub welcome test (would show on its own: {})", info.wouldShow());
		return 1;
	}

	/** The test's note: "would show now", or "wouldn't show now: <reasons>". */
	static MutableComponent testNote(Welcome.Info info) {
		if (info.wouldShow()) {
			return Component.translatable("cakeconfighub.welcome.test.would");
		}
		List<Component> why = new ArrayList<>();
		if (Welcome.OFF.equals(info.state())) {
			why.add(Component.translatable("cakeconfighub.welcome.test.off"));
		} else if (info.state() != null) {
			why.add(Component.translatable("cakeconfighub.welcome.test.done"));
		}
		if (info.problem() != null) {
			why.add(Component.translatable("cakeconfighub.offer.test.problem", Component.literal(io.github.harrythecake.cakeconfighub.shared.SafeText.display(info.problem()))));
		} else if (info.profileCount() > 0) {
			why.add(Component.translatable("cakeconfighub.welcome.test.profiles", info.profileCount()));
		}
		if (info.instanceJoined()) {
			why.add(Component.translatable("cakeconfighub.welcome.test.joined"));
		}
		if (info.later()) {
			why.add(Component.translatable("cakeconfighub.welcome.test.later"));
		}
		if (info.held()) {
			why.add(Component.translatable("cakeconfighub.offer.test.held"));
		}
		MutableComponent reasons = Component.empty();
		for (int i = 0; i < why.size(); i++) {
			reasons.append(i == 0 ? Component.empty() : Component.literal("; ")).append(why.get(i));
		}
		return Component.translatable("cakeconfighub.welcome.test.wouldNot", reasons);
	}

	// ---- for the self-tests ----

	/** The line shown this game start, or null. */
	public static Component lastShown() {
		return lastShown;
	}

	/** Whether the first-join check ran this start. */
	public static boolean checked() {
		return checked;
	}
}
