package io.github.harrythecake.cakeprobe;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** {@code /cakeprobe} and Mod Menu: recording on/off, counts per kind, Start/Stop, Open folder (design Q14, Q17). */
public final class StatusScreen extends Screen {
	private final @Nullable Screen parent;

	public StatusScreen(@Nullable Screen parent) {
		super(Component.translatable("cakeprobe.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		Minecraft mc = Minecraft.getInstance();
		int y = Math.max(height / 2 + 30, 44 + 13 * 9);
		boolean inWorld = mc.level != null;
		Button rec = Button.builder(Component.translatable(CakeProbe.recording() ? "cakeprobe.screen.stop" : "cakeprobe.screen.start"), b -> {
			Component msg = CakeProbe.toggleRecording(mc);
			if (mc.player != null) {
				mc.player.sendSystemMessage(msg);
			}
			rebuildWidgets();
		}).bounds(width / 2 - 154, y, 150, 20).build();
		rec.active = inWorld;
		addRenderableWidget(rec);
		addRenderableWidget(Button.builder(Component.translatable("cakeprobe.screen.folder"), b -> CakeProbe.openFolder(mc))
				.bounds(width / 2 + 4, y, 150, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 - 75, y + 26, 150, 20).build());
	}

	List<Component> lines() {
		Minecraft mc = Minecraft.getInstance();
		List<Component> out = new ArrayList<>();
		out.add(Component.translatable("cakeprobe.screen.subtitle"));
		CaptureStore s = mc.level == null ? null : CakeProbe.store(mc);
		if (s == null) {
			out.add(Component.translatable("cakeprobe.screen.notinworld"));
			return out;
		}
		out.add(Component.translatable("cakeprobe.screen.server", s.serverKey()));
		out.add(Component.translatable("cakeprobe.screen.recording",
				Component.translatable(CakeProbe.recording() ? "cakeprobe.state.on" : "cakeprobe.state.off")));
		for (Kind k : Kind.values()) {
			out.add(Component.translatable("cakeprobe.screen.kind", Component.translatable("cakeprobe.kind." + k.id()),
					s.count(k), s.sightings(k)));
		}
		out.add(Component.translatable("cakeprobe.screen.converted", CakeProbe.converted()));
		return out;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredString(font, title, width / 2, 20, 0xFFFFFF);
		int y = 44;
		for (Component c : lines()) {
			for (FormattedCharSequence part : font.split(c, width - 40)) {
				g.drawCenteredString(font, part, width / 2, y, 0xDDDDDD);
				y += 11;
			}
			y += 1;
		}
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
