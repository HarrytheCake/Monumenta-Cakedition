package io.github.harrythecake.cakecloud.mc;

import io.github.harrythecake.cakecloud.CloudService;
import io.github.harrythecake.cakecloud.confighub.Confighub;
import io.github.harrythecake.cakecloud.local.CloudConfig;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * CakeCloud's settings (Mod Menu, {@code /cakecloud}): the server address, the pairing code (entered once per PC),
 * Sync now, sign out. Every button is a press; nothing happens by itself.
 */
public final class CloudScreen extends Screen {
	@Nullable
	private final Screen parent;
	private EditBox server;
	private EditBox code;
	private Button saveServer;
	private Button pair;
	private Button sync;
	private Button unpair;
	private CloudConfig config;
	private List<FormattedCharSequence> hint = List.of();
	private Component status = Component.empty();
	@Nullable
	private CloudService.Message message;

	public CloudScreen(@Nullable Screen parent) {
		super(Component.translatable("cakecloud.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		config = CakeCloudClient.service().config();
		message = CakeCloudClient.last() != null ? CakeCloudClient.last() : CakeCloudClient.service().lastResult();
		hint = font.split(Component.translatable("cakecloud.screen.hint"), Math.min(width - 40, 380));
		int left = width / 2 - 150;
		int y = 40 + hint.size() * 10;

		String typedServer = server != null ? server.getValue() : config.server;
		server = new EditBox(font, left, y + 12, 220, 20, Component.translatable("cakecloud.screen.server"));
		server.setMaxLength(100);
		server.setValue(typedServer);
		addRenderableWidget(server);
		saveServer = addRenderableWidget(Button.builder(Component.translatable("cakecloud.screen.server.save"),
				b -> press(() -> CakeCloudClient.service().setServer(server.getValue()))).bounds(left + 226, y + 12, 74, 20).build());

		y += 44;
		String typedCode = code != null ? code.getValue() : "";
		code = new EditBox(font, left, y + 12, 220, 20, Component.translatable("cakecloud.screen.code"));
		code.setMaxLength(12);
		code.setValue(typedCode);
		addRenderableWidget(code);
		pair = addRenderableWidget(Button.builder(Component.translatable("cakecloud.screen.pair"),
				b -> press(() -> CakeCloudClient.service().pair(code.getValue()))).bounds(left + 226, y + 12, 74, 20).build());

		int by = height - 28;
		sync = addRenderableWidget(Button.builder(Component.translatable("cakecloud.screen.sync"),
				b -> press(() -> CakeCloudClient.service().sync())).bounds(width / 2 - 154, by - 24, 150, 20).build());
		unpair = addRenderableWidget(Button.builder(Component.translatable("cakecloud.screen.unpair"),
				b -> press(() -> CakeCloudClient.service().unpair())).bounds(width / 2 + 4, by - 24, 150, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("cakecloud.screen.done"), b -> onClose())
				.bounds(width / 2 - 75, by, 150, 20).build());
		refresh();
	}

	private void press(java.util.function.Supplier<CloudService.Message> action) {
		if (CakeCloudClient.run(action, m -> {
			message = m;
			if (m.ok() && m.key().equals("cakecloud.pair.done")) {
				code.setValue("");
			}
			if (minecraft != null && minecraft.screen == this) {
				rebuildWidgets();
			}
		})) {
			refresh();
		}
	}

	private void refresh() {
		config = CakeCloudClient.service().config();
		CloudService.Message s = CakeCloudClient.service().status();
		status = Component.translatable(s.key(), s.args().toArray());
		boolean free = !CakeCloudClient.busy();
		saveServer.active = free;
		pair.active = free;
		sync.active = free && config.paired() && Confighub.available();
		unpair.active = free && config.paired();
	}

	/** For the self-test: types a code and presses Pair, as the player would. */
	public void testPair(String typed) {
		code.setValue(typed);
		pair.onPress();
	}

	/** For the self-test: presses Sync now. */
	public void testSync() {
		sync.onPress();
	}

	@Override
	public void tick() {
		super.tick();
		boolean free = !CakeCloudClient.busy();
		if (pair.active != free) {
			refresh();
		}
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
		int y = 30;
		for (FormattedCharSequence line : hint) {
			g.drawCenteredString(font, line, width / 2, y, 0xA0A0A0);
			y += 10;
		}
		int left = width / 2 - 150;
		g.drawString(font, Component.translatable("cakecloud.screen.server"), left, server.getY() - 11, 0xFFFFFF);
		g.drawString(font, Component.translatable("cakecloud.screen.code"), left, code.getY() - 11, 0xFFFFFF);
		int sy = code.getY() + 30;
		for (FormattedCharSequence line : font.split(status, Math.min(width - 40, 380))) {
			g.drawCenteredString(font, line, width / 2, sy, 0xFFFFFF);
			sy += 10;
		}
		if (CakeCloudClient.busy()) {
			g.drawCenteredString(font, Component.translatable("cakecloud.working"), width / 2, sy + 4, 0xFFFF55);
		} else if (message != null) {
			for (FormattedCharSequence line : font.split(CakeCloudClient.text(message), Math.min(width - 40, 380))) {
				g.drawCenteredString(font, line, width / 2, sy + 4, 0xFFFFFF);
				sy += 10;
			}
		}
		Component where = Confighub.available()
				? Component.translatable("cakecloud.screen.profiles", shown(CakeCloudClient.service().paths().cakeRoot().resolve("confighub")))
				: Component.translatable("cakecloud.screen.no_confighub");
		g.drawCenteredString(font, where, width / 2, height - 64, Confighub.available() ? 0x707070 : 0xFF5555);
	}

	/** The folder with the home folder shown as ~ (keeps the Windows user name out of screenshots). */
	static String shown(java.nio.file.Path p) {
		String s = p.toString();
		String home = System.getProperty("user.home", "");
		if (!home.isEmpty() && s.regionMatches(true, 0, home, 0, home.length())) {
			s = "~" + s.substring(home.length());
		}
		return s.replace('\\', '/');
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().setScreen(parent);
	}
}
