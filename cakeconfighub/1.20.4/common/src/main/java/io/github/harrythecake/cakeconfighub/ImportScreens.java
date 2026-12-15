package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.CakeWidgets.Tint;
import io.github.harrythecake.cakeconfighub.CakeWidgets.TintButton;
import io.github.harrythecake.cakeconfighub.shared.CrossMod;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SafeText;
import io.github.harrythecake.cakeconfighub.shared.SettingTree;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import io.github.harrythecake.cakeconfighub.shared.discovery.FirstImport;
import io.github.harrythecake.cakeconfighub.shared.discovery.InstanceName;
import io.github.harrythecake.cakeconfighub.shared.discovery.LauncherDiscovery;
import io.github.harrythecake.cakeconfighub.shared.discovery.OfflineSettings;
import io.github.harrythecake.cakeconfighub.shared.discovery.PreviousSessions;
import io.github.harrythecake.cakeconfighub.shared.discovery.Progress;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * First-profile import on 1.20.4 (M7): pick another game folder (the Profiles tab's "From another instance…"; M8 adds
 * the first-install offer and polishes the picker), review what it holds in the settings tree with tick boxes, name
 * the profile, make it, then optionally use it here (the join, with its backup). Looking for folders and reading one
 * run on a worker thread (a big pack on a cold disk takes a while: a progress line, Back cancels). Reads only: the
 * other folder is never written; names and values from it are shown as literals.
 */
final class ImportScreens {
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

	private ImportScreens() {
	}

	/** Runs {@code work} on its own daemon thread; the screen polls the result in {@code tick}. */
	private static <T> void background(String name, Supplier<T> work, java.util.function.Consumer<Object> done) {
		Thread t = new Thread(() -> {
			Object result;
			try {
				result = work.get();
			} catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
				CakeConfighub.LOGGER.warn("CakeConfighub import: {} failed", name, e);
				result = e;
			}
			done.accept(result);
		}, "CakeConfighub " + name);
		t.setDaemon(true);
		t.start();
	}

	/** What launcher a folder looks like (a hint: product names stay as they are). */
	static Component layout(LauncherDiscovery.Layout l) {
		return switch (l) {
			case VANILLA -> Component.literal("Minecraft Launcher");
			case PRISM -> Component.literal("Prism Launcher");
			case MULTIMC -> Component.literal("MultiMC");
			case CURSEFORGE -> Component.literal("CurseForge");
			case MODRINTH -> Component.literal("Modrinth App");
			case HMCL -> Component.literal("HMCL");
			case PCL2 -> Component.literal("PCL2");
			case ATLAUNCHER -> Component.literal("ATLauncher");
			case GDLAUNCHER -> Component.literal("GDLauncher");
			case ISOLATED -> Component.translatable("cakeconfighub.import.layout.isolated");
			case UNKNOWN -> Component.empty();
		};
	}

	/** "played 2 h ago", "played on 2026-12-12", "files changed 5 days ago", "no play found". */
	static Component when(PreviousSessions.Entry e) {
		if (e.evidence().isEmpty()) {
			return Component.translatable("cakeconfighub.import.when.none");
		}
		PreviousSessions.Evidence ev = e.evidence().get();
		if (ev.source() == PreviousSessions.Source.ARCHIVE_DAY) {
			return Component.translatable("cakeconfighub.import.when.day", DAY.format(ev.from()));
		}
		return Component.translatable(ev.session() ? "cakeconfighub.import.when.played" : "cakeconfighub.import.when.files",
				SharedSettings.ago(ev.from()));
	}

	/** The folder's name: this instance's label for the running one, else the launcher's name for it. */
	static String name(LauncherDiscovery.Candidate c) {
		return c.current() ? SharedSettings.label() : InstanceName.of(c.game().path());
	}

	// ---- the picker ----

	/**
	 * Opens the system's folder window on its own thread (the game keeps drawing; fullscreen is left while it is open, so
	 * it can't hide behind the game) and hands the chosen folder to {@code then} on the game thread (null = cancelled).
	 */
	static void pickFolder(Minecraft mc, Component title, String start, java.util.function.Consumer<java.nio.file.Path> then) {
		boolean wasFullscreen = mc.getWindow().isFullscreen();
		if (wasFullscreen) {
			mc.getWindow().toggleFullScreen();
		}
		Thread t = new Thread(() -> {
			String chosen = null;
			try {
				chosen = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_selectFolderDialog(title.getString(), start);
			} catch (Throwable e) {
				CakeConfighub.LOGGER.warn("CakeConfighub: the folder window failed", e);
			}
			String result = chosen;
			mc.execute(() -> {
				if (wasFullscreen && !mc.getWindow().isFullscreen()) {
					mc.getWindow().toggleFullScreen();
				}
				java.nio.file.Path p = null;
				if (result != null && !result.isBlank()) {
					try {
						p = java.nio.file.Path.of(result);
					} catch (RuntimeException e) {
						p = null;
					}
				}
				then.accept(p);
			});
		}, "CakeConfighub folder window");
		t.setDaemon(true);
		t.start();
	}

	/**
	 * Lists the game folders M1–M4 find, the one played last first (recommended when it is clear); Browse for another
	 * folder… looks in a folder the player picks instead (a launcher's folder, an instances folder or one game folder).
	 */
	static final class PickScreen extends Screen {
		private static final int ROW = 24;
		private final SharedSettingsScreen page;
		private final Screen back;
		private volatile Object result;
		private boolean asked;
		private PreviousSessions.Ranking ranking;
		private String failure;
		private int scroll;
		/** The folder Browse… looked in (null = the automatic search). */
		private java.nio.file.Path browsed;
		private boolean browsing;

		PickScreen(SharedSettingsScreen page) {
			this(page, page);
		}

		/** {@code back} = where Back goes (the page, or the Welcome screen). */
		PickScreen(SharedSettingsScreen page, Screen back) {
			super(Component.translatable("cakeconfighub.import.pick.title"));
			this.page = page;
			this.back = back;
		}

		/** For the self-test: the folders found (null while looking). */
		PreviousSessions.Ranking ranking() {
			return ranking;
		}

		/** For the self-test: what Browse… does once a folder is picked. */
		void browse(java.nio.file.Path folder) {
			browsed = folder;
			ranking = null;
			failure = null;
			result = null;
			scroll = 0;
			background("import browse", () -> PreviousSessions.rank(LauncherDiscovery.browse(folder)), r -> result = r);
			rebuildWidgets();
		}

		/** A picked folder's own name for a one-line note (the whole path is in the tooltip of each row found). */
		private static Component folderName(java.nio.file.Path p) {
			return Component.literal(SafeText.display(p.getFileName() == null ? p.toString() : p.getFileName().toString()));
		}

		/** For the self-test: the folder Browse… looked in, or null. */
		java.nio.file.Path browsed() {
			return browsed;
		}

		private int columnWidth() {
			return Math.min(420, width - 40);
		}

		private int listTop() {
			return 40 + font.split(Component.translatable("cakeconfighub.import.pick.intro"), columnWidth()).size() * 10 + 18;
		}

		private int visibleRows() {
			return Math.max(1, (height - 40 - listTop()) / ROW);
		}

		@Override
		protected void init() {
			if (!asked) {
				asked = true;
				background("import search", () -> PreviousSessions.rank(LauncherDiscovery.discover()), r -> result = r);
			}
			int cw = columnWidth(), cx = width / 2 - cw / 2;
			int bw = Math.min(200, (cw - 4) / 2);
			addRenderableWidget(TintButton.of(CommonComponents.GUI_BACK, b -> onClose(), Tint.NONE).at(width / 2 - 2 - bw, height - 28, bw, 20));
			TintButton browse = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.import.pick.browse"), b -> {
				browsing = true;
				rebuildWidgets();
				String start = (browsed != null ? browsed : java.nio.file.Path.of(System.getProperty("user.home"))).toAbsolutePath() + java.io.File.separator;
				pickFolder(minecraft, Component.translatable("cakeconfighub.import.pick.browse.title"), start, p -> {
					browsing = false;
					if (p != null) {
						browse(p);
					} else {
						rebuildWidgets();
					}
				});
			}, Tint.NONE).at(width / 2 + 2, height - 28, bw, 20).tip(Component.translatable("cakeconfighub.import.pick.browse.tip")));
			browse.active = !browsing && (ranking != null || failure != null);
			if (ranking == null) {
				return;
			}
			List<PreviousSessions.Entry> entries = ranking.entries();
			int rows = visibleRows();
			scroll = Math.max(0, Math.min(scroll, entries.size() - rows));
			PreviousSessions.Entry recommended = ranking.recommendation().orElse(null);
			for (int i = scroll; i < Math.min(entries.size(), scroll + rows); i++) {
				PreviousSessions.Entry e = entries.get(i);
				LauncherDiscovery.Candidate c = e.candidate();
				String name = name(c);
				MutableComponent label = Component.empty();
				if (e == recommended) {
					label.append(Component.literal("★ ").withStyle(ChatFormatting.GOLD));
				}
				label.append(Component.literal(CakeWidgets.clip(font, name, cw / 2)));
				if (c.current()) {
					label.append(Component.literal(" ").append(Component.translatable("cakeconfighub.import.pick.current")).withStyle(ChatFormatting.GRAY));
				}
				label.append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY)).append(when(e).copy().withStyle(ChatFormatting.GRAY));
				List<Component> tip = new ArrayList<>();
				Component lay = layout(c.layout());
				if (!lay.getString().isEmpty()) {
					tip.add(lay);
				}
				tip.add(Component.literal(c.game().path().toString()).withStyle(ChatFormatting.DARK_GRAY));
				if (!c.game().hasOptions()) {
					tip.add(Component.translatable("cakeconfighub.import.pick.never").withStyle(ChatFormatting.GRAY));
				}
				MutableComponent t = Component.empty();
				for (int k = 0; k < tip.size(); k++) {
					t.append(k == 0 ? Component.empty() : Component.literal("\n")).append(tip.get(k));
				}
				TintButton b = addRenderableWidget(TintButton.of(label, btn -> minecraft.setScreen(new ReviewScreen(page, this, c, name)),
						e == recommended ? Tint.GREEN : Tint.NONE).at(cx, listTop() + (i - scroll) * ROW, cw, 20).tip(t));
				b.active = c.game().hasOptions();
			}
		}

		@Override
		public void tick() {
			super.tick();
			Object r = result;
			if (r != null && ranking == null && failure == null) {
				if (r instanceof PreviousSessions.Ranking k) {
					ranking = k;
					List<PreviousSessions.Entry> usable = k.entries().stream().filter(e -> e.candidate().game().hasOptions()).toList();
					if (browsed != null && usable.size() == 1) {
						// the picked folder is one game folder: straight to its review (Back there comes here)
						LauncherDiscovery.Candidate c = usable.get(0).candidate();
						rebuildWidgets();
						minecraft.setScreen(new ReviewScreen(page, this, c, name(c)));
						return;
					}
				} else {
					failure = SafeText.display(String.valueOf(r));
				}
				rebuildWidgets();
			}
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			if (ranking != null) {
				int max = Math.max(0, ranking.entries().size() - visibleRows());
				int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
				if (next != scroll) {
					scroll = next;
					rebuildWidgets();
					return true;
				}
			}
			return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		}

		@Override
		public void onClose() {
			minecraft.setScreen(back);
		}

		@Override
		public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
			super.render(g, mouseX, mouseY, delta);
			g.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
			int y = 40;
			for (FormattedCharSequence l : font.split(Component.translatable("cakeconfighub.import.pick.intro"), columnWidth())) {
				g.drawCenteredString(font, l, width / 2, y, 0xC8C8C8);
				y += 10;
			}
			y += 4;
			Component note = null;
			int color = 0xA0A0A0;
			if (failure != null) {
				note = Component.translatable("cakeconfighub.import.pick.failed", failure);
				color = 0xFF8080;
			} else if (browsing) {
				note = Component.translatable("cakeconfighub.import.pick.browsing");
				color = 0xFFFF80;
			} else if (ranking == null) {
				note = Component.translatable("cakeconfighub.import.pick.looking");
				color = 0xFFFF80;
			} else if (ranking.entries().isEmpty()) {
				note = browsed != null ? Component.translatable("cakeconfighub.import.pick.browsedNone", folderName(browsed))
						: Component.translatable("cakeconfighub.import.pick.none");
			} else if (browsed != null) {
				note = Component.translatable("cakeconfighub.import.pick.browsed", ranking.entries().size(), folderName(browsed));
			} else if (ranking.decision() == PreviousSessions.Decision.INCOMPLETE) {
				note = Component.translatable("cakeconfighub.import.pick.incomplete");
			} else if (ranking.decision() != PreviousSessions.Decision.RECOMMENDED) {
				note = Component.translatable("cakeconfighub.import.pick.unsure");
			} else {
				note = Component.translatable("cakeconfighub.import.pick.recommended", ranking.entries().size());
			}
			g.drawCenteredString(font, CakeWidgets.clip(font, note.getString(), width - 20), width / 2, y, color);
			if (ranking != null) {
				int rows = visibleRows();
				CakeWidgets.scrollbar(g, width / 2 + columnWidth() / 2 + 4, listTop(), rows * ROW - 4, scroll, rows, ranking.entries().size());
			}
		}
	}

	// ---- the review ----

	/** One folder's settings in the tree, ticked = comes into the new profile; the name; Make profile. */
	static final class ReviewScreen extends Screen implements SettingTreeList.Host {
		private final SharedSettingsScreen page;
		private final Screen back;
		private final LauncherDiscovery.Candidate candidate;
		private final String source;
		private final Progress progress = new Progress();
		private volatile Object result;
		private boolean asked;
		private FirstImport.Preview preview;
		private String failure;
		private Map<String, FirstImport.Item> items = Map.of();
		private final Set<String> chosen = new LinkedHashSet<>();
		private final Set<String> openFolders = new HashSet<>();
		private SettingTree.Node root = SettingTree.build(List.of());
		private SettingTreeList tree;
		private String nameText = "";
		private Component message;
		private int messageColor = 0xA0A0A0;

		ReviewScreen(SharedSettingsScreen page, Screen back, LauncherDiscovery.Candidate candidate, String source) {
			super(Component.translatable("cakeconfighub.import.review.title"));
			this.page = page;
			this.back = back;
			this.candidate = candidate;
			this.source = source;
		}

		/** For the self-test. */
		FirstImport.Preview preview() {
			return preview;
		}

		Set<String> chosen() {
			return chosen;
		}

		SettingTreeList tree() {
			return tree;
		}

		Progress progress() {
			return progress;
		}

		void setName(String name) {
			nameText = name;
		}

		private int contentLeft() {
			return Math.max(8, (width - 560) / 2);
		}

		private int contentWidth() {
			return width - 2 * contentLeft();
		}

		@Override
		protected void init() {
			if (!asked) {
				asked = true;
				start();
			}
			int x = contentLeft(), w = contentWidth();
			if (preview == null || preview.count() == 0) {
				addRenderableWidget(TintButton.of(CommonComponents.GUI_BACK, b -> onClose(), Tint.NONE).at(width / 2 - 100, height - 28, 200, 20));
				return;
			}
			int y = 56;
			EditBox name = new EditBox(font, x + 110, y, Math.min(240, w - 320), 20, Component.translatable("cakeconfighub.import.review.name"));
			name.setMaxLength(64);
			name.setValue(nameText);
			name.setResponder(v -> nameText = v);
			addRenderableWidget(name);
			addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.ui.openAll"), b -> {
				SettingTree.folders(root).forEach(f -> openFolders.add(f.id));
				tree.refill();
			}, Tint.NONE).at(x + w - 202, y, 98, 20));
			addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.ui.closeAll"), b -> {
				openFolders.clear();
				tree.refill();
			}, Tint.NONE).at(x + w - 100, y, 98, 20));
			int top = y + 26, h = Math.max(24, height - 62 - top);
			if (tree == null) {
				tree = new SettingTreeList(minecraft, this, x, top, w, h);
			} else {
				tree.setRectangle(w, h, x, top);
				tree.refill();
			}
			tree.setRenderBackground(false);
			addRenderableWidget(tree);
			int by = height - 26;
			addRenderableWidget(TintButton.of(CommonComponents.GUI_BACK, b -> onClose(), Tint.NONE).at(x, by, 150, 20));
			TintButton make = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.import.review.make"), b -> make(), Tint.GREEN)
					.at(x + w - 200, by, 200, 20).tip(Component.translatable("cakeconfighub.import.review.make.tip")));
			make.active = !chosen.isEmpty();
		}

		/** This instance's ids and key categories here (render thread), then the read on the worker. */
		private void start() {
			Minecraft mc = Minecraft.getInstance();
			Set<String> here = new HashSet<>();
			for (LocalSettings side : SharedSettingsClient.sides(mc, false, null)) {
				side.list().forEach(l -> here.add(l.id()));
			}
			Map<String, String> categories = new HashMap<>();
			for (KeyMapping k : mc.options.keyMappings) {
				categories.put(k.getName(), k.getCategory());
			}
			background("import read", () -> {
				OfflineSettings.Read r = OfflineSettings.read(candidate.game().path(), progress);
				return progress.cancelled() ? null : FirstImport.preview(r, source, Set.copyOf(here), categories::get);
			}, r -> result = r == null ? "cancelled" : r);
		}

		@Override
		public void tick() {
			super.tick();
			Object r = result;
			if (r != null && preview == null && failure == null) {
				if (r instanceof FirstImport.Preview p) {
					ready(p);
				} else {
					failure = SafeText.display(String.valueOf(r));
				}
				rebuildWidgets();
			}
		}

		private void ready(FirstImport.Preview p) {
			preview = p;
			items = p.byId();
			// a value this version can't use (M9: e.g. a newer version's GUI scale) starts unticked
			items.values().stream().filter(i -> i.misfit() == null).forEach(i -> chosen.add(i.id()));
			List<SettingTree.Item> treeItems = new ArrayList<>();
			for (FirstImport.Item i : p.items()) {
				treeItems.add(new SettingTree.Item(i.id(), i.folders()));
			}
			// Minecraft first (key bindings, then options), then mods: as on the Shared settings page
			treeItems.sort(java.util.Comparator.comparingInt(i -> i.folders().isEmpty() ? 3
					: i.folders().get(0).equals(SettingTree.MINECRAFT) ? (i.folders().size() > 1 && i.folders().get(1).equals(SettingTree.KEYS) ? 0 : 1)
					: i.folders().get(0).equals(SettingTree.MODS) ? 2 : 3));
			root = SettingTree.build(treeItems);
			root.children.stream().filter(n -> !n.leaf).forEach(n -> openFolders.add(n.id));
			try {
				nameText = FirstImport.defaultName(source, SharedSettings.storage().list());
			} catch (ProfileException e) {
				nameText = FirstImport.defaultName(source, List.of());
			}
			CakeConfighub.LOGGER.info("CakeConfighub import: read {} setting(s) ({}), {} not in this instance", p.count(), FirstImport.counts(p),
					p.notHere());
		}

		void make() {
			String name = nameText.strip();
			FirstImport.Made made;
			try {
				made = SharedSettings.importInstance(preview, chosen, name);
			} catch (ProfileException | RuntimeException e) {
				message = Component.translatable("cakeconfighub.shared.problem", SafeText.display(String.valueOf(e.getMessage())));
				messageColor = 0xFF8080;
				return;
			}
			Component shown = Component.literal(io.github.harrythecake.cakeconfighub.shared.JoinOffer.display(made.name()));
			Component madeText = Component.translatable("cakeconfighub.import.made", shown, made.count());
			boolean joined = SharedSettings.enabled();
			Component question = joined
					? Component.translatable("cakeconfighub.import.use.textSwitch", shown,
							Component.literal(io.github.harrythecake.cakeconfighub.shared.JoinOffer.display(SharedSettings.state().profile)))
					: Component.translatable("cakeconfighub.import.use.text", shown);
			minecraft.setScreen(new ConfirmScreen(yes -> {
				if (yes) {
					SyncEngine.Result r = SharedSettingsClient.join(minecraft, made.name(), true);
					boolean ok = SharedSettings.enabled() && r.problems.isEmpty();
					Component c = Component.translatable(ok ? "cakeconfighub.shared.joined" : "cakeconfighub.shared.notJoined",
							r.profile == null ? "" : r.profile, r.summary());
					if (r.restartNeeded) {
						c = c.copy().append(" ").append(Component.translatable("cakeconfighub.shared.restartNeeded"));
					}
					page.afterImport(made.name(), c, ok, SharedSettings.enabled());
				} else {
					page.afterImport(made.name(), madeText, true, false);
				}
			}, madeText, question, Component.translatable("cakeconfighub.import.use.yes"), Component.translatable("cakeconfighub.ui.join.notNow")));
		}

		@Override
		public void onClose() {
			progress.cancel();
			minecraft.setScreen(back);
		}

		@Override
		public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
			super.render(g, mouseX, mouseY, delta);
			g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
			Component from = Component.translatable("cakeconfighub.import.review.from", Component.literal(SafeText.display(
					preview == null ? source : preview.by())));
			g.drawCenteredString(font, CakeWidgets.clip(font, from.getString(), width - 20), width / 2, 26, 0xA0A0A0);
			if (preview == null || preview.count() == 0) {
				renderWaiting(g);
				return;
			}
			int x = contentLeft(), w = contentWidth();
			Component warn = warnings();
			if (warn != null) {
				g.drawCenteredString(font, CakeWidgets.clip(font, warn.getString(), width - 20), width / 2, 40, 0xFFD060);
			}
			g.drawString(font, Component.translatable("cakeconfighub.import.review.name"), x, 62, 0xFFFFFF, false);
			CakeWidgets.panel(g, x, 82, w, height - 62 - 82);
			long notHere = chosen.stream().map(items::get).filter(i -> i != null && !i.here()).count();
			Component sum = Component.translatable("cakeconfighub.import.review.sum", chosen.size(), items.size(), notHere);
			g.drawCenteredString(font, CakeWidgets.clip(font, sum.getString(), width - 20), width / 2, height - 54, 0xFFFFFF);
			Component line = message != null ? message : Component.translatable("cakeconfighub.import.review.safe", Component.literal(source));
			g.drawCenteredString(font, CakeWidgets.clip(font, line.getString(), width - 20), width / 2, height - 42, message != null ? messageColor : 0x8A8A8A);
		}

		private void renderWaiting(GuiGraphics g) {
			Component text;
			int color = 0xFFFF80;
			if (failure != null) {
				text = Component.translatable("cakeconfighub.import.review.failed", failure);
				color = 0xFF8080;
			} else if (preview != null) {
				OfflineSettings.Problem p = preview.read().problem();
				text = p != OfflineSettings.Problem.NONE ? Component.translatable("cakeconfighub.import.problem." + p.name().toLowerCase(java.util.Locale.ROOT))
						: Component.translatable("cakeconfighub.import.review.nothing");
				color = 0xFF8080;
			} else if (progress.stage() == Progress.Stage.MODS && progress.total() > 0) {
				text = Component.translatable("cakeconfighub.import.review.readingMods", progress.done(), progress.total());
			} else if (progress.stage() == Progress.Stage.SETTINGS) {
				text = Component.translatable("cakeconfighub.import.review.readingSettings");
			} else {
				text = Component.translatable("cakeconfighub.import.review.reading");
			}
			int y = height / 2 - 10;
			for (FormattedCharSequence l : font.split(text, Math.min(400, width - 40))) {
				g.drawCenteredString(font, l, width / 2, y, color);
				y += 10;
			}
		}

		/** One line: another Minecraft version, bindings left out, mods or files that couldn't be read. */
		private Component warnings() {
			List<Component> parts = new ArrayList<>();
			OfflineSettings.Read r = preview.read();
			if (r.otherVersion(SharedConstants.getCurrentVersion().getDataVersion().getVersion())) {
				parts.add(Component.translatable("cakeconfighub.import.warn.version"));
			}
			if (r.problem() != OfflineSettings.Problem.NONE) {
				parts.add(Component.translatable("cakeconfighub.import.warn.modifiers"));
			}
			if (!r.skippedKeys().isEmpty()) {
				parts.add(Component.translatable("cakeconfighub.import.warn.keys", r.skippedKeys().size()));
			}
			if (r.mods() != null && r.mods().incomplete()) {
				parts.add(Component.translatable("cakeconfighub.import.warn.mods"));
			}
			if (!r.mapProblems().isEmpty()) {
				parts.add(Component.translatable("cakeconfighub.import.warn.files", r.mapProblems().size()));
			}
			long misfits = preview.items().stream().filter(i -> i.misfit() != null).count();
			if (misfits > 0) {
				parts.add(Component.translatable("cakeconfighub.import.warn.misfits", misfits));
			}
			if (parts.isEmpty()) {
				return null;
			}
			MutableComponent c = Component.empty();
			for (int i = 0; i < parts.size(); i++) {
				c.append(i == 0 ? Component.empty() : Component.literal(" · ")).append(parts.get(i));
			}
			return c;
		}

		// ---- the tree ----

		@Override
		public SettingTree.Node root() {
			return root;
		}

		@Override
		public boolean open(SettingTree.Node folder) {
			return openFolders.contains(folder.id);
		}

		@Override
		public void setOpen(SettingTree.Node folder, boolean open) {
			if (open) {
				openFolders.add(folder.id);
			} else {
				openFolders.remove(folder.id);
			}
		}

		@Override
		public boolean shown(SettingTree.Node n) {
			return true;
		}

		@Override
		public boolean checks() {
			return true;
		}

		@Override
		public boolean ticked(String id) {
			return chosen.contains(id);
		}

		@Override
		public void setTicked(List<String> ids, boolean ticked) {
			boolean had = !chosen.isEmpty();
			if (ticked) {
				chosen.addAll(ids);
			} else {
				ids.forEach(chosen::remove);
			}
			if (had != !chosen.isEmpty()) {
				rebuildWidgets();  // Make profile turns on or off
			}
		}

		@Override
		public boolean deviceColumn() {
			return false;
		}

		@Override
		public boolean deviceOnly(String id) {
			return false;
		}

		@Override
		public void setDeviceOnly(List<String> ids, boolean on) {
		}

		@Override
		public String checkTexts() {
			return "cakeconfighub.import.";
		}

		@Override
		public Component folderName(SettingTree.Node folder) {
			return SharedSettingsScreen.folderName(folder, preview == null ? Map.of() : preview.read().titles());
		}

		@Override
		public Component folderNote(SettingTree.Node folder, int travel, int total) {
			if (travel < 0) {
				return null;
			}
			List<String> path = folder.path();
			boolean mod = path.size() == 2 && path.get(0).equals(SettingTree.MODS) && !CrossMod.isCrossMod(path.get(1) + ":");
			if (mod && folder.leaves().stream().map(items::get).noneMatch(i -> i != null && i.here())) {
				return Component.translatable("cakeconfighub.import.folder.noteNotHere", travel, total);
			}
			return Component.translatable("cakeconfighub.import.folder.note", travel, total);
		}

		@Override
		public Component leafName(String id) {
			FirstImport.Item i = items.get(id);
			return i == null ? Component.literal(id) : SharedSettingsScreen.text(i.local().label());
		}

		@Override
		public Component leafValue(String id) {
			FirstImport.Item i = items.get(id);
			if (i == null) {
				return null;
			}
			Component v = Component.literal(SafeText.display(i.local().value().display()));
			if (i.misfit() != null) {
				return v.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.STRIKETHROUGH);
			}
			return i.here() ? v : v.copy().withStyle(ChatFormatting.GRAY);
		}

		@Override
		public List<Component> leafTooltip(String id) {
			FirstImport.Item i = items.get(id);
			if (i == null) {
				return List.of();
			}
			List<Component> tip = new ArrayList<>();
			tip.add(SharedSettingsScreen.text(i.local().label()));
			tip.add(Component.literal(id).withStyle(ChatFormatting.DARK_GRAY));
			tip.add(Component.translatable("cakeconfighub.import.row.value", SafeText.display(i.local().value().display())));
			if (i.misfit() != null) {
				tip.add(Component.translatable("cakeconfighub.import.row.misfit", SafeText.display(i.misfit())).withStyle(ChatFormatting.GOLD));
			}
			if (!i.here()) {
				tip.add(Component.translatable("cakeconfighub.import.row.notHere").withStyle(ChatFormatting.GRAY));
			}
			if (i.local().device()) {
				tip.add(Component.translatable("cakeconfighub.import.row.device").withStyle(ChatFormatting.GRAY));
			}
			return tip;
		}
	}

	/** For the self-test: a review of one folder, opened from the given page (no picker). */
	static ReviewScreen review(SharedSettingsScreen page, java.nio.file.Path game) {
		LauncherDiscovery.Candidate c = new LauncherDiscovery.Candidate(
				new io.github.harrythecake.cakeconfighub.shared.discovery.GameDirectory(game, true), LauncherDiscovery.Layout.UNKNOWN, false);
		return new ReviewScreen(page, page, c, InstanceName.of(game));
	}
}
