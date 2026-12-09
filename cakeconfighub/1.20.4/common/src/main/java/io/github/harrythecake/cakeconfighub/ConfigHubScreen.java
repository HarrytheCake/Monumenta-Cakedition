package io.github.harrythecake.cakeconfighub;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.harrythecake.cakeconfighub.configmap.ConfigHub;
import io.github.harrythecake.cakeconfighub.configmap.ConfigMap;
import io.github.harrythecake.cakeconfighub.configmap.HubModel;
import io.github.harrythecake.cakeconfighub.platform.Services;
import io.github.harrythecake.cakeconfighub.shared.MapSettings;
import io.github.harrythecake.cakeconfighub.shared.SafeText;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The config hub (ADR 0011, 0013; redesigned 2026-12-09): on top the shared-settings strip (on or off here, the
 * profile, "Shared settings…"); a search box that filters mods and their settings; one row per loaded mod that has a
 * config map (its icon, a state line, "◆ n from the pack", Shared / This PC); a mod CakeConfighub can't edit says why
 * instead of being a dead button. A row opens the mod's page ({@link ConfigHubModScreen}).
 */
public final class ConfigHubScreen extends Screen {
	private static final Map<String, Optional<ResourceLocation>> ICONS = new HashMap<>();
	private final Screen parent;
	final HubModel model;
	private String search = "";
	private ModList list;
	private EditBox searchBox;
	private SharedSettings.Marks marks = SharedSettings.Marks.OFF;
	private int sharedMods;

	public ConfigHubScreen(Screen parent) {
		super(Component.translatable("cakeconfighub.hub.title"));
		this.parent = parent;
		this.model = ConfigHub.buildHub();
	}

	static Component text(String keyOrText) {
		return Component.translatableWithFallback(keyOrText, keyOrText);
	}

	private int contentLeft() {
		return Math.max(8, (width - 600) / 2);
	}

	private int contentWidth() {
		return width - 2 * contentLeft();
	}

	@Override
	protected void init() {
		marks = SharedSettings.marks();
		sharedMods = 0;
		for (HubModel.Mod m : model.mods) {
			if (!"minecraft".equals(m.modId) && "shared".equals(sharing(m))) {
				sharedMods++;
			}
		}
		int x = contentLeft(), w = contentWidth();
		addRenderableWidget(CakeWidgets.TintButton.of(Component.translatable("cakeconfighub.hub.shared"),
				b -> minecraft.setScreen(new SharedSettingsScreen(this)), CakeWidgets.Tint.NONE).at(x + w - 155, 26, 150, 20));
		searchBox = new EditBox(font, x + 1, 59, w - 64, 18, Component.translatable("cakeconfighub.ui.hub.search"));
		searchBox.setHint(Component.translatable("cakeconfighub.ui.hub.search").withStyle(ChatFormatting.DARK_GRAY));
		searchBox.setMaxLength(64);
		searchBox.setValue(search);
		searchBox.setResponder(v -> {
			if (!v.equals(search)) {
				search = v;
				list.fill();
			}
		});
		addRenderableWidget(searchBox);
		list = new ModList(minecraft, x, 82, w, Math.max(30, height - 82 - 32));
		addRenderableWidget(list);
		addRenderableWidget(CakeWidgets.TintButton.of(CommonComponents.GUI_DONE, b -> onClose(), CakeWidgets.Tint.NONE)
				.at(width / 2 - 100, height - 26, 200, 20));
	}

	// ---- what a row says ----

	/** The setting id of a hub option if it is shared at all (the map shares it, not a gameplay option), else null. */
	static String shareId(HubModel.Mod m, ConfigMap.Option o) {
		if (!m.map.share || !o.share.on() || o.share.gameplay()) {
			return null;
		}
		return MapSettings.idOf(m.id, m.map, o);
	}

	/** "shared", "pc" (every ticked option tied to this PC), "stays" (every option unticked), or "" (off / nothing shared). */
	private String sharing(HubModel.Mod m) {
		if (!marks.on() || !m.editable()) {
			return "";
		}
		int ticked = 0, device = 0, shareable = 0;
		for (ConfigMap.Option o : m.map.options()) {
			String id = shareId(m, o);
			if (id == null) {
				continue;
			}
			shareable++;
			if (marks.ticked(id)) {
				ticked++;
				if (marks.deviceOnly(id, o.share.device())) {
					device++;
				}
			}
		}
		if (shareable == 0) {
			return "";
		}
		return ticked == 0 ? "stays" : device == ticked ? "pc" : "shared";
	}

	private Component stateLine(HubModel.Mod m) {
		if (!m.editable()) {
			if ("version".equals(m.unavailable)) {
				return Component.translatable("cakeconfighub.ui.hub.version");
			}
			return Component.translatable(m.file != null && m.file.missing ? "cakeconfighub.ui.hub.missing" : "cakeconfighub.ui.hub.broken");
		}
		int n = m.map.options().size();
		int changed = model.changedCount(m);
		Component c = changed > 0 ? Component.translatable("cakeconfighub.ui.hub.changed", n, changed)
				: Component.translatable("cakeconfighub.ui.hub.settings", n);
		return "pc".equals(sharing(m)) ? Component.translatable("cakeconfighub.ui.hub.allThisPc", c) : c;
	}

	private Component why(HubModel.Mod m) {
		return "version".equals(m.unavailable)
				? Component.translatable("cakeconfighub.hub.unsupported", m.modId, String.valueOf(m.version), m.map.versions.toString())
				: Component.literal(SafeText.display(m.unavailable));
	}

	private boolean matches(HubModel.Mod m, String q) {
		if (q.isEmpty() || text(m.map.title).getString().toLowerCase(Locale.ROOT).contains(q) || m.modId.toLowerCase(Locale.ROOT).contains(q)) {
			return true;
		}
		for (ConfigMap.Option o : m.map.options()) {
			if (text(o.label).getString().toLowerCase(Locale.ROOT).contains(q)) {
				return true;
			}
		}
		return false;
	}

	/** The mod's icon (the one its metadata names, as Mod Menu shows it), loaded once per game; null = a letter tile. */
	private static ResourceLocation icon(String modId) {
		return ICONS.computeIfAbsent(modId, id -> {
			byte[] png = Services.PLATFORM.modIcon(id, 64);
			if (png == null) {
				return Optional.empty();
			}
			try {
				NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
				ResourceLocation rl = new ResourceLocation(CakeConfighub.MOD_ID, "modicon/" + id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_"));
				Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(img));
				return Optional.of(rl);
			} catch (Exception e) {
				return Optional.empty();
			}
		}).orElse(null);
	}

	private static int tileColour(String modId) {
		int[] colours = {0x5B8C3A, 0x3A6E8C, 0x8C6A3A, 0x8C3A3A, 0x4A4A8C, 0x7A5A8C, 0x3A8C7A, 0x6E6E3A};
		return 0xFF000000 | colours[Math.floorMod(modId.hashCode(), colours.length)];
	}

	/** "Sharing is on: profile Main ★" (the name yellow; ★ when it is this PC's favorite). */
	static Component statusOn(String profile) {
		Component name = Component.literal(SafeText.display(profile)).withStyle(ChatFormatting.YELLOW);
		Component c = Component.translatable("cakeconfighub.ui.status.on", name);
		String fav = SharedSettings.device().favorite();
		if (fav != null && fav.equalsIgnoreCase(profile)) {
			c = c.copy().append(Component.literal(" ★").withStyle(ChatFormatting.GOLD));
		}
		return c;
	}

	/** A component on one line: as it is when it fits (keeps its colours), else plain and cut with "…". */
	static void line(GuiGraphics g, Font font, Component c, int x, int y, int w, int color, boolean shadow) {
		if (font.width(c) <= w) {
			g.drawString(font, c, x, y, color, shadow);
		} else {
			g.drawString(font, CakeWidgets.clip(font, c.getString(), w), x, y, color, shadow);
		}
	}

	// ---- drawing ----

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		int x = contentLeft(), w = contentWidth();
		g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
		// the shared-settings strip
		g.fill(x, 21, x + w, 51, 0x80000000);
		g.renderOutline(x, 21, w, 30, 0xFF000000);
		g.fill(x + 8, 33, x + 14, 39, marks.on() ? 0xFF55FF55 : 0xFF808080);
		Component head = marks.on() ? statusOn(SharedSettings.state().profile) : Component.translatable("cakeconfighub.ui.hub.off");
		Component sub = marks.on() ? Component.translatable("cakeconfighub.ui.hub.on.sub", sharedMods)
				: Component.translatable("cakeconfighub.ui.hub.off.sub");
		int textW = w - 155 - 28;
		line(g, font, head, x + 20, 26, textW, 0xFFFFFF, true);
		line(g, font, sub, x + 20, 38, textW, 0xAAAAAA, false);
		g.drawString(font, Component.translatable("cakeconfighub.ui.hub.count", list.shown.size(), model.mods.size()), x + w - 58, 64, 0xAAAAAA, false);
		if (model.mods.isEmpty()) {
			g.drawCenteredString(font, Component.translatable("cakeconfighub.hub.none"), width / 2, 96, 0xA0A0A0);
		}
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && getFocused() == list && list.getSelected() != null) {
			list.getSelected().open();
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public void onClose() {
		model.discard();
		minecraft.setScreen(parent);
	}

	/** For the self-test: the mods the list shows now. */
	List<HubModel.Mod> shownMods() {
		return list.shown;
	}

	/** For the self-test: types into the search box. */
	void searchFor(String q) {
		searchBox.setValue(q);
	}

	/** The mod rows: the vanilla selection list (arrow keys, Enter opens, narration). */
	final class ModList extends ObjectSelectionList<ModList.ModRow> {
		List<HubModel.Mod> shown = new ArrayList<>();

		ModList(Minecraft mc, int x, int y, int w, int h) {
			super(mc, w, h, y, 30);
			setX(x);
			fill();
		}

		void fill() {
			String q = search.toLowerCase(Locale.ROOT).trim();
			List<HubModel.Mod> out = new ArrayList<>();
			// Minecraft's own options first, then the mods as the model sorts them
			model.mods.stream().filter(m -> "minecraft".equals(m.modId) && matches(m, q)).forEach(out::add);
			model.mods.stream().filter(m -> !"minecraft".equals(m.modId) && matches(m, q)).forEach(out::add);
			shown = out;
			replaceEntries(out.stream().map(ModRow::new).toList());
			setScrollAmount(0);
		}

		@Override
		public int getRowWidth() {
			return width - 14;
		}

		@Override
		protected int getScrollbarPosition() {
			return getX() + width - 7;
		}

		@Override
		public void mouseMoved(double mouseX, double mouseY) {
		}

		final class ModRow extends ObjectSelectionList.Entry<ModRow> {
			final HubModel.Mod mod;

			ModRow(HubModel.Mod mod) {
				this.mod = mod;
			}

			void open() {
				if (mod.editable()) {
					minecraft.setScreen(new ConfigHubModScreen(ConfigHubScreen.this, model, mod));
				}
			}

			@Override
			public Component getNarration() {
				return Component.translatable("narrator.select", text(mod.map.title).copy().append(", ").append(stateLine(mod)));
			}

			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int button) {
				if (button != 0) {
					return false;
				}
				setSelected(this);
				if (mod.editable()) {
					minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
							net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
					open();
				}
				return true;
			}

			@Override
			public void render(GuiGraphics g, int index, int top, int left, int w, int h, int mouseX, int mouseY, boolean hovered, float delta) {
				boolean on = mod.editable();
				if (hovered && on) {
					g.renderOutline(left - 2, top - 2, w + 4, h, 0xFFFFFFFF);
				}
				int ix = left + 2, iy = top + (h - 4 - 20) / 2;
				if ("minecraft".equals(mod.modId)) {
					g.renderItem(new ItemStack(Items.GRASS_BLOCK), ix + 2, iy + 2);
				} else if (icon(mod.modId) != null) {
					g.blit(icon(mod.modId), ix, iy, 0, 0, 20, 20, 20, 20);
				} else {
					String title = text(mod.map.title).getString();
					int c = tileColour(mod.modId);
					g.fill(ix, iy, ix + 20, iy + 20, 0xFF000000);
					g.fill(ix + 1, iy + 1, ix + 19, iy + 19, on ? c : (c & 0x00FFFFFF) | 0x80000000);
					String letter = title.isEmpty() ? "?" : title.substring(0, title.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
					g.drawCenteredString(font, letter, ix + 10, iy + 6, on ? 0xFFFFFF : 0xA0A0A0);
				}
				int right = left + w;
				String s = sharing(mod);
				if (!s.isEmpty()) {
					Component label = Component.translatable(s.equals("pc") ? "cakeconfighub.ui.hub.thisPc"
							: s.equals("stays") ? "cakeconfighub.ui.hub.stays" : "cakeconfighub.ui.hub.shared");
					int lw = font.width(label);
					g.drawString(font, label, right - 4 - lw, top + 8, s.equals("pc") ? 0x55FFFF : s.equals("stays") ? 0xAAAAAA : 0x55FF55, false);
					right -= Math.max(lw, 40) + 12;
				}
				int pack = on ? model.packCount(mod) : 0;
				if (pack > 0) {
					Component p = Component.translatable("cakeconfighub.ui.hub.pack", pack);
					int pw = font.width(p);
					g.drawString(font, p, right - pw, top + 8, 0xFFAA00, false);
					right -= pw + 12;
				}
				int tx = ix + 28;
				g.drawString(font, CakeWidgets.clip(font, text(mod.map.title).getString(), right - tx), tx, top + 3, on ? 0xFFFFFF : 0x8A8A8A);
				g.drawString(font, CakeWidgets.clip(font, stateLine(mod).getString(), right - tx), tx, top + 14, on ? 0xAAAAAA : 0x8A8A8A, false);
				if (!on && hovered) {
					setTooltipForNextRenderPass(font.split(why(mod), 280));
				}
			}
		}
	}
}
