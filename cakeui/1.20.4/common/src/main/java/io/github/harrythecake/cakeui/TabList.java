package io.github.harrythecake.cakeui;

import io.github.harrythecake.cakeui.mixin.PlayerTabOverlayAccessor;
import io.github.harrythecake.cakeui.model.GameValues;
import io.github.harrythecake.cakeui.tab.TabInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The tab list's header and footer (what the server shows when you hold Tab; Monumenta: proxy, shard, a timer, total
 * players), for the {@code tablist} element and the {@code tab.*} game values. Read from vanilla's tab overlay, worked
 * out again only when the server sends new texts (the components are compared by identity). While the HUD editor is
 * open and the server sent nothing, made-up lines in Monumenta's shape stand in. 1.20.4 only.
 */
public final class TabList {
	private static Component lastHeader;
	private static Component lastFooter;
	private static boolean lastSample;
	private static List<FormattedCharSequence> headerLines = List.of();
	private static List<FormattedCharSequence> footerLines = List.of();
	private static TabInfo info = TabInfo.NONE;
	private static String headerText = "";
	private static String footerText = "";

	private TabList() {
	}

	static void register() {
		GameValues.register("tab.header", () -> {
			refresh();
			return headerText;
		});
		GameValues.register("tab.footer", () -> {
			refresh();
			return footerText;
		});
		GameValues.register("tab.players", TabList::players);
		GameValues.register("tab.total", () -> {
			int total = info().total();
			return total >= 0 ? total : players();
		});
		GameValues.register("tab.proxy", () -> info().proxy());
		GameValues.register("tab.shard", () -> info().shard());
		GameValues.register("tab.timerName", () -> info().timerName());
		GameValues.register("tab.timer", () -> info().timer());
	}

	/** Players listed in the tab list (on Monumenta: everyone on the proxy). */
	private static int players() {
		ClientPacketListener c = Minecraft.getInstance().getConnection();
		return c == null ? 0 : c.getListedOnlinePlayers().size();
	}

	/** The header's lines (styles kept), the server's padding lines dropped. */
	public static List<FormattedCharSequence> header() {
		refresh();
		return headerLines;
	}

	public static List<FormattedCharSequence> footer() {
		refresh();
		return footerLines;
	}

	public static TabInfo info() {
		refresh();
		return info;
	}

	/** Works the lines and pieces out again when the server sent new texts (or the HUD editor opened/closed). */
	private static void refresh() {
		Minecraft mc = Minecraft.getInstance();
		Component header = null;
		Component footer = null;
		if (mc.gui != null && mc.getConnection() != null) {
			PlayerTabOverlayAccessor tab = (PlayerTabOverlayAccessor) mc.gui.getTabList();
			header = tab.cakeui$header();
			footer = tab.cakeui$footer();
		}
		boolean sample = header == null && footer == null && HudEditor.editing();
		if (sample) {
			header = SAMPLE_HEADER;
			footer = SAMPLE_FOOTER;
		}
		if (header != lastHeader || footer != lastFooter || sample != lastSample) {
			lastHeader = header;
			lastFooter = footer;
			lastSample = sample;
			headerText = header == null ? "" : header.getString();
			footerText = footer == null ? "" : footer.getString();
			headerLines = lines(header);
			footerLines = lines(footer);
			info = TabInfo.parse(headerText, footerText);
		}
	}

	/** A text's lines with their styles, blank lines at the start and end dropped (as {@link TabInfo#lines}). */
	private static List<FormattedCharSequence> lines(Component c) {
		if (c == null) {
			return List.of();
		}
		List<FormattedCharSequence> out = new ArrayList<>(Minecraft.getInstance().font.split(c, 100000));
		List<String> plain = TabInfo.lines(c.getString());
		// drop the same padding TabInfo.lines drops: leading and trailing blank lines
		while (!out.isEmpty() && blank(out.get(0))) {
			out.remove(0);
		}
		while (!out.isEmpty() && blank(out.get(out.size() - 1))) {
			out.remove(out.size() - 1);
		}
		return out.isEmpty() && !plain.isEmpty() ? List.of(Component.literal(String.join(" ", plain)).getVisualOrderText()) : out;
	}

	private static boolean blank(FormattedCharSequence s) {
		StringBuilder b = new StringBuilder();
		s.accept((i, style, cp) -> {
			b.appendCodePoint(cp);
			return true;
		});
		return b.toString().isBlank();
	}

	private static final Component SAMPLE_HEADER = Component.literal("Connected to proxy: ").withStyle(net.minecraft.ChatFormatting.GRAY)
			.append(Component.literal("<proxy-1>").withStyle(net.minecraft.ChatFormatting.YELLOW))
			.append(Component.literal(" shard: ").withStyle(net.minecraft.ChatFormatting.GRAY))
			.append(Component.literal("<valley-1>").withStyle(net.minecraft.ChatFormatting.YELLOW));
	private static final Component SAMPLE_FOOTER = Component.literal("Made-up Timer").withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE)
			.append(Component.literal(": 2m 03s | Total players: 12").withStyle(net.minecraft.ChatFormatting.WHITE));
}
