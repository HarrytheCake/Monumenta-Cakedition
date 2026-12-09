package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.function.Consumer;

/**
 * The join offer in the running game (core {@link JoinOffer}; author, 2026-12-08): on the first world/server join of a
 * game start (about two seconds after the player is in, so it isn't buried under the join messages) a local chat line
 * offers a shared-settings profile, when core says it shows. Its buttons run client commands
 * ({@code /cakeconfighub use "<favorite>"}, {@code shared}, {@code offer off}); the line itself is only added to the
 * player's own chat, never sent, and nothing happens without a press (ADR 0012). Checked once per game start.
 */
public final class JoinOfferClient {
	/** Ticks with the player in a world before the line is checked. */
	static final int DELAY_TICKS = 40;
	private static boolean checked;
	private static int inWorld;
	private static Component lastShown;
	private static SyncEngine.Result lastUse;

	private JoinOfferClient() {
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
		if (++inWorld < DELAY_TICKS) {
			return;
		}
		checked = true;
		maybeShow(mc);
	}

	/** Adds the line to the chat when core says it shows; true when it did. */
	public static boolean maybeShow(Minecraft mc) {
		JoinOffer.Info info = SharedSettings.joinOffer();
		if (!info.wouldShow()) {
			if (info.problem() != null) {
				CakeConfighub.LOGGER.info("CakeConfighub join offer: not shown, the storage can't be read: {}", info.problem());
			}
			return false;
		}
		Component line = line(info);
		mc.gui.getChat().addMessage(line);
		lastShown = line;
		CakeConfighub.LOGGER.info("CakeConfighub join offer shown ({} profile(s), favorite {})", info.profileCount(), info.favorite());
		return true;
	}

	/** The line: prefix, text, then [Use favorite profile X] (when there is a favorite), [Choose a profile…], [Don't show again]. */
	static MutableComponent line(JoinOffer.Info info) {
		MutableComponent c = Component.literal("[CakeConfighub] ").withStyle(ChatFormatting.GOLD)
				.append(Component.translatable("cakeconfighub.offer.text").withStyle(ChatFormatting.YELLOW));
		String use = JoinOffer.useCommand(info.favorite());
		if (use != null) {
			Component name = name(info.favorite());
			c.append(" ").append(button(Component.translatable("cakeconfighub.offer.use", name),
					Component.translatable("cakeconfighub.offer.use.hover", name), use, ChatFormatting.GREEN));
		}
		c.append(" ").append(button(Component.translatable("cakeconfighub.offer.choose"), Component.translatable("cakeconfighub.offer.choose.hover"),
				JoinOffer.CHOOSE_COMMAND, ChatFormatting.AQUA));
		c.append(" ").append(button(Component.translatable("cakeconfighub.offer.off"), Component.translatable("cakeconfighub.offer.off.hover"),
				JoinOffer.OFF_COMMAND, ChatFormatting.GRAY));
		return c;
	}

	/**
	 * A profile name (or text holding one) for chat: untrusted (profile files may come from another PC or a cloud), so a
	 * literal with formatting codes stripped.
	 */
	static Component name(String text) {
		return Component.literal(JoinOffer.display(text));
	}

	private static MutableComponent button(MutableComponent label, Component hover, String command, ChatFormatting color) {
		return label.withStyle(style -> style.withColor(color).withUnderlined(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
	}

	// ---- the commands behind the buttons ----

	/**
	 * {@code /cakeconfighub use <profile>}: joins the profile with "use the profile's settings here", the page's own
	 * join (backup, live apply, sync log). Runs on the next frame (the chat screen that ran the command is still
	 * handling it); the joined / not-joined summary then goes to {@code out}.
	 */
	static int use(String typed, Consumer<Component> out) {
		String name = JoinOffer.profileArgument(typed);
		if (name.isEmpty()) {
			out.accept(Component.translatable("cakeconfighub.use.usage").withStyle(ChatFormatting.GRAY));
			return 0;
		}
		if (SharedSettings.enabled()) {
			out.accept(Component.translatable("cakeconfighub.use.already", name(SharedSettings.state().profile)).withStyle(ChatFormatting.GRAY));
			return 0;
		}
		String profile;
		List<String> all;
		try {
			all = SharedSettings.storage().list();
			profile = JoinOffer.findProfile(name, all);
		} catch (Exception | StackOverflowError | OutOfMemoryError e) {
			out.accept(Component.translatable("cakeconfighub.shared.problem", name(e.getMessage() == null ? e.toString() : e.getMessage()))
					.withStyle(ChatFormatting.RED));
			return 0;
		}
		if (profile == null) {
			out.accept(Component.translatable("cakeconfighub.use.noProfile", name(name), name(all.isEmpty() ? "-" : String.join(", ", all)))
					.withStyle(ChatFormatting.RED));
			return 0;
		}
		Minecraft mc = Minecraft.getInstance();
		mc.tell(() -> {
			SyncEngine.Result r = SharedSettingsClient.join(mc, profile, true);
			lastUse = r;
			MutableComponent c = Component.translatable(SharedSettings.enabled() ? "cakeconfighub.shared.joined" : "cakeconfighub.shared.notJoined",
					name(r.profile == null ? profile : r.profile), name(r.summary()));
			if (r.restartNeeded) {
				c.append(" ").append(Component.translatable("cakeconfighub.shared.restartNeeded"));
			}
			out.accept(c.withStyle(r.problems.isEmpty() ? ChatFormatting.GREEN : ChatFormatting.RED));
		});
		return 1;
	}

	/** {@code /cakeconfighub offer off|on}. */
	static int setOffer(boolean on, Consumer<Component> out) {
		SharedSettings.setJoinOffer(on);
		out.accept(Component.translatable(on ? "cakeconfighub.offer.turnedOn" : "cakeconfighub.offer.turnedOff").withStyle(ChatFormatting.GRAY));
		return 1;
	}

	/**
	 * {@code /cakeconfighub offer test}: the line a fresh install sees, shown now whatever the conditions (to look at it
	 * and try its buttons), then a grey note: whether it would show on its own now and, if not, why. Saves nothing and
	 * leaves the automatic once-per-start check alone ({@link #lastShown} stays the automatic line). The buttons are
	 * the real ones: Don't show again really turns the offer off here.
	 */
	static int test(Consumer<Component> out) {
		JoinOffer.Info info = SharedSettings.joinOffer();
		out.accept(line(info));
		out.accept(testNote(info).withStyle(ChatFormatting.GRAY));
		CakeConfighub.LOGGER.info("CakeConfighub join offer shown by /cakeconfighub offer test (would show on its own: {})", info.wouldShow());
		return 1;
	}

	/** The test's note: "would show now", or "wouldn't show now: <reasons>". */
	static MutableComponent testNote(JoinOffer.Info info) {
		if (info.wouldShow()) {
			return Component.translatable("cakeconfighub.offer.test.would");
		}
		List<Component> why = new java.util.ArrayList<>();
		if (info.instanceJoined()) {
			String as = SharedSettings.state().joinedAs.isBlank() ? SharedSettings.state().profile : SharedSettings.state().joinedAs;
			why.add(Component.translatable("cakeconfighub.offer.test.joined", name(as.isBlank() ? "-" : as)));
		}
		if (info.offerOff()) {
			why.add(Component.translatable("cakeconfighub.offer.test.off"));
		}
		if (info.problem() != null) {
			why.add(Component.translatable("cakeconfighub.offer.test.problem", name(info.problem())));
		} else if (info.profileCount() == 0) {
			why.add(Component.translatable("cakeconfighub.offer.test.none"));
		}
		if (info.held()) {
			why.add(Component.translatable("cakeconfighub.offer.test.held"));
		}
		MutableComponent reasons = Component.empty();
		for (int i = 0; i < why.size(); i++) {
			reasons.append(i == 0 ? Component.empty() : Component.literal("; ")).append(why.get(i));
		}
		return Component.translatable("cakeconfighub.offer.test.wouldNot", reasons);
	}

	/** Bare {@code /cakeconfighub offer}: whether it is on here. */
	static int showOffer(Consumer<Component> out) {
		out.accept(Component.translatable(SharedSettings.state().joinOffer ? "cakeconfighub.offer.isOn" : "cakeconfighub.offer.isOff")
				.withStyle(ChatFormatting.GRAY));
		return 1;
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

	/** The last {@code use} command's result (null = none yet). */
	public static SyncEngine.Result lastUse() {
		return lastUse;
	}

	/** Every RUN_COMMAND of a line's buttons, in order. */
	public static List<String> commands(Component line) {
		List<String> out = new java.util.ArrayList<>();
		line.visit((style, text) -> {
			if (style.getClickEvent() != null && style.getClickEvent().getAction() == ClickEvent.Action.RUN_COMMAND
					&& !text.isEmpty() && (out.isEmpty() || !out.get(out.size() - 1).equals(style.getClickEvent().getValue()))) {
				out.add(style.getClickEvent().getValue());
			}
			return java.util.Optional.empty();
		}, net.minecraft.network.chat.Style.EMPTY);
		return out;
	}

	/** How many of a line's button parts have hover text. */
	public static int hovers(Component line) {
		int[] n = {0};
		String[] last = {null};
		line.visit((style, text) -> {
			if (style.getHoverEvent() != null && style.getClickEvent() != null && !style.getClickEvent().getValue().equals(last[0])) {
				last[0] = style.getClickEvent().getValue();
				n[0]++;
			}
			return java.util.Optional.empty();
		}, net.minecraft.network.chat.Style.EMPTY);
		return n[0];
	}
}
