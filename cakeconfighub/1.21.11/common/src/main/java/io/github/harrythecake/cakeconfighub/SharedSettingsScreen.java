package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.harrythecake.cakeconfighub.cloud.Api;
import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.cloud.CloudConfig;
import io.github.harrythecake.cakeconfighub.cloud.CloudService;
import io.github.harrythecake.cakeconfighub.shared.Backups;
import io.github.harrythecake.cakeconfighub.shared.Group;
import io.github.harrythecake.cakeconfighub.shared.InstanceState;
import io.github.harrythecake.cakeconfighub.shared.JoinOffer;
import io.github.harrythecake.cakeconfighub.shared.LocalSettings;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import io.github.harrythecake.cakeconfighub.shared.SafeText;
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
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The Shared settings page (ADR 0018, Q14), opened from the hub's first screen. Four tabs: <b>Settings</b> (off: pick
 * a profile and join it, "use" or "put"; on: Pull now, Turn off, the profile's three groups, and a searchable list of
 * every setting this instance shares with a pin and a device-only switch each), <b>Profiles</b> (storage, Cake folder,
 * this instance's label; new, rename, duplicate, delete, export, import), <b>Cloud</b> (ADR 0025; gone when the pack
 * switched the cloud off: signed out = server address + Save, Sign in with Minecraft, a pairing code; signed in = Sync
 * now, the profiles with a tick each and Replace when every slot is taken, Web page, Sign out, Delete account),
 * <b>Backups</b> (Restore) and <b>Sync log</b>. Buttons other mods add through
 * {@code CakeConfighubApi.addSharedSettingsAction} sit in a row above the tabs; on the Settings tab "Cloud: Sync now"
 * joins them while signed in. Nothing is written without a press; the cloud's server presses run one at a time in the
 * background ({@link Cloud#run}) and grey the cloud's presses meanwhile.
 */
public final class SharedSettingsScreen extends Screen {
	enum Tab { SETTINGS, PROFILES, CLOUD, BACKUPS, LOG }

	private static final int ROW = 22;
	private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
	private static boolean picking;
	private final Screen parent;
	Tab tab = Tab.SETTINGS;
	private int scroll;
	private Component message;
	private int messageColor = 0xFFA0A0A0;
	private String search = "";
	/** The profile picked on the off page / the Profiles tab ("" = a new one). */
	private String picked;
	private String nameText = "";
	private List<SharedSettings.Row> rows;
	private List<String> profiles = List.of();
	private Profile profile;
	private String storageProblem;
	private List<Backups.Backup> backups = List.of();
	private List<String> logLines = List.of();
	private boolean loaded;
	/** The row of buttons above the tabs is there (other mods' actions, or "Cloud: Sync now" on the Settings tab). */
	private boolean actionRow;
	// the Cloud tab (ADR 0025): what was typed survives a rebuild; presses run in the background (Cloud.run)
	private String cloudServerText;
	private String cloudCodeText = "";
	/** Signed out: the self-hosted ways (Minecraft sign-in, pairing code) instead of account keys. */
	private boolean cloudShowCode;
	private String cloudKeyText = "";
	/** The key a signing-out PC just forgot: a Copy key button stays until the page closes. */
	private String cloudLastKey;
	private boolean cloudSignedIn;
	private CloudConfig cloudConfig;
	private CloudService.Overview cloudOverview;
	private boolean cloudWasBusy;

	public SharedSettingsScreen(Screen parent) {
		super(Component.translatable("cakeconfighub.shared.title"));
		this.parent = parent;
	}

	static Component text(String keyOrText) {
		return Component.translatableWithFallback(keyOrText, keyOrText);
	}

	// ---- data ----

	/** Reads the storage, the profile and (Settings tab, on) the rows again. */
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
		if (picked == null || (!picked.isEmpty() && profiles.stream().noneMatch(p -> p.equalsIgnoreCase(picked)))) {
			picked = s.enabled && !s.profile.isBlank() ? s.profile : profiles.isEmpty() ? "" : profiles.get(0);
		}
		rows = null;
		if (tab == Tab.SETTINGS && s.enabled) {
			rows = SharedSettings.rows(SharedSettingsClient.sides(minecraft, false, null));
		} else if (tab == Tab.BACKUPS) {
			backups = SharedSettings.backups().list();
		} else if (tab == Tab.LOG) {
			logLines = SharedSettings.logTail(300);
		} else if (tab == Tab.CLOUD && Cloud.enabled()) {
			// local files only (client.json, sync-state.json, the shared folder's names): no network
			cloudConfig = Cloud.service().config();
			cloudOverview = Cloud.service().overview();
		}
		cloudSignedIn = Cloud.signedIn();
	}

	private List<SharedSettings.Row> shownRows() {
		if (rows == null) {
			return List.of();
		}
		String q = search.toLowerCase(Locale.ROOT).trim();
		if (q.isEmpty()) {
			return rows;
		}
		List<SharedSettings.Row> out = new ArrayList<>();
		for (SharedSettings.Row r : rows) {
			if (r.local().id().toLowerCase(Locale.ROOT).contains(q) || text(r.local().label()).getString().toLowerCase(Locale.ROOT).contains(q)) {
				out.add(r);
			}
		}
		return out;
	}

	// ---- layout ----

	private int left() {
		return width / 2 - 155;
	}

	private int listTop() {
		return tab == Tab.SETTINGS ? 80 : 34;
	}

	private int listBottom() {
		return height - (actionRow ? 54 : 32);
	}

	private int visibleRows() {
		if (tab == Tab.CLOUD) {
			return cloudVisibleRows();
		}
		return Math.max(1, (listBottom() - listTop()) / ROW);
	}

	private int listSize() {
		return switch (tab) {
			case SETTINGS -> shownRows().size();
			case CLOUD -> cloudOverview == null || cloudConfig == null || !cloudConfig.paired() ? 0 : cloudOverview.profiles().size();
			case BACKUPS -> backups.size();
			case LOG -> logLines.size();
			default -> 0;
		};
	}

	/** The page's tabs: Cloud only while the pack hasn't switched the cloud off. */
	private static Tab[] tabs() {
		return Cloud.enabled() ? Tab.values() : java.util.Arrays.stream(Tab.values()).filter(t -> t != Tab.CLOUD).toArray(Tab[]::new);
	}

	private static Component tabName(Tab t) {
		return t == Tab.CLOUD ? Component.translatable("cakeconfighub.ui.tab.cloud")
				: Component.translatable("cakeconfighub.shared.tab." + t.name().toLowerCase(Locale.ROOT));
	}

	@Override
	protected void init() {
		if (!loaded) {
			loaded = true;
			refresh();
		}
		if (tab == Tab.CLOUD && !Cloud.enabled()) {
			tab = Tab.SETTINGS;
			refresh();
		}
		boolean cloudSync = tab == Tab.SETTINGS && cloudSignedIn;
		List<Storages.Action> actions = Storages.actions();
		actionRow = cloudSync || !actions.isEmpty();
		int x = left();
		switch (tab) {
			case SETTINGS -> {
				if (SharedSettings.enabled()) {
					initOn(x);
				} else {
					initOff(x);
				}
			}
			case PROFILES -> initProfiles(x);
			case CLOUD -> initCloud(x);
			case BACKUPS -> initBackups(x);
			case LOG -> {
				int max = Math.max(0, logLines.size() - visibleRows());
				scroll = Math.max(0, Math.min(scroll, max));
			}
		}
		// "Cloud: Sync now" on the Settings tab while signed in (ADR 0025), then other mods' buttons
		int n = actions.size() + (cloudSync ? 1 : 0);
		if (n > 0) {
			int w = Math.min(150, (310 - 4 * (n - 1)) / n);
			int i = 0;
			if (cloudSync) {
				Button b = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.ui.footerSync"), btn -> cloudPress(() -> Cloud.service().sync()))
						.bounds(x, height - 50, w, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.cloud.ui.footerSync.tip"))).build());
				b.active = !Cloud.busy();
				i++;
			}
			for (Storages.Action a : actions) {
				addRenderableWidget(Button.builder(text(a.label()), b -> runAction(a)).bounds(x + i * (w + 4), height - 50, w, 20).build());
				i++;
			}
		}
		// tabs + Done (narrower tabs when Cloud is one of them)
		Tab[] tabs = tabs();
		int doneW = tabs.length > 4 ? 50 : 54;
		int step = (310 - doneW) / tabs.length;
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			Button b = addRenderableWidget(Button.builder(tabName(t), btn -> {
				tab = t;
				scroll = 0;
				message = null;
				refresh();
				rebuildWidgets();
			}).bounds(x + i * step, height - 27, step - 4, 20).build());
			b.active = tab != t;
		}
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x + 310 - doneW, height - 27, doneW, 20).build());
		cloudWasBusy = Cloud.enabled() && Cloud.busy();
	}

	private void initOff(int x) {
		List<String> choices = new ArrayList<>(profiles);
		choices.add("");
		addRenderableWidget(CycleButton.<String>builder(p -> p.isEmpty() ? Component.translatable("cakeconfighub.shared.profile.new") : Component.literal(SafeText.display(p)), choices.contains(picked) ? picked : "")
				.withValues(choices)
				.create(x, 48, 150, 20, Component.translatable("cakeconfighub.shared.profile.label"), (b, v) -> {
					picked = v;
					rebuildWidgets();
				}));
		if (picked.isEmpty()) {
			EditBox name = new EditBox(font, x + 156, 48, 154, 20, Component.translatable("cakeconfighub.shared.name"));
			name.setHint(Component.translatable("cakeconfighub.shared.name").withStyle(ChatFormatting.DARK_GRAY));
			name.setMaxLength(64);
			name.setValue(nameText.isEmpty() && profiles.isEmpty() ? "Main" : nameText);
			nameText = name.getValue();
			name.setResponder(v -> nameText = v);
			addRenderableWidget(name);
		}
		Button use = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.join.use"), b -> join(true))
				.bounds(x, 72, 310, 20).build());
		use.active = !picked.isEmpty() && storageProblem == null;
		Button put = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.join.put"), b -> join(false))
				.bounds(x, 96, 310, 20).build());
		put.active = storageProblem == null;
	}

	private void initOn(int x) {
		addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.pull"), b -> {
			SyncEngine.Result r = SharedSettingsClient.pullNow(minecraft);
			say(result("cakeconfighub.shared.pulled", r), r.problems.isEmpty() ? 0xFF80FF80 : 0xFFFF8080);
			refresh();
			rebuildWidgets();
		}).bounds(x, 34, 100, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.pull.tip"))).build());
		addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.leave"), b -> {
			SharedSettings.leave();
			say(Component.translatable("cakeconfighub.shared.left"), 0xFFA0A0A0);
			refresh();
			rebuildWidgets();
		}).bounds(x + 104, 34, 100, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.leave.tip"))).build());
		EditBox box = new EditBox(font, x + 208, 34, 102, 20, Component.translatable("cakeconfighub.shared.search"));
		box.setHint(Component.translatable("cakeconfighub.shared.search").withStyle(ChatFormatting.DARK_GRAY));
		box.setValue(search);
		box.setResponder(v -> {
			if (!v.equals(search)) {
				search = v;
				scroll = 0;
				rebuildWidgets();
			}
		});
		addRenderableWidget(box);
		if (!search.isEmpty()) {
			setInitialFocus(box);  // keep typing after the list was rebuilt
		}
		Group[] groups = Group.values();
		for (int i = 0; i < groups.length; i++) {
			Group g = groups[i];
			CycleButton<Boolean> c = addRenderableWidget(CycleButton.onOffBuilder(profile == null || profile.group(g))
					.create(x + i * 104, 56, 102, 20, Component.translatable("cakeconfighub.shared.group." + g.id()), (b, v) -> {
						try {
							SharedSettings.setGroup(g, v);
						} catch (ProfileException e) {
							problem(e);
						}
						refresh();
						rebuildWidgets();
					}));
			c.active = profile != null;
			c.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.group.tip")));
		}
		List<SharedSettings.Row> shown = shownRows();
		scroll = Math.max(0, Math.min(scroll, shown.size() - visibleRows()));
		for (int i = scroll; i < Math.min(shown.size(), scroll + visibleRows()); i++) {
			SharedSettings.Row r = shown.get(i);
			int y = listTop() + (i - scroll) * ROW;
			addRenderableWidget(Button.builder(Component.translatable(r.pinned() ? "cakeconfighub.shared.pinned" : "cakeconfighub.shared.pin")
							.withStyle(r.pinned() ? ChatFormatting.GOLD : ChatFormatting.WHITE), b -> {
						SharedSettings.setPinned(r.local().id(), !r.pinned());
						refresh();
						rebuildWidgets();
					}).bounds(x + 196, y, 50, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.pin.tip"))).build());
			Button dev = addRenderableWidget(Button.builder(Component.translatable(r.deviceOnly() ? "cakeconfighub.shared.device.only" : "cakeconfighub.shared.device.shared"), b -> {
				boolean next = !r.deviceOnly();
				try {
					SharedSettings.setDeviceOnly(r.local().id(), next == r.local().device() ? null : next);
				} catch (ProfileException e) {
					problem(e);
				}
				refresh();
				rebuildWidgets();
			}).bounds(x + 250, y, 60, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.device.tip"))).build());
			dev.active = profile != null;
		}
	}

	private void initProfiles(int x) {
		InstanceState s = SharedSettings.state();
		List<Storages.Kind> kinds = Storages.kinds();
		Storages.Kind current = kinds.stream().filter(k -> k.id().equals(s.storage)).findFirst().orElse(kinds.get(0));
		CycleButton<Storages.Kind> storage = addRenderableWidget(CycleButton.<Storages.Kind>builder(k -> text(k.label()), current)
				.withValues(kinds)
				.create(x, 34, 150, 20, Component.translatable("cakeconfighub.shared.storage"), (b, v) -> {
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
				.bounds(x + 156, 34, 75, 20).build());
		pick.active = folder && !s.enabled && !picking;
		Button def = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.folder.default"), b -> {
			s.folder = "";
			SharedSettings.saveState();
			picked = null;
			refresh();
			rebuildWidgets();
		}).bounds(x + 235, 34, 75, 20).build());
		def.active = folder && !s.enabled && !s.folder.isBlank();
		if (s.enabled) {
			pick.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.storage.locked")));
			def.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.storage.locked")));
		}
		EditBox label = new EditBox(font, x + 156, 70, 154, 20, Component.translatable("cakeconfighub.shared.label"));
		label.setMaxLength(48);
		label.setValue(s.label);
		label.setHint(Component.literal(SharedSettings.label()).withStyle(ChatFormatting.DARK_GRAY));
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
		addRenderableWidget(CycleButton.<String>builder(p -> p.isEmpty() ? Component.translatable("cakeconfighub.shared.profile.none") : Component.literal(SafeText.display(p)), picked)
				.withValues(choices)
				.create(x, 98, 150, 20, Component.translatable("cakeconfighub.shared.profile.label"), (b, v) -> {
					picked = v;
					rebuildWidgets();
				}));
		EditBox name = new EditBox(font, x + 156, 98, 154, 20, Component.translatable("cakeconfighub.shared.name"));
		name.setHint(Component.translatable("cakeconfighub.shared.name").withStyle(ChatFormatting.DARK_GRAY));
		name.setMaxLength(64);
		name.setValue(nameText);
		name.setResponder(v -> nameText = v);
		name.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.profiles.hint")));
		addRenderableWidget(name);
		boolean ok = storageProblem == null;
		boolean has = !picked.isEmpty();
		addButton(x, 122, "cakeconfighub.shared.new", ok, () -> {
			SharedSettings.createProfile(nameText.strip());
			say(Component.translatable("cakeconfighub.shared.made", nameText.strip()), 0xFF80FF80);
			picked = nameText.strip();
			nameText = "";
		});
		addButton(x + 104, 122, "cakeconfighub.shared.rename", ok && has, () -> {
			SharedSettings.renameProfile(picked, nameText.strip());
			say(Component.translatable("cakeconfighub.shared.renamed", picked, nameText.strip()), 0xFF80FF80);
			picked = nameText.strip();
			nameText = "";
		});
		addButton(x + 208, 122, "cakeconfighub.shared.duplicate", ok && has, () -> {
			SharedSettings.duplicateProfile(picked, nameText.strip());
			say(Component.translatable("cakeconfighub.shared.duplicated", picked, nameText.strip()), 0xFF80FF80);
			picked = nameText.strip();
			nameText = "";
		});
		Button delete = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.delete"), b -> {
			String which = picked;
			minecraft.setScreen(new ConfirmScreen(yes -> {
				if (yes) {
					try {
						SharedSettings.deleteProfile(which);
						say(Component.translatable("cakeconfighub.shared.deleted", which), 0xFFA0A0A0);
						picked = null;
					} catch (ProfileException e) {
						problem(e);
					}
				}
				refresh();
				minecraft.setScreen(this);
			}, Component.translatable("cakeconfighub.shared.delete.confirm", which), Component.translatable("cakeconfighub.shared.delete.confirm2")));
		}).bounds(x, 146, 100, 20).build());
		delete.active = ok && has;
		Button export = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.export"), b -> exportProfile(picked))
				.bounds(x + 104, 146, 100, 20).build());
		export.active = ok && has && !picking;
		export.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.export.title")));
		Button imp = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.import"), b -> importProfile())
				.bounds(x + 208, 146, 100, 20).build());
		imp.active = ok && !picking;
		imp.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.shared.profiles.hint")));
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

	private void initBackups(int x) {
		scroll = Math.max(0, Math.min(scroll, backups.size() - visibleRows()));
		for (int i = scroll; i < Math.min(backups.size(), scroll + visibleRows()); i++) {
			Backups.Backup bk = backups.get(i);
			int y = listTop() + (i - scroll) * ROW;
			addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.shared.restore"), b -> {
				minecraft.setScreen(new ConfirmScreen(yes -> {
					if (yes) {
						try {
							boolean live = SharedSettingsClient.restore(minecraft, bk);
							say(Component.translatable("cakeconfighub.shared.restored", bk.files().size()).append(live ? Component.empty()
									: Component.literal(" ").append(Component.translatable("cakeconfighub.shared.restartNeeded"))), 0xFF80FF80);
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

	// ---- Cloud (ADR 0025; the same presses as 1.20.4's Cloud tab, in this page's older layout) ----

	private int cloudHintLineCount() {
		int max = cloudOverview != null && cloudOverview.max() > 0 ? cloudOverview.max() : 3;
		return font.split(Component.translatable("cakeconfighub.cloud.screen.hint", max), 310).size();
	}

	/** The note under the key box (account keys) or under Sign in with Minecraft (self-hosted). */
	private Component cloudNote() {
		return Component.translatable(cloudShowCode ? "cakeconfighub.cloud.ui.signinNote" : "cakeconfighub.cloud.ui.keyNote");
	}

	private int cloudNoteLineCount() {
		return font.split(cloudNote(), 310).size();
	}

	/** Where the signed-out column's parts sit (init and render agree). */
	private int cloudServerY() {
		return 34 + cloudHintLineCount() * 10 + 4 + 11;
	}

	private int cloudSignInY() {
		return cloudServerY() + 24 + (Api.OFFICIAL_SERVER.isEmpty() ? 14 : 24);
	}

	/** The key box (or the pairing code box), its label 11 above. */
	private int cloudCodeY() {
		return cloudSignInY() + 24 + 13;
	}

	/** The switch between account keys and the self-hosted ways, under the note. */
	private int cloudSwitchY() {
		return cloudCodeY() + 24 + cloudNoteLineCount() * 10 + 4;
	}

	/** Signed in: the profile rows between here and the button row. */
	private static final int CLOUD_LIST_TOP = 72;

	private int cloudButtonsY() {
		return listBottom() - 20;
	}

	private int cloudVisibleRows() {
		return Math.max(1, (cloudButtonsY() - 4 - CLOUD_LIST_TOP) / ROW);
	}

	private void initCloud(int x) {
		if (cloudConfig == null || cloudOverview == null) {
			refresh();
		}
		boolean free = !Cloud.busy();
		if (!cloudConfig.paired()) {
			int y = cloudServerY();
			EditBox server = new EditBox(font, x, y, 232, 20, Component.translatable("cakeconfighub.cloud.screen.server"));
			server.setMaxLength(200);
			server.setValue(cloudServerText != null ? cloudServerText : cloudConfig.server == null ? "" : cloudConfig.server);
			server.setHint(Component.translatable("cakeconfighub.cloud.screen.server.hint").withStyle(ChatFormatting.DARK_GRAY));
			server.setResponder(v -> cloudServerText = v);
			addRenderableWidget(server);
			addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.screen.server.save"), b -> {
				cloudAnswer(Cloud.service().setServer(server.getValue()));
				cloudServerText = null;
			}).bounds(x + 236, y, 74, 20).build()).active = free;
			if (!Api.OFFICIAL_SERVER.isEmpty()) {
				addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.ui.official"), b -> {
					cloudServerText = Api.OFFICIAL_SERVER;
					rebuildWidgets();
				}).bounds(x + 210, y + 22, 100, 20).build());
			}
			boolean hasServer = Api.parseServer(cloudConfig.server) != null;
			int cy = cloudCodeY();
			if (!cloudShowCode) {
				// account keys (author 2026-12-10): a new account, or the key from another PC (a key link sets the server too)
				Button create = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.ui.create"), b -> cloudPress(() -> Cloud.service().createAccount()))
						.bounds(x, cloudSignInY(), 310, 20).tooltip(Tooltip.create(Component.translatable(hasServer ? "cakeconfighub.cloud.ui.create.tip"
								: "cakeconfighub.cloud.error.no_server"))).build());
				create.active = free && hasServer;
				EditBox key = new EditBox(font, x, cy, 232, 20, Component.translatable("cakeconfighub.cloud.ui.keyLabel"));
				key.setMaxLength(300);
				key.setValue(cloudKeyText);
				key.setHint(Component.translatable("cakeconfighub.cloud.ui.keyHint").withStyle(ChatFormatting.DARK_GRAY));
				key.setResponder(v -> cloudKeyText = v);
				addRenderableWidget(key);
				addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.ui.useKey"), b -> cloudPress(() -> Cloud.service().signInWithKey(key.getValue())))
						.bounds(x + 236, cy, 74, 20).build()).active = free;
			} else {
				Button signIn = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.screen.signin"), b -> {
					if (Cloud.signIn(this::cloudAnswer)) {
						message = null;
						rebuildWidgets();
					}
				}).bounds(x, cloudSignInY(), 310, 20).build());
				if (!hasServer) {
					signIn.setTooltip(Tooltip.create(Component.translatable("cakeconfighub.cloud.error.no_server")));
				}
				signIn.active = free && hasServer;
				EditBox code = new EditBox(font, x, cy, 232, 20, Component.translatable("cakeconfighub.cloud.screen.code"));
				code.setMaxLength(16);
				code.setValue(cloudCodeText);
				code.setHint(Component.translatable("cakeconfighub.cloud.screen.code").withStyle(ChatFormatting.DARK_GRAY));
				code.setResponder(v -> cloudCodeText = v);
				addRenderableWidget(code);
				addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.screen.pair"), b -> cloudPress(() -> Cloud.service().pair(code.getValue())))
						.bounds(x + 236, cy, 74, 20).build()).active = free && hasServer;
			}
			int sy = cloudSwitchY();
			int sw = cloudLastKey != null ? 206 : 310;
			addRenderableWidget(Button.builder(Component.translatable(cloudShowCode ? "cakeconfighub.cloud.ui.backToKey" : "cakeconfighub.cloud.ui.minecraft"), b -> {
				cloudShowCode = !cloudShowCode;
				rebuildWidgets();
			}).bounds(x, sy, sw, 20).build());
			if (cloudLastKey != null) {
				addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.keyscreen.copy"), b -> cloudCopy(cloudLastKey))
						.bounds(x + 210, sy, 100, 20).build());
			}
			return;
		}
		addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.screen.sync"), b -> cloudPress(() -> Cloud.service().sync()))
				.bounds(x + 210, 34, 100, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.cloud.ui.sync.tip"))).build()).active = free;
		List<CloudService.ProfileView> list = cloudOverview.profiles();
		int rows = cloudVisibleRows();
		scroll = Math.max(0, Math.min(scroll, list.size() - rows));
		for (int i = scroll; i < Math.min(list.size(), scroll + rows); i++) {
			CloudService.ProfileView p = list.get(i);
			int y = CLOUD_LIST_TOP + (i - scroll) * ROW;
			Button tick = addRenderableWidget(Button.builder(p.ticked() ? Component.literal("✔").withStyle(ChatFormatting.GREEN) : Component.literal(" "),
							b -> cloudAnswer(Cloud.service().setTick(p.name(), !p.ticked())))
					.bounds(x, y, 20, 20).tooltip(Tooltip.create(Component.literal(JoinOffer.display(p.name())).append("\n")
							.append(Component.translatable(p.ticked() ? "cakeconfighub.cloud.screen.tick.on.tip" : "cakeconfighub.cloud.screen.tick.off.tip")))).build());
			tick.active = free && p.local();
			if (cloudWaiting(p) && cloudOverview.max() > 0) {
				Component label = p.replace() == 0 ? Component.translatable("cakeconfighub.cloud.screen.replace.none")
						: Component.translatable("cakeconfighub.cloud.screen.replace.slot", p.replace(),
						Component.literal(SafeText.display(SafeText.clip(cloudSlotName(p.replace()), 16))));
				addRenderableWidget(Button.builder(label, b -> {
					int next = p.replace() >= cloudOverview.max() ? 0 : p.replace() + 1;
					cloudAnswer(Cloud.service().setReplace(p.name(), next));
				}).bounds(x + 190, y, 116, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.cloud.screen.replace.tip"))).build()).active = free;
			}
		}
		int by = cloudButtonsY();
		// Copy key (this PC's copy, no network; never shown in chat), Web page, Sign out, Delete account…
		Button copyKey = addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.keyscreen.copy"), b -> cloudCopy(cloudConfig.key))
				.bounds(x, by, 74, 20).tooltip(Tooltip.create(Component.translatable(cloudConfig.key != null ? "cakeconfighub.cloud.ui.copyKey.tip"
						: "cakeconfighub.cloud.key.none"))).build());
		copyKey.active = cloudConfig.key != null;
		addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.screen.web"), b -> {
			if (Cloud.openWebPage(this::cloudAnswer)) {
				message = null;
				rebuildWidgets();
			}
		}).bounds(x + 78, by, 74, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.cloud.ui.web.tip"))).build()).active = free;
		addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.screen.unpair"), b -> cloudPress(() -> Cloud.service().unpair()))
				.bounds(x + 156, by, 74, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.cloud.ui.signout.tip"))).build()).active = free;
		addRenderableWidget(Button.builder(Component.translatable("cakeconfighub.cloud.screen.delete").withStyle(ChatFormatting.RED), b -> cloudConfirmDelete())
				.bounds(x + 234, by, 76, 20).tooltip(Tooltip.create(Component.translatable("cakeconfighub.cloud.ui.delete.tip"))).build()).active = free;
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

	/** A press that calls the server: in the background, one at a time; the page greys the cloud's presses meanwhile. */
	private void cloudPress(java.util.function.Supplier<CloudService.Message> action) {
		if (Cloud.run(action, this::cloudAnswer)) {
			message = null;
			rebuildWidgets();
		} else {
			say(Component.translatable("cakeconfighub.cloud.working"), 0xFFFFFF80);
		}
	}

	/** Puts a key on the clipboard (a press; keys are never shown in chat, which goes into the game log). */
	private void cloudCopy(String text) {
		if (text != null) {
			minecraft.keyboardHandler.setClipboard(text);
			say(Component.translatable("cakeconfighub.cloud.copied"), 0xFF80FF80);
		}
	}

	/** A press's answer: shown on the page, the page re-read (a sync may have brought newer profiles). */
	private void cloudAnswer(CloudService.Message m) {
		if (m.ok() && (m.key().endsWith(".signin.done") || m.key().endsWith(".account.created"))) {
			cloudShowCode = false;
			cloudCodeText = "";
			cloudKeyText = "";
		}
		// the key a signing-out PC forgets: copyable once more (never in chat); a new account's key: Copy key when signed in
		cloudLastKey = m.key().contains(".unpair.") ? m.copy() : null;
		Component kept = CloudGlue.text(m);
		refresh();
		say(kept, m.ok() ? 0xFF80FF80 : 0xFFFF8080);
		if (minecraft != null && minecraft.screen == this) {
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

	// ---- actions ----

	private void join(boolean use) {
		String name = picked.isEmpty() ? nameText.strip() : picked;
		if (picked.isEmpty()) {
			String why = Storage.nameProblem(name);
			if (why != null) {
				say(Component.translatable("cakeconfighub.shared.problem", why), 0xFFFF8080);
				return;
			}
		}
		SyncEngine.Result r = SharedSettingsClient.join(minecraft, name, use);
		say(result(SharedSettings.enabled() ? "cakeconfighub.shared.joined" : "cakeconfighub.shared.notJoined", r),
				r.problems.isEmpty() ? 0xFF80FF80 : 0xFFFF8080);
		picked = null;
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
			say(Component.translatable("cakeconfighub.shared.problem", a.modId() + ": " + e), 0xFFFF8080);
		}
		refresh();
		rebuildWidgets();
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
				say(Component.translatable("cakeconfighub.shared.exported", name, p), 0xFF80FF80);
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
				say(Component.translatable("cakeconfighub.shared.imported", made), 0xFF80FF80);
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
		say(Component.translatable("cakeconfighub.shared.picking"), 0xFFFFFF80);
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
		say(Component.translatable("cakeconfighub.shared.problem", e.getMessage() == null ? e.toString() : e.getMessage()), 0xFFFF8080);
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
		return SafeText.display(v.display());
	}

	private Component statusLine() {
		InstanceState s = SharedSettings.state();
		if (storageProblem != null) {
			return Component.translatable("cakeconfighub.shared.problem", storageProblem).withStyle(ChatFormatting.RED);
		}
		if (!s.enabled) {
			return Component.translatable("cakeconfighub.shared.off").withStyle(ChatFormatting.GRAY);
		}
		if (profile == null) {
			return Component.translatable("cakeconfighub.shared.missing", s.profile).withStyle(ChatFormatting.RED);
		}
		return (s.lastSync == null ? Component.translatable("cakeconfighub.shared.on.never", s.profile)
				: Component.translatable("cakeconfighub.shared.on", s.profile, SharedSettings.ago(s.lastSync), s.lastSummary)).withStyle(ChatFormatting.GRAY);
	}

	/** The Cloud tab's line under the title: signed out, or the last sync · slots · kept until. */
	private Component cloudLine() {
		if (cloudConfig == null || cloudOverview == null || !cloudConfig.paired()) {
			return Component.translatable("cakeconfighub.cloud.ui.signedOut").withStyle(ChatFormatting.GRAY);
		}
		java.time.Instant last = Cloud.service().lastSync();
		Component when = last == null ? Component.translatable("cakeconfighub.cloud.ui.never")
				: Component.translatable("cakeconfighub.cloud.ui.lastSync", SharedSettings.ago(last));
		CloudService.Overview o = cloudOverview;
		Component slots = o.max() < 0 ? Component.translatable("cakeconfighub.cloud.ui.slotsUnknown")
				: Component.translatable("cakeconfighub.cloud.ui.slots", Math.max(0, o.used()), o.max(), CloudService.shownDay(o.keptUntil()));
		return when.copy().append(" · ").append(slots).withStyle(ChatFormatting.GRAY);
	}

	/** The Cloud tab's text: signed out = the hint and notes; signed in = who, and the profile rows. */
	private void renderCloud(GuiGraphics g, int x) {
		if (cloudConfig == null || cloudOverview == null) {
			return;
		}
		if (!cloudConfig.paired()) {
			int max = cloudOverview.max() > 0 ? cloudOverview.max() : 3;
			int y = 34;
			for (var l : font.split(Component.translatable("cakeconfighub.cloud.screen.hint", max), 310)) {
				g.drawString(font, l, x, y, 0xFFC8C8C8);
				y += 10;
			}
			int sy = cloudServerY();
			g.drawString(font, Component.translatable("cakeconfighub.cloud.screen.server"), x, sy - 11, 0xFFFFFFFF);
			int hintRoom = Api.OFFICIAL_SERVER.isEmpty() ? 310 : 204;
			g.drawString(font, font.plainSubstrByWidth(Component.translatable("cakeconfighub.cloud.ui.serverHint").getString(), hintRoom), x, sy + 26, 0xFF8A8A8A);
			g.drawString(font, font.plainSubstrByWidth(Component.translatable(cloudShowCode ? "cakeconfighub.cloud.screen.code" : "cakeconfighub.cloud.ui.keyLabel").getString(), 310),
					x, cloudCodeY() - 11, 0xFFFFFFFF);
			int ny = cloudCodeY() + 24;
			for (var l : font.split(cloudNote(), 310)) {
				g.drawString(font, l, x, ny, 0xFFAAAAAA);
				ny += 10;
			}
			return;
		}
		String label = Api.cleanText(cloudConfig.label, Api.MAX_SHOWN);
		String server = Api.cleanText(cloudConfig.server, Api.MAX_SHOWN);
		g.fill(x + 2, 41, x + 8, 47, 0xFF55FFFF);
		String who = Component.translatable("cakeconfighub.cloud.ui.signedIn", label.isEmpty() ? "?" : label, server).getString();
		g.drawString(font, font.plainSubstrByWidth(who, 192), x + 14, 40, 0xFFFFFFFF);
		g.drawString(font, font.plainSubstrByWidth(Component.translatable("cakeconfighub.cloud.ui.profiles").getString(), 310), x, 60, 0xFFC8C8C8);
		List<CloudService.ProfileView> list = cloudOverview.profiles();
		if (list.isEmpty()) {
			int ey = CLOUD_LIST_TOP + 6;
			for (var l : font.split(Component.translatable("cakeconfighub.cloud.screen.no_profiles"), 310)) {
				g.drawString(font, l, x, ey, 0xFFA0A0A0);
				ey += 10;
			}
		}
		int rows = cloudVisibleRows();
		for (int i = scroll; i < Math.min(list.size(), scroll + rows); i++) {
			CloudService.ProfileView p = list.get(i);
			int y = CLOUD_LIST_TOP + (i - scroll) * ROW;
			int nx = x + 26;
			String name = JoinOffer.display(p.name());
			if (p.name().equalsIgnoreCase(String.valueOf(cloudOverview.favorite()))) {
				name += " ★";
			}
			boolean replace = cloudWaiting(p) && cloudOverview.max() > 0;
			int stateEnd = replace ? x + 186 : x + 310;
			String shownName = font.plainSubstrByWidth(name, Math.max(40, (stateEnd - nx) / 2));
			g.drawString(font, shownName, nx, y + 6, p.local() ? 0xFFFFFFFF : 0xFFA0A0A0);
			Component state;
			int sc;
			if (!p.local()) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.serverOnly", p.slot());
				sc = 0xFF55FFFF;
			} else if (!p.ticked()) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.local");
				sc = 0xFF8A8A8A;
			} else if (p.slot() > 0) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.synced", p.slot());
				sc = 0xFF80FF80;
			} else if (cloudWaiting(p)) {
				state = Component.translatable("cakeconfighub.cloud.ui.row.waiting");
				sc = 0xFFFFFF55;
			} else {
				state = Component.translatable("cakeconfighub.cloud.ui.row.next");
				sc = 0xFF80FF80;
			}
			int sx = nx + font.width(shownName) + 8;
			g.drawString(font, font.plainSubstrByWidth(state.getString(), Math.max(0, stateEnd - sx)), sx, y + 6, sc);
		}
		ConfigHubModScreen.scrollbar(g, x + 314, CLOUD_LIST_TOP, rows * ROW - 2, scroll, rows, list.size());
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		int x = left();
		g.drawCenteredString(font, title, width / 2, 6, 0xFFFFFFFF);
		boolean working = tab == Tab.CLOUD && Cloud.enabled() && Cloud.busy();
		Component line = working ? Component.translatable("cakeconfighub.cloud.working") : message != null ? message : tab == Tab.CLOUD ? cloudLine() : statusLine();
		int color = working ? 0xFFFFFF55 : message != null ? messageColor : 0xFFFFFFFF;
		g.drawCenteredString(font, Component.literal(font.plainSubstrByWidth(SafeText.display(line.getString()), width - 20)).withStyle(line.getStyle()), width / 2, 20, color);
		switch (tab) {
			case SETTINGS -> {
				if (!SharedSettings.enabled()) {
					g.drawString(font, Component.translatable("cakeconfighub.shared.join.title"), x, 36, 0xFFFFFFFF);
					int y = 122;
					for (var l : font.split(Component.translatable("cakeconfighub.shared.join.hint"), 310)) {
						if (y > listBottom() - 10) {
							break;
						}
						g.drawString(font, l, x, y, 0xFFA0A0A0);
						y += 10;
					}
				} else {
					renderRows(g, x, mouseX, mouseY);
				}
			}
			case PROFILES -> {
				SharedDirs.Resolved where = SharedSettings.cakeFolder();
				String folder = Storages.FOLDER.equals(SharedSettings.state().storage)
						? Component.translatable("cakeconfighub.shared.folder", where.root().toString(),
						Component.translatable("cakeconfighub.shared.folder.source." + where.source().name().toLowerCase(Locale.ROOT))).getString()
						: "";
				// a long path keeps its end (the folder's own name)
				String shown = font.width(folder) <= 310 ? folder : "…" + font.plainSubstrByWidth(folder, 300, true);
				g.drawString(font, shown, x, 58, 0xFFA0A0A0);
				g.drawString(font, font.plainSubstrByWidth(Component.translatable("cakeconfighub.shared.label").getString(), 152), x, 76, 0xFFFFFFFF);
			}
			case CLOUD -> renderCloud(g, x);
			case BACKUPS -> {
				if (backups.isEmpty()) {
					g.drawString(font, Component.translatable("cakeconfighub.shared.backups.none"), x, listTop() + 6, 0xFFA0A0A0);
				}
				for (int i = scroll; i < Math.min(backups.size(), scroll + visibleRows()); i++) {
					Backups.Backup b = backups.get(i);
					int y = listTop() + (i - scroll) * ROW;
					String t = SafeText.display(Component.translatable("cakeconfighub.shared.backup.row", WHEN.format(b.made()), b.reason(), b.files().size()).getString());
					g.drawString(font, font.plainSubstrByWidth(t, 244), x, y + 6, 0xFFFFFFFF);
					if (mouseX >= x && mouseX < x + 244 && mouseY >= y && mouseY < y + 20 && !b.files().isEmpty()) {
						List<Component> tip = new ArrayList<>();
						b.files().forEach(f -> tip.add(Component.literal(f)));
						g.setTooltipForNextFrame(font, tip, java.util.Optional.empty(), mouseX, mouseY);
					}
				}
				ConfigHubModScreen.scrollbar(g, x + 314, listTop(), visibleRows() * ROW - 2, scroll, visibleRows(), backups.size());
			}
			case LOG -> {
				if (logLines.isEmpty()) {
					g.drawString(font, Component.translatable("cakeconfighub.shared.log.empty"), x, listTop() + 6, 0xFFA0A0A0);
				}
				int lines = (listBottom() - listTop()) / 10;
				int max = Math.max(0, logLines.size() - lines);
				int first = Math.max(0, max - scroll);
				for (int i = 0; i < lines && first + i < logLines.size(); i++) {
					String l = logLines.get(first + i);
					g.drawString(font, font.plainSubstrByWidth(l, width - 20), 10, listTop() + i * 10, isProblem(l) ? 0xFFFF8080 : 0xFFD0D0D0);
				}
			}
		}
	}

	private void renderRows(GuiGraphics g, int x, int mouseX, int mouseY) {
		List<SharedSettings.Row> shown = shownRows();
		if (shown.isEmpty()) {
			g.drawString(font, Component.translatable("cakeconfighub.shared.none"), x, listTop() + 6, 0xFFA0A0A0);
		}
		for (int i = scroll; i < Math.min(shown.size(), scroll + visibleRows()); i++) {
			SharedSettings.Row r = shown.get(i);
			int y = listTop() + (i - scroll) * ROW;
			boolean off = profile != null && !profile.group(r.local().group());
			String value = show(r.local().value());
			boolean differs = r.entry() != null && !r.entry().value().same(r.local().value());
			int valueW = Math.min(80, font.width(value) + (differs ? 8 : 0));
			g.drawString(font, font.plainSubstrByWidth(text(r.local().label()).getString(), 190 - valueW - 6), x, y + 6,
					r.pinned() || off ? 0xFF808080 : 0xFFFFFFFF);
			g.drawString(font, font.plainSubstrByWidth(value, 80) + (differs ? " ≠" : ""), x + 190 - valueW, y + 6, differs ? 0xFFFFD060 : 0xFFA0E0A0);
			if (mouseX >= x && mouseX < x + 190 && mouseY >= y && mouseY < y + 20) {
				List<Component> tip = new ArrayList<>();
				tip.add(text(r.local().label()));
				tip.add(Component.literal(r.local().id()).withStyle(ChatFormatting.DARK_GRAY));
				tip.add(Component.translatable("cakeconfighub.shared.row.here", show(r.local().value())));
				if (r.entry() == null) {
					tip.add(Component.translatable("cakeconfighub.shared.row.noProfile").withStyle(ChatFormatting.GRAY));
				} else {
					tip.add(Component.translatable("cakeconfighub.shared.row.profile", show(r.entry().value()),
							r.entry().by() == null ? "?" : SafeText.display(SafeText.clip(r.entry().by(), SafeText.SHOWN_CHARS)), r.entry().changed() == null ? "?" : SharedSettings.ago(r.entry().changed())));
				}
				if (off) {
					tip.add(Component.translatable("cakeconfighub.shared.row.groupOff").withStyle(ChatFormatting.GRAY));
				}
				g.setTooltipForNextFrame(font, tip, java.util.Optional.empty(), mouseX, mouseY);
			}
		}
		ConfigHubModScreen.scrollbar(g, x + 314, listTop(), visibleRows() * ROW - 2, scroll, visibleRows(), shown.size());
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (tab == Tab.LOG) {
			int lines = (listBottom() - listTop()) / 10;
			int max = Math.max(0, logLines.size() - lines);
			scroll = Math.max(0, Math.min(max, scroll + (int) Math.signum(scrollY) * 3));
			return true;
		}
		int max = Math.max(0, listSize() - visibleRows());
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

	/** A sync-log line about a problem (shown red); lines keep the language they were written in. */
	private static boolean isProblem(String line) {
		return line.contains("problem") || line.contains(SharedText.tr("cakeconfighub.log.problemWord"));
	}
}
