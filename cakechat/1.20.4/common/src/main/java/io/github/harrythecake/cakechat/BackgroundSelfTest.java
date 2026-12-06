package io.github.harrythecake.cakechat;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.harrythecake.cakechat.api.ChatBackgroundApi;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Development only: {@code -Dcakechat.selftest=background} in a world (smoke.py {@code --world}). Adds made-up chat
 * lines, opens the chat and switches the main window through the background sources: resource pack (the shipped
 * sprite), own file (a generated {@code selftest.png} in config/cakechat/backgrounds/), another mod (CakeCosmetic,
 * when its jar is in run/mods: PASS only if a provider answered with a picture), none, and Automatic (= another mod
 * when one is there). Checks whether the main window drew a picture, shoots
 * {@code screenshots/cakechat-background-<source>.png}, puts the window's setting back and logs
 * "cakechat background self-test done". Sends nothing anywhere.
 */
final class BackgroundSelfTest {
	static final boolean ON = "background".equals(System.getProperty("cakechat.selftest"));
	private static final Logger LOG = LoggerFactory.getLogger("cakechat");
	private static final ChatConfig.Background[] STEPS = {
			ChatConfig.Background.PACK, ChatConfig.Background.FILE, ChatConfig.Background.COSMETIC,
			ChatConfig.Background.OFF, ChatConfig.Background.DEFAULT};
	private static int ticks = -1;
	private static int failures;
	private static ChatConfig.Background before;
	private static String beforeFile;

	private BackgroundSelfTest() {
	}

	static void tick(Minecraft mc) {
		if (ticks < 0) {
			if (mc.player == null || mc.screen != null) {
				return;
			}
			ticks = 0;
		}
		ticks++;
		ChatConfig.Window w = CakeChat.config().windows.get(0);
		if (ticks == 40) {
			before = w.background;
			beforeFile = w.backgroundFile;
			writeTestPicture();
			for (int i = 1; i <= 14; i++) {
				mc.gui.getChat().addMessage(Component.literal("<g> [ABC] Mock_Pl4yer » background test line " + i));
			}
			mc.setScreen(new ChatScreen(""));
			return;
		}
		int at = ticks - 60;
		if (at < 0) {
			return;
		}
		int i = at / 60;
		int phase = at % 60;
		if (i < STEPS.length) {
			ChatConfig.Background b = STEPS[i];
			if (phase == 0) {
				w.background = b;
				w.backgroundFile = b == ChatConfig.Background.FILE ? "selftest.png" : "";
				CakeChat.saveConfig();
				if (!(mc.screen instanceof ChatScreen)) {
					mc.setScreen(new ChatScreen(""));
				}
			} else if (phase == 45) {
				boolean expected = switch (b) {
					case PACK, FILE -> true;
					case COSMETIC, DEFAULT -> ChatBackgroundApi.hasProvider();
					default -> false;
				};
				boolean drew = ChatBackgrounds.drewMain();
				check(drew == expected, b.name().toLowerCase() + ": picture " + (drew ? "drawn" : "not drawn")
						+ (b == ChatConfig.Background.COSMETIC ? " (provider " + (ChatBackgroundApi.hasProvider() ? "present" : "absent") + ")" : ""));
				Screenshot.grab(mc.gameDirectory, "cakechat-background-" + b.name().toLowerCase() + ".png", mc.getMainRenderTarget(), msg -> {
				});
			}
		} else if (i == STEPS.length && phase == 0) {
			w.background = before;
			w.backgroundFile = beforeFile;
			CakeChat.saveConfig();
			mc.setScreen(null);
			openGalleryOnChat(mc);
		} else if (i == STEPS.length && phase == 30) {
			if (mc.screen != null) {
				Screenshot.grab(mc.gameDirectory, "cakechat-background-gallery.png", mc.getMainRenderTarget(), msg -> {
				});
			}
		} else if (i == STEPS.length && phase == 40) {
			mc.setScreen(null);
			LOG.info(failures == 0 ? "cakechat background self-test: all PASS" : "cakechat background self-test: {} FAIL", failures);
			LOG.info("cakechat background self-test done");
		}
	}

	/** With CakeCosmetic in the run: its gallery, on the Chat place (by reflection: CakeChat never depends on it). */
	private static void openGalleryOnChat(Minecraft mc) {
		try {
			Class<?> gallery = Class.forName("io.github.harrythecake.cakecosmetic.GalleryScreen");
			java.lang.reflect.Field last = gallery.getDeclaredField("lastPlace");
			last.setAccessible(true);
			last.setInt(null, 2);
			mc.setScreen((net.minecraft.client.gui.screens.Screen) gallery.getMethod("open", net.minecraft.client.gui.screens.Screen.class).invoke(null, (Object) null));
		} catch (ReflectiveOperationException | LinkageError e) {
			LOG.info("cakechat background self-test: no CakeCosmetic gallery ({})", e.toString());
		}
	}

	/** A 320x180 diagonal gradient with see-through edges, so the screenshot shows the file mode. */
	private static void writeTestPicture() {
		Path dir = ChatBackgrounds.folder();
		Path file = dir.resolve("selftest.png");
		try (NativeImage img = new NativeImage(NativeImage.Format.RGBA, 320, 180, false)) {
			for (int y = 0; y < 180; y++) {
				for (int x = 0; x < 320; x++) {
					int r = 40 + x * 160 / 320;
					int g = 20 + y * 60 / 180;
					int b = 120;
					int a = (x < 6 || y < 6 || x > 313 || y > 173) ? 60 : 200;
					img.setPixelRGBA(x, y, a << 24 | b << 16 | g << 8 | r);
				}
			}
			Files.createDirectories(dir);
			img.writeToFile(file);
		} catch (Exception e) {
			failures++;
			LOG.error("cakechat background self-test: can't write {}: {}", file, e.toString());
		}
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			LOG.info("cakechat background self-test: {} PASS", what);
		} else {
			failures++;
			LOG.error("cakechat background self-test: {} FAIL", what);
		}
	}
}
