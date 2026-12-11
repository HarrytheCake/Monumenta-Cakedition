package io.github.harrythecake.cakemonu;

import io.github.harrythecake.cakemonu.quest.QuestActions;
import io.github.harrythecake.cakemonu.quest.QuestHud;
import io.github.harrythecake.cakemonu.quest.QuestTracker;
import io.github.harrythecake.cakemonu.quest.Quests;
import io.github.harrythecake.cakeui.api.CakeUIApi;
import io.github.harrythecake.cakeui.api.CakeUIPlugin;
import io.github.harrythecake.cakeui.api.Movable;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * CakeMonu's hook into CakeUI (optional; the {@code cakeui} entrypoint, so only CakeUI loads this class): every
 * ability icon with its own place is a movable, resizable box in CakeUI's HUD editor (UMM's bar itself stays
 * CakeUI's own "UMM ability bar" movable), and so is the HUD quest tracker; its state is offered as game values.
 */
public final class CakeMonuPlugin implements CakeUIPlugin {
	@Override
	public void register(CakeUIApi api) {
		registerQuestValues(api);
		try {
			api.addMovables(CakeMonu.MOD_ID, CakeMonuPlugin::movables);
			CakeUIBridge.editor = true;
		} catch (NoSuchMethodError e) {
			CakeMonu.LOG.info("CakeMonu: CakeUI is older than 0.3.0 (no HUD editor movables); placed ability icons can't be moved in game");
		}
	}

	/**
	 * The HUD quest tracker's game values for layouts (worked out once per tick by {@link QuestHud}):
	 * {@code cakemonu.quest.tracked} (true/false), {@code .name}, {@code .target} (who or what is there),
	 * {@code .region}, {@code .status} (done/available/locked/unknown), {@code .step} (0 = the giver, else the step's
	 * number), {@code .x .y .z}, {@code .sameWorld}, {@code .distance} (blocks, -1 in another world),
	 * {@code .direction} (an arrow ↑ ↗ → … relative to where the player looks, "" in another world).
	 */
	private static void registerQuestValues(CakeUIApi api) {
		api.registerValue("cakemonu.quest.tracked", () -> QuestHud.state() != null);
		api.registerValue("cakemonu.quest.name", () -> QuestHud.state() == null ? "" : QuestHud.state().target().quest().name());
		api.registerValue("cakemonu.quest.target", () -> QuestHud.state() == null ? "" : QuestHud.state().target().label());
		api.registerValue("cakemonu.quest.region", () -> QuestHud.state() == null ? "" : QuestHud.state().target().quest().region());
		api.registerValue("cakemonu.quest.status", () -> QuestHud.state() == null ? ""
				: Quests.status(QuestHud.state().target().quest().id()).name().toLowerCase(java.util.Locale.ROOT));
		api.registerValue("cakemonu.quest.step", () -> QuestHud.state() == null ? 0 : QuestHud.state().target().step() + 1);
		api.registerValue("cakemonu.quest.x", () -> QuestHud.state() == null ? 0 : QuestHud.state().target().place().x());
		api.registerValue("cakemonu.quest.y", () -> QuestHud.state() == null ? 0 : QuestHud.state().target().place().y());
		api.registerValue("cakemonu.quest.z", () -> QuestHud.state() == null ? 0 : QuestHud.state().target().place().z());
		api.registerValue("cakemonu.quest.sameWorld", () -> QuestHud.state() != null && QuestHud.state().sameWorld());
		api.registerValue("cakemonu.quest.distance", () -> QuestHud.state() == null ? -1 : QuestHud.state().distance());
		api.registerValue("cakemonu.quest.direction", () -> QuestHud.state() == null || QuestHud.state().arrow() < 0 ? ""
				: QuestTracker.ARROWS[QuestHud.state().arrow()]);
	}

	/** Asked by the editor whenever it needs them: the current class's placed icons, and the quest tracker. */
	static List<Movable> movables() {
		List<Movable> list = new ArrayList<>();
		if (QuestHud.state() != null) {
			list.add(new TrackerMovable());
		}
		if (CakeMonu.source().state() != AbilitySource.State.READY) {
			return list;
		}
		for (AbilitySource.Ability a : CakeMonu.source().current()) {
			if (CakeMonu.layout().has(a.id())) {
				list.add(new IconMovable(a.id(), Component.translatable("cakemonu.movable.ability", a.name())));
			}
		}
		return list;
	}

	/**
	 * A right-click on CakeUI's "UMM ability bar" piece in its HUD editor (CakeUI 0.5.1+ calls this by reflection, by
	 * this name and signature: keep both): CakeMonu's settings over the editor, at the ability under the click (there
	 * "Own place" frees it from the bar), or at the top between icons. Null when CakeMonu has no abilities to show.
	 */
	public static net.minecraft.client.gui.screens.Screen barSettings(net.minecraft.client.gui.screens.Screen editor, double x, double y) {
		AbilitySource src = CakeMonu.source();
		if (src.state() != AbilitySource.State.READY) {
			return null;
		}
		return SettingsScreen.fromEditor(editor, barAbilityAt(x, y));
	}

	/** The id of the ability in UMM's bar at (x, y) (GUI px), or null. */
	public static String barAbilityAt(double x, double y) {
		AbilitySource src = CakeMonu.source();
		var window = net.minecraft.client.Minecraft.getInstance().getWindow();
		List<String> inBar = new ArrayList<>();
		for (AbilitySource.Ability a : src.current()) {
			if (!CakeMonu.layout().has(a.id())) {
				inBar.add(a.id());
			}
		}
		int i = BarHit.index(src.barBox(window.getGuiScaledWidth(), window.getGuiScaledHeight()), inBar.size(),
				src.iconSize(), src.iconGap(), src.horizontal(), x, y);
		return i < 0 ? null : inBar.get(i);
	}

	/** Self-test: moves and resizes a placed icon through its movable, as CakeUI's HUD editor does, then Done. */
	public static boolean testMove(String abilityId, double x, double y, double size, int screenWidth, int screenHeight) {
		for (Movable m : movables()) {
			if (m.id().equals("ability/" + abilityId)) {
				m.place(x, y, size, size, screenWidth, screenHeight);
				m.save();
				double[] b = m.box(screenWidth, screenHeight);
				return b != null && Math.abs(b[0] - x) < 1 && Math.abs(b[1] - y) < 1 && b[2] == size;
			}
		}
		return false;
	}

	/** Self-test: moves the quest tracker like CakeUI's HUD editor would, then Done; returns its box afterwards. */
	public static double[] testMoveTracker(double x, double y, int screenWidth, int screenHeight) {
		for (Movable m : movables()) {
			if (m.id().equals(TrackerMovable.ID)) {
				double[] b = m.box(screenWidth, screenHeight);
				m.place(x, y, b[2], b[3], screenWidth, screenHeight);
				m.save();
				return m.box(screenWidth, screenHeight);
			}
		}
		return null;
	}

	/** The HUD quest tracker panel; CakeMonu keeps its place in the tracker file ({@link QuestTracker.Place}). */
	private static final class TrackerMovable implements Movable {
		static final String ID = "quest-tracker";

		@Override
		public String id() {
			return ID;
		}

		@Override
		public Component label() {
			return Component.translatable("cakemonu.movable.questTracker");
		}

		@Override
		public double[] box(int screenWidth, int screenHeight) {
			return QuestHud.box(screenWidth, screenHeight);
		}

		@Override
		public void place(double x, double y, double width, double height, int screenWidth, int screenHeight) {
			QuestActions.tracker().place(QuestTracker.Place.fromBox(x, y, width, height, screenWidth, screenHeight));
		}

		@Override
		public void save() {
			QuestActions.saveTracker();
		}

		@Override
		public void cancel() {
			QuestActions.loadTracker();
		}
	}

	/** One placed ability icon in the HUD editor; CakeMonu keeps its place ({@link IconLayout}). */
	private record IconMovable(String abilityId, Component label) implements Movable {
		@Override
		public String id() {
			return "ability/" + abilityId;
		}

		@Override
		public double[] box(int screenWidth, int screenHeight) {
			IconPlacement p = CakeMonu.layout().get(abilityId);
			if (p == null || !CakeMonu.source().barEnabled()) {
				return null;
			}
			return p.box(screenWidth, screenHeight, CakeMonu.source().iconSize());
		}

		@Override
		public void place(double x, double y, double width, double height, int screenWidth, int screenHeight) {
			IconPlacement old = CakeMonu.layout().get(abilityId);
			if (old != null) {
				CakeMonu.layout().put(abilityId, IconPlacement.fromBox(x, y, width, screenWidth, screenHeight, old.size, CakeMonu.source().iconSize()));
			}
		}

		@Override
		public boolean resizable() {
			return true;
		}

		@Override
		public void save() {
			CakeMonu.save();
		}

		@Override
		public void cancel() {
			CakeMonu.load();
		}

		/**
		 * CakeUI's {@code Movable.settings()} (newer than the CakeUI this builds against, so no {@code @Override}: an
		 * older CakeUI never calls it): a right-click on the icon in the HUD editor opens CakeMonu's ability settings
		 * at this ability.
		 */
		public java.util.function.Function<net.minecraft.client.gui.screens.Screen, net.minecraft.client.gui.screens.Screen> settings() {
			return editor -> SettingsScreen.fromEditor(editor, abilityId);
		}
	}
}
