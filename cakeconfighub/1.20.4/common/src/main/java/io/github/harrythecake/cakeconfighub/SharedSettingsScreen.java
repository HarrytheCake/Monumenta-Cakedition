package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeconfighub.CakeWidgets.Icon;
import io.github.harrythecake.cakeconfighub.CakeWidgets.IconButton;
import io.github.harrythecake.cakeconfighub.CakeWidgets.LinkButton;
import io.github.harrythecake.cakeconfighub.CakeWidgets.PageTab;
import io.github.harrythecake.cakeconfighub.CakeWidgets.PageTabButton;
import io.github.harrythecake.cakeconfighub.CakeWidgets.PageTabs;
import io.github.harrythecake.cakeconfighub.CakeWidgets.Tint;
import io.github.harrythecake.cakeconfighub.CakeWidgets.TintButton;
import io.github.harrythecake.cakeconfighub.cloud.Api;
import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.cloud.CloudConfig;
import io.github.harrythecake.cakeconfighub.cloud.CloudService;
import io.github.harrythecake.cakeconfighub.shared.Backups;
import io.github.harrythecake.cakeconfighub.shared.CrossMod;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.InstanceState;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SafeText;
import io.github.harrythecake.cakeconfighub.shared.SettingTree;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.SharedText;
import io.github.harrythecake.cakeconfighub.shared.Storage;
import io.github.harrythecake.cakeconfighub.shared.Storages;
import io.github.harrythecake.cakeconfighub.shared.SyncEngine;
import io.github.harrythecake.cakeconfighub.shared.Value;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The Shared settings page (ADR 0018; UI redesign 2026-12-09). Tabs on top: <b>Settings</b> (joined: a status line
 * with Pull now, a search with Open all / Close all, and the settings tree, where a ticked box travels with the profile
 * and an unticked one stays in this instance (a pin); folders tick or untick everything inside; the This PC column
 * shows once the profile is used on a second PC or CakeCloud is on), <b>Join</b> in its place while sharing is off here
 * (the PC's profiles with the favorite picked, "Use “X”'s settings here", "Put my settings into “X”", "New profile…"),
 * <b>Profiles</b> (storage, Cake folder, this instance's name, new/rename/duplicate/delete/export/import, the favorite,
 * the profile's three groups), <b>Cloud</b> (ADR 0025; gone when the pack switched the cloud off: signed out = server
 * address, Sign in with Minecraft, a pairing code for self-hosted servers; signed in = Sync now, the profiles with
 * their ticks and Replace, Web page, Sign out, Delete account…), <b>Backups</b> (Restore) and <b>Sync log</b>; the
 * last two are greyed until the instance first joined. While signed in, the Settings tab's footer has "Cloud: Sync
 * now". Buttons other mods add through {@code CakeConfighubApi.addSharedSettingsAction} sit in the footer. Nothing is
 * written and nothing goes to a server without a press.
 */
public final class SharedSettingsScreen extends Screen implements SettingTreeList.Host {
	enum Tab { SETTINGS, PROFILES, CLOUD, BACKUPS, LOG }

	private static final int ROW = 22;
	private static final int TOP = 52;
	private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
	private static boolean picking;
	private final Screen parent;
	Tab tab = Tab.SETTINGS;
	private int scroll;
	private Component message;
	private int messageColor = 0xA0A0A0;
	private String search = "";
	/** The profile picked on the Join tab / the Profiles tab ("" = none). */
	private String picked;
	private String nameText = "";
	private List<SharedSettings.Row> rows;
	private List<String> profiles = List.of();
	private Profile profile;
	private String storageProblem;
	private List<Backups.Backup> backups = List.of();
	private List<String> logLines = List.of();
	private boolean loaded;
	/** The favorite profile (stored, else the most recently changed; null = none) and the one stored on this PC. */
	private String favorite;
	private String favoriteStored;
	/** Opened by the join offer: pick the favorite once the profiles are read. */
	private boolean pickFavorite;

	// the settings tree (joined)
	private SettingTree.Node root = SettingTree.build(List.of());
	private final Map<String, SharedSettings.Row> byId = new HashMap<>();
	private final Map<String, String> modTitles = new HashMap<>();
	private final Map<String, String> modFiles = new HashMap<>();
	private final Set<String> openFolders = new HashSet<>();
	private boolean openedTop;
	/** Setting ids matching the search (null = no search). */
	private Set<String> matches;
	private SharedSettings.Marks marks = SharedSettings.Marks.OFF;
	private SettingTreeList tree;

	// the Join tab
	private boolean newMode;
	private final Map<String, String> profileInfo = new HashMap<>();
	private TintButton useButton;
	private Button putButton;

	// the Cloud tab (ADR 0025): what was typed survives a rebuild; presses run in the background (Cloud.run)
	private String cloudServerText;
	private String cloudCodeText = "";
	private String cloudKeyText = "";
	/** Signed out: the self-hosted ways (Minecraft sign-in, pairing code) instead of account keys. */
	private boolean cloudShowCode;
	/** Local profiles that came from a share link (shown as such in the list). */
	private java.util.Set<String> cloudSharedNames = java.util.Set.of();
	private CloudConfig cloudConfig;
	private CloudService.Overview cloudOverview;
	private TintButton cloudSyncButton;
	private TintButton cloudPairButton;
	private TintButton cloudSignInButton;
	private boolean cloudWasBusy;
	private static final int CLOUD_SHARE_W = 60;

	public SharedSettingsScreen(Screen parent) {
		super(Component.translatable("cakeconfighub.shared.title"));
		this.parent = parent;
	}

	/** The page on its Join tab (sharing off here), with the favorite picked. */
	public static SharedSettingsScreen forJoining(Screen parent) {
		SharedSettingsScreen s = new SharedSettingsScreen(parent);
		s.pickFavorite = true;
		return s;
	}

	static Component text(String keyOrText) {
		return Component.translatableWithFallback(keyOrText, keyOrText);
	}

	// ---- data ----

	/** Reads the storage, the profile and the current tab's data again. */
	private void refresh() {
		InstanceState s = SharedSettings.state();
		storageProblem = null;
		profile = null;
		try {
			Storage st = SharedSettings.storage();
			profiles = st.list();
			if (s.enabled) {
				profile = st.read(s.profile);
			}
		} catch (ProfileException e) {
			profiles = List.of();
			storageProblem = e.getMessage();
		}
		favoriteStored = SharedSettings.device().favorite();
		favorite = storageProblem == null ? SharedSettings.favorite(profiles) : null;
		if (pickFavorite && favorite != null && !s.enabled) {
			picked = favorite;
		}
		pickFavorite = false;
		if (picked == null || (!picked.isEmpty() && profiles.stream().noneMatch(p -> p.equalsIgnoreCase(picked)))) {
			picked = s.enabled && !s.profile.isBlank() ? s.profile : favorite != null ? favorite : profiles.isEmpty() ? "" : profiles.get(0);
		}
		rows = null;
		if (tab == Tab.SETTINGS && s.enabled) {
			List<? extends LocalSettings> sides = SharedSettingsClient.sides(minecraft, false, null);
			SharedSettings.followFolders(sides);
			rows = SharedSettings.rows(sides);
			marks = SharedSettings.marks();
			buildTree();
		} else if (tab == Tab.SETTINGS) {
			readProfileInfo();
		} else if (tab == Tab.BACKUPS) {
			backups = SharedSettings.backups().list();
		} else if (tab == Tab.LOG) {
			logLines = SharedSettings.logTail(300);
		} else if (tab == Tab.CLOUD && Cloud.enabled()) {
			// local files only (client.json, sync-state.json, the shared folder's names): no network
			cloudConfig = Cloud.service().config();
			cloudOverview = Cloud.service().overview();
			java.util.Set<String> shared = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
			shared.addAll(Cloud.service().sharedCopies().keySet());
			cloudSharedNames = shared;
		}
	}

	/** "changed 2 days ago, 140 settings" per profile, for the Join tab's list. */
	private void readProfileInfo() {
		profileInfo.clear();
		if (storageProblem != null) {
			return;
		}
		try {
			Storage st = SharedSettings.storage();
			String dev = st.deviceId();
			for (String p : profiles) {
				try {
					Profile pr = st.read(p);
					Profile.Entry newest = pr.newest(dev);
					int n = pr.settings.size();
					profileInfo.put(p, newest == null || newest.changed() == null
							? Component.translatable("cakeconfighub.ui.join.infoNew").getString()
							: Component.translatable("cakeconfighub.ui.join.info", SharedSettings.ago(newest.changed()), n).getString());
				} catch (ProfileException | RuntimeException e) {
					profileInfo.put(p, Component.translatable("cakeconfighub.shared.problem", SafeText.display(String.valueOf(e.getMessage()))).getString());
				}
			}
		} catch (ProfileException e) {
			// no info
		}
	}

	/** The tree from the rows: Minecraft first, then Mods, each in the order the settings came. */
	private void buildTree() {
		byId.clear();
		modTitles.clear();
		modFiles.clear();
		for (MapSettings.Spec sp : SharedSettings.specs()) {
			if (sp.modId() != null && sp.map() != null) {
				modTitles.putIfAbsent(sp.modId(), sp.map().title);
				if (sp.map().file != null) {
					modFiles.putIfAbsent(sp.modId(), Path.of(sp.map().file).getFileName().toString());
				}
			}
		}
		List<SettingTree.Item> items = new ArrayList<>();
		for (SharedSettings.Row r : rows) {
			byId.put(r.local().id(), r);
			items.add(new SettingTree.Item(r.local().id(), r.folders()));
		}
		items.sort(Comparator.comparingInt(i -> topOrder(i.folders())));
		root = SettingTree.build(items);
		if (!openedTop) {
			openedTop = true;
			root.children.stream().filter(n -> !n.leaf).forEach(n -> openFolders.add(n.id));
		}
		matches = search.isBlank() ? null : matching(search);
	}

	/** Minecraft's key bindings first (as in the game's own menus), then its options, then Mods, then the rest. */
	private static int topOrder(List<String> folders) {
		if (folders.isEmpty()) {
			return 3;
		}
		if (folders.get(0).equals(SettingTree.MINECRAFT)) {
			return folders.size() > 1 && folders.get(1).equals(SettingTree.KEYS) ? 0 : 1;
		}
		return folders.get(0).equals(SettingTree.MODS) ? 2 : 3;
	}

	/** The settings whose name or id matches, or whose folders' names do. */
	private Set<String> matching(String query) {
		String q = query.toLowerCase(Locale.ROOT).trim();
		Set<String> out = new HashSet<>();
		walkMatch(root, q, false, out);
		return out;
	}

	private void walkMatch(SettingTree.Node n, String q, boolean folderMatched, Set<String> out) {
		for (SettingTree.Node c : n.children) {
			if (c.leaf) {
				if (folderMatched || c.id.toLowerCase(Locale.ROOT).contains(q) || leafName(c.id).getString().toLowerCase(Locale.ROOT).contains(q)) {
					out.add(c.id);
				}
			} else {
				walkMatch(c, q, folderMatched || folderName(c).getString().toLowerCase(Locale.ROOT).contains(q), out);
			}
		}
	}

	// ---- the tree (SettingTreeList.Host) ----

	@Override
	public SettingTree.Node root() {
		return root;
	}

	@Override
	public boolean open(SettingTree.Node folder) {
		return matches != null || openFolders.contains(folder.id);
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
		if (matches == null) {
			return true;
		}
		return n.leaf ? matches.contains(n.id) : n.leaves().stream().anyMatch(matches::contains);
	}

	@Override
	public boolean checks() {
		return true;
	}

	@Override
	public boolean ticked(String id) {
		return marks.ticked(id);
	}

	@Override
	public void setTicked(List<String> ids, boolean ticked) {
		SharedSettings.setPinned(ids, !ticked);
		marksChanged();
	}

	@Override
	public boolean deviceColumn() {
		return marks.showThisPc();
	}

	@Override
	public boolean deviceOnly(String id) {
		SharedSettings.Row r = byId.get(id);
		return marks.deviceOnly(id, r != null && r.local().device());
	}

	@Override
	public void setDeviceOnly(List<String> ids, boolean on) {
		Map<String, Boolean> change = new LinkedHashMap<>();
		for (String id : ids) {
			SharedSettings.Row r = byId.get(id);
			change.put(id, r != null && on == r.local().device() ? null : on);
		}
		try {
			SharedSettings.setDeviceOnly(change);
		} catch (ProfileException e) {
			problem(e);
		}
		marksChanged();
	}

	/** Reads the boxes and This PC marks again; the rows change only when the This PC column appeared or went. */
	private void marksChanged() {
		boolean column = marks.showThisPc();
		marks = SharedSettings.marks();
		message = null;
		if (column != marks.showThisPc() && tree != null) {
			tree.refill();
		}
	}

	@Override
	public Component folderName(SettingTree.Node folder) {
		return folderName(folder, modTitles);
	}

	/** A folder's name in the tree: Minecraft, its vanilla folders, Mods, a mod's map title ({@code modTitles}), a section. */
	static Component folderName(SettingTree.Node folder, Map<String, String> modTitles) {
		List<String> path = folder.path();
		String seg = folder.name;
		if (path.size() == 1) {
			return seg.equals(SettingTree.MINECRAFT) ? Component.literal("Minecraft")
					: seg.equals(SettingTree.MODS) ? Component.translatable("cakeconfighub.ui.tree.mods") : text(seg);
		}
		if (path.size() == 2 && path.get(0).equals(SettingTree.MINECRAFT)) {
			return switch (seg) {
				case SettingTree.KEYS, SettingTree.VIDEO, SettingTree.CONTROLS, SettingTree.CHAT, SettingTree.SOUND, SettingTree.SKIN,
						SettingTree.INTERFACE -> Component.translatable("cakeconfighub.ui.tree." + seg);
				default -> text(seg);
			};
		}
		if (path.size() == 2 && path.get(0).equals(SettingTree.MODS)) {
			if (CrossMod.isCrossMod(seg + ":")) {
				// a cross-mod namespace (recipeviewer): the same folder whichever member mod leads here
				return Component.translatable("cakeconfighub.ui.tree.crossmod." + seg);
			}
			String t = modTitles.get(seg);
			return t == null ? Component.literal(SafeText.display(seg)) : text(t);
		}
		return text(seg);
	}

	@Override
	public Component folderNote(SettingTree.Node folder, int travel, int total) {
		if (greyed(folder)) {
			return Component.translatable("cakeconfighub.ui.folder.groupOff");
		}
		List<String> path = folder.path();
		if (path.size() < 2 || travel < 0) {
			return null;
		}
		String file = path.size() == 2 ? path.get(0).equals(SettingTree.MINECRAFT) ? "options.txt" : modFiles.get(path.get(1)) : null;
		return file == null ? Component.translatable("cakeconfighub.ui.folder.noteNoFile", travel, total)
				: Component.translatable("cakeconfighub.ui.folder.note", file, travel, total);
	}

	@Override
	public boolean greyed(SettingTree.Node n) {
		if (profile == null) {
			return false;
		}
		Group g;
		if (n.leaf) {
			SharedSettings.Row r = byId.get(n.id);
			g = r == null ? null : r.local().group();
		} else {
			g = SettingTree.groupOf(n.path());
		}
		return g != null && !profile.group(g);
	}

	@Override
	public Component leafName(String id) {
		SharedSettings.Row r = byId.get(id);
		return r == null ? Component.literal(id) : text(r.local().label());
	}

	@Override
	public Component leafValue(String id) {
		SharedSettings.Row r = byId.get(id);
		if (r == null) {
			return null;
		}
		boolean differs = r.entry() != null && !r.entry().value().same(r.local().value());
		Component v = Component.literal(show(r.local().value()));
		return differs ? v.copy().append(" ≠").withStyle(ChatFormatting.GOLD) : v;
	}

	@Override
	public List<Component> leafTooltip(String id) {
		SharedSettings.Row r = byId.get(id);
		if (r == null) {
			return List.of();
		}
		List<Component> tip = new ArrayList<>();
		tip.add(text(r.local().label()));
		tip.add(Component.literal(r.local().id()).withStyle(ChatFormatting.DARK_GRAY));
		tip.add(Component.translatable("cakeconfighub.shared.row.here", show(r.local().value())));
		if (r.entry() == null) {
			tip.add(Component.translatable("cakeconfighub.shared.row.noProfile").withStyle(ChatFormatting.GRAY));
		} else {
			tip.add(Component.translatable("cakeconfighub.shared.row.profile", show(r.entry().value()),
					r.entry().by() == null ? "?" : SafeText.display(SafeText.clip(r.entry().by(), SafeText.SHOWN_CHARS)),
					r.entry().changed() == null ? "?" : SharedSettings.ago(r.entry().changed())));
		}
		if (profile != null && !profile.group(r.local().group())) {
			tip.add(Component.translatable("cakeconfighub.shared.row.groupOff").withStyle(ChatFormatting.GRAY));
		}
		return tip;
	}

	// ---- layout ----

	private int contentLeft() {
		return Math.max(8, (width - 620) / 2);
	}

	private int contentWidth() {
		return width - 2 * contentLeft();
	}

	/** The old 310-wide column (Profiles, Backups). */
	private int left() {
		return width / 2 - 155;
	}

	private int listBottom() {
		return height - 46;
	}

	private int visibleRows() {
		return Math.max(1, (listBottom() - TOP) / ROW);
	}

	private int listTop() {
		return 92;
	}

	private int treeBottom() {
		return height - 56;
	}

	private boolean neverJoined() {
		return SharedSettings.state().joinedAs.isEmpty() && !SharedSettings.enabled();
	}

	@Override
	protected void init() {
		if (!loaded) {
			loaded = true;
			refresh();
		}
		useButton = null;
		putButton = null;
		initTabs();
		int x = left();
		switch (tab) {
			case SETTINGS -> {
				if (SharedSettings.enabled()) {
					initOn();
				} else {
					initJoin();
				}
			}
			case PROFILES -> initProfiles(x);
			case CLOUD -> initCloud();
			case BACKUPS -> initBackups(x);
			case LOG -> {
				int lines = (listBottom() - TOP) / 10;
				scroll = Math.max(0, Math.min(scroll, Math.max(0, logLines.size() - lines)));
			}
		}
		initFooter();
		cloudWasBusy = Cloud.enabled() && Cloud.busy();
	}

	/** The page's tabs: Cloud only while the pack hasn't switched the cloud off. */
	private static Tab[] tabs() {
		return Cloud.enabled() ? Tab.values() : java.util.Arrays.stream(Tab.values()).filter(t -> t != Tab.CLOUD).toArray(Tab[]::new);
	}

	private void initTabs() {
		boolean on = SharedSettings.enabled();
		PageTabs manager = new PageTabs(id -> {
			tab = (Tab) id;
			scroll = 0;
			message = null;
			refresh();
			rebuildWidgets();
		});
		Tab[] tabs = tabs();
		if (tab == Tab.CLOUD && !Cloud.enabled()) {
			tab = Tab.SETTINGS;
		}
		int tw = Math.min(100, (contentWidth() - 3 * 2) / tabs.length);
		int tx = width / 2 - (tabs.length * tw + (tabs.length - 1) * 2) / 2;
		manager.quiet = true;
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			Component name = t == Tab.SETTINGS && !on ? Component.translatable("cakeconfighub.ui.tab.join")
					: t == Tab.CLOUD ? Component.translatable("cakeconfighub.ui.tab.cloud")
					: Component.translatable("cakeconfighub.shared.tab." + t.name().toLowerCase(Locale.ROOT));
			PageTab pt = new PageTab(name, t);
			PageTabButton b = new PageTabButton(manager, pt, tw, 24);
			b.setX(tx + i * (tw + 2));
			b.setY(20);
			b.active = !((t == Tab.BACKUPS || t == Tab.LOG) && neverJoined());
			if (!b.active) {
				b.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.ui.tab.notYet")));
			}
			addRenderableWidget(b);
			if (t == tab) {
				manager.setCurrentTab(pt, false);
			}
		}
		manager.quiet = false;
	}

	private void initFooter() {
		int x = contentLeft(), w = contentWidth();
		int y = height - 26;
		boolean on = SharedSettings.enabled();
		int leftEnd;
		if (on) {
			addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.ui.turnOff"), b -> turnOff(), Tint.RED)
					.at(x, y, 150, 20).tip(Component.translatable("cakeconfighub.shared.leave.tip")));
			leftEnd = x + 154;
		} else {
			boolean offerOn = SharedSettings.state().joinOffer;
			LinkButton link = new LinkButton(x + 2, y + 6, Component.translatable(offerOn ? "cakeconfighub.ui.join.noOffer" : "cakeconfighub.ui.join.offerAgain"), b -> {
				SharedSettings.setJoinOffer(!SharedSettings.state().joinOffer);
				say(Component.translatable(SharedSettings.state().joinOffer ? "cakeconfighub.ui.join.offerOn" : "cakeconfighub.ui.join.offerOff"), 0xA0A0A0);
				rebuildWidgets();
			}, font);
			addRenderableWidget(link);
			leftEnd = x + 6 + link.getWidth();
		}
		int doneW = 200;
		cloudSyncButton = tab == Tab.CLOUD ? cloudSyncButton : null;
		addRenderableWidget(TintButton.of(on ? CommonComponents.GUI_DONE : Component.translatable("cakeconfighub.ui.join.notNow"), b -> onClose(), Tint.NONE)
				.at(x + w - doneW, y, doneW, 20));
		// "Cloud: Sync now" on the Settings tab while signed in (ADR 0025), then other mods' buttons, between the two
		if (tab == Tab.SETTINGS && Cloud.signedIn()) {
			int sw = Math.min(150, Math.max(60, x + w - doneW - 4 - leftEnd));
			TintButton b = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.ui.footerSync"),
					btn -> cloudPress(() -> Cloud.service().sync()), Tint.GREEN).at(x + w - doneW - 4 - sw, y, sw, 20)
					.tip(Component.translatable("cakeconfighub.cloud.ui.footerSync.tip")));
			b.active = !Cloud.busy();
			cloudSyncButton = b;
			doneW += sw + 4;
		}
		List<Storages.Action> actions = Storages.actions();
		if (!actions.isEmpty()) {
			int room = x + w - doneW - 4 - leftEnd;
			int aw = Math.min(120, (room - 4 * (actions.size() - 1)) / actions.size());
			int ax = x + w - doneW - 4 - actions.size() * (aw + 4) + 4;
			for (int i = 0; i < actions.size(); i++) {
				Storages.Action a = actions.get(i);
				addRenderableWidget(TintButton.of(text(a.label()), b -> runAction(a), Tint.NONE).at(ax + i * (aw + 4), y, aw, 20));
			}
		}
	}

	// ---- Settings (joined) ----

	private void initOn() {
		int x = contentLeft(), w = contentWidth();
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.shared.pull"), b -> {
			SyncEngine.Result r = SharedSettingsClient.pullNow(minecraft);
			refresh();
			say(result("cakeconfighub.shared.pulled", r), r.problems.isEmpty() ? 0x80FF80 : 0xFF8080);
			rebuildWidgets();
		}, Tint.NONE).at(x + w - 150, 52, 150, 20).tip(Component.translatable("cakeconfighub.shared.pull.tip")));
		EditBox box = new EditBox(font, x, 80, Math.min(200, w - 210), 20, Component.translatable("cakeconfighub.ui.search"));
		box.setHint(Component.translatable("cakeconfighub.ui.search").withStyle(ChatFormatting.DARK_GRAY));
		box.setValue(search);
		box.setResponder(v -> {
			if (!v.equals(search)) {
				search = v;
				matches = v.isBlank() ? null : matching(v);
				if (tree != null) {
					tree.setScrollAmount(0);
					tree.refill();
				}
			}
		});
		addRenderableWidget(box);
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.ui.openAll"), b -> {
			SettingTree.folders(root).forEach(f -> openFolders.add(f.id));
			tree.refill();
		}, Tint.NONE).at(x + w - 202, 80, 98, 20));
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.ui.closeAll"), b -> {
			openFolders.clear();
			tree.refill();
		}, Tint.NONE).at(x + w - 100, 80, 98, 20));
		int top = 106, h = Math.max(24, treeBottom() - top - 2);
		if (tree == null) {
			tree = new SettingTreeList(minecraft, this, x, top + 1, w, h);
		} else {
			tree.setRectangle(w, h, x, top + 1);
			tree.refill();
		}
		tree.setRenderBackground(false);
		addRenderableWidget(tree);
	}

	private void turnOff() {
		minecraft.setScreen(new ConfirmScreen(yes -> {
			if (yes) {
				SharedSettings.leave();
				say(Component.translatable("cakeconfighub.shared.left"), 0xA0A0A0);
				tab = Tab.SETTINGS;
				tree = null;
				picked = null;
			}
			refresh();
			minecraft.setScreen(this);
		}, Component.translatable("cakeconfighub.ui.turnOff.confirm"), Component.translatable("cakeconfighub.ui.turnOff.confirm2")));
	}

	// ---- Join (sharing off) ----

	private int joinWidth() {
		return Math.min(404, contentWidth());
	}

	private List<FormattedCharSequence> introLines() {
		Component intro = profiles.isEmpty() ? Component.translatable("cakeconfighub.ui.join.introNone")
				: Component.translatable("cakeconfighub.ui.join.intro", profiles.size());
		return font.split(intro, joinWidth());
	}

	private List<FormattedCharSequence> useNoteLines() {
		return font.split(Component.translatable("cakeconfighub.ui.join.useNote"), joinWidth());
	}

	/** Where the Join tab's parts sit: the list or name box, then the big button. */
	private int joinListTop() {
		return 66 + introLines().size() * 10 + 6;
	}

	private void initJoin() {
		int cw = joinWidth(), cx = width / 2 - cw / 2;
		boolean ok = storageProblem == null;
		boolean naming = newMode || profiles.isEmpty();
		int y = joinListTop();
		if (!ok) {
			y += 12;
		} else if (naming) {
			EditBox name = new EditBox(font, cx, y, cw, 20, Component.translatable("cakeconfighub.shared.name"));
			name.setHint(Component.translatable("cakeconfighub.shared.name").withStyle(ChatFormatting.DARK_GRAY));
			name.setMaxLength(64);
			if (nameText.isEmpty() && profiles.isEmpty()) {
				nameText = "Main";
			}
			name.setValue(nameText);
			name.setResponder(v -> {
				nameText = v;
				if (useButton != null) {
					useButton.setMessage(Component.translatable("cakeconfighub.ui.join.newPut", quoted(v.strip())));
					useButton.active = !v.isBlank();
				}
			});
			addRenderableWidget(name);
			setInitialFocus(name);
			y += 24 + 12;
		} else {
			int rowsFit = Math.max(1, Math.min(profiles.size(), (height - 46 - y - 20 - 6 - useNoteLines().size() * 10 - 8 - 20 - 8) / 20));
			ProfileList list = new ProfileList(cx, y, cw, rowsFit * 20 + 4);
			addRenderableWidget(list);
			y += rowsFit * 20 + 4 + 8;
		}
		Component big = naming ? Component.translatable("cakeconfighub.ui.join.newPut", quoted(nameText.strip()))
				: Component.translatable("cakeconfighub.ui.join.use", quoted(picked));
		useButton = addRenderableWidget(TintButton.of(big, b -> {
			if (naming) {
				join(nameText.strip(), false);
			} else {
				join(picked, true);
			}
		}, Tint.GREEN).at(cx, y, cw, 20));
		useButton.active = ok && (naming ? !nameText.isBlank() : !picked.isEmpty());
		useButton.setTooltip(Tooltip.create(Component.translatable(naming ? "cakeconfighub.ui.join.newHint" : "cakeconfighub.ui.join.useNote")));
		y += 24 + (naming ? 0 : useNoteLines().size() * 10 + 4);
		int half = (cw - 4) / 2;
		if (naming) {
			if (!profiles.isEmpty()) {
				addRenderableWidget(TintButton.of(CommonComponents.GUI_BACK, b -> {
					newMode = false;
					rebuildWidgets();
				}, Tint.NONE).at(cx, y, cw, 20));
			}
		} else {
			putButton = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.ui.join.put", quoted(picked)), b -> join(picked, false), Tint.NONE)
					.at(cx, y, half, 20).tip(Component.translatable("cakeconfighub.ui.join.putTip")));
			putButton.active = ok && !picked.isEmpty();
			addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.ui.join.new"), b -> {
				newMode = true;
				nameText = "";
				rebuildWidgets();
			}, Tint.NONE).at(cx + cw - half, y, half, 20)).active = ok;
		}
	}

	private static Component quoted(String name) {
		return Component.literal(JoinOffer.display(name));
	}

	private void pick(String p) {
		picked = p;
		if (useButton != null) {
			useButton.setMessage(Component.translatable("cakeconfighub.ui.join.use", quoted(p)));
			useButton.active = storageProblem == null;
		}
		if (putButton != null) {
			putButton.setMessage(Component.translatable("cakeconfighub.ui.join.put", quoted(p)));
			putButton.active = storageProblem == null;
		}
	}

	/** The PC's profiles on the Join tab (★ = the favorite); picking one changes the buttons below. */
	private final class ProfileList extends ObjectSelectionList<ProfileList.Entry> {
		ProfileList(int x, int y, int w, int h) {
			super(SharedSettingsScreen.this.minecraft, w, h, y, 20);
			setX(x);
			setRenderBackground(false);
			setRenderHeader(false, 0);
			for (String p : profiles) {
				Entry e = new Entry(p);
				addEntry(e);
				if (p.equals(picked)) {
					setSelected(e);
				}
			}
			if (getSelected() != null) {
				centerScrollOn(getSelected());
			}
		}

		@Override
		public int getRowWidth() {
			return width - 12;
		}

		@Override
		protected int getScrollbarPosition() {
			return getX() + width - 6;
		}

		@Override
		public void setSelected(Entry e) {
			super.setSelected(e);
			if (e != null && !e.name.equals(picked)) {
				pick(e.name);
			}
		}

		@Override
		public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
			CakeWidgets.panel(g, getX(), getY(), width, height);
			super.renderWidget(g, mouseX, mouseY, delta);
		}

		final class Entry extends ObjectSelectionList.Entry<Entry> {
			final String name;

			Entry(String name) {
				this.name = name;
			}

			@Override
			public Component getNarration() {
				Component n = Component.literal(JoinOffer.display(name));
				return name.equals(favorite) ? Component.translatable("cakeconfighub.ui.join.narrateFavorite", n) : n;
			}

			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int button) {
				setSelected(this);
				return true;
			}

			@Override
			public void render(GuiGraphics g, int index, int top, int rowLeft, int rowWidth, int rowHeight, int mouseX, int mouseY,
					boolean hovered, float delta) {
				boolean on = name.equals(picked);
				if (on) {
					g.fill(rowLeft - 1, top - 1, rowLeft + rowWidth + 1, top + rowHeight - 3, 0x30FFFFFF);
				} else if (hovered) {
					g.fill(rowLeft - 2, top - 2, rowLeft + rowWidth + 2, top + rowHeight - 2, 0x18FFFFFF);
				}
				String info = profileInfo.getOrDefault(name, "");
				int infoW = Math.min(rowWidth / 2, font.width(info));
				String n = CakeWidgets.clip(font, JoinOffer.display(name), rowWidth - infoW - 24);
				int y = top + (rowHeight - 4 - 8) / 2;
				g.drawString(font, n, rowLeft + 4, y, 0xFFFFFF);
				if (name.equals(favorite)) {
					g.drawString(font, "★", rowLeft + 4 + font.width(n) + 4, y, 0xFFAA00);
				}
				g.drawString(font, CakeWidgets.clip(font, info, infoW), rowLeft + rowWidth - 4 - infoW, y, 0xAAAAAA, false);
			}
		}
	}

	// ---- Profiles ----

	private void initProfiles(int x) {
		InstanceState s = SharedSettings.state();
		int t = TOP + 2;
		List<Storages.Kind> kinds = Storages.kinds();
		Storages.Kind current = kinds.stream().filter(k -> k.id().equals(s.storage)).findFirst().orElse(kinds.get(0));
		CycleButton<Storages.Kind> storage = addRenderableWidget(CycleButton.<Storages.Kind>builder(k -> text(k.label()))
				.withValues(kinds).withInitialValue(current)
				.create(x, t, 150, 20, Component.translatable("cakeconfighub.shared.storage"), (b, v) -> {
					s.storage = v.id();
					SharedSettings.saveState();
					picked = null;
					refresh();
					rebuildWidgets();
				}));
		storage.active = !s.enabled && kinds.size() > 1;
		if (s.enabled) {
			storage.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.storage.locked")));
		}
		boolean folder = Storages.FOLDER.equals(current.id());
		Button pick = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.folder.pick"), b -> pickFolder())
				.bounds(x + 156, t, 75, 20).build());
		pick.active = folder && !s.enabled && !picking;
		Button def = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.folder.default"), b -> {
			s.folder = "";
			SharedSettings.saveState();
			picked = null;
			refresh();
			rebuildWidgets();
		}).bounds(x + 235, t, 75, 20).build());
		def.active = folder && !s.enabled && !s.folder.isBlank();
		if (s.enabled) {
			pick.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.storage.locked")));
			def.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.storage.locked")));
		}
		EditBox label = new EditBox(font, x + 156, t + 36, 154, 20, Component.translatable("cakeconfighub.shared.label"));
		label.setMaxLength(48);
		label.setValue(s.label);
		// the hint (the instance folder's name) isn't clipped by the box itself: cut it to the box's inside
		label.setHint(Component.literal(CakeWidgets.clip(font, SharedSettings.label(), label.getInnerWidth())).withStyle(ChatFormatting.DARK_GRAY));
		label.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.label.tip")));
		label.setResponder(v -> {
			s.label = v.strip();
			SharedSettings.saveState();
		});
		addRenderableWidget(label);

		List<String> choices = new ArrayList<>(profiles);
		if (choices.isEmpty()) {
			choices.add("");
		}
		if (!choices.contains(picked)) {
			picked = choices.get(0);
		}
		addRenderableWidget(CycleButton.<String>builder(p -> p.isEmpty() ? Component.translatable("cakeconfighub.shared.profile.none") : profileName(p))
				.withValues(choices).withInitialValue(picked)
				.create(x, t + 64, 150, 20, Component.translatable("cakeconfighub.shared.profile.label"), (b, v) -> {
					picked = v;
					rebuildWidgets();
				}));
		EditBox name = new EditBox(font, x + 156, t + 64, 154, 20, Component.translatable("cakeconfighub.shared.name"));
		name.setHint(Component.translatable("cakeconfighub.shared.name").withStyle(ChatFormatting.DARK_GRAY));
		name.setMaxLength(64);
		name.setValue(nameText);
		name.setResponder(v -> nameText = v);
		name.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.profiles.hint")));
		addRenderableWidget(name);
		boolean ok = storageProblem == null;
		boolean has = !picked.isEmpty();
		addButton(x, t + 88, "cakeconfighub.shared.new", ok, () -> {
			SharedSettings.createProfile(nameText.strip());
			say(Component.translatable("cakeconfighub.shared.made", nameText.strip()), 0x80FF80);
			picked = nameText.strip();
			nameText = "";
		});
		addButton(x + 104, t + 88, "cakeconfighub.shared.rename", ok && has, () -> {
			SharedSettings.renameProfile(picked, nameText.strip());
			say(Component.translatable("cakeconfighub.shared.renamed", picked, nameText.strip()), 0x80FF80);
			picked = nameText.strip();
			nameText = "";
		});
		addButton(x + 208, t + 88, "cakeconfighub.shared.duplicate", ok && has, () -> {
			SharedSettings.duplicateProfile(picked, nameText.strip());
			say(Component.translatable("cakeconfighub.shared.duplicated", picked, nameText.strip()), 0x80FF80);
			picked = nameText.strip();
			nameText = "";
		});
		Button delete = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.delete"), b -> {
			String which = picked;
			minecraft.setScreen(new ConfirmScreen(yes -> {
				if (yes) {
					try {
						SharedSettings.deleteProfile(which);
						say(Component.translatable("cakeconfighub.shared.deleted", which), 0xA0A0A0);
						picked = null;
					} catch (ProfileException e) {
						problem(e);
					}
				}
				refresh();
				minecraft.setScreen(this);
			}, Component.translatable("cakeconfighub.shared.delete.confirm", which), Component.translatable("cakeconfighub.shared.delete.confirm2")));
		}).bounds(x, t + 112, 100, 20).build());
		delete.active = ok && has;
		Button export = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.export"), b -> exportProfile(picked))
				.bounds(x + 104, t + 112, 100, 20).build());
		export.active = ok && has && !picking;
		export.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.export.title")));
		Button imp = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.import"), b -> importProfile())
				.bounds(x + 208, t + 112, 100, 20).build());
		imp.active = ok && !picking;
		imp.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.profiles.hint")));
		// the favorite lives in this button (its line had no room beside From another instance…): "★ Favorite", greyed,
		// once the picked profile is the stored favorite; the tooltip says which profile is the favorite and why
		boolean isFavorite = has && favoriteStored != null && favoriteStored.equalsIgnoreCase(picked);
		Button fav = addRenderableWidget(Button.builder(Component.translatable(isFavorite ? "cakeconfighub.shared.favorite.is" : "cakeconfighub.shared.favorite.make"), b -> {
			String which = picked;
			try {
				SharedSettings.setFavorite(which);
				say(Component.translatable("cakeconfighub.shared.favorite.made", Component.literal(JoinOffer.display(which))), 0x80FF80);
			} catch (ProfileException e) {
				problem(e);
			}
			refresh();
			rebuildWidgets();
		}).bounds(x, t + 136, 100, 20).tooltip(Tooltip.create(Component.empty().append(favoriteLine().copy().withStyle(ChatFormatting.GOLD))
				.append("\n").append(Component.translatable("cakeconfighub.shared.favorite.tip")))).build());
		fav.active = ok && has && !isFavorite;
		// first-profile import (M7; M8 adds the first-install offer): pick another instance, review, make a profile
		Button fromInstance = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.import.button"),
				b -> minecraft.setScreen(new ImportScreens.PickScreen(this)))
				.bounds(x + 104, t + 136, 206, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.import.button.tip"))).build());
		fromInstance.active = ok;
		// the profile's groups (joined only): a group switched off keeps its folders on the Settings tab greyed
		if (s.enabled && profile != null) {
			Group[] groups = Group.values();
			for (int i = 0; i < groups.length; i++) {
				Group g = groups[i];
				CycleButton<Boolean> c = addRenderableWidget(CycleButton.onOffBuilder(profile.group(g))
						.create(x + i * 104, t + 176, 102, 20, Component.translatable("cakeconfighub.shared.group." + g.id()), (b, v) -> {
							try {
								SharedSettings.setGroup(g, v);
							} catch (ProfileException e) {
								problem(e);
							}
							refresh();
							rebuildWidgets();
						}));
				c.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.group.tip")));
			}
		}
	}

	/** A profile's name for the pickers: ★ before the favorite. */
	private Component profileName(String p) {
		Component n = Component.literal(JoinOffer.display(p));  // untrusted: from profile files
		return p.equals(favorite) ? Component.literal("★ ").withStyle(ChatFormatting.GOLD).append(n.copy().withStyle(ChatFormatting.WHITE)) : n;
	}

	/** The favorite line (the Make favorite button's tooltip on the Profiles tab): stored, the fallback, or none. */
	private Component favoriteLine() {
		if (favorite == null) {
			return Component.translatable("cakeconfighub.shared.favorite.none");
		}
		boolean stored = favoriteStored != null && favoriteStored.equalsIgnoreCase(favorite);
		return Component.translatable(stored ? "cakeconfighub.shared.favorite" : "cakeconfighub.shared.favorite.auto",
				Component.literal("★ " + JoinOffer.display(favorite)));
	}

	private interface Action {
		void run() throws IOException;
	}

	private void addButton(int x, int y, String key, boolean active, Action action) {
		Button b = addRenderableWidget(Button.builder(Component.translatable(key), btn -> {
			try {
				action.run();
			} catch (IOException e) {
				problem(e);
			}
			refresh();
			rebuildWidgets();
		}).bounds(x, y, 100, 20).build());
		b.active = active;
	}

	// ---- Cloud (ADR 0025) ----

	private int cloudWidth() {
		return Math.min(404, contentWidth());
	}

	private List<FormattedCharSequence> cloudHintLines() {
		int max = cloudOverview != null && cloudOverview.max() > 0 ? cloudOverview.max() : 3;
		return font.split(Component.translatable("cakeconfighub.cloud.screen.hint", max), cloudWidth());
	}

	/** Where the signed-out column's parts sit (init and render agree). */
	private int cloudServerY() {
		return 56 + cloudHintLines().size() * 10 + 6 + 11;
	}

	/** "Make a new account" (or, for self-hosted servers, "Sign in with Minecraft"). */
	private int cloudSignInY() {
		return cloudServerY() + 24 + 14;
	}

	/** The account key box (or the pairing code box), its label 11 above. */
	private int cloudKeyY() {
		return cloudSignInY() + 24 + 13;
	}

	/** For the cloud self-test: the Cloud tab lists this profile as "from a share link". */
	boolean cloudSharedRowShown(String name) {
		return tab == Tab.CLOUD && cloudOverview != null && cloudSharedNames.contains(name)
				&& cloudOverview.profiles().stream().anyMatch(p -> p.name().equalsIgnoreCase(name) && p.local() && !p.ticked());
	}

	/** Back from a key/share screen: re-read the local files (a shared copy may be a new profile now). */
	private void cloudBack() {
		refresh();
		minecraft.setScreen(this);
	}

	/** The signed-in list: rows between here and the button row. */
	private int cloudListTop() {
		return 92;
	}

	private int cloudListBottom() {
		return height - 56;
	}

	private int cloudVisibleRows() {
		return Math.max(1, (cloudListBottom() - cloudListTop() - 4) / ROW);
	}

	private void initCloud() {
		cloudSyncButton = null;
		cloudPairButton = null;
		cloudSignInButton = null;
		if (cloudConfig == null || cloudOverview == null) {
			refresh();
		}
		boolean free = !Cloud.busy();
		if (!cloudConfig.paired()) {
			int cw = cloudWidth(), cx = width / 2 - cw / 2;
			int y = cloudServerY();
			EditBox server = new EditBox(font, cx, y, cw - 78, 20, Component.translatable("cakeconfighub.cloud.screen.server"));
			server.setMaxLength(200);
			server.setValue(cloudServerText != null ? cloudServerText : cloudConfig.server == null ? "" : cloudConfig.server);
			server.setHint(Component.translatable("cakeconfighub.cloud.screen.server.hint").withStyle(ChatFormatting.DARK_GRAY));
			server.setResponder(v -> cloudServerText = v);
			addRenderableWidget(server);
			TintButton save = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.screen.server.save"), b -> {
				cloudAnswer(Cloud.service().setServer(server.getValue()));
				cloudServerText = null;
			}, Tint.NONE).at(cx + cw - 74, y, 74, 20));
			save.active = free;
			if (!Api.OFFICIAL_SERVER.isEmpty()) {
				LinkButton official = new LinkButton(0, y + 24, Component.translatable("cakeconfighub.cloud.ui.official"), b -> {
					cloudServerText = Api.OFFICIAL_SERVER;
					rebuildWidgets();
				}, font);
				official.setX(cx + cw - official.getWidth());
				addRenderableWidget(official);
			}
			boolean hasServer = Api.parseServer(cloudConfig.server) != null;
			Component noServer = hasServer ? null : Component.translatable("cakeconfighub.cloud.error.no_server");
			int ky = cloudKeyY();
			if (!cloudShowCode) {
				// account keys (author 2026-12-10): a new account, or the key from another PC (a key link sets the server too)
				cloudSignInButton = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.ui.create"),
						b -> cloudPress(() -> Cloud.service().createAccount()), Tint.GREEN).at(cx, cloudSignInY(), cw, 20)
						.tip(hasServer ? Component.translatable("cakeconfighub.cloud.ui.create.tip") : noServer));
				cloudSignInButton.active = free && hasServer;
				EditBox key = new EditBox(font, cx, ky, cw - 78, 20, Component.translatable("cakeconfighub.cloud.ui.keyLabel"));
				key.setMaxLength(300);
				key.setValue(cloudKeyText);
				key.setHint(Component.translatable("cakeconfighub.cloud.ui.keyHint").withStyle(ChatFormatting.DARK_GRAY));
				key.setResponder(v -> cloudKeyText = v);
				addRenderableWidget(key);
				cloudPairButton = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.ui.useKey"),
						b -> cloudPress(() -> Cloud.service().signInWithKey(key.getValue())), Tint.NONE).at(cx + cw - 74, ky, 74, 20)
						.tip(Component.translatable("cakeconfighub.cloud.ui.keyNote")));
				cloudPairButton.active = free;
			} else {
				// self-hosted servers: Sign in with Minecraft, or a pairing code
				cloudSignInButton = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.screen.signin"), b -> {
					if (Cloud.signIn(this::cloudAnswer)) {
						rebuildWidgets();
					}
				}, Tint.GREEN).at(cx, cloudSignInY(), cw, 20)
						.tip(hasServer ? Component.translatable("cakeconfighub.cloud.ui.signinNote") : noServer));
				cloudSignInButton.active = free && hasServer;
				EditBox code = new EditBox(font, cx, ky, cw - 78, 20, Component.translatable("cakeconfighub.cloud.screen.code"));
				code.setMaxLength(16);
				code.setValue(cloudCodeText);
				code.setHint(Component.translatable("cakeconfighub.cloud.screen.code").withStyle(ChatFormatting.DARK_GRAY));
				code.setResponder(v -> cloudCodeText = v);
				addRenderableWidget(code);
				cloudPairButton = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.screen.pair"),
						b -> cloudPress(() -> Cloud.service().pair(code.getValue())), Tint.NONE).at(cx + cw - 74, ky, 74, 20));
				cloudPairButton.active = free && hasServer;
			}
			int ly = ky + 28;
			addRenderableWidget(new LinkButton(cx, ly, Component.translatable("cakeconfighub.cloud.ui.sharedButton"),
					b -> minecraft.setScreen(new CloudScreens.SharedScreen(this::cloudBack)), font))
					.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("cakeconfighub.cloud.ui.sharedButton.tip")));
			LinkButton other = new LinkButton(0, ly, Component.translatable(cloudShowCode ? "cakeconfighub.cloud.ui.backToKey" : "cakeconfighub.cloud.ui.minecraft"), b -> {
				cloudShowCode = !cloudShowCode;
				rebuildWidgets();
			}, font);
			other.setX(cx + cw - other.getWidth());
			addRenderableWidget(other);
			return;
		}
		int x = contentLeft(), w = contentWidth();
		cloudSyncButton = addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.screen.sync"),
				b -> cloudPress(() -> Cloud.service().sync()), Tint.GREEN).at(x + w - 150, 52, 150, 20)
				.tip(Component.translatable("cakeconfighub.cloud.ui.sync.tip")));
		cloudSyncButton.active = free;
		List<CloudService.ProfileView> list = cloudOverview.profiles();
		int rows = cloudVisibleRows();
		scroll = Math.max(0, Math.min(scroll, list.size() - rows));
		for (int i = scroll; i < Math.min(list.size(), scroll + rows); i++) {
			CloudService.ProfileView p = list.get(i);
			int y = cloudListTop() + 2 + (i - scroll) * ROW;
			IconButton tick = new IconButton(Component.literal(p.name()), b -> {
				cloudAnswer(Cloud.service().setTick(p.name(), !p.ticked()));
			});
			tick.look(p.ticked(), p.ticked() ? Icon.TICK : null, p.ticked() ? Tint.GREEN : Tint.NONE, Component.literal(p.name()),
					Component.translatable(p.ticked() ? "cakeconfighub.cloud.screen.tick.on.tip" : "cakeconfighub.cloud.screen.tick.off.tip"));
			tick.setPosition(x + 4, y);
			tick.active = free && p.local();
			addRenderableWidget(tick);
			if (cloudWaiting(p) && cloudOverview.max() > 0) {
				Component label = p.replace() == 0 ? Component.translatable("cakeconfighub.cloud.screen.replace.none")
						: Component.translatable("cakeconfighub.cloud.screen.replace.slot", p.replace(),
						Component.literal(SafeText.display(SafeText.clip(cloudSlotName(p.replace()), 24))));
				TintButton replace = addRenderableWidget(TintButton.of(label, b -> {
					int next = p.replace() >= cloudOverview.max() ? 0 : p.replace() + 1;
					cloudAnswer(Cloud.service().setReplace(p.name(), next));
				}, Tint.NONE).at(x + w - 4 - 150, y, 150, 20).tip(Component.translatable("cakeconfighub.cloud.screen.replace.tip")));
				replace.active = free;
			} else if (p.local() && p.ticked() && p.slot() > 0) {
				// on the server: a read-only link for friends (author 2026-12-10)
				addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.ui.share"),
						b -> minecraft.setScreen(new CloudScreens.ShareScreen(p.name(), this::cloudBack)), Tint.AQUA)
						.at(x + w - 10 - CLOUD_SHARE_W, y, CLOUD_SHARE_W, 20).tip(Component.translatable("cakeconfighub.cloud.ui.share.tip"))).active = free;
			}
		}
		// the bottom row: Account key…, Shared profiles…, Web page, Sign out … Delete account…
		int by = height - 50;
		int bw = Math.min(120, (w - 4 * 4) / 5);
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.ui.keyButton"),
				b -> minecraft.setScreen(new CloudScreens.KeyScreen(this::cloudBack, null)), Tint.NONE).at(x, by, bw, 20)
				.tip(Component.translatable("cakeconfighub.cloud.ui.keyButton.tip")));
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.ui.sharedButton"),
				b -> minecraft.setScreen(new CloudScreens.SharedScreen(this::cloudBack)), Tint.NONE).at(x + (bw + 4), by, bw, 20)
				.tip(Component.translatable("cakeconfighub.cloud.ui.sharedButton.tip")));
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.screen.web"), b -> {
			if (Cloud.openWebPage(this::cloudAnswer)) {
				rebuildWidgets();
			}
		}, Tint.AQUA).at(x + 2 * (bw + 4), by, bw, 20).tip(Component.translatable("cakeconfighub.cloud.ui.web.tip"))).active = free;
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.screen.unpair"),
				b -> cloudPress(() -> Cloud.service().unpair()), Tint.NONE).at(x + 3 * (bw + 4), by, bw, 20)
				.tip(Component.translatable("cakeconfighub.cloud.ui.signout.tip"))).active = free;
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.cloud.screen.delete"), b -> cloudConfirmDelete(), Tint.RED)
				.at(x + w - bw, by, bw, 20).tip(Component.translatable("cakeconfighub.cloud.ui.delete.tip"))).active = free;
	}

	/** Ticked but no slot after the last press because every slot was taken. */
	private boolean cloudWaiting(CloudService.ProfileView p) {
		return p.ticked() && p.slot() == 0 && cloudOverview.noRoom().stream().anyMatch(n -> n.equalsIgnoreCase(p.name()));
	}

	/** The profile in that slot at the last press, or "?". */
	private String cloudSlotName(int slot) {
		return cloudOverview.profiles().stream().filter(v -> v.slot() == slot).map(CloudService.ProfileView::name).findFirst().orElse("?");
	}

	private void cloudConfirmDelete() {
		minecraft.setScreen(new ConfirmScreen(yes -> {
			minecraft.setScreen(this);
			if (yes) {
				cloudPress(() -> Cloud.service().deleteAccount());
			}
		}, Component.translatable("cakeconfighub.cloud.screen.delete.title"), Component.translatable("cakeconfighub.cloud.screen.delete.text")));
	}

	/** A press that calls the server: in the background, one at a time; the page greys its presses meanwhile. */
	private void cloudPress(java.util.function.Supplier<CloudService.Message> action) {
		if (Cloud.run(action, this::cloudAnswer)) {
			message = null;
			rebuildWidgets();
		} else {
			say(Component.translatable("cakeconfighub.cloud.working"), 0xFFFF80);
		}
	}

	/** A press's answer: shown on the page, the page re-read (a sync may have brought newer profiles). */
	private void cloudAnswer(CloudService.Message m) {
		if (m.ok() && (m.key().endsWith(".signin.done") || m.key().endsWith(".account.created"))) {
			cloudShowCode = false;
			cloudCodeText = "";
			cloudKeyText = "";
		}
		Component kept = CloudGlue.text(m);
		refresh();
		say(kept, m.ok() ? 0x80FF80 : 0xFF8080);
		if (minecraft != null && minecraft.screen == this) {
			// a new account's key, or the key a signing-out PC forgets: shown at once to copy (never in chat)
			if (m.copy() != null && (m.key().endsWith(".account.created") || m.key().endsWith(".unpair.done_key")
					|| m.key().endsWith(".unpair.local_key"))) {
				String fixed = m.key().endsWith(".account.created") ? null : m.copy();
				CloudScreens.KeyScreen ks = new CloudScreens.KeyScreen(this::cloudBack, fixed);
				ks.say(kept, m.ok() ? 0x80FF80 : 0xFFFF80);
				minecraft.setScreen(ks);
				return;
			}
			rebuildWidgets();
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (Cloud.enabled() && Cloud.busy() != cloudWasBusy) {
			cloudWasBusy = Cloud.busy();
			rebuildWidgets();
		}
	}

	// ---- Backups ----

	private void initBackups(int x) {
		scroll = Math.max(0, Math.min(scroll, backups.size() - visibleRows()));
		for (int i = scroll; i < Math.min(backups.size(), scroll + visibleRows()); i++) {
			Backups.Backup bk = backups.get(i);
			int y = TOP + (i - scroll) * ROW;
			addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.restore"), b -> {
				minecraft.setScreen(new ConfirmScreen(yes -> {
					if (yes) {
						try {
							boolean live = SharedSettingsClient.restore(minecraft, bk);
							say(Component.translatable("cakeconfighub.shared.restored", bk.files().size()).append(live ? Component.empty()
									: Component.literal(" ").append(Component.translatable("cakeconfighub.shared.restartNeeded"))), 0x80FF80);
							tree = null;
						} catch (IOException e) {
							problem(e);
						}
					}
					refresh();
					minecraft.setScreen(this);
				}, Component.translatable("cakeconfighub.shared.restore.confirm", WHEN.format(bk.made())),
						Component.translatable("cakeconfighub.shared.restore.confirm2")));
			}).bounds(x + 250, y, 60, 20).build());
		}
	}

	// ---- actions ----

	/**
	 * Back from the import review: the profile was made ({@code joined}: and is used here now); the page reads the
	 * storage again and says what happened, on the Settings tab after a join, else on the Profiles tab with it picked.
	 * The page may never have been shown (the Welcome screen makes it): then its first {@code init} reads the storage.
	 */
	void afterImport(String profileName, Component text, boolean ok, boolean joined) {
		tab = joined ? Tab.SETTINGS : Tab.PROFILES;
		picked = joined ? null : profileName;
		tree = null;
		openedTop = false;
		scroll = 0;
		say(text, ok ? 0x80FF80 : 0xFF8080);
		if (minecraft == null) {
			// never shown yet (the Welcome screen's page): its first init reads everything
			Minecraft.getInstance().setScreen(this);
			return;
		}
		refresh();
		minecraft.setScreen(this);
	}

	private void join(String name, boolean use) {
		if (!use) {
			String why = Storage.nameProblem(name);
			if (why != null && profiles.stream().noneMatch(p -> p.equalsIgnoreCase(name))) {
				say(Component.translatable("cakeconfighub.shared.problem", why), 0xFF8080);
				return;
			}
		}
		SyncEngine.Result r = SharedSettingsClient.join(minecraft, name, use);
		say(result(SharedSettings.enabled() ? "cakeconfighub.shared.joined" : "cakeconfighub.shared.notJoined", r),
				r.problems.isEmpty() ? 0x80FF80 : 0xFF8080);
		picked = null;
		newMode = false;
		tree = null;
		openedTop = false;
		refresh();
		rebuildWidgets();
	}

	private static Component result(String key, SyncEngine.Result r) {
		Component c = Component.translatable(key, r.profile == null ? "" : r.profile, r.summary());
		if (r.restartNeeded) {
			c = c.copy().append(" ").append(Component.translatable("cakeconfighub.shared.restartNeeded"));
		}
		return c;
	}

	private void runAction(Storages.Action a) {
		try {
			a.run().run();
		} catch (RuntimeException e) {
			say(Component.translatable("cakeconfighub.shared.problem", a.modId() + ": " + e), 0xFF8080);
		}
		Component kept = message;
		int keptColor = messageColor;
		refresh();
		rebuildWidgets();
		message = kept;
		messageColor = keptColor;
	}

	private void pickFolder() {
		String start = SharedSettings.cakeFolder().root().toAbsolutePath().toString();
		pickPath(() -> TinyFileDialogs.tinyfd_selectFolderDialog(Component.translatable("cakeconfighub.shared.folder.title").getString(), start), p -> {
			SharedSettings.state().folder = p;
			SharedSettings.saveState();
			SharedSettings.log(SharedText.tr("cakeconfighub.log.folderPicked", p));
			picked = null;
		});
	}

	private void exportProfile(String name) {
		String start = Path.of(System.getProperty("user.home"), name + ".json5").toString();
		pickPath(() -> TinyFileDialogs.tinyfd_saveFileDialog(Component.translatable("cakeconfighub.shared.export.title").getString(), start, null, null), p -> {
			try {
				SharedSettings.exportProfile(name, Path.of(p));
				say(Component.translatable("cakeconfighub.shared.exported", name, p), 0x80FF80);
			} catch (IOException e) {
				problem(e);
			}
		});
	}

	private void importProfile() {
		String start = System.getProperty("user.home") + java.io.File.separator;
		pickPath(() -> TinyFileDialogs.tinyfd_openFileDialog(Component.translatable("cakeconfighub.shared.import.title").getString(), start, null, null, false), p -> {
			try {
				String made = SharedSettings.importProfile(Path.of(p));
				say(Component.translatable("cakeconfighub.shared.imported", made), 0x80FF80);
				picked = made;
			} catch (IOException e) {
				problem(e);
			}
		});
	}

	/**
	 * Opens a system file window on its own thread (the game keeps drawing) and hands the chosen path to {@code then}
	 * on the game thread. Fullscreen is left while it is open, so the window can't hide behind the game.
	 */
	private void pickPath(java.util.function.Supplier<String> dialog, Consumer<String> then) {
		if (picking) {
			return;
		}
		picking = true;
		Minecraft mc = minecraft;
		boolean wasFullscreen = mc.getWindow().isFullscreen();
		if (wasFullscreen) {
			mc.getWindow().toggleFullScreen();
		}
		say(Component.translatable("cakeconfighub.shared.picking"), 0xFFFF80);
		rebuildWidgets();
		Thread t = new Thread(() -> {
			String chosen = null;
			try {
				chosen = dialog.get();
			} catch (Throwable e) {
				SharedSettings.log(SharedText.tr("cakeconfighub.log.fileWindow", e));
			}
			String result = chosen;
			mc.execute(() -> {
				picking = false;
				if (wasFullscreen && !mc.getWindow().isFullscreen()) {
					mc.getWindow().toggleFullScreen();
				}
				message = null;
				if (result != null && !result.isBlank()) {
					then.accept(result);
				}
				refresh();
				if (mc.screen == this) {
					rebuildWidgets();
				}
			});
		}, "CakeConfighub file window");
		t.setDaemon(true);
		t.start();
	}

	private void say(Component c, int color) {
		message = c;
		messageColor = color;
	}

	private void problem(IOException e) {
		say(Component.translatable("cakeconfighub.shared.problem", e.getMessage() == null ? e.toString() : e.getMessage()), 0xFF8080);
	}

	// ---- drawing ----

	/** A value for the list: key bindings by the key's own name ("Shift + G"), the rest as stored. */
	static String show(Value v) {
		if (v == null) {
			return "-";
		}
		if (v.type() == Value.Type.KEY) {
			Value.Key k = v.asKey();
			StringBuilder sb = new StringBuilder();
			for (String m : k.modifiers()) {
				sb.append(Character.toUpperCase(m.charAt(0))).append(m.substring(1)).append(" + ");
			}
			try {
				sb.append(InputConstants.getKey(k.key()).getDisplayName().getString());
			} catch (IllegalArgumentException e) {
				sb.append(k.key());
			}
			return SafeText.display(sb.toString());
		}
		if (v.type() == Value.Type.KEYS) {
			// several keys held together in order (a mod's own hotkey, MaLiLib's "M,A"): "M + A"
			List<String> names = new ArrayList<>();
			for (String k : v.asKeys()) {
				try {
					names.add(InputConstants.getKey(k).getDisplayName().getString());
				} catch (IllegalArgumentException e) {
					names.add(k);
				}
			}
			return SafeText.display(String.join(" + ", names));
		}
		return SafeText.display(v.display());
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.renderBackground(g, mouseX, mouseY, delta);
		if (tab == Tab.SETTINGS && SharedSettings.enabled() && tree != null) {
			CakeWidgets.panel(g, tree.getX(), tree.getY() - 1, tree.getWidth(), tree.getHeight() + 2);
		}
		if (tab == Tab.CLOUD && cloudConfig != null && cloudConfig.paired()) {
			// under the rows' buttons (drawn before the widgets)
			CakeWidgets.panel(g, contentLeft(), cloudListTop(), contentWidth(), cloudListBottom() - cloudListTop());
		}
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		int x = left();
		g.drawCenteredString(font, title, width / 2, 7, 0xFFFFFF);
		CakeWidgets.separator(g, 0, 44, width, true);
		boolean messageShown = false;
		switch (tab) {
			case SETTINGS -> {
				if (SharedSettings.enabled()) {
					renderStatus(g);
					renderLegend(g);
					messageShown = true;
				} else {
					renderJoin(g);
				}
			}
			case PROFILES -> {
				int t = TOP + 2;
				SharedDirs.Resolved where = SharedSettings.cakeFolder();
				String folder = Storages.FOLDER.equals(SharedSettings.state().storage)
						? Component.translatable("cakeconfighub.shared.folder", where.root().toString(),
						Component.translatable("cakeconfighub.shared.folder.source." + where.source().name().toLowerCase(Locale.ROOT))).getString()
						: "";
				// a long path keeps its end (the folder's own name)
				String shown = font.width(folder) <= 310 ? folder : "…" + font.plainSubstrByWidth(folder, 300, true);
				g.drawString(font, shown, x, t + 24, 0xA0A0A0);
				g.drawString(font, font.plainSubstrByWidth(Component.translatable("cakeconfighub.shared.label").getString(), 152), x, t + 42, 0xFFFFFF);
				if (SharedSettings.enabled() && profile != null) {
					g.drawString(font, CakeWidgets.clip(font, Component.translatable("cakeconfighub.ui.groups", SafeText.display(SharedSettings.state().profile)).getString(), 310),
							x, t + 164, 0xFFFFFF);
				}
			}
			case CLOUD -> {
				renderCloud(g);
				messageShown = cloudConfig != null && cloudConfig.paired();
			}
			case BACKUPS -> {
				if (backups.isEmpty()) {
					g.drawString(font, Component.translatable("cakeconfighub.shared.backups.none"), x, TOP + 6, 0xA0A0A0);
				}
				for (int i = scroll; i < Math.min(backups.size(), scroll + visibleRows()); i++) {
					Backups.Backup b = backups.get(i);
					int y = TOP + (i - scroll) * ROW;
					String t = SafeText.display(Component.translatable("cakeconfighub.shared.backup.row", WHEN.format(b.made()), b.reason(), b.files().size()).getString());
					g.drawString(font, font.plainSubstrByWidth(t, 244), x, y + 6, 0xFFFFFF);
					if (mouseX >= x && mouseX < x + 244 && mouseY >= y && mouseY < y + 20 && !b.files().isEmpty()) {
						List<Component> tip = new ArrayList<>();
						b.files().forEach(f -> tip.add(Component.literal(f)));
						g.renderComponentTooltip(font, tip, mouseX, mouseY);
					}
				}
				CakeWidgets.scrollbar(g, x + 314, TOP, visibleRows() * ROW - 2, scroll, visibleRows(), backups.size());
			}
			case LOG -> {
				if (logLines.isEmpty()) {
					g.drawString(font, Component.translatable("cakeconfighub.shared.log.empty"), x, TOP + 6, 0xA0A0A0);
				}
				int lines = (listBottom() - TOP) / 10;
				int max = Math.max(0, logLines.size() - lines);
				int first = Math.max(0, max - scroll);
				for (int i = 0; i < lines && first + i < logLines.size(); i++) {
					String l = logLines.get(first + i);
					g.drawString(font, font.plainSubstrByWidth(l, width - 20), 10, TOP + i * 10, isProblem(l) ? 0xFF8080 : 0xD0D0D0);
				}
			}
		}
		if (!messageShown && message != null) {
			g.drawCenteredString(font, CakeWidgets.clip(font, SafeText.display(message.getString()), width - 20), width / 2, height - 40, messageColor);
		}
	}

	/** The status line: a green square, "Sharing is on: profile Main ★", then the last sync (or the last message). */
	private void renderStatus(GuiGraphics g) {
		int x = contentLeft(), w = contentWidth();
		int room = w - 150 - 20;
		InstanceState s = SharedSettings.state();
		Component line1;
		int square;
		if (storageProblem != null) {
			line1 = Component.translatable("cakeconfighub.shared.problem", SafeText.display(storageProblem));
			square = 0xFFFF5555;
		} else if (profile == null) {
			line1 = Component.translatable("cakeconfighub.shared.missing", SafeText.display(s.profile));
			square = 0xFFFF5555;
		} else {
			Component name = Component.literal(JoinOffer.display(s.profile)).withStyle(ChatFormatting.YELLOW);
			if (s.profile.equals(favorite)) {
				name = name.copy().append(Component.literal(" ★").withStyle(ChatFormatting.GOLD));
			}
			line1 = Component.translatable("cakeconfighub.ui.status.on", name);
			square = 0xFF55FF55;
		}
		g.fill(x + 2, 56, x + 8, 62, square);
		drawClipped(g, line1, x + 14, 53, room, 0xFFFFFF);
		Component line2;
		int color;
		if (message != null) {
			line2 = message;
			color = messageColor;
		} else {
			line2 = s.lastSync == null ? Component.translatable("cakeconfighub.ui.status.never")
					: Component.translatable("cakeconfighub.ui.status.lastSync", SharedSettings.ago(s.lastSync), SafeText.display(s.lastSummary));
			color = 0xAAAAAA;
		}
		g.drawString(font, CakeWidgets.clip(font, SafeText.display(line2.getString()), room), x + 14, 65, color, false);
	}

	/** The Cloud tab's text: signed out = the hint and notes; signed in = the status lines and the profile rows. */
	private void renderCloud(GuiGraphics g) {
		if (cloudConfig == null || cloudOverview == null) {
			return;
		}
		if (!cloudConfig.paired()) {
			int cw = cloudWidth(), cx = width / 2 - cw / 2;
			int y = 56;
			for (FormattedCharSequence l : cloudHintLines()) {
				g.drawCenteredString(font, l, width / 2, y, 0xC8C8C8);
				y += 10;
			}
			g.drawString(font, Component.translatable("cakeconfighub.cloud.screen.server"), cx, cloudServerY() - 11, 0xFFFFFF, false);
			int hintRoom = cw - (Api.OFFICIAL_SERVER.isEmpty() ? 0 : font.width(Component.translatable("cakeconfighub.cloud.ui.official")) + 8);
			g.drawString(font, CakeWidgets.clip(font, Component.translatable("cakeconfighub.cloud.ui.serverHint").getString(), hintRoom),
					cx, cloudServerY() + 25, 0x8A8A8A, false);
			g.drawString(font, CakeWidgets.clip(font, Component.translatable(cloudShowCode ? "cakeconfighub.cloud.screen.code"
					: "cakeconfighub.cloud.ui.keyLabel").getString(), cw), cx, cloudKeyY() - 11, 0xFFFFFF, false);
			if (Cloud.busy()) {
				g.drawCenteredString(font, Component.translatable("cakeconfighub.cloud.working"), width / 2, height - 40, 0xFFFF55);
			}
			return;
		}
		int x = contentLeft(), w = contentWidth();
		int room = w - 150 - 20;
		String label = Api.cleanText(cloudConfig.label, Api.MAX_SHOWN);
		String server = Api.cleanText(cloudConfig.server, Api.MAX_SHOWN);
		g.fill(x + 2, 56, x + 8, 62, 0xFF55FFFF);
		drawClipped(g, Component.translatable("cakeconfighub.cloud.ui.signedIn",
				Component.literal(label.isEmpty() ? "?" : label).withStyle(ChatFormatting.YELLOW), server), x + 14, 53, room, 0xFFFFFF);
		Component line2;
		int color;
		if (Cloud.busy()) {
			line2 = Component.translatable("cakeconfighub.cloud.working");
			color = 0xFFFF55;
		} else if (message != null) {
			line2 = message;
			color = messageColor;
		} else {
			java.time.Instant last = Cloud.service().lastSync();
			Component when = last == null ? Component.translatable("cakeconfighub.cloud.ui.never")
					: Component.translatable("cakeconfighub.cloud.ui.lastSync", SharedSettings.ago(last));
			CloudService.Overview o = cloudOverview;
			Component slots = o.max() < 0 ? Component.translatable("cakeconfighub.cloud.ui.slotsUnknown")
					: Component.translatable("cakeconfighub.cloud.ui.slots", Math.max(0, o.used()), o.max(),
					CloudService.shownDay(o.keptUntil()));
			line2 = when.copy().append(" · ").append(slots);
			color = 0xAAAAAA;
		}
		g.drawString(font, CakeWidgets.clip(font, SafeText.display(line2.getString()), room), x + 14, 65, color, false);
		g.drawString(font, CakeWidgets.clip(font, Component.translatable("cakeconfighub.cloud.ui.profiles").getString(), w), x + 2, 80, 0xC8C8C8, false);
		int top = cloudListTop();
		List<CloudService.ProfileView> list = cloudOverview.profiles();
		if (list.isEmpty()) {
			g.drawCenteredString(font, CakeWidgets.clip(font, Component.translatable("cakeconfighub.cloud.screen.no_profiles").getString(), w - 10),
					width / 2, top + 10, 0xA0A0A0);
		}
		int rows = cloudVisibleRows();
		for (int i = scroll; i < Math.min(list.size(), scroll + rows); i++) {
			CloudService.ProfileView p = list.get(i);
			int y = top + 2 + (i - scroll) * ROW;
			int nx = x + 30;
			String name = JoinOffer.display(p.name());
			if (p.name().equalsIgnoreCase(String.valueOf(cloudOverview.favorite()))) {
				name += " ★";
			}
			boolean replace = cloudWaiting(p) && cloudOverview.max() > 0;
			boolean shareButton = !replace && p.local() && p.ticked() && p.slot() > 0;
			int stateEnd = replace ? x + w - 4 - 150 - 8 : shareButton ? x + w - 10 - CLOUD_SHARE_W - 8 : x + w - 10;
			String shownName = CakeWidgets.clip(font, name, Math.max(40, (stateEnd - nx) / 2));
			g.drawString(font, shownName, nx, y + 6, p.local() ? 0xFFFFFF : 0xA0A0A0, false);
			Component state;
			int sc;
			if (!p.local()) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.serverOnly", p.slot());
				sc = 0x55FFFF;
			} else if (!p.ticked() && cloudSharedNames.contains(p.name())) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.shared");
				sc = 0x8A8A8A;
			} else if (!p.ticked()) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.local");
				sc = 0x8A8A8A;
			} else if (p.slot() > 0) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.synced", p.slot());
				sc = 0x80FF80;
			} else if (cloudWaiting(p)) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.waiting");
				sc = 0xFFFF55;
			} else {
				state = Component.translatable("cakeconfighub.cloud.ui.row.next");
				sc = 0x80FF80;
			}
			int sx = nx + font.width(shownName) + 8;
			g.drawString(font, CakeWidgets.clip(font, state.getString(), stateEnd - sx), sx, y + 6, sc, false);
		}
		CakeWidgets.scrollbar(g, x + w - 4, top + 2, rows * ROW - 2, scroll, rows, list.size());
	}

	/** Draws a component on one line, cut with "…" when it doesn't fit (keeps its colours when it fits). */
	private void drawClipped(GuiGraphics g, Component c, int x, int y, int w, int color) {
		if (font.width(c) <= w) {
			g.drawString(font, c, x, y, color);
		} else {
			g.drawString(font, CakeWidgets.clip(font, c.getString(), w), x, y, color);
		}
	}

	private void renderLegend(GuiGraphics g) {
		int x = contentLeft(), w = contentWidth();
		int ly = height - 50;
		int lx = x + 2;
		lx = ConfigHubModScreen.legendBox(g, lx, ly, Tint.GREEN, Icon.TICK, Component.translatable("cakeconfighub.ui.legend.travels"));
		lx = ConfigHubModScreen.legendBox(g, lx, ly, Tint.NONE, null, Component.translatable("cakeconfighub.ui.legend.stays"));
		lx = ConfigHubModScreen.legendBox(g, lx, ly, Tint.NONE, Icon.DASH, Component.translatable("cakeconfighub.ui.legend.some"));
		if (marks.showThisPc()) {
			lx = ConfigHubModScreen.legendBox(g, lx, ly, Tint.AQUA, Icon.MONITOR, Component.translatable("cakeconfighub.ui.legend.thisPc"));
		}
		Component follow = Component.translatable("cakeconfighub.ui.legend.follow");
		if (font.width(follow) <= x + w - lx) {
			g.drawString(font, follow, lx, ly + 2, 0x8A8A8A, false);
		} else {
			// doesn't fit after the boxes (English at GUI scale 2+, the This PC box shown): its own line under them
			g.drawString(font, CakeWidgets.clip(font, follow.getString(), w - 4), x + 2, ly + 14, 0x8A8A8A, false);
		}
	}

	private void renderJoin(GuiGraphics g) {
		int cw = joinWidth(), cx = width / 2 - cw / 2;
		g.drawCenteredString(font, Component.translatable("cakeconfighub.ui.join.heading"), width / 2, 54, 0xFFFFFF);
		int y = 66;
		for (FormattedCharSequence l : introLines()) {
			g.drawCenteredString(font, l, width / 2, y, 0xC8C8C8);
			y += 10;
		}
		y = joinListTop();
		if (storageProblem != null) {
			g.drawCenteredString(font, CakeWidgets.clip(font, Component.translatable("cakeconfighub.shared.problem", SafeText.display(storageProblem)).getString(), cw),
					width / 2, y, 0xFF5555);
			return;
		}
		if (newMode || profiles.isEmpty()) {
			g.drawString(font, CakeWidgets.clip(font, Component.translatable("cakeconfighub.ui.join.newHint").getString(), cw), cx, y + 24, 0xAAAAAA, false);
			return;
		}
		if (useButton != null) {
			int ny = useButton.getY() + 24;
			for (FormattedCharSequence l : useNoteLines()) {
				g.drawCenteredString(font, l, width / 2, ny, 0xAAAAAA);
				ny += 10;
			}
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (tab == Tab.LOG) {
			int lines = (listBottom() - TOP) / 10;
			int max = Math.max(0, logLines.size() - lines);
			scroll = Math.max(0, Math.min(max, scroll + (int) Math.signum(scrollY) * 3));
			return true;
		}
		if (tab == Tab.CLOUD && cloudOverview != null && cloudConfig != null && cloudConfig.paired()) {
			int max = Math.max(0, cloudOverview.profiles().size() - cloudVisibleRows());
			int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
			if (next != scroll) {
				scroll = next;
				rebuildWidgets();
			}
			return true;
		}
		if (tab == Tab.BACKUPS) {
			int max = Math.max(0, backups.size() - visibleRows());
			int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
			if (next != scroll) {
				scroll = next;
				rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	// ---- for the self-test ----

	List<SharedSettings.Row> rowsForTest() {
		return rows == null ? List.of() : rows;
	}

	void showTab(Tab t) {
		tab = t;
		scroll = 0;
		refresh();
		rebuildWidgets();
	}

	/** The settings tree (joined Settings tab), or null. */
	SettingTreeList tree() {
		return tree;
	}

	/** The search box's text, as if typed (self-test). */
	void searchFor(String q) {
		search = q;
		matches = q.isBlank() ? null : matching(q);
		rebuildWidgets();
	}

	/** Re-reads everything (self-test, after it changed files behind the page). */
	void reload() {
		refresh();
		rebuildWidgets();
	}

	/** A sync-log line about a problem (shown red); lines keep the language they were written in. */
	private static boolean isProblem(String line) {
		return line.contains("problem") || line.contains(SharedText.tr("cakeconfighub.log.problemWord"));
	}
}
