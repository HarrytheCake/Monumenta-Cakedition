package io.github.harrythecake.cakemonu.quest;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * The HUD quest tracker (with CakeUI): a small panel with the tracked quest's name, where to go and how far / which
 * way. Worked out once per tick ({@link #tick}); CakeUI's game values ({@code cakemonu.quest.*}) read the same state.
 * Moved in CakeUI's HUD editor (CakeMonu's movable "quest-tracker"); its place is in the tracker file.
 */
public final class QuestHud {
	/** Dev-client self-test only: treat every world as the quest's shard (single player has no Monumenta shards). */
	static final boolean ANY_WORLD = Boolean.getBoolean("cakemonu.quests.anyWorld");
	private static final int PAD = 3;
	private static final int LINE = 10;

	private static @Nullable State state;

	private QuestHud() {
	}

	/**
	 * What the tracker shows now.
	 *
	 * @param sameWorld the player is in the quest's world (else distance and arrow mean nothing)
	 * @param distance  blocks (horizontal), -1 when not in the same world
	 * @param arrow     index into {@link QuestTracker#ARROWS}, -1 when not in the same world
	 */
	public record State(QuestTracker.Target target, boolean sameWorld, int distance, int arrow, double angle) {
	}

	/** Every client tick. */
	public static void tick(Minecraft mc) {
		QuestTracker.Target t = Bridges.hudAvailable() ? QuestActions.tracker().target(Quests.data()) : null;
		if (t == null || mc.player == null || mc.level == null) {
			state = null;
			return;
		}
		String dim = mc.level.dimension().location().toString();
		boolean same = ANY_WORLD || t.dimension() == null || t.dimension().equals(dim);
		double px = mc.player.getX();
		double pz = mc.player.getZ();
		float yaw = mc.player.getYRot();
		state = new State(t, same, same ? (int) Math.round(QuestTracker.distance(px, pz, t.place())) : -1,
				same ? QuestTracker.arrow(px, pz, yaw, t.place()) : -1, same ? QuestTracker.relativeAngle(px, pz, yaw, t.place()) : 0);
	}

	public static @Nullable State state() {
		return state;
	}

	/** The panel's lines: quest name, where to go, distance + arrow (or the region when in another world). */
	static List<Component> lines(State s) {
		QuestTracker.Target t = s.target();
		Component name = Component.literal(t.quest().name()).withStyle(ChatFormatting.GOLD);
		String who = !t.label().isEmpty() ? t.label() : I18n.get("cakemonu.quests.stepN", t.step() + 1);
		Component where = Component.literal(who + "  ").append(Component.literal(t.place().coords()).withStyle(ChatFormatting.GRAY));
		// in the same world the line starts with a drawn arrow (ARROW_W wide, see draw): the font's diagonal arrows are tiny
		Component how = s.sameWorld()
				? Component.literal(" ".repeat(3)).append(Component.translatable("cakemonu.quests.hud.distance", s.distance()))
				: Component.translatable("cakemonu.quests.hud.elsewhere", t.quest().region().isEmpty() ? "?" : t.quest().region())
						.withStyle(ChatFormatting.GRAY);
		return List.of(name, where, how);
	}

	/** {width, height} of the panel for these lines. */
	static int[] size(Font font, List<Component> lines) {
		int w = 0;
		for (Component c : lines) {
			w = Math.max(w, font.width(c));
		}
		return new int[] {w + 2 * PAD, lines.size() * LINE + 2 * PAD - 2};
	}

	/** Where the panel is now: {x, y, w, h}; null when nothing is tracked (or no CakeUI). */
	public static @Nullable double[] box(int screenWidth, int screenHeight) {
		State s = state;
		if (s == null) {
			return null;
		}
		int[] size = size(Minecraft.getInstance().font, lines(s));
		return QuestActions.tracker().place().box(screenWidth, screenHeight, size[0], size[1]);
	}

	/** Fabric HUD callback (after vanilla's HUD). */
	public static void draw(GuiGraphics g, float tickDelta) {
		State s = state;
		Minecraft mc = Minecraft.getInstance();
		if (s == null || mc.options.hideGui) {
			return;
		}
		List<Component> lines = lines(s);
		int[] size = size(mc.font, lines);
		double[] b = QuestActions.tracker().place().box(g.guiWidth(), g.guiHeight(), size[0], size[1]);
		int x = (int) b[0];
		int y = (int) b[1];
		g.fill(x, y, x + size[0], y + size[1], 0x90000000);
		for (int i = 0; i < lines.size(); i++) {
			g.drawString(mc.font, lines.get(i), x + PAD, y + PAD + i * LINE, 0xFFFFFF, true);
		}
		if (s.sameWorld()) {
			arrow(g, x + PAD + 4, y + PAD + 2 * LINE + 4, (float) s.angle());
		}
	}

	/** An arrow (8 px) at (cx, cy) turned {@code degrees} clockwise from straight up = the way to go. */
	static void arrow(GuiGraphics g, int cx, int cy, float degrees) {
		g.pose().pushPose();
		g.pose().translate(cx, cy, 0);
		g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(degrees));
		arrowShape(g, 1, 1, 0xFF3F3F15); // shadow
		arrowShape(g, 0, 0, 0xFFFFFF55);
		g.pose().popPose();
	}

	private static void arrowShape(GuiGraphics g, int ox, int oy, int color) {
		g.fill(ox - 1, oy - 4, ox + 1, oy - 3, color);
		g.fill(ox - 2, oy - 3, ox + 2, oy - 2, color);
		g.fill(ox - 3, oy - 2, ox + 3, oy - 1, color);
		g.fill(ox - 4, oy - 1, ox + 4, oy, color);
		g.fill(ox - 1, oy, ox + 1, oy + 4, color);
	}
}
