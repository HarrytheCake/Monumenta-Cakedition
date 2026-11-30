package io.github.harrythecake.cakemonu.quest;

import java.util.Locale;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * The quest screens' bottom row: Track (CakeMap, else coordinates in chat), Track in HUD (CakeUI; Stop tracking when
 * this place is the tracked one), Wiki page (CakeWiki, else the browser after vanilla's confirm), Stop all tracking,
 * Done. One press, one action; nothing is sent to the server.
 */
final class QuestButtons {
	private final Screen screen;
	private final Function<Button, Button> add;
	private final Supplier<@Nullable Quest> quest;
	private final IntSupplier step;
	private final Runnable done;
	private Button track;
	private Button hud;
	private Button wiki;
	private Button stopAll;

	QuestButtons(Screen screen, Function<Button, Button> add, Supplier<@Nullable Quest> quest, IntSupplier step, Runnable done) {
		this.screen = screen;
		this.add = add;
		this.quest = quest;
		this.step = step;
		this.done = done;
	}

	/** Five buttons centred on the row at {@code y}, each as wide as its longest label (shrunk together when narrow). */
	void layout(int width, int y) {
		net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
		String[][] labels = {
				{"cakemonu.quests.action.track", "cakemonu.quests.action.coords"},
				{"cakemonu.quests.action.hud", "cakemonu.quests.action.untrack"},
				{"cakemonu.quests.action.wiki"},
				{"cakemonu.quests.action.stopAll"},
				{"gui.done"}};
		int[] w = new int[labels.length];
		int total = 0;
		for (int i = 0; i < labels.length; i++) {
			for (String key : labels[i]) {
				w[i] = Math.max(w[i], font.width(Component.translatable(key)) + 10);
			}
			w[i] = Math.max(w[i], i == 4 ? 50 : 60);
			total += w[i];
		}
		int room = width - 20 - (labels.length - 1) * 4;
		if (total > room) {
			for (int i = 0; i < w.length; i++) {
				w[i] = w[i] * room / total;
			}
			total = room;
		}
		int[] x = new int[w.length];
		x[0] = width / 2 - (total + (labels.length - 1) * 4) / 2;
		for (int i = 1; i < w.length; i++) {
			x[i] = x[i - 1] + w[i - 1] + 4;
		}
		track = add.apply(Button.builder(Component.empty(), b -> {
			Quest q = quest.get();
			if (q != null) {
				QuestActions.track(q, step.getAsInt());
			}
		}).bounds(x[0], y, w[0], 20).build());
		hud = add.apply(Button.builder(Component.empty(), b -> {
			Quest q = quest.get();
			if (q == null) {
				return;
			}
			if (isTracked()) {
				QuestActions.untrack();
			} else {
				QuestActions.trackHud(q, step.getAsInt());
			}
		}).bounds(x[1], y, w[1], 20).build());
		wiki = add.apply(Button.builder(Component.translatable("cakemonu.quests.action.wiki"), b -> openWiki())
				.bounds(x[2], y, w[2], 20).build());
		stopAll = add.apply(Button.builder(Component.translatable("cakemonu.quests.action.stopAll"), b -> QuestActions.stopAll())
				.bounds(x[3], y, w[3], 20)
				.tooltip(Tooltip.create(Component.translatable("cakemonu.quests.tip.stopAll"))).build());
		add.apply(Button.builder(Component.translatable("gui.done"), b -> done.run()).bounds(x[4], y, w[4], 20).build());
		refresh();
	}

	/** Labels and active states for the chosen quest and the tracker. */
	void refresh() {
		Quest q = quest.get();
		boolean place = q != null && q.place(step.getAsInt()) != null;
		track.setMessage(Component.translatable(Bridges.mapAvailable() ? "cakemonu.quests.action.track" : "cakemonu.quests.action.coords"));
		track.active = place;
		track.setTooltip(Tooltip.create(Component.translatable(Bridges.mapAvailable() ? "cakemonu.quests.tip.track" : "cakemonu.quests.tip.coords")));
		hud.visible = Bridges.hudAvailable();
		hud.active = place;
		hud.setMessage(Component.translatable(isTracked() ? "cakemonu.quests.action.untrack" : "cakemonu.quests.action.hud"));
		wiki.active = q != null;
		wiki.setTooltip(Tooltip.create(Component.translatable(Bridges.wikiAvailable() ? "cakemonu.quests.tip.wiki" : "cakemonu.quests.tip.browser")));
		stopAll.active = QuestActions.anythingTracked();
	}

	private boolean isTracked() {
		Quest q = quest.get();
		QuestTracker t = QuestActions.tracker();
		return q != null && q.id().equals(t.quest()) && t.step() == step.getAsInt();
	}

	private void openWiki() {
		Quest q = quest.get();
		if (q != null && !QuestActions.openWiki(q)) {
			ConfirmLinkScreen.confirmLinkNow(screen, Quests.data().pageUrl(q));
		}
	}

	/** Changes when the statuses or the tracker change, so a screen shows them without reopening. */
	static int changeCount() {
		QuestTracker t = QuestActions.tracker();
		return Quests.statuses().hashCode() * 31 + (t.quest() == null ? 0 : t.quest().hashCode()) * 7 + t.step()
				+ (QuestActions.anythingTracked() ? 1 << 20 : 0);
	}

	/** Search: the quest's name, giver, town or region contains {@code query} (lower case; "" matches all). */
	static boolean matches(Quest quest, String query) {
		return query.isEmpty()
				|| (quest.name() + " " + quest.giver() + " " + quest.town() + " " + quest.region()).toLowerCase(Locale.ROOT).contains(query);
	}
}
