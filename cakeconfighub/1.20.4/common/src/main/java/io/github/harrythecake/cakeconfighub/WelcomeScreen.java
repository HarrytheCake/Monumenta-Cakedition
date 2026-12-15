package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.CakeWidgets.Tint;
import io.github.harrythecake.cakeconfighub.CakeWidgets.TintButton;
import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import io.github.harrythecake.cakeconfighub.shared.Welcome;
import io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The welcome offer's screen (first-profile import M8, author 2026-12-16; {@code /cakeconfighub welcome}, the chat
 * line's [Set up…]): the ways to start shared settings on a PC with no profiles yet. Find settings from another
 * instance (the import's picker), make a profile from this instance's settings (a join that puts them in a new
 * profile, with its backup), get a profile from CakeCloud (only when this PC is signed in to a cloud), or later
 * ("Set up later": not again this game start; Esc does the same) / never on this PC ("Don't show again"). Nothing is
 * searched or written before a press. Every way ends on the Shared settings page.
 */
final class WelcomeScreen extends Screen {
	private final @Nullable Screen parent;
	private final SharedSettingsScreen page;
	private Component message;

	WelcomeScreen(@Nullable Screen parent) {
		super(Component.translatable("cakeconfighub.welcome.title"));
		this.parent = parent;
		this.page = new SharedSettingsScreen(parent);
	}

	/** For the self-test: the Shared settings page every way ends on. */
	SharedSettingsScreen page() {
		return page;
	}

	private int columnWidth() {
		return Math.min(300, width - 40);
	}

	private List<FormattedCharSequence> intro() {
		return font.split(Component.translatable("cakeconfighub.welcome.intro"), Math.min(380, width - 40));
	}

	/** Whether the CakeCloud way is offered: only while the cloud is on and this PC is signed in to one. */
	static boolean cloudOffered() {
		return Cloud.enabled() && Cloud.signedIn();
	}

	@Override
	protected void init() {
		int cw = columnWidth(), x = width / 2 - cw / 2;
		int y = Math.max(50 + intro().size() * 10 + 12, height / 2 - 60);
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.welcome.find"), b -> find(), Tint.GREEN)
				.at(x, y, cw, 20).tip(Component.translatable("cakeconfighub.welcome.find.tip")));
		y += 24;
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.welcome.here"), b -> fromHere(), Tint.NONE)
				.at(x, y, cw, 20).tip(Component.translatable("cakeconfighub.welcome.here.tip", Component.literal(JoinOffer.display(SharedSettings.label())))));
		y += 24;
		if (cloudOffered()) {
			addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.welcome.cloud"), b -> cloud(), Tint.AQUA)
					.at(x, y, cw, 20).tip(Component.translatable("cakeconfighub.welcome.cloud.tip")));
			y += 24;
		}
		y += 8;
		int half = (cw - 4) / 2;
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.welcome.later"), b -> onClose(), Tint.NONE)
				.at(x, y, half, 20).tip(Component.translatable("cakeconfighub.welcome.later.tip")));
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.welcome.never"), b -> never(), Tint.NONE)
				.at(x + half + 4, y, cw - half - 4, 20).tip(Component.translatable("cakeconfighub.welcome.off.hover")));
	}

	/** Find settings from my other instances…: the picker; its Back comes here. */
	void find() {
		minecraft.setScreen(new ImportScreens.PickScreen(page, this));
	}

	/** Make a profile from this instance's settings: a join that puts them in a new profile named after this instance. */
	void fromHere() {
		String name;
		try {
			name = FirstImport.defaultName(SharedSettings.label(), SharedSettings.storage().list());
		} catch (ProfileException e) {
			message = Component.translatable("cakeconfighub.shared.problem", String.valueOf(e.getMessage()));
			return;
		}
		SyncEngine.Result r = SharedSettingsClient.join(minecraft, name, false);
		boolean ok = SharedSettings.enabled() && r.problems.isEmpty();
		Component c = Component.translatable(ok ? "cakeconfighub.shared.joined" : "cakeconfighub.shared.notJoined",
				r.profile == null ? "" : r.profile, r.summary());
		if (r.restartNeeded) {
			c = c.copy().append(" ").append(Component.translatable("cakeconfighub.shared.restartNeeded"));
		}
		if (SharedSettings.enabled()) {
			SharedSettings.markWelcomeDone();
		}
		page.afterImport(name, c, ok, SharedSettings.enabled());
	}

	/** Get a profile from CakeCloud…: the page's Cloud tab. */
	void cloud() {
		page.tab = SharedSettingsScreen.Tab.CLOUD;
		minecraft.setScreen(page);
	}

	/** Don't show again (this PC). */
	void never() {
		try {
			SharedSettings.setWelcome(false);
		} catch (ProfileException e) {
			message = Component.translatable("cakeconfighub.shared.problem", String.valueOf(e.getMessage()));
			return;
		}
		minecraft.setScreen(parent);
	}

	/** Set up later (also Esc): not again this game start. */
	@Override
	public void onClose() {
		Welcome.later();
		minecraft.setScreen(parent);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredString(font, title, width / 2, 20, 0xFFFFFF);
		int y = 44;
		for (FormattedCharSequence l : intro()) {
			g.drawCenteredString(font, l, width / 2, y, 0xC8C8C8);
			y += 10;
		}
		Component bottom = message != null ? message : Component.translatable("cakeconfighub.welcome.safe");
		g.drawCenteredString(font, CakeWidgets.clip(font, bottom.getString(), width - 20), width / 2, height - 20, message != null ? 0xFF8080 : 0x8A8A8A);
	}
}
