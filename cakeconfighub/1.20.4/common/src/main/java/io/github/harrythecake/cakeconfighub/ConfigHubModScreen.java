package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.CakeWidgets.Icon;
import io.github.harrythecake.cakeconfighub.CakeWidgets.Tint;
import io.github.harrythecake.cakeconfighub.CakeWidgets.TintButton;
import io.github.harrythecake.cakeconfighub.configmap.ConfigDoc;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.ConfigReloads;
import io.github.harrythecake.cakeconfighub.configmap.HubModel;
import io.github.harrythecake.cakeconfighub.shared.ProfileException;
import io.github.harrythecake.cakeconfighub.shared.SafeText;
import io.github.harrythecake.cakeconfighub.shared.SettingTree;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One mod's options on the config hub (redesigned 2026-12-09): the same tree as the Shared settings page, its sections
 * as folders with a check box (what travels with the profile; hidden while shared settings are off here, with one quiet
 * line saying joining a profile lets you choose), each option with its real control (toggle, choice, slider, text,
 * colour), Reset only on rows that differ from the reset value, a gold ◆ on options the pack sets, Reset this mod /
 * Cancel / Save. Save writes the mod's file (value by value), asks the mod to reload it (else "after a restart") and
 * stores the boxes and This PC marks changed here (Cancel drops them with the unsaved values).
 */
public final class ConfigHubModScreen extends Screen implements SettingTreeList.Host {
	private static final int CONTROL_W = 150;
	private final Screen parent;
	private final HubModel model;
	private final HubModel.Mod mod;
	private final SettingTree.Node root;
	private final Map<String, ConfigMap.Option> options = new LinkedHashMap<>();
	private final Map<String, AbstractWidget> controls = new HashMap<>();
	private final Map<String, TintButton> resets = new HashMap<>();
	private final Set<String> closed = new HashSet<>();
	/** Boxes and This PC marks changed on this page (setting id → ticked / device-only), stored by Save. */
	private final Map<String, Boolean> tickEdits = new LinkedHashMap<>();
	private final Map<String, Boolean> deviceEdits = new LinkedHashMap<>();
	private SharedSettings.Marks marks = SharedSettings.Marks.OFF;
	private SettingTreeList list;
	private Component message;
	private int messageColor = 0xA0A0A0;

	public ConfigHubModScreen(Screen parent, HubModel model, HubModel.Mod mod) {
		super(ConfigHubScreen.text(mod.map.title));
		this.parent = parent;
		this.model = model;
		this.mod = mod;
		List<SettingTree.Item> items = new ArrayList<>();
		for (ConfigMap.Section s : mod.map.sections) {
			for (ConfigMap.Option o : s.options()) {
				options.put(o.key, o);
				items.add(new SettingTree.Item(o.key, s.title() == null || s.title().isBlank() ? List.of() : List.of(s.title())));
			}
		}
		this.root = SettingTree.build(items);
	}

	private int contentLeft() {
		return Math.max(8, (width - 620) / 2);
	}

	@Override
	protected void init() {
		marks = SharedSettings.marks();
		int x = contentLeft(), w = width - 2 * x;
		int bottom = height - 56;
		if (list == null) {
			list = new SettingTreeList(minecraft, this, x, 32, w, Math.max(24, bottom - 32));
		} else {
			list.setRectangle(w, Math.max(24, bottom - 32), x, 32);
			list.refill();
		}
		addRenderableWidget(list);
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.hub.resetMod"), b -> {
			model.resetMod(mod);
			refreshControls();
		}, Tint.NONE).at(x, height - 26, 150, 20));
		addRenderableWidget(TintButton.of(CommonComponents.GUI_CANCEL, b -> onClose(), Tint.NONE).at(x + w - 150 - 4 - 98, height - 26, 98, 20));
		addRenderableWidget(TintButton.of(Component.translatable("cakeconfighub.hub.save"), b -> save(), Tint.GREEN).at(x + w - 150, height - 26, 150, 20));
	}

	// ---- the tree (SettingTreeList.Host) ----

	private String shareId(String key) {
		ConfigMap.Option o = options.get(key);
		return o == null ? null : ConfigHubScreen.shareId(mod, o);
	}

	@Override
	public SettingTree.Node root() {
		return root;
	}

	@Override
	public boolean open(SettingTree.Node folder) {
		return !closed.contains(folder.id);
	}

	@Override
	public void setOpen(SettingTree.Node folder, boolean open) {
		if (open) {
			closed.remove(folder.id);
		} else {
			closed.add(folder.id);
		}
	}

	@Override
	public boolean shown(SettingTree.Node n) {
		return true;
	}

	@Override
	public boolean checks() {
		return marks.on();
	}

	@Override
	public boolean hasCheck(String key) {
		return shareId(key) != null;
	}

	@Override
	public boolean ticked(String key) {
		String id = shareId(key);
		return id != null && tickEdits.getOrDefault(id, marks.ticked(id));
	}

	@Override
	public void setTicked(List<String> keys, boolean ticked) {
		for (String key : keys) {
			String id = shareId(key);
			if (id != null) {
				tickEdits.put(id, ticked);
			}
		}
		message = null;
	}

	@Override
	public boolean deviceColumn() {
		return marks.showThisPc();
	}

	@Override
	public boolean deviceOnly(String key) {
		String id = shareId(key);
		return id != null && deviceEdits.getOrDefault(id, marks.deviceOnly(id, options.get(key).share.device()));
	}

	@Override
	public void setDeviceOnly(List<String> keys, boolean on) {
		for (String key : keys) {
			String id = shareId(key);
			if (id != null) {
				deviceEdits.put(id, on);
			}
		}
		message = null;
	}

	@Override
	public Component folderName(SettingTree.Node folder) {
		return ConfigHubScreen.text(folder.name);
	}

	@Override
	public Component folderNote(SettingTree.Node folder, int travel, int total) {
		return travel < 0 ? null : Component.translatable("cakeconfighub.ui.folder.noteNoFile", travel, total);
	}

	@Override
	public Component leafName(String key) {
		ConfigMap.Option o = options.get(key);
		Component label = ConfigHubScreen.text(o.label);
		if (model.packDefault(mod, o) != null) {
			label = label.copy().append(Component.literal(" ◆").withStyle(ChatFormatting.GOLD));
		}
		if (o.share.gameplay()) {
			label = label.copy().append(Component.literal(" ⚔").withStyle(ChatFormatting.AQUA));
		}
		if (unsaved(o)) {
			label = Component.literal("* ").withStyle(ChatFormatting.YELLOW).append(label);
		}
		return label;
	}

	private boolean unsaved(ConfigMap.Option o) {
		return mod.dirty() && model.value(mod, o) != null && !ConfigDoc.same(model.value(mod, o), mod.file.read(o));
	}

	@Override
	public List<Component> leafTooltip(String key) {
		ConfigMap.Option o = options.get(key);
		List<Component> tip = new ArrayList<>();
		tip.add(ConfigHubScreen.text(o.label));
		Object pack = model.packDefault(mod, o);
		if (pack != null) {
			tip.add(Component.translatable("cakeconfighub.hub.packDefault", display(o, pack)).withStyle(ChatFormatting.GOLD));
		}
		if (o.share.gameplay()) {
			tip.add(Component.translatable("cakeconfighub.hub.gameplay").withStyle(ChatFormatting.AQUA));
		}
		return tip;
	}

	@Override
	public AbstractWidget control(String key) {
		return controls.computeIfAbsent(key, k -> makeControl(options.get(k)));
	}

	@Override
	public AbstractWidget reset(String key) {
		return resets.computeIfAbsent(key, k -> {
			ConfigMap.Option o = options.get(k);
			TintButton r = TintButton.of(Component.translatable("cakeconfighub.hub.reset"), b -> {
				model.reset(mod, o);
				refreshControls();
			}, Tint.NONE).at(0, 0, 50, 20);
			Object reset = model.resetValue(mod, o);
			if (reset != null) {
				r.setTooltip(Tooltip.create(Component.translatable(model.packDefault(mod, o) != null
						? "cakeconfighub.hub.resetPack" : "cakeconfighub.hub.resetDefault", display(o, reset))));
			}
			return r;
		});
	}

	/** Whether an option's value differs from what Reset would set (only then its Reset shows). */
	private boolean differs(ConfigMap.Option o) {
		Object reset = model.resetValue(mod, o);
		return reset != null && !ConfigDoc.same(reset, model.value(mod, o));
	}

	/** The controls show the model's values again (after Reset / Reset this mod). */
	private void refreshControls() {
		controls.clear();
		message = null;
		list.refill();
	}

	// ---- controls ----

	/** The control for one option, showing the current (or unsaved) value. */
	private AbstractWidget makeControl(ConfigMap.Option o) {
		Object v = model.value(mod, o);
		int w = CONTROL_W;
		switch (o.kind) {
			case BOOL:
				return CycleButton.onOffBuilder(Boolean.TRUE.equals(v)).displayOnlyValue()
						.create(0, 0, w, 20, ConfigHubScreen.text(o.label), (b, value) -> changed(o, value));
			case ENUM: {
				List<Object> values = new ArrayList<>();
				o.choices.forEach(c -> values.add(c.value()));
				Object initial = values.stream().filter(c -> ConfigDoc.same(c, v)).findFirst().orElse(values.get(0));
				return CycleButton.<Object>builder(c -> ConfigHubScreen.text(choiceLabel(o, c))).withValues(values)
						.withInitialValue(initial).displayOnlyValue()
						.create(0, 0, w, 20, ConfigHubScreen.text(o.label), (b, value) -> changed(o, value));
			}
			case INT:
			case FLOAT:
				if (o.min != null && o.max != null && o.max > o.min) {
					return new Slider(o, w, v instanceof Number n ? n.doubleValue() : o.min);
				}
				return textBox(o, w, v == null ? "" : display(o, v).getString());
			case COLOUR:
				return textBox(o, w, v == null ? "" : display(o, v).getString());
			default:
				return textBox(o, w, v == null ? "" : v.toString());
		}
	}

	private EditBox textBox(ConfigMap.Option o, int w, String text) {
		EditBox box = new EditBox(font, 0, 0, w, 20, ConfigHubScreen.text(o.label)) {
			@Override
			public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
				super.renderWidget(g, mouseX, mouseY, delta);
				if (o.kind == ConfigMap.Kind.COLOUR && model.value(mod, o) instanceof Number c) {
					int sx = getX() + getWidth() - 18;
					g.fill(sx, getY() + 3, sx + 14, getY() + 17, 0xFF000000);
					g.fill(sx + 1, getY() + 4, sx + 13, getY() + 16, 0xFF000000 | (int) (c.longValue() & 0xFFFFFF));
				}
			}
		};
		box.setMaxLength(256);
		box.setValue(text);
		box.setResponder(s -> {
			Object typed = parse(o, s);
			boolean ok = typed != null && model.set(mod, o, typed);
			box.setTextColor(ok || s.isEmpty() ? 0xE0E0E0 : 0xFF6060);
			message = null;
		});
		return box;
	}

	/** Text typed into a box as the option's type, or null. */
	private static Object parse(ConfigMap.Option o, String s) {
		String t = s.trim();
		if (t.isEmpty()) {
			return null;
		}
		return switch (o.kind) {
			case STRING -> s;
			case COLOUR -> o.read(t.startsWith("#") ? t : "#" + t);
			default -> o.read(t);
		};
	}

	private void changed(ConfigMap.Option o, Object typed) {
		model.set(mod, o, typed);
		message = null;
	}

	private static String choiceLabel(ConfigMap.Option o, Object value) {
		return o.choices.stream().filter(c -> ConfigDoc.same(c.value(), value)).map(ConfigMap.Choice::label).findFirst()
				.orElse(String.valueOf(value));
	}

	/** A typed value as the player reads it (a choice's label, a colour as #RRGGBB, numbers without a stray ".0"). */
	static Component display(ConfigMap.Option o, Object v) {
		return switch (o.kind) {
			case ENUM -> ConfigHubScreen.text(choiceLabel(o, v));
			case BOOL -> Boolean.TRUE.equals(v) ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
			case COLOUR -> Component.literal(o.alpha ? String.format("#%08X", ((Number) v).longValue())
					: String.format("#%06X", ((Number) v).longValue() & 0xFFFFFF));
			case INT -> Component.literal(String.valueOf(((Number) v).longValue()));
			case FLOAT -> Component.literal(trim(((Number) v).doubleValue()));
			default -> Component.literal(String.valueOf(v));
		};
	}

	private static String trim(double d) {
		String s = String.format(java.util.Locale.ROOT, "%.3f", d);
		return s.replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	// ---- save ----

	void save() {
		boolean marked = saveMarks();
		List<HubModel.Saved> results = model.save();
		if (results.isEmpty()) {
			message = marked ? Component.translatable("cakeconfighub.ui.mod.savedSharing") : Component.translatable("cakeconfighub.hub.nothing");
			messageColor = marked ? 0x80FF80 : 0xA0A0A0;
			return;
		}
		HubModel.Saved r = results.stream().filter(s -> s.mod() == mod).findFirst().orElse(results.get(0));
		if (!r.ok()) {
			message = Component.translatable("cakeconfighub.hub.failed", r.problem());
			messageColor = 0xFF6060;
			return;
		}
		boolean reloaded = ConfigReloads.reload(mod.modId);
		message = reloaded ? Component.translatable("cakeconfighub.hub.reloaded", ConfigHubScreen.text(mod.map.title))
				: Component.translatable("cakeconfighub.hub.restart");
		messageColor = reloaded ? 0x80FF80 : 0xFFD060;
		controls.clear();
		list.refill();
	}

	/** Stores the boxes (pins) and This PC marks changed here; true when anything changed. */
	private boolean saveMarks() {
		if (!marks.on() || (tickEdits.isEmpty() && deviceEdits.isEmpty())) {
			tickEdits.clear();
			deviceEdits.clear();
			return false;
		}
		List<String> pin = new ArrayList<>(), unpin = new ArrayList<>();
		tickEdits.forEach((id, t) -> (t ? unpin : pin).add(id));
		SharedSettings.setPinned(pin, true);
		SharedSettings.setPinned(unpin, false);
		Map<String, Boolean> device = new LinkedHashMap<>();
		deviceEdits.forEach((id, on) -> {
			ConfigMap.Option o = options.values().stream().filter(op -> id.equals(ConfigHubScreen.shareId(mod, op))).findFirst().orElse(null);
			device.put(id, o != null && on == o.share.device() ? null : on);
		});
		try {
			SharedSettings.setDeviceOnly(device);
		} catch (ProfileException e) {
			message = Component.translatable("cakeconfighub.shared.problem", SafeText.display(String.valueOf(e.getMessage())));
		}
		tickEdits.clear();
		deviceEdits.clear();
		marks = SharedSettings.marks();
		return true;
	}

	/** The last save's result, for the self-test. */
	Component message() {
		return message;
	}

	HubModel.Mod mod() {
		return mod;
	}

	/** For the self-test: the tree list. */
	SettingTreeList list() {
		return list;
	}

	// ---- drawing ----

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY) || list.mouseScrolled(list.getX() + 1, list.getY() + 1, scrollX, scrollY);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		resets.forEach((key, b) -> b.visible = differs(options.get(key)));
		super.render(g, mouseX, mouseY, delta);
		int x = contentLeft(), w = width - 2 * x;
		g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
		String file = Path.of(mod.map.file).getFileName().toString();
		Component sub;
		if (marks.on()) {
			List<String> ids = options.keySet().stream().filter(this::hasCheck).toList();
			long travel = ids.stream().filter(this::ticked).count();
			sub = Component.translatable("cakeconfighub.ui.mod.sub.on", file, travel, ids.size(), SafeText.display(SharedSettings.state().profile));
		} else {
			sub = Component.translatable("cakeconfighub.ui.mod.sub.off", file);
		}
		g.drawCenteredString(font, CakeWidgets.clip(font, sub.getString(), w), width / 2, 20, 0xAAAAAA);
		// legend
		int ly = height - 50;
		int lx = x + 2;
		if (marks.on()) {
			lx = legendBox(g, lx, ly, Tint.GREEN, Icon.TICK, Component.translatable("cakeconfighub.ui.legend.travels"));
			lx = legendBox(g, lx, ly, Tint.NONE, null, Component.translatable("cakeconfighub.ui.legend.stays"));
		}
		g.drawString(font, "◆", lx, ly + 2, 0xFFAA00, false);
		lx += font.width("◆") + 4;
		Component pack = Component.translatable("cakeconfighub.ui.legend.pack");
		g.drawString(font, pack, lx, ly + 2, 0xC8C8C8, false);
		lx += font.width(pack) + 14;
		Component note = marks.on() ? Component.translatable("cakeconfighub.ui.legend.reset") : Component.translatable("cakeconfighub.ui.mod.offLine");
		g.drawString(font, CakeWidgets.clip(font, note.getString(), x + w - lx), lx, ly + 2, 0x8A8A8A, false);
		// the save result or unsaved changes
		if (message != null) {
			g.drawCenteredString(font, CakeWidgets.clip(font, message.getString(), w), width / 2, height - 38, messageColor);
		} else if (mod.dirty() || !tickEdits.isEmpty() || !deviceEdits.isEmpty()) {
			g.drawCenteredString(font, Component.translatable("cakeconfighub.hub.unsaved"), width / 2, height - 38, 0xFFD060);
		}
	}

	/** One legend entry: a small button face (with its icon) and the text; returns the x after it. */
	static int legendBox(GuiGraphics g, int x, int y, Tint tint, Icon icon, Component text) {
		var font = net.minecraft.client.Minecraft.getInstance().font;
		CakeWidgets.face(g, x, y, 12, 12, tint, false);
		if (icon != null) {
			icon.draw(g, x, y, 12, 12, 1);
		}
		g.drawString(font, text, x + 16, y + 2, 0xC8C8C8, false);
		return x + 16 + font.width(text) + 14;
	}

	@Override
	public void onClose() {
		model.discard();
		minecraft.setScreen(parent);
	}

	/** A slider between the option's min and max, snapped to its step (int: whole numbers). */
	private final class Slider extends AbstractSliderButton {
		private final ConfigMap.Option o;

		Slider(ConfigMap.Option o, int w, double current) {
			super(0, 0, w, 20, Component.empty(), (Math.max(o.min, Math.min(o.max, current)) - o.min) / (o.max - o.min));
			this.o = o;
			updateMessage();
		}

		private Object typed() {
			double v = o.min + value * (o.max - o.min);
			double step = o.step != null && o.step > 0 ? o.step : o.kind == ConfigMap.Kind.INT ? 1 : 0;
			if (step > 0) {
				v = o.min + Math.round((v - o.min) / step) * step;
			}
			v = Math.max(o.min, Math.min(o.max, v));
			return o.kind == ConfigMap.Kind.INT ? (Object) Math.round(v) : (Object) (Math.round(v * 1e6) / 1e6);
		}

		@Override
		protected void updateMessage() {
			setMessage(display(o, typed()));
		}

		@Override
		protected void applyValue() {
			changed(o, typed());
		}
	}
}
