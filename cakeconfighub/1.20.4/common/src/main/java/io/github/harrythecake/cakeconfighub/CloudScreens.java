package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.CakeWidgets.LinkButton;
import io.github.harrythecake.cakeconfighub.CakeWidgets.Tint;
import io.github.harrythecake.cakeconfighub.CakeWidgets.TintButton;
import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.cloud.CloudService;
import io.github.harrythecake.cakeconfighub.cloud.SharedLinks;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.SafeText;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The Cloud tab's small screens for account keys and share links (author 2026-12-10): the account key, one profile's
 * share link, and the profiles this PC got from share links. Keys and links are shown on these screens and copied to
 * the clipboard only, never put into chat (the game writes chat into its log). Presses that call a server run in the
 * background ({@link Cloud#run}) like the Cloud tab's.
 */
final class CloudScreens {
	private CloudScreens() {
	}

	/** What the screens share: a parent to go back to (re-read on the way), a message line, background presses. */
	abstract static class Base extends Screen {
		final Runnable back;
		Component message;
		int messageColor = 0xAAAAAA;
		private boolean wasBusy;

		Base(Component title, Runnable back) {
			super(title);
			this.back = back;
		}

		int columnWidth() {
			return Math.min(380, width - 40);
		}

		int columnLeft() {
			return width / 2 - columnWidth() / 2;
		}

		@Override
		protected void init() {
			wasBusy = Cloud.busy();
			addRenderableWidget(TintButton.of(CommonComponents.GUI_DONE, b -> onClose(), Tint.NONE).at(width / 2 - 100, height - 28, 200, 20));
		}

		@Override
		public void onClose() {
			back.run();
		}

		@Override
		public void tick() {
			super.tick();
			if (Cloud.busy() != wasBusy) {
				wasBusy = Cloud.busy();
				rebuildWidgets();
			}
		}

		void say(Component text, int color) {
			message = text;
			messageColor = color;
		}

		void answer(CloudService.Message m) {
			say(CloudGlue.text(m), m.ok() ? 0x80FF80 : 0xFF8080);
			if (minecraft != null && minecraft.screen == this) {
				rebuildWidgets();
			}
		}

		/** A press that calls a server, in the background; {@code done} sees the answer before it is shown. */
		void press(Supplier<CloudService.Message> action, java.util.function.Consumer<CloudService.Message> done) {
			if (Cloud.run(action, m -> {
				if (done != null) {
					done.accept(m);
				}
				answer(m);
			})) {
				message = null;
				rebuildWidgets();
			} else {
				say(Component.translatable("cakeconfighub.cloud.working"), 0xFFFF80);
			}
		}

		void copy(String text) {
			if (text != null) {
				minecraft.keyboardHandler.setClipboard(text);
				say(Component.translatable("cakeconfighub.cloud.copied"), 0x80FF80);
			}
		}

		/** Draws wrapped grey text centred, returns the y below it. */
		int paragraph(GuiGraphics g, Component text, int y) {
			for (FormattedCharSequence l : font.split(text, columnWidth())) {
				g.drawCenteredString(font, l, width / 2, y, 0xC8C8C8);
				y += 10;
			}
			return y;
		}

		int paragraphHeight(Component text) {
			return font.split(text, columnWidth()).size() * 10;
		}

		@Override
		public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
			super.render(g, mouseX, mouseY, delta);
			g.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
			Component line = Cloud.busy() ? Component.translatable("cakeconfighub.cloud.working") : message;
			if (line != null) {
				// wrapped above Done (the answers about keys are long), at most three lines
				List<FormattedCharSequence> lines = font.split(Component.literal(SafeText.display(line.getString())), width - 40);
				int n = Math.min(3, lines.size());
				int color = Cloud.busy() ? 0xFFFF55 : messageColor;
				for (int i = 0; i < n; i++) {
					g.drawCenteredString(font, lines.get(i), width / 2, height - 42 - (n - 1 - i) * 10, color);
				}
			}
		}
	}

	/** This PC's copy of the account key: Copy key, Copy key link, Make a new key. No network until "Make a new key". */
	static final class KeyScreen extends Base {
		/** A key this PC no longer keeps (just signed out): shown once more to copy; null = this PC's copy. */
		private final String fixed;

		KeyScreen(Runnable back, String fixed) {
			super(Component.translatable("cakeconfighub.cloud.keyscreen.title"), back);
			this.fixed = fixed;
		}

		private String key() {
			return fixed != null ? fixed : Cloud.service().config().key;
		}

		private String keyLink() {
			if (fixed == null) {
				return Cloud.service().keyLink();
			}
			java.net.URI server = io.github.harrythecake.cakeconfighub.cloud.Api.parseServer(Cloud.service().config().server);
			return server == null ? null : server + "/#key=" + fixed;
		}

		private int keyY() {
			return 40 + paragraphHeight(Component.translatable("cakeconfighub.cloud.keyscreen.text")) + 12;
		}

		@Override
		protected void init() {
			super.init();
			int cw = columnWidth(), cx = columnLeft(), y = keyY() + 18;
			boolean has = key() != null, free = !Cloud.busy();
			TintButton copy = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.keyscreen.copy"), b -> copy(key()), Tint.GREEN)
					.at(cx, y, (cw - 4) / 2, 20));
			copy.active = has;
			TintButton link = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.keyscreen.copyLink"),
					b -> copy(keyLink()), Tint.NONE).at(cx + (cw + 4) / 2, y, (cw - 4) / 2, 20));
			link.active = has && keyLink() != null;
			TintButton fresh = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.keyscreen.newKey"), b -> {
				minecraft.setScreen(new ConfirmScreen(yes -> {
					minecraft.setScreen(this);
					if (yes) {
						press(() -> Cloud.service().newKey(), null);
					}
				}, Component.translatable("cakeconfighub.cloud.keyscreen.new.title"), Component.translatable("cakeconfighub.cloud.keyscreen.new.text")));
			}, Tint.RED).at(cx, y + 30, cw, 20));
			fresh.active = free && fixed == null && Cloud.signedIn();
		}

		@Override
		public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
			super.render(g, mouseX, mouseY, delta);
			paragraph(g, Component.translatable("cakeconfighub.cloud.keyscreen.text"), 40);
			String k = key();
			Component shown = k == null ? Component.translatable("cakeconfighub.cloud.key.none").withStyle(ChatFormatting.GRAY)
					: Component.literal(k).withStyle(ChatFormatting.YELLOW);
			g.drawCenteredString(font, shown, width / 2, keyY() + 2, 0xFFFFFF);
		}
	}

	/** One profile's share link: asked from the server when the screen opens (the same link when it exists). */
	static final class ShareScreen extends Base {
		private final String profile;
		private boolean asked;
		private String url;

		ShareScreen(String profile, Runnable back) {
			super(Component.translatable("cakeconfighub.cloud.sharescreen.title", SafeText.display(JoinOffer.display(profile))), back);
			this.profile = profile;
		}

		private int linkY() {
			return 40 + paragraphHeight(Component.translatable("cakeconfighub.cloud.sharescreen.text")) + 12;
		}

		@Override
		protected void init() {
			super.init();
			if (!asked) {
				asked = true;
				if (!Cloud.run(() -> Cloud.service().share(profile), m -> {
					url = m.ok() ? m.copy() : null;
					answer(m);
				})) {
					asked = false;
					say(Component.translatable("cakeconfighub.cloud.working"), 0xFFFF80);
				}
			}
			int cw = columnWidth(), cx = columnLeft(), y = linkY() + 18;
			boolean free = !Cloud.busy();
			TintButton copy = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.sharescreen.copy"), b -> copy(url), Tint.GREEN)
					.at(cx, y, (cw - 4) / 2, 20));
			copy.active = url != null;
			TintButton stop = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.sharescreen.stop"),
					b -> press(() -> Cloud.service().stopSharing(profile), m -> {
						if (m.ok()) {
							url = null;
						}
					}), Tint.RED).at(cx + (cw + 4) / 2, y, (cw - 4) / 2, 20));
			stop.active = free && url != null;
			if (!asked || (url == null && free && message != null)) {
				// the first ask didn't run (busy) or failed: try again
				addRenderableWidget(new LinkButton(cx, y + 28, Component.translatable("cakeconfighub.cloud.sharescreen.again"), b -> {
					asked = false;
					message = null;
					rebuildWidgets();
				}, font)).active = free;
			}
		}

		@Override
		public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
			super.render(g, mouseX, mouseY, delta);
			paragraph(g, Component.translatable("cakeconfighub.cloud.sharescreen.text"), 40);
			Component shown = url != null ? Component.literal(CakeWidgets.clip(font, url, columnWidth())).withStyle(ChatFormatting.AQUA)
					: Component.translatable(Cloud.busy() ? "cakeconfighub.cloud.sharescreen.making" : "cakeconfighub.cloud.sharescreen.noLink")
					.withStyle(ChatFormatting.GRAY);
			g.drawCenteredString(font, shown, width / 2, linkY() + 2, 0xFFFFFF);
		}
	}

	/** Profiles from friends' share links: add one from a link, update or forget the link of one already added. */
	static final class SharedScreen extends Base {
		private static final int ROW = 22;
		private String typed = "";
		private int scroll;
		private List<Map.Entry<String, SharedLinks.Link>> copies = List.of();

		SharedScreen(Runnable back) {
			super(Component.translatable("cakeconfighub.cloud.sharedscreen.title"), back);
		}

		private int boxY() {
			return 40 + paragraphHeight(Component.translatable("cakeconfighub.cloud.sharedscreen.text")) + 8;
		}

		private int listTop() {
			return boxY() + 30;
		}

		private int visibleRows() {
			return Math.max(1, (height - 50 - listTop()) / ROW);
		}

		@Override
		protected void init() {
			copies = new ArrayList<>(Cloud.service().sharedCopies().entrySet());
			super.init();
			int cw = columnWidth(), cx = columnLeft(), y = boxY();
			boolean free = !Cloud.busy();
			EditBox box = new EditBox(font, cx, y, cw - 64, 20, Component.translatable("cakeconfighub.cloud.sharedscreen.title"));
			box.setMaxLength(300);
			box.setValue(typed);
			box.setHint(Component.translatable("cakeconfighub.cloud.sharedscreen.hint").withStyle(ChatFormatting.DARK_GRAY));
			box.setResponder(v -> typed = v);
			addRenderableWidget(box);
			addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.sharedscreen.add"), b -> {
				String link = box.getValue();
				press(() -> Cloud.service().addShared(link), m -> {
					if (m.ok()) {
						typed = "";
					}
				});
			}, Tint.GREEN).at(cx + cw - 60, y, 60, 20)).active = free;
			int rows = visibleRows();
			scroll = Math.max(0, Math.min(scroll, copies.size() - rows));
			for (int i = scroll; i < Math.min(copies.size(), scroll + rows); i++) {
				String name = copies.get(i).getKey();
				int ry = listTop() + (i - scroll) * ROW;
				addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.sharedscreen.update"),
						b -> press(() -> Cloud.service().updateShared(name), null), Tint.AQUA).at(cx + cw - 154, ry, 70, 20)).active = free;
				addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.sharedscreen.forget"),
						b -> press(() -> Cloud.service().forgetShared(name), null), Tint.NONE).at(cx + cw - 80, ry, 80, 20)).active = free;
			}
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			int max = Math.max(0, copies.size() - visibleRows());
			int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
			if (next != scroll) {
				scroll = next;
				rebuildWidgets();
				return true;
			}
			return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		}

		@Override
		public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
			super.render(g, mouseX, mouseY, delta);
			paragraph(g, Component.translatable("cakeconfighub.cloud.sharedscreen.text"), 40);
			int cw = columnWidth(), cx = columnLeft();
			if (copies.isEmpty()) {
				g.drawCenteredString(font, Component.translatable("cakeconfighub.cloud.sharedscreen.none"), width / 2, listTop() + 6, 0xA0A0A0);
			}
			int rows = visibleRows();
			for (int i = scroll; i < Math.min(copies.size(), scroll + rows); i++) {
				Map.Entry<String, SharedLinks.Link> e = copies.get(i);
				int ry = listTop() + (i - scroll) * ROW;
				int room = cw - 154 - 8;
				String name = CakeWidgets.clip(font, SafeText.display(JoinOffer.display(e.getKey())), room / 2);
				g.drawString(font, name, cx, ry + 6, 0xFFFFFF, false);
				int fx = cx + font.width(name) + 6;
				String from = Component.translatable("cakeconfighub.cloud.sharedscreen.row", SafeText.display(JoinOffer.display(e.getValue().from()))).getString();
				g.drawString(font, CakeWidgets.clip(font, from, cx + room - fx), fx, ry + 6, 0x8A8A8A, false);
			}
			CakeWidgets.scrollbar(g, cx + cw + 4, listTop(), rows * ROW - 2, scroll, rows, copies.size());
		}
	}
}
