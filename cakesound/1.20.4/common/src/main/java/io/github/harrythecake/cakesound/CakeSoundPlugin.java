package io.github.harrythecake.cakesound;

import io.github.harrythecake.cakeui.api.CakeUIApi;
import io.github.harrythecake.cakeui.api.CakeUIPlugin;
import io.github.harrythecake.cakeui.api.Movable;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * CakeSound's hook into CakeUI (optional; the {@code cakeui} entrypoint, so only CakeUI loads this class): the
 * now-playing panel is a movable in CakeUI's HUD editor, and layouts can show {@code cakesound.*} values.
 */
public final class CakeSoundPlugin implements CakeUIPlugin {
	@Override
	public void register(CakeUIApi api) {
		api.registerValue("cakesound.playing", () -> CakeSound.DIRECTOR.current() != null);
		api.registerValue("cakesound.title", () -> {
			Director.Playing p = CakeSound.DIRECTOR.current();
			return p == null ? "" : CakeSound.title(p.track());
		});
		api.registerValue("cakesound.paused", () -> CakeSound.DIRECTOR.paused());
		api.registerValue("cakesound.place", () -> CakeSound.DIRECTOR.place() == null ? "" : CakeSound.DIRECTOR.place());
		api.registerValue("cakesound.rule", () -> CakeSound.DIRECTOR.effectiveRule().toString());
		api.registerValue("cakesound.position", () -> {
			NowPlaying.Progress p = NowPlaying.progress();
			return p == null ? 0 : p.position() / 1000;
		});
		api.registerValue("cakesound.length", () -> {
			NowPlaying.Progress p = NowPlaying.progress();
			return p == null || p.length() < 0 ? 0 : p.length() / 1000;
		});
		api.registerValue("cakesound.progress", () -> {
			NowPlaying.Progress p = NowPlaying.progress();
			return p == null ? 0.0 : (double) p.share();
		});
		api.registerValue("cakesound.next", () -> {
			Component next = NowPlaying.nextText();
			return next == null ? "" : next.getString();
		});
		try {
			api.addMovables(CakeSound.MOD_ID, () -> CakeSound.settings().nowPlayingHud ? List.of(new PanelMovable()) : List.of());
		} catch (NoSuchMethodError e) {
			CakeSoundMod.LOG.info("CakeSound: CakeUI is older than 0.3.0; the now-playing panel is placed by its settings only");
		}
	}

	/** The now-playing panel in the editor: moved, and resized (keeps its shape). */
	static final class PanelMovable implements Movable {
		private final double startX = CakeSound.settings().panelX;
		private final double startY = CakeSound.settings().panelY;
		private final double startScale = CakeSound.settings().panelScale;

		@Override
		public String id() {
			return "nowplaying";
		}

		@Override
		public Component label() {
			return Component.translatable("cakesound.nowplaying");
		}

		@Override
		public double[] box(int screenWidth, int screenHeight) {
			int[] b = NowPlaying.panelBox(screenWidth, screenHeight);
			return new double[] {b[0], b[1], b[2], b[3]};
		}

		@Override
		public boolean resizable() {
			return true;
		}

		@Override
		public void place(double x, double y, double width, double height, int screenWidth, int screenHeight) {
			Settings s = CakeSound.settings();
			s.panelScale = Math.max(Settings.PANEL_SCALE_MIN, Math.min(Settings.PANEL_SCALE_MAX, width / NowPlaying.PANEL_WIDTH));
			double w = NowPlaying.PANEL_WIDTH * s.panelScale;
			double h = NowPlaying.PANEL_HEIGHT * s.panelScale;
			s.panelX = screenWidth > w ? Math.max(0, Math.min(1, x / (screenWidth - w))) : 0;
			s.panelY = screenHeight > h ? Math.max(0, Math.min(1, y / (screenHeight - h))) : 0;
		}

		@Override
		public void save() {
			CakeSound.saveSettings();
		}

		@Override
		public void cancel() {
			Settings s = CakeSound.settings();
			s.panelX = startX;
			s.panelY = startY;
			s.panelScale = startScale;
		}
	}
}
