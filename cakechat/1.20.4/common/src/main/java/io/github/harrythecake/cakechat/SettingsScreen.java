package io.github.harrythecake.cakechat;

import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.EnumControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerFieldControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.StringControllerBuilder;
import dev.isxander.yacl3.api.controller.TickBoxControllerBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** The YACL settings screen (Mod Menu or {@code /cakechat}). Every label is {@code cakechat.config.<key>}, every tooltip {@code <key>.desc}. */
public final class SettingsScreen {
	private SettingsScreen() {
	}

	/**
	 * One tab's settings on a screen of their own (the tab menu's Edit): the same options as its group in the full
	 * settings, and Remove unless it's the window's last tab. Done saves (as the full settings do) and goes back to
	 * {@code parent}; so does a confirmed Remove.
	 */
	static Screen tabScreen(Screen parent, ChatConfig.Window window, ChatConfig.Tab tab) {
		Component title = Component.translatable("cakechat.config.tab", CakeChat.tabName(tab));
		ConfigCategory.Builder category = ConfigCategory.createBuilder().name(title).options(tabOptions(tab));
		if (window.tabs.size() > 1) {
			category.option(confirmedButton(() -> parent, "tab.remove", Component.translatable("cakechat.config.tab.remove.confirm", CakeChat.tabName(tab)),
					() -> window.tabs.removeIf(t -> t == tab), true));
		}
		return YetAnotherConfigLib.createBuilder()
				.title(title)
				.category(category.build())
				.save(CakeChat::saveConfig)
				.build()
				.generateScreen(parent);
	}

	public static Screen create(Screen parent) {
		ChatConfig c = CakeChat.config();
		ChatConfig d = new ChatConfig();
		YetAnotherConfigLib.Builder builder = YetAnotherConfigLib.createBuilder()
				.title(Component.translatable("cakechat.config.title"));
		for (int w = 0; w < c.windows.size(); w++) {
			builder.category(window(parent, c, w));
		}
		return builder
				.category(ConfigCategory.createBuilder()
						.name(Component.translatable("cakechat.config.general"))
						.option(bool("windowEditing", d.windowEditing, () -> c.windowEditing, v -> c.windowEditing = v))
						.option(bool("editHudButton", d.editHudButton, () -> c.editHudButton, v -> c.editHudButton = v))
						.option(bool("addTabButton", d.addTabButton, () -> c.addTabButton, v -> c.addTabButton = v))
						.option(Option.<ChatConfig.UnreadMark>createBuilder()
								.name(Component.translatable("cakechat.config.unreadMark"))
								.description(desc("unreadMark"))
								.binding(d.unreadMark, () -> c.unreadMark, v -> c.unreadMark = v)
								.controller(o -> EnumControllerBuilder.create(o).enumClass(ChatConfig.UnreadMark.class)
										.formatValue(v -> Component.translatable("cakechat.config.unreadMark." + v.name().toLowerCase(Locale.ROOT))))
								.build())
						.option(Option.<Integer>createBuilder()
								.name(Component.translatable("cakechat.config.backgroundOpacity"))
								.description(desc("backgroundOpacity"))
								.binding(d.backgroundOpacity, () -> c.backgroundOpacity, v -> c.backgroundOpacity = v)
								.controller(o -> IntegerSliderControllerBuilder.create(o).range(0, 100).step(5)
										.formatValue(v -> Component.literal(v + "%")))
								.build())
						.option(Option.<Integer>createBuilder()
								.name(Component.translatable("cakechat.config.backgroundDim"))
								.description(desc("backgroundDim"))
								.binding(d.backgroundDim, () -> c.backgroundDim, v -> c.backgroundDim = v)
								.controller(o -> IntegerSliderControllerBuilder.create(o).range(0, 100).step(5)
										.formatValue(v -> Component.literal(v + "%")))
								.build())
						.build())
				.category(ConfigCategory.createBuilder()
						.name(Component.translatable("cakechat.config.history"))
						.option(Option.<Integer>createBuilder()
								.name(Component.translatable("cakechat.config.history.maxMessages"))
								.description(desc("history.maxMessages"))
								.binding(d.history.maxMessages, () -> c.history.maxMessages, v -> c.history.maxMessages = v)
								.controller(o -> IntegerFieldControllerBuilder.create(o).min(0))
								.build())
						.option(bool("history.keepOnDisconnect", d.history.keepOnDisconnect,
								() -> c.history.keepOnDisconnect, v -> c.history.keepOnDisconnect = v))
						.build())
				.category(ConfigCategory.createBuilder()
						.name(Component.translatable("cakechat.config.compact"))
						.option(bool("compact.enabled", d.compact.enabled, () -> c.compact.enabled, v -> c.compact.enabled = v))
						.option(Option.<String>createBuilder()
								.name(Component.translatable("cakechat.config.compact.format"))
								.description(desc("compact.format"))
								.binding(d.compact.format, () -> c.compact.format, v -> c.compact.format = v)
								.controller(StringControllerBuilder::create)
								.build())
						.option(Option.<ChatConfig.Compact.Mode>createBuilder()
								.name(Component.translatable("cakechat.config.compact.mode"))
								.description(desc("compact.mode"))
								.binding(d.compact.mode, () -> c.compact.mode, v -> c.compact.mode = v)
								.controller(o -> EnumControllerBuilder.create(o).enumClass(ChatConfig.Compact.Mode.class)
										.formatValue(v -> Component.translatable("cakechat.config.compact.mode." + v.name().toLowerCase(Locale.ROOT))))
								.build())
						.option(Option.<Integer>createBuilder()
								.name(Component.translatable("cakechat.config.compact.searchLines"))
								.description(desc("compact.searchLines"))
								.binding(d.compact.searchLines, () -> c.compact.searchLines, v -> c.compact.searchLines = v)
								.controller(o -> IntegerFieldControllerBuilder.create(o).range(1, 100))
								.build())
						.option(Option.<Integer>createBuilder()
								.name(Component.translatable("cakechat.config.compact.seconds"))
								.description(desc("compact.seconds"))
								.binding(d.compact.seconds, () -> c.compact.seconds, v -> c.compact.seconds = v)
								.controller(o -> IntegerFieldControllerBuilder.create(o).range(1, 3600))
								.build())
						.option(bool("compact.compareStyle", d.compact.compareStyle,
								() -> c.compact.compareStyle, v -> c.compact.compareStyle = v))
						.build())
				.category(ConfigCategory.createBuilder()
						.name(Component.translatable("cakechat.config.timestamps"))
						.option(bool("timestamps.enabled", d.timestamps.enabled, () -> c.timestamps.enabled, v -> c.timestamps.enabled = v))
						.option(Option.<String>createBuilder()
								.name(Component.translatable("cakechat.config.timestamps.pattern"))
								.description(desc("timestamps.pattern"))
								// an invalid pattern is refused, so the chat never fails to draw a timestamp
								.binding(d.timestamps.pattern, () -> c.timestamps.pattern,
										v -> c.timestamps.pattern = ChatConfig.Timestamps.validPattern(v) ? v : c.timestamps.pattern)
								.controller(StringControllerBuilder::create)
								.build())
						.option(Option.<ChatConfig.Timestamps.Placement>createBuilder()
								.name(Component.translatable("cakechat.config.timestamps.placement"))
								.description(desc("timestamps.placement"))
								.binding(d.timestamps.placement, () -> c.timestamps.placement, v -> c.timestamps.placement = v)
								.controller(o -> EnumControllerBuilder.create(o).enumClass(ChatConfig.Timestamps.Placement.class)
										.formatValue(v -> Component.translatable("cakechat.config.timestamps.placement." + v.name().toLowerCase(Locale.ROOT))))
								.build())
						.build())
				.category(ConfigCategory.createBuilder()
						.name(Component.translatable("cakechat.config.scroll"))
						.option(Option.<Integer>createBuilder()
								.name(Component.translatable("cakechat.config.scroll.linesPerNotch"))
								.description(desc("scroll.linesPerNotch"))
								.binding(d.scroll.linesPerNotch, () -> c.scroll.linesPerNotch, v -> c.scroll.linesPerNotch = v)
								.controller(o -> IntegerFieldControllerBuilder.create(o).range(1, 50))
								.build())
						.option(bool("scroll.invert", d.scroll.invert, () -> c.scroll.invert, v -> c.scroll.invert = v))
						.option(bool("scroll.scrollbar", d.scroll.scrollbar, () -> c.scroll.scrollbar, v -> c.scroll.scrollbar = v))
						.build())
				.save(CakeChat::saveConfig)
				.build()
				.generateScreen(parent);
	}

	/** One window: its tabs (a group each) and buttons that add or remove tabs and windows. */
	private static ConfigCategory window(Screen parent, ChatConfig c, int w) {
		ChatConfig.Window window = c.windows.get(w);
		ConfigCategory.Builder category = ConfigCategory.createBuilder()
				.name(Component.translatable(w == 0 ? "cakechat.config.window.main" : "cakechat.config.window", w + 1))
				.tooltip(Component.translatable("cakechat.config.window.desc"));
		for (int t = 0; t < window.tabs.size(); t++) {
			ChatConfig.Tab tab = window.tabs.get(t);
			int tabIndex = t;
			OptionGroup.Builder group = OptionGroup.createBuilder()
					.name(Component.translatable(tab.hidden ? "cakechat.config.tab.hiddenGroup" : "cakechat.config.tab", CakeChat.tabName(tab)))
					.collapsed(window.tabs.size() > 3)
					.options(tabOptions(tab));

			if (window.tabs.size() > 1) {
				group.option(confirmedButton(() -> create(parent), "tab.remove", Component.translatable("cakechat.config.tab.remove.confirm", CakeChat.tabName(tab)),
						() -> window.tabs.remove(tabIndex), true));
			}
			category.group(group.build());
		}
		ChatConfig.Window windowDefaults = new ChatConfig.Window();
		category.group(OptionGroup.createBuilder()
				.name(Component.translatable("cakechat.config.window.backgroundGroup"))
				.option(Option.<ChatConfig.Background>createBuilder()
						.name(Component.translatable("cakechat.config.window.background"))
						.description(desc("window.background"))
						.binding(windowDefaults.background, () -> window.background, v -> window.background = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(ChatConfig.Background.class)
								.formatValue(v -> Component.translatable("cakechat.config.window.background." + v.name().toLowerCase(Locale.ROOT))))
						.build())
				.option(Option.<String>createBuilder()
						.name(Component.translatable("cakechat.config.window.backgroundFile"))
						.description(OptionDescription.of(Component.translatable("cakechat.config.window.backgroundFile.desc",
								ChatBackgrounds.files().isEmpty() ? "-" : String.join(", ", ChatBackgrounds.files()))))
						// a name with folders in it is refused, so only files in config/cakechat/backgrounds/ are ever read
						.binding(windowDefaults.backgroundFile, () -> window.backgroundFile,
								v -> window.backgroundFile = ChatConfig.backgroundFileError(v.strip()) == null ? v.strip() : window.backgroundFile)
						.controller(StringControllerBuilder::create)
						.build())
				.build());
		category.option(button(parent, "tab.add", () -> window.tabs.add(ChatConfig.Tab.named(
				Component.translatable("cakechat.config.tab.newName").getString(), ""))));
		category.option(button(parent, "window.resetSize", () -> {
			if (w == 0) {
				window.width = window.height = window.unfocusedHeight = -1;
			} else {
				ChatConfig.Window fresh = ChatConfig.Window.extra(w);
				window.width = fresh.width;
				window.height = fresh.height;
				window.unfocusedHeight = fresh.unfocusedHeight;
			}
		}));
		category.option(button(parent, "window.add", () -> c.windows.add(ChatConfig.Window.extra(c.windows.size()))));
		if (w > 0) {
			category.option(confirmedButton(() -> create(parent), "window.remove", Component.translatable("cakechat.config.window.remove.confirm", w + 1),
					() -> c.windows.remove(w), true));
		}
		return category.build();
	}

	/** A tab's settings, for its group in the window page and for its own screen (the tab menu's Edit). */
	private static List<Option<?>> tabOptions(ChatConfig.Tab tab) {
		// reset = this tab's shipped default (or the tab as it is now, if the player added it), never a blank "All" tab
		ChatConfig.Tab defaults = tab.resetTarget();
		List<Option<?>> options = new ArrayList<>();
		options.add(Option.<String>createBuilder()
				.name(Component.translatable("cakechat.config.tab.name"))
				.description(desc("tab.name"))
				// the default tabs keep their translation key until renamed
				.binding(CakeChat.tabName(defaults), () -> CakeChat.tabName(tab),
						// a reset to a default tab's shown name gives back its translation key (it follows the language again)
						v -> tab.name = v.isBlank() || v.equals(CakeChat.tabName(tab)) ? tab.name
								: v.equals(CakeChat.tabName(defaults)) ? defaults.name : v)
				.controller(StringControllerBuilder::create)
				.build());
		options.add(Option.<String>createBuilder()
				.name(Component.translatable("cakechat.config.tab.pattern"))
				.description(patternDesc(tab.pattern))
				// an invalid regex is refused, so a tab never silently shows nothing
				.binding(defaults.pattern, () -> tab.pattern, v -> tab.pattern = TabRules.patternError(v) == null ? v : tab.pattern)
				.controller(StringControllerBuilder::create)
				.build());
		options.add(Option.<Integer>createBuilder()
				.name(Component.translatable("cakechat.config.tab.priority"))
				.description(desc("tab.priority"))
				.binding(defaults.priority, () -> tab.priority, v -> tab.priority = v)
				.controller(o -> IntegerFieldControllerBuilder.create(o).range(-1000, 1000))
				.build());
		options.add(bool("tab.skipOthers", defaults.skipOthers, () -> tab.skipOthers, v -> tab.skipOthers = v));
		options.add(bool("tab.alwaysAdd", defaults.alwaysAdd, () -> tab.alwaysAdd, v -> tab.alwaysAdd = v));
		options.add(Option.<String>createBuilder()
				.name(Component.translatable("cakechat.config.tab.prefix"))
				.description(desc("tab.prefix"))
				.binding(defaults.prefix, () -> tab.prefix, v -> tab.prefix = v)
				.controller(StringControllerBuilder::create)
				.build());
		options.add(Option.<String>createBuilder()
				.name(Component.translatable("cakechat.config.tab.channel"))
				.description(desc("tab.channel"))
				.binding(defaults.channel, () -> tab.channel, v -> tab.channel = v.strip())
				.controller(StringControllerBuilder::create)
				.build());
		options.add(Option.<String>createBuilder()
				.name(Component.translatable("cakechat.config.tab.server"))
				.description(desc("tab.server"))
				.binding(defaults.server, () -> tab.server, v -> tab.server = TabRules.patternError(v) == null ? v : tab.server)
				.controller(StringControllerBuilder::create)
				.build());
		options.add(Option.<ChatConfig.TabMark>createBuilder()
				.name(Component.translatable("cakechat.config.tab.unreadMark"))
				.description(desc("tab.unreadMark"))
				.binding(defaults.unreadMark, () -> tab.unreadMark, v -> tab.unreadMark = v)
				.controller(o -> EnumControllerBuilder.create(o).enumClass(ChatConfig.TabMark.class)
						.formatValue(v -> v == ChatConfig.TabMark.DEFAULT
								? Component.translatable("cakechat.config.tab.unreadMark.default")
								: Component.translatable("cakechat.config.unreadMark." + v.name().toLowerCase(Locale.ROOT))))
				.build());
		// reset = shown and not muted, also for a tab the player added (its reset target is itself)
		options.add(bool("tab.muted", false, () -> tab.muted, v -> tab.muted = v));
		options.add(bool("tab.hidden", false, () -> tab.hidden, v -> tab.hidden = v));
		return options;
	}

	/**
	 * A button that changes the windows or tabs: unsaved edits are saved first, then the change is saved and the
	 * screen rebuilt (YACL can't add or remove options on an open screen).
	 */
	private static ButtonOption button(Screen parent, String key, Runnable change) {
		return ButtonOption.createBuilder()
				.name(Component.translatable("cakechat.config." + key))
				.description(desc(key))
				.action((screen, option) -> {
					if (screen.pendingChanges()) {
						screen.finishOrSave();
					}
					change.run();
					CakeChat.saveConfig();
					Minecraft.getInstance().setScreen(create(parent));
				})
				.build();
	}

	/**
	 * Like {@link #button}, for removing or replacing things: Minecraft's confirm screen first. Cancel goes back to the
	 * same settings screen as it was; confirming makes the change and opens {@code after} (the settings rebuilt).
	 */
	private static ButtonOption confirmedButton(Supplier<Screen> after, String key, Component question, Runnable change, boolean available) {
		return ButtonOption.createBuilder()
				.name(Component.translatable("cakechat.config." + key).withStyle(available ? ChatFormatting.RED : ChatFormatting.GRAY))
				.description(desc(key))
				.available(available)
				.action((screen, option) -> {
					Minecraft client = Minecraft.getInstance();
					client.setScreen(new ConfirmScreen(confirmed -> {
						if (!confirmed) {
							client.setScreen(screen);
							return;
						}
						if (screen.pendingChanges()) {
							screen.finishOrSave();
						}
						change.run();
						CakeChat.saveConfig();
						client.setScreen(after.get());
					}, question, Component.translatable("cakechat.config." + key + ".confirm.message"),
							Component.translatable("cakechat.config." + key).withStyle(ChatFormatting.RED), CommonComponents.GUI_CANCEL));
				})
				.build();
	}

	/** The pattern's tooltip, with the regex error first when the saved pattern is somehow invalid. */
	private static OptionDescription patternDesc(String pattern) {
		String error = TabRules.patternError(pattern);
		Component text = Component.translatable("cakechat.config.tab.pattern.desc");
		if (error != null) {
			text = Component.empty().append(Component.translatable("cakechat.config.tab.pattern.invalid", error).withStyle(ChatFormatting.RED))
					.append("\n\n").append(text);
		}
		return OptionDescription.of(text);
	}

	private static Option<Boolean> bool(String key, boolean def, Supplier<Boolean> get, Consumer<Boolean> set) {
		return Option.<Boolean>createBuilder()
				.name(Component.translatable("cakechat.config." + key))
				.description(desc(key))
				.binding(def, get, set)
				.controller(TickBoxControllerBuilder::create)
				.build();
	}

	private static OptionDescription desc(String key) {
		return OptionDescription.of(Component.translatable("cakechat.config." + key + ".desc"));
	}
}
