package io.github.harrythecake.cakesound;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * CakeSound's screen (design Q13): Tracks (every track, ▶ preview, add to a playlist, replacements), Playlists, Places
 * (the joined server's rules and the pin), and a few Settings. Vanilla widgets; the list is rows of text with buttons
 * on the right, rebuilt when it scrolls. Opens from {@code /cakesound}, Mod Menu and CakeConfighub.
 */
public final class CakeSoundScreen extends Screen {
	enum Tab {
		TRACKS, PLAYLISTS, PLACES, SETTINGS
	}

	private static final int ROW = 22;
	private static final int TOP = 76;

	/** One cell on the right of a row: its width and how to make the widget at (x, y). */
	private record Cell(int width, WidgetMaker maker) {
	}

	private interface WidgetMaker {
		AbstractWidget make(int x, int y, int width);
	}

	private record Row(Component text, List<Cell> cells) {
	}

	private final Screen parent;
	private static Tab tab = Tab.TRACKS;
	private static boolean showPlaceholders;
	/** The playlist the Tracks tab's + adds to. */
	private static String target;
	/** The playlist open on the Playlists tab, or null (the list of playlists). */
	private static String open;
	/** The music event whose replacement is being picked on the Tracks tab, or null. */
	private String picking;
	private String armedDelete;
	private String newName = "";
	private int scroll;
	private boolean settingsChanged;
	private List<Row> rows = List.of();
	/** The panel's size/place sliders on screen: the panel preview shows while one is pointed at or held. */
	private final List<AbstractWidget> panelSliders = new ArrayList<>();

	public CakeSoundScreen(Screen parent) {
		super(Component.translatable("cakesound.screen.title"));
		this.parent = parent;
	}

	// --- layout ---

	private int listWidth() {
		return Math.min(width - 20, 440);
	}

	private int left() {
		return (width - listWidth()) / 2;
	}

	private int visibleRows() {
		return Math.max(1, (height - 34 - TOP) / ROW);
	}

	@Override
	protected void init() {
		// the playlist + adds to: still there, else the first one
		if (target != null && CakeSound.playlists().get(target) == null) {
			target = null;
		}
		if (target == null && !CakeSound.playlists().names().isEmpty()) {
			target = CakeSound.playlists().names().get(0);
		}
		panelSliders.clear();
		rows = buildRows();
		scroll = Math.max(0, Math.min(scroll, rows.size() - visibleRows()));
		int x = left();
		int w = listWidth();

		// tabs + on/off
		int tabW = (w - 84) / 4;
		Tab[] tabs = Tab.values();
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			Button b = Button.builder(Component.translatable("cakesound.tab." + t.name().toLowerCase(java.util.Locale.ROOT)), p -> {
				tab = t;
				scroll = 0;
				picking = null;
				armedDelete = null;
				rebuildWidgets();
			}).bounds(x + i * (tabW + 2), 22, tabW, 20).build();
			b.active = tab != t;
			addRenderableWidget(b);
		}
		addRenderableWidget(Button.builder(Component.translatable(CakeSound.settings().enabled ? "cakesound.screen.enabled.on" : "cakesound.screen.enabled.off"), p -> {
			CakeSound.setEnabled(!CakeSound.settings().enabled);
			rebuildWidgets();
		}).bounds(x + w - 80, 22, 80, 20).build());

		// now-playing controls
		Director.Playing now = CakeSound.DIRECTOR.current();
		int cx = x + w - 22;
		if (CakeSound.DIRECTOR.handActive()) {
			addRenderableWidget(small("■", "cakesound.tip.stop", cx, 46, () -> CakeSound.DIRECTOR.stopHand()));
			cx -= 22;
		}
		addRenderableWidget(small("⏭", "cakesound.tip.next", cx, 46, () -> CakeSound.next(minecraft)));
		cx -= 22;
		addRenderableWidget(small(CakeSound.DIRECTOR.paused() ? "▶" : "⏸", "cakesound.tip.pause", cx, 46, () -> CakeSound.togglePause(minecraft)));

		// rows
		int y = TOP;
		for (int i = scroll; i < rows.size() && i < scroll + visibleRows(); i++) {
			int rx = x + w;
			List<Cell> cells = rows.get(i).cells();
			for (int c = cells.size() - 1; c >= 0; c--) {
				Cell cell = cells.get(c);
				rx -= cell.width();
				addRenderableWidget(cell.maker().make(rx, y, cell.width()));
				rx -= 2;
			}
			y += ROW;
		}

		bottomBar(x, w, height - 26);
	}

	private void bottomBar(int x, int w, int y) {
		int done = 80;
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, p -> onClose()).bounds(x + w - done, y, done, 20).build());
		int bx = x;
		switch (tab) {
			case TRACKS -> {
				List<String> names = CakeSound.playlists().names();
				Component folder = Component.translatable("cakesound.tracks.folder");
				Component holders = Component.translatable(showPlaceholders ? "cakesound.tracks.placeholders.on" : "cakesound.tracks.placeholders.off");
				int folderW = font.width(folder) + 12;
				int holdersW = font.width(holders) + 12;
				int addW = Math.max(60, x + w - done - 2 - bx - holdersW - 2 - 22 - folderW - 2);
				addRenderableWidget(Button.builder(target == null ? Component.translatable("cakesound.tracks.addto.none")
						: Component.translatable("cakesound.tracks.addto", target), p -> {
					if (!names.isEmpty()) {
						int at = names.indexOf(target);
						target = names.get((at + 1) % names.size());
						rebuildWidgets();
					}
				}).bounds(bx, y, addW, 20).build());
				bx += addW + 2;
				addRenderableWidget(Button.builder(holders, p -> {
					showPlaceholders = !showPlaceholders;
					rebuildWidgets();
				}).tooltip(Tooltip.create(Component.translatable("cakesound.tip.placeholders"))).bounds(bx, y, holdersW, 20).build());
				bx += holdersW + 2;
				addRenderableWidget(Button.builder(Component.translatable("cakesound.tracks.rescan"), p -> {
					CakeSound.rescanOwnTracks();
					rebuildWidgets();
				}).tooltip(Tooltip.create(Component.translatable("cakesound.tip.rescan"))).bounds(bx, y, 20, 20).build());
				bx += 22;
				addRenderableWidget(Button.builder(folder, p -> openMusicFolder()).bounds(bx, y, folderW, 20).build());
			}
			case PLAYLISTS -> {
				if (open == null) {
					EditBox box = new EditBox(font, bx, y, 140, 20, Component.translatable("cakesound.playlists.name"));
					box.setMaxLength(40);
					box.setValue(newName);
					box.setHint(Component.translatable("cakesound.playlists.name").withStyle(ChatFormatting.DARK_GRAY));
					box.setResponder(s -> newName = s);
					addRenderableWidget(box);
					addRenderableWidget(Button.builder(Component.translatable("cakesound.playlists.new"), p -> {
						Playlist made = CakeSound.playlists().create(newName);
						newName = "";
						target = made.name;
						CakeSound.savePlaylists();
						rebuildWidgets();
					}).bounds(bx + 142, y, 60, 20).build());
				} else {
					addRenderableWidget(Button.builder(Component.translatable("cakesound.playlists.back"), p -> {
						open = null;
						scroll = 0;
						rebuildWidgets();
					}).bounds(bx, y, 70, 20).build());
				}
			}
			case SETTINGS -> addRenderableWidget(Button.builder(Component.translatable("cakesound.settings.reload"), p -> {
				saveSettingsIfChanged();
				CakeSound.load();
				rebuildWidgets();
			}).bounds(bx, y, 120, 20).build());
			default -> {
			}
		}
	}

	// --- rows per tab ---

	private List<Row> buildRows() {
		return switch (tab) {
			case TRACKS -> trackRows();
			case PLAYLISTS -> open == null ? playlistRows() : openPlaylistRows();
			case PLACES -> placeRows();
			case SETTINGS -> settingRows();
		};
	}

	private List<Row> trackRows() {
		List<Row> out = new ArrayList<>();
		Catalog catalog = CakeSound.catalog();
		if (picking != null) {
			out.add(new Row(Component.translatable("cakesound.tracks.pick", CakeSound.title(picking)).withStyle(ChatFormatting.YELLOW),
					List.of(text(70, CommonComponents.GUI_CANCEL, null, () -> picking = null))));
		}
		for (Catalog.Entry e : catalog.tracks(showPlaceholders || picking != null)) {
			MutableComponent label = Component.literal(e.title());
			label.append(Component.literal("  " + kindText(e)).withStyle(ChatFormatting.DARK_GRAY));
			String replacement = e.local() ? null : CakeSound.replacements().get(e.id());
			if (replacement != null) {
				label.append(Component.literal("  → " + CakeSound.title(replacement)).withStyle(ChatFormatting.AQUA));
			}
			List<Cell> cells = new ArrayList<>();
			if (picking != null) {
				if (!e.id().equals(picking) && !e.placeholder()) {
					cells.add(text(50, Component.translatable("cakesound.tracks.use"), null, () -> {
						CakeSound.replacements().replace.put(picking, e.id());
						CakeSound.saveReplacements();
						picking = null;
					}));
				}
			} else {
				if (!e.placeholder()) {
					cells.add(icon("▶", "cakesound.tip.preview", () -> CakeSound.DIRECTOR.preview(e.id())));
					cells.add(icon("+", target == null ? "cakesound.tip.add.none" : "cakesound.tip.add", target != null, () -> {
						Playlist p = CakeSound.playlists().get(target);
						if (p != null) {
							p.tracks.add(e.id());
							CakeSound.savePlaylists();
						}
					}, target));
				}
				if (!e.local()) {
					cells.add(replacement == null ? icon("⇄", "cakesound.tip.replace", () -> picking = e.id())
							: icon("✖", "cakesound.tip.unreplace", () -> {
								CakeSound.replacements().replace.remove(e.id());
								CakeSound.saveReplacements();
							}));
				}
			}
			out.add(new Row(label, cells));
		}
		if (catalog.size() == 0) {
			out.add(new Row(Component.translatable("cakesound.tracks.empty").withStyle(ChatFormatting.GRAY), List.of()));
		}
		return out;
	}

	private static String kindText(Catalog.Entry e) {
		String key = e.local() ? "own" : e.placeholder() ? "placeholder" : e.kind() == Kind.EVENT ? "event" : "place";
		return Component.translatable("cakesound.kind." + key).getString();
	}

	private List<Row> playlistRows() {
		List<Row> out = new ArrayList<>();
		Places places = CakeSound.places();
		for (Playlist p : CakeSound.playlists().playlists) {
			MutableComponent label = Component.literal(p.name).append(Component.literal("  ")
					.append(Component.translatable("cakesound.playlists.count", p.tracks.size()))
					.append(Component.literal(" · ")).append(Component.translatable(modeKey(p))).withStyle(ChatFormatting.DARK_GRAY));
			List<Cell> cells = new ArrayList<>();
			cells.add(icon("▶", "cakesound.tip.playlist", !p.tracks.isEmpty(), () -> CakeSound.DIRECTOR.playPlaylist(p.name, -1), null));
			cells.add(text(50, Component.translatable("cakesound.playlists.open"), null, () -> {
				open = p.name;
				scroll = 0;
			}));
			if (places != null) {
				boolean pinned = p.name.equalsIgnoreCase(places.pin == null ? "" : places.pin);
				cells.add(text(50, Component.translatable(pinned ? "cakesound.playlists.unpin" : "cakesound.playlists.pin"),
						"cakesound.tip.pin", () -> {
							if (pinned) {
								CakeSound.unpin();
							} else {
								CakeSound.pin(p.name);
							}
						}));
			}
			boolean armed = p.name.equals(armedDelete);
			cells.add(text(50, Component.translatable(armed ? "cakesound.playlists.delete.sure" : "cakesound.playlists.delete"), null, () -> {
				if (armed) {
					CakeSound.playlists().playlists.remove(p);
					CakeSound.savePlaylists();
					armedDelete = null;
				} else {
					armedDelete = p.name;
				}
			}));
			out.add(new Row(label, cells));
		}
		if (out.isEmpty()) {
			out.add(new Row(Component.translatable("cakesound.playlists.empty").withStyle(ChatFormatting.GRAY), List.of()));
		}
		return out;
	}

	private List<Row> openPlaylistRows() {
		List<Row> out = new ArrayList<>();
		Playlist p = CakeSound.playlists().get(open);
		if (p == null) {
			open = null;
			return playlistRows();
		}
		out.add(new Row(Component.translatable("cakesound.playlists.editing", p.name).withStyle(ChatFormatting.YELLOW), List.of(
				text(90, Component.translatable(modeKey(p)), "cakesound.tip.mode", () -> {
					p.nextMode();
					CakeSound.savePlaylists();
				}),
				text(70, Component.translatable("cakesound.playlists.play"), "cakesound.tip.playlist", () -> CakeSound.DIRECTOR.playPlaylist(p.name, -1)))));
		Director.Playing playing = CakeSound.DIRECTOR.current();
		boolean thisPlays = playing != null && playing.source() == Director.Source.PLAYLIST && p.name.equalsIgnoreCase(playing.playlist());
		for (int i = 0; i < p.tracks.size(); i++) {
			int at = i;
			String track = p.tracks.get(i);
			List<Cell> cells = new ArrayList<>();
			cells.add(icon("▶", "cakesound.tip.playfrom", () -> CakeSound.DIRECTOR.playPlaylist(p.name, at)));
			cells.add(icon("▲", "cakesound.tip.up", at > 0, () -> move(p, at, -1), null));
			cells.add(icon("▼", "cakesound.tip.down", at < p.tracks.size() - 1, () -> move(p, at, 1), null));
			cells.add(icon("✖", "cakesound.tip.remove", () -> {
				p.tracks.remove(at);
				CakeSound.savePlaylists();
			}));
			boolean here = thisPlays && track.equals(playing.track());
			out.add(new Row(Component.literal((here ? "♪ " : (i + 1) + ". ") + CakeSound.title(track))
					.withStyle(here ? ChatFormatting.GREEN : ChatFormatting.WHITE), cells));
		}
		if (p.tracks.isEmpty()) {
			out.add(new Row(Component.translatable("cakesound.playlists.emptylist", p.name).withStyle(ChatFormatting.GRAY), List.of()));
		}
		return out;
	}

	private static String modeKey(Playlist p) {
		return p.repeatOne ? "cakesound.playlists.mode.one" : p.shuffle ? "cakesound.playlists.shuffle.on" : "cakesound.playlists.shuffle.off";
	}

	private static void move(Playlist p, int at, int by) {
		int to = at + by;
		if (to >= 0 && to < p.tracks.size()) {
			p.tracks.add(to, p.tracks.remove(at));
			CakeSound.savePlaylists();
		}
	}

	private List<Row> placeRows() {
		List<Row> out = new ArrayList<>();
		Places places = CakeSound.places();
		if (places == null) {
			out.add(new Row(Component.translatable("cakesound.screen.notinworld").withStyle(ChatFormatting.GRAY), List.of()));
			return out;
		}
		List<String> names = CakeSound.playlists().names();
		out.add(new Row(Component.translatable("cakesound.places.pin", places.pin == null
				? Component.translatable("cakesound.places.pin.none") : Component.literal(places.pin)), List.of(
				text(140, places.pin == null ? Component.translatable("cakesound.places.pin.none") : Component.literal(places.pin),
						"cakesound.tip.pincycle", () -> {
							String next = cycleName(names, places.pin);
							if (next == null) {
								CakeSound.unpin();
							} else {
								CakeSound.pin(next);
							}
						}))));
		List<String> list = new ArrayList<>();
		list.add(Places.EVERYWHERE_ELSE);
		list.addAll(places.seen);
		String here = CakeSound.DIRECTOR.place();
		for (String place : list) {
			MutableComponent label = CakeSound.placeName(place).copy();
			if (place.equals(here)) {
				label.append(Component.literal("  ").append(Component.translatable("cakesound.places.here")).withStyle(ChatFormatting.GREEN));
			}
			boolean own = Places.EVERYWHERE_ELSE.equals(place) || places.rules.containsKey(place);
			PlaceRule rule = places.rule(place);
			Component ruleText = own ? CakeSound.ruleName(rule)
					: Component.translatable("cakesound.places.inherit", CakeSound.ruleName(rule));
			out.add(new Row(label, List.of(text(Math.min(200, listWidth() / 2), ruleText, "cakesound.tip.rule", () -> {
				places.set(place, nextRule(rule, own, names, Places.EVERYWHERE_ELSE.equals(place)));
				CakeSound.savePlaces();
			}))));
		}
		return out;
	}

	/** Monumenta's → silence → each playlist → (a place: back to "like everywhere else") → Monumenta's. */
	private static PlaceRule nextRule(PlaceRule rule, boolean own, List<String> playlists, boolean otherwise) {
		if (!own) {
			return PlaceRule.MONUMENTA;
		}
		return switch (rule.mode) {
			case MONUMENTA -> PlaceRule.SILENCE;
			case SILENCE -> playlists.isEmpty() ? (otherwise ? PlaceRule.MONUMENTA : null) : PlaceRule.playlist(playlists.get(0));
			case PLAYLIST -> {
				String next = cycleName(playlists, rule.playlist);
				yield next != null ? PlaceRule.playlist(next) : otherwise ? PlaceRule.MONUMENTA : null;
			}
		};
	}

	/** The name after {@code current} in {@code names}; null after the last (or with none). */
	private static String cycleName(List<String> names, String current) {
		if (names.isEmpty()) {
			return null;
		}
		if (current == null) {
			return names.get(0);
		}
		for (int i = 0; i < names.size(); i++) {
			if (names.get(i).equalsIgnoreCase(current)) {
				return i + 1 < names.size() ? names.get(i + 1) : null;
			}
		}
		return names.get(0);
	}

	private List<Row> settingRows() {
		Settings s = CakeSound.settings();
		List<Row> out = new ArrayList<>();
		out.add(new Row(Component.translatable("cakesound.settings.volume.label"), List.of(new Cell(160, (x, y, w) -> new AbstractSliderButton(x, y, w, 20, Component.empty(), s.volume) {
			{
				updateMessage();
			}

			@Override
			protected void updateMessage() {
				setMessage(Component.translatable("cakesound.settings.volume", Math.round(value * 100)));
			}

			@Override
			protected void applyValue() {
				s.volume = value;
				settingsChanged = true;
			}
		}))));
		out.add(new Row(Component.translatable("cakesound.settings.gap.label"), List.of(text(160, gapText(s.gapSeconds), "cakesound.tip.gap", () -> {
			s.gapSeconds = Settings.nextGap(s.gapSeconds);
			settingsChanged = true;
		}))));
		out.add(toggle("cakesound.settings.toast", () -> s.nowPlayingToast, v -> s.nowPlayingToast = v));
		out.add(toggle("cakesound.settings.hud", () -> s.nowPlayingHud, v -> s.nowPlayingHud = v));
		if (s.nowPlayingHud) {
			out.add(slider("cakesound.settings.panel.size", (s.panelScale - Settings.PANEL_SCALE_MIN) / (Settings.PANEL_SCALE_MAX - Settings.PANEL_SCALE_MIN),
					v -> s.panelScale = Settings.PANEL_SCALE_MIN + v * (Settings.PANEL_SCALE_MAX - Settings.PANEL_SCALE_MIN),
					() -> Component.translatable("cakesound.settings.panel.size.value", Math.round(s.panelScale * 100))));
			out.add(slider("cakesound.settings.panel.x", s.panelX, v -> s.panelX = v,
					() -> Component.translatable("cakesound.settings.panel.percent", Math.round(s.panelX * 100))));
			out.add(slider("cakesound.settings.panel.y", s.panelY, v -> s.panelY = v,
					() -> Component.translatable("cakesound.settings.panel.percent", Math.round(s.panelY * 100))));
		}
		out.add(toggle("cakesound.settings.interrupts", () -> s.eventInterrupts, v -> s.eventInterrupts = v));
		out.add(toggle("cakesound.settings.vanilla", () -> s.vanillaMusicWhenIdle, v -> s.vanillaMusicWhenIdle = v));
		out.add(new Row(Component.translatable("cakesound.settings.file").withStyle(ChatFormatting.GRAY), List.of()));
		return out;
	}

	/** A row with a 0–1 slider; its text from {@code message} after every change. */
	private Row slider(String key, double start, java.util.function.DoubleConsumer set, Supplier<Component> message) {
		return new Row(Component.translatable(key), List.of(new Cell(160, (x, y, w) -> track(new AbstractSliderButton(x, y, w, 20, Component.empty(), start) {
			{
				updateMessage();
			}

			@Override
			protected void updateMessage() {
				setMessage(message.get());
			}

			@Override
			protected void applyValue() {
				set.accept(value);
				settingsChanged = true;
			}
		}))));
	}

	private AbstractWidget track(AbstractWidget slider) {
		panelSliders.add(slider);
		return slider;
	}

	private static Component gapText(int gap) {
		if (gap == 0) {
			return Component.translatable("cakesound.settings.gap.seamless");
		}
		if (gap == Settings.LIKE_MONUMENTA) {
			return Component.translatable("cakesound.settings.gap.monumenta");
		}
		return gap % 60 == 0 ? Component.translatable("cakesound.settings.gap.minutes", gap / 60)
				: Component.translatable("cakesound.settings.gap.seconds", gap);
	}

	private Row toggle(String key, Supplier<Boolean> get, java.util.function.Consumer<Boolean> set) {
		boolean on = get.get();
		return new Row(Component.translatable(key), List.of(text(60, on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF, null, () -> {
			set.accept(!on);
			settingsChanged = true;
		})));
	}

	// --- cells ---

	private Cell icon(String symbol, String tip, Runnable action) {
		return icon(symbol, tip, true, action, null);
	}

	private Cell icon(String symbol, String tip, boolean active, Runnable action, Object tipArg) {
		return new Cell(20, (x, y, w) -> {
			Button b = Button.builder(Component.literal(symbol), p -> {
				action.run();
				rebuildWidgets();
			}).bounds(x, y, w, 20).tooltip(Tooltip.create(tipArg == null ? Component.translatable(tip)
					: Component.translatable(tip, tipArg))).build();
			b.active = active;
			return b;
		});
	}

	private Cell text(int w, Component label, String tip, Runnable action) {
		return new Cell(w, (x, y, cw) -> {
			Button.Builder b = Button.builder(label, p -> {
				action.run();
				rebuildWidgets();
			}).bounds(x, y, cw, 20);
			if (tip != null) {
				b.tooltip(Tooltip.create(Component.translatable(tip)));
			}
			return b.build();
		});
	}

	private Button small(String symbol, String tip, int x, int y, Runnable action) {
		return Button.builder(Component.literal(symbol), p -> {
			action.run();
			rebuildWidgets();
		}).bounds(x, y, 20, 20).tooltip(Tooltip.create(Component.translatable(tip))).build();
	}

	private void openMusicFolder() {
		try {
			Files.createDirectories(CakeSound.musicDir());
			Util.getPlatform().openFile(CakeSound.musicDir().toFile());
		} catch (Exception e) {
			CakeSoundMod.LOG.warn("CakeSound: could not open the music folder: {}", e.toString());
		}
	}

	// --- drawing and input ---

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		int x = left();
		int w = listWidth();
		g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);

		// now playing: title + time, the time bar, then the place
		Director.Playing now = CakeSound.DIRECTOR.current();
		int controls = CakeSound.DIRECTOR.handActive() ? 70 : 48;
		int textWidth = w - controls;
		NowPlaying.Progress progress = NowPlaying.progress();
		String time = progress == null ? "" : progress.text();
		int timeWidth = time.isEmpty() ? 0 : font.width(time) + 6;
		Component line = now == null ? Component.translatable("cakesound.screen.nothing").withStyle(ChatFormatting.GRAY)
				: Component.literal("♪ " + CakeSound.title(now.track()));
		NowPlaying.drawScrolling(g, font, line, x, 47, textWidth - timeWidth - 2, 0xFFFFFF, NowPlaying.Clip.NONE);
		if (!time.isEmpty()) {
			g.drawString(font, time, x + textWidth - font.width(time) - 2, 47, 0xC0C0C0);
		}
		NowPlaying.drawBar(g, font, x, 58, textWidth - 2, 2, progress);
		Places places = CakeSound.places();
		if (places != null && CakeSound.DIRECTOR.place() != null) {
			Component where = Component.translatable("cakesound.screen.here", CakeSound.placeName(CakeSound.DIRECTOR.place()),
					CakeSound.ruleName(CakeSound.DIRECTOR.effectiveRule()));
			Component next = NowPlaying.nextText();
			if (next != null) {
				where = where.copy().append(Component.literal(" · ")).append(next);
			}
			drawClipped(g, where, x, 63, textWidth, 0xA0A0A0);
		}

		// rows
		int y = TOP;
		for (int i = scroll; i < rows.size() && i < scroll + visibleRows(); i++) {
			Row row = rows.get(i);
			int cellsWidth = 0;
			for (Cell c : row.cells()) {
				cellsWidth += c.width() + 2;
			}
			if (i % 2 == 0) {
				g.fill(x - 2, y - 1, x + w + 2, y + 21, 0x18FFFFFF);
			}
			drawClipped(g, row.text(), x + 2, y + 6, w - cellsWidth - 6, 0xFFFFFF);
			y += ROW;
		}
		if (tab == Tab.SETTINGS && CakeSound.settings().nowPlayingHud && panelSliders.stream().anyMatch(b -> b.isHovered() || b.isFocused())) {
			NowPlaying.renderPanel(g, minecraft, width, height, true); // where it will be
		}
		if (rows.size() > visibleRows()) {
			int barH = Math.max(10, visibleRows() * ROW * visibleRows() / rows.size());
			int track = visibleRows() * ROW - barH;
			int by = TOP + track * scroll / Math.max(1, rows.size() - visibleRows());
			g.fill(x + w + 4, by, x + w + 6, by + barH, 0x80FFFFFF);
		}
	}

	private void drawClipped(GuiGraphics g, Component text, int x, int y, int maxWidth, int color) {
		if (font.width(text) <= maxWidth) {
			g.drawString(font, text, x, y, color);
		} else {
			String cut = font.plainSubstrByWidth(text.getString(), Math.max(0, maxWidth - font.width("…"))) + "…";
			g.drawString(font, cut, x, y, color);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int max = Math.max(0, rows.size() - visibleRows());
		int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY) * 3));
		if (next != scroll) {
			scroll = next;
			rebuildWidgets();
		}
		return true;
	}

	@Override
	public void tick() {
		// the now-playing line and its buttons follow the music while the screen is open
		Director.Playing now = CakeSound.DIRECTOR.current();
		String key = (now == null ? "" : now.track() + now.source()) + CakeSound.DIRECTOR.paused() + CakeSound.DIRECTOR.place();
		if (!key.equals(lastState)) {
			boolean first = lastState == null;
			lastState = key;
			if (!first) {
				rebuildWidgets();
			}
		}
	}

	private String lastState;

	private void saveSettingsIfChanged() {
		if (settingsChanged) {
			settingsChanged = false;
			CakeSound.saveSettings();
		}
	}

	@Override
	public void removed() {
		saveSettingsIfChanged();
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	/** For the self-test. */
	static void showTab(Tab t) {
		tab = t;
		open = null;
	}

	/** For the self-test: the Playlists tab with this playlist open. */
	static void showPlaylist(String name) {
		tab = Tab.PLAYLISTS;
		open = name;
	}

	int rowCount() {
		return rows.size();
	}

	@Override
	public boolean isPauseScreen() {
		return false; // the music keeps going (a pause would also pause every channel)
	}
}
