package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.packs.Manifest;
import io.github.harrythecake.cakelua.packs.PackManager;
import io.github.harrythecake.cakelua.packs.Permission;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The pack list ({@code /cakelua}, Mod Menu; Q8, Q15, Q33): every script pack found, with its name, version, where it
 * comes from, its state (and why it can't run), the permissions it asks for (⚠ on {@code send}) and its cost per tick.
 * Per row: On/Off, ⚙ settings, ⟳ start again, ☰ errors and log. Turning a pack on that asks for permissions shows
 * them first ({@link PermissionScreen}).
 */
public final class PackListScreen extends Screen {
	private static final int ROW = 34;
	private static final int WIDTH = 420;
	private static final int TOP = 32;

	private final @Nullable Screen parent;
	private List<PackManager.Entry> entries = List.of();
	private int scroll;

	public PackListScreen(@Nullable Screen parent) {
		super(Component.translatable("cakelua.list.title"));
		this.parent = parent;
	}

	private int left() {
		return width / 2 - WIDTH / 2;
	}

	private int visibleRows() {
		return Math.max(1, (height - TOP - 36) / ROW);
	}

	@Override
	protected void init() {
		PackManager m = CakeLuaClient.manager();
		entries = m == null ? List.of() : new ArrayList<>(m.entries());
		scroll = Math.max(0, Math.min(scroll, entries.size() - visibleRows()));
		int right = left() + WIDTH;
		for (int i = scroll; i < Math.min(entries.size(), scroll + visibleRows()); i++) {
			PackManager.Entry e = entries.get(i);
			int y = TOP + (i - scroll) * ROW + 6;
			int x = right - 44 - 3 * 22;
			Button onOff = addRenderableWidget(Button.builder(Component.translatable(e.on() ? "cakelua.list.on" : "cakelua.list.off")
					.withStyle(e.on() ? ChatFormatting.GREEN : ChatFormatting.GRAY), b -> toggle(e.id())).bounds(x, y, 40, 20).build());
			onOff.active = e.manifest() != null && e.candidate().problem() == null;
			x += 44;
			Button settings = addRenderableWidget(Button.builder(Component.literal("⚙"), b -> openSettings(e.id())).bounds(x, y, 20, 20)
					.tooltip(Tooltip.create(Component.translatable("cakelua.list.settings"))).build());
			settings.active = e.settings() != null && !e.manifest().settings().isEmpty();
			x += 22;
			Button restart = addRenderableWidget(Button.builder(Component.literal("⟳"), b -> restart(e.id())).bounds(x, y, 20, 20)
					.tooltip(Tooltip.create(Component.translatable("cakelua.list.restart"))).build());
			restart.active = e.pack() != null;
			x += 22;
			addRenderableWidget(Button.builder(Component.literal("☰"), b -> openDetails(e.id())).bounds(x, y, 20, 20)
					.tooltip(Tooltip.create(Component.translatable("cakelua.list.details"))).build());
		}
		int bw = 130, bx = width / 2 - (3 * bw + 8) / 2;
		addRenderableWidget(Button.builder(Component.translatable("cakelua.list.openFolder"), b -> CakeLuaClient.openPacksFolder())
				.bounds(bx, height - 27, bw, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("cakelua.list.reload"), b -> reload()).bounds(bx + bw + 4, height - 27, bw, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(bx + 2 * (bw + 4), height - 27, bw, 20).build());
	}

	// region Actions (also used by the self-test)

	/** On → off, or off → on (through the permission screen when the pack asks for any). */
	public void toggle(String id) {
		PackManager m = CakeLuaClient.manager();
		PackManager.Entry e = m == null ? null : m.entry(id);
		if (e == null || e.manifest() == null) return;
		if (e.on() && e.state() != PackManager.State.NEEDS_PERMISSION) {
			m.setOn(id, false);
			rebuildWidgets();
		} else if (!e.manifest().permissions().isEmpty()) {
			minecraft.setScreen(new PermissionScreen(this, e));
		} else {
			m.setOn(id, true);
			rebuildWidgets();
		}
	}

	/** Reads the list again (after a change made elsewhere). */
	public void refresh() {
		rebuildWidgets();
	}

	public void restart(String id) {
		PackManager m = CakeLuaClient.manager();
		if (m != null) m.restart(id);
		rebuildWidgets();
	}

	public void reload() {
		PackManager m = CakeLuaClient.manager();
		if (m != null) m.load();
		rebuildWidgets();
	}

	public void openSettings(String id) {
		PackManager m = CakeLuaClient.manager();
		PackManager.Entry e = m == null ? null : m.entry(id);
		if (e != null && e.settings() != null) minecraft.setScreen(new PackSettingsScreen(this, e));
	}

	public void openDetails(String id) {
		PackManager m = CakeLuaClient.manager();
		PackManager.Entry e = m == null ? null : m.entry(id);
		if (e == null) e = entries.stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
		if (e != null) minecraft.setScreen(new PackDetailsScreen(this, e));
	}

	// endregion

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
		PackManager m = CakeLuaClient.manager();
		if (m != null && m.engine() != null && m.engine().heapShare() >= 0) {
			Component heap = Component.translatable("cakelua.list.heap", Math.round(m.engine().heapShare() * 100));
			g.drawString(font, heap, left() + WIDTH - font.width(heap), 12, 0x808080);
		}
		if (entries.isEmpty()) {
			for (var line : font.split(Component.translatable("cakelua.list.empty"), WIDTH)) {
				g.drawCenteredString(font, line, width / 2, TOP + 20, 0xA0A0A0);
			}
			return;
		}
		String lang = CakeLuaClient.language();
		int textWidth = WIDTH - 44 - 3 * 22 - 8;
		for (int i = scroll; i < Math.min(entries.size(), scroll + visibleRows()); i++) {
			PackManager.Entry e = entries.get(i);
			int y = TOP + (i - scroll) * ROW;
			g.fill(left() - 4, y + 1, left() + WIDTH + 4, y + ROW - 1, 0x40000000);
			Manifest man = e.manifest();
			MutableComponent head = Component.literal(e.name(lang)).withStyle(ChatFormatting.WHITE);
			if (man != null) head.append(Component.literal("  " + man.version()).withStyle(ChatFormatting.GRAY));
			head.append(Component.literal("  ").append(CakeLuaClient.source(e)).withStyle(ChatFormatting.DARK_GRAY));
			g.drawString(font, cut(head, textWidth), left(), y + 6, 0xFFFFFF);
			g.drawString(font, cut(statusLine(e), textWidth), left(), y + 19, 0xA0A0A0);
		}
		if (entries.size() > visibleRows()) {
			int h = visibleRows() * ROW;
			int thumb = Math.max(10, h * visibleRows() / entries.size());
			int top = TOP + (h - thumb) * scroll / Math.max(1, entries.size() - visibleRows());
			g.fill(left() + WIDTH + 6, top, left() + WIDTH + 9, top + thumb, 0xFFC0C0C0);
		}
	}

	/** State, then the reason, the stop, or the permissions and cost. */
	private Component statusLine(PackManager.Entry e) {
		MutableComponent line = CakeLuaClient.state(e.state()).copy();
		PackManager.State s = e.state();
		if (e.reason() != null && (s == PackManager.State.BROKEN || s == PackManager.State.BLOCKED || s == PackManager.State.NEEDS_PERMISSION)) {
			return line.append(Component.literal(": ").withStyle(ChatFormatting.GRAY)).append(CakeLuaClient.reason(e.reason()).copy().withStyle(ChatFormatting.GRAY));
		}
		ScriptPack p = e.pack();
		if (s == PackManager.State.STOPPED && p != null && p.stopReason() != null) {
			return line.append(Component.literal(": ").withStyle(ChatFormatting.GRAY)).append(CakeLuaClient.kind(p.stopReason().kind()).copy().withStyle(ChatFormatting.GRAY))
					.append(Component.literal(" (" + p.stopReason().where() + ")").withStyle(ChatFormatting.GRAY));
		}
		if (s == PackManager.State.RUNNING && p != null) {
			double ms = p.cost().averageNanosPerTick() / 1_000_000.0;
			int colour = ms < 0.5 ? 0x80C080 : ms < 1.5 ? 0xE0C060 : 0xE06060;
			line.append(Component.literal("  ")).append(Component.translatable("cakelua.list.cost", String.format(Locale.ROOT, "%.2f", ms)).withColor(colour));
			double mb = p.memoryBytes() / (1024.0 * 1024.0);
			line.append(Component.literal("  ")).append(Component.translatable("cakelua.list.memory", String.format(Locale.ROOT, "%.1f", mb)).withStyle(ChatFormatting.GRAY));
		}
		Manifest man = e.manifest();
		if (man != null && !man.permissions().isEmpty()) {
			MutableComponent perms = Component.empty();
			boolean first = true;
			for (Permission perm : Permission.values()) {
				if (!man.has(perm)) continue;
				if (!first) perms.append(", ");
				first = false;
				perms.append(Component.literal((perm.warn ? "⚠ " : "") + perm.id).withStyle(perm.warn ? ChatFormatting.GOLD : ChatFormatting.GRAY));
			}
			line.append(Component.literal("  ")).append(Component.translatable("cakelua.list.permissions", perms).withStyle(ChatFormatting.GRAY));
		}
		return line;
	}

	private net.minecraft.util.FormattedCharSequence cut(Component text, int w) {
		List<net.minecraft.util.FormattedCharSequence> lines = font.split(text, w);
		return lines.isEmpty() ? net.minecraft.util.FormattedCharSequence.EMPTY : lines.get(0);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int max = Math.max(0, entries.size() - visibleRows());
		int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
		if (next != scroll) {
			scroll = next;
			rebuildWidgets();
		}
		return true;
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
