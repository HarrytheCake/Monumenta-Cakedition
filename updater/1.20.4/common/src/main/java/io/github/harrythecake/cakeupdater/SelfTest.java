package io.github.harrythecake.cakeupdater;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * Dev self-test ({@code -Dcakeupdater.selftest=1}, used by tools/multiloader/smoke.py with {@code --world}). After the
 * first join it shows every chat message with made-up versions (urgent, update available, "Modpack updated" with a
 * made-up changelog), the urgent toast, then clicks [Changelog] and [Backups] the way the chat screen does and checks
 * that the client ran the command (the screen opened) instead of sending it to the server. Screenshots go to the run
 * folder's screenshots/. Never schedules an update: packwiz-installer never runs, and it writes only in the game
 * folder of the dev run (a made-up changelog in config/cakeupdater/changelog/, one "import" backup).
 */
final class SelfTest {
	static final boolean ENABLED = System.getProperty("cakeupdater.selftest") != null
			&& !"commands".equals(System.getProperty("cakeupdater.selftest")); // "commands": fabric/CommandSelfTest (1.20.4)
	private static boolean started;

	private SelfTest() {}

	static void start(Minecraft client) {
		if (started) {
			return;
		}
		started = true;
		Thread thread = new Thread(() -> run(client), "CakeUpdater self-test");
		thread.setDaemon(true);
		thread.start();
	}

	private static void run(Minecraft client) {
		String mode = System.getProperty("cakeupdater.selftest");
		if ("pick".equals(mode) || "pickfull".equals(mode)) {
			pickTest(client, "pickfull".equals(mode));
			return;
		}
		if ("importlist".equals(mode)) {
			importListTest(client);
			return;
		}
		if ("music".equals(mode)) {
			musicTest(client);
			return;
		}
		int passed = 0;
		try {
			sleep(4000);
			Path changelog = CakeUpdater.gameDir().resolve("config/cakeupdater/changelog/9.9.9/en_us.md");
			Files.createDirectories(changelog.getParent());
			Files.writeString(changelog, "**Self-test**\n- A made-up change for the self-test\n- Another made-up change\n",
					StandardCharsets.UTF_8);
			String backup = CakeUpdater.backups().newImportBackup("Self-test");
			UpdateCheck.Result fake = new UpdateCheck.Result("9.9.9", "9.9.8", "selftest", true, null, null, null);
			UpdateCheck.Result urgent = fake.withWithdrawn(java.util.Map.of("en_us", "A made-up reason for the self-test"));
			on(client, () -> {
				CakeUpdater.announceUpdated(client, new Backups.Backup(backup, "update", "9.9.8", "9.9.9", false, true));
				CakeUpdater.announceUrgent(client, urgent);
				CakeUpdater.announcePack(client, fake);
				CakeUpdater.urgentAtStart = urgent;
				CakeUpdater.urgentToastShown = false;
				CakeUpdater.showUrgentToast(client);
				client.setScreen(new ChatScreen(""));
				return null;
			});
			sleep(2500);
			screenshot(client, "cakeupdater-selftest-chat.png");
			sleep(1000);
			passed += click(client, "/cakeupdater changelog", ChangelogScreen.class);
			passed += click(client, "/cakeupdater backups", BackupsScreen.class);
			on(client, () -> {
				client.setScreen(null);
				return null;
			});
			CakeUpdater.LOGGER.info("cakeupdater self-test done: {} of 2 chat buttons ran on the client", passed);
		} catch (Throwable e) {
			CakeUpdater.LOGGER.error("cakeupdater self-test failed", e);
			CakeUpdater.LOGGER.info("cakeupdater self-test done: {} of 2 chat buttons ran on the client", passed);
		}
	}

	/** Clicks a chat button with this command on an open chat screen, as a player would; 1 if the screen opened. */
	private static int click(Minecraft client, String command, Class<? extends Screen> expected) throws Exception {
		on(client, () -> {
			client.setScreen(new ChatScreen(""));
			return null;
		});
		sleep(500);
		on(client, () -> client.screen.handleComponentClicked(
				CakeUpdater.button("cakeupdater.backups.open", command, ChatFormatting.AQUA).getStyle()));
		sleep(2000);
		boolean opened = on(client, () -> expected.isInstance(client.screen));
		CakeUpdater.LOGGER.info("cakeupdater self-test: {} -> {} {}", command, expected.getSimpleName(), opened ? "opened" : "NOT opened");
		if (opened) {
			screenshot(client, "cakeupdater-selftest-" + expected.getSimpleName() + ".png");
		}
		return opened ? 1 : 0;
	}

	private static void screenshot(Minecraft client, String name) throws Exception {
		on(client, () -> {
			Screenshot.grab(client.gameDirectory, name, client.getMainRenderTarget(), message -> {});
			return null;
		});
		sleep(1000);
	}

	/**
	 * {@code -Dcakeupdater.selftest=pick} (or {@code pickfull}: in fullscreen): types "/cakeupdater import" in the chat
	 * screen and presses Enter, then checks that the folder window leaves the cursor free (our waiting screen is up,
	 * the mouse isn't grabbed, fullscreen is left). Something outside the game closes the folder window (the
	 * session's watcher script; or press Cancel); then checks the screen is gone and fullscreen is back.
	 */
	private static void pickTest(Minecraft client, boolean fullscreen) {
		int passed = 0;
		int checks = 0;
		try {
			sleep(4000);
			if (fullscreen) {
				on(client, () -> {
					if (!client.getWindow().isFullscreen()) client.getWindow().toggleFullScreen();
					return null;
				});
				sleep(2500);
			}
			on(client, () -> {
				client.setScreen(new ChatScreen("/cakeupdater import"));
				return null;
			});
			sleep(1000);
			on(client, () -> client.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0)); // as the player does
			sleep(2500);
			String during = on(client, () -> "screen=" + (client.screen == null ? "none" : client.screen.getClass().getSimpleName())
					+ " mouseGrabbed=" + client.mouseHandler.isMouseGrabbed() + " fullscreen=" + client.getWindow().isFullscreen());
			CakeUpdater.LOGGER.info("cakeupdater pick test: while the folder window is open: {}", during);
			checks++;
			if (during.equals("screen=ImportPickScreen mouseGrabbed=false fullscreen=false")) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater pick test: cursor free, waiting screen up, not fullscreen (PASS)");
			} else {
				CakeUpdater.LOGGER.error("cakeupdater pick test: expected screen=ImportPickScreen mouseGrabbed=false fullscreen=false (FAIL)");
			}
			screenshot(client, "cakeupdater-picktest-waiting.png");
			long until = System.currentTimeMillis() + 120_000;
			while (System.currentTimeMillis() < until && on(client, () -> client.screen instanceof ImportPickScreen)) {
				sleep(500);
			}
			sleep(1500);
			String after = on(client, () -> "screen=" + (client.screen == null ? "none" : client.screen.getClass().getSimpleName())
					+ " fullscreen=" + client.getWindow().isFullscreen());
			CakeUpdater.LOGGER.info("cakeupdater pick test: after the folder window closed: {}", after);
			checks++;
			// the pause menu may open: the game lost focus to the folder window
			if (after.equals("screen=none fullscreen=" + fullscreen) || after.equals("screen=PauseScreen fullscreen=" + fullscreen)) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater pick test: back in play{} (PASS)", fullscreen ? ", fullscreen again" : "");
			} else {
				CakeUpdater.LOGGER.error("cakeupdater pick test: expected screen=none or PauseScreen, fullscreen={} (FAIL)", fullscreen);
			}
			if (fullscreen) {
				on(client, () -> {
					if (client.getWindow().isFullscreen()) client.getWindow().toggleFullScreen();
					return null;
				});
			}
		} catch (Exception e) {
			CakeUpdater.LOGGER.error("cakeupdater pick test failed", e);
		}
		CakeUpdater.LOGGER.info("cakeupdater pick test done: {} of {}", passed, checks);
	}

	/**
	 * {@code -Dcakeupdater.selftest=importlist}: a made-up old install in the run folder (options.txt, Monumenta
	 * Addons, one Xaero waypoint list). Checks the import list's starting ticks (options.txt replaces ours: off; the
	 * rest: on), that nothing ticked imports nothing, that ticks reach the staged import, then cancels it (nothing is
	 * copied into the run folder).
	 */
	private static void importListTest(Minecraft client) {
		int passed = 0;
		int checks = 0;
		try {
			sleep(4000);
			Path old = CakeUpdater.gameDir().resolve("cake-import-test").resolve(".minecraft"); // inside the (ignored) run folder
			Files.createDirectories(old.resolve("config"));
			Files.writeString(old.resolve("options.txt"), "version:3700\nfov:0.5\n", StandardCharsets.UTF_8);
			Files.writeString(old.resolve("config/fma.json"), "{\"features\": {}}", StandardCharsets.UTF_8);
			Path wp = old.resolve("xaero/minimap/Multiplayer_example.org/dim%0/mw$default_1.txt");
			Files.createDirectories(wp.getParent());
			Files.writeString(wp, "waypoint:Test:T:1:2:3:0:false:0:gui.xaero_default:false:0:0:false\n", StandardCharsets.UTF_8);
			Files.deleteIfExists(CakeUpdater.gameDir().resolve("config/fma.json")); // so fma counts as new here

			on(client, () -> {
				CakeUpdater.picked(client, old.getParent().toString());
				client.setScreen(new ChatScreen(""));
				return null;
			});
			sleep(1500);
			screenshot(client, "cakeupdater-importlist-1.png");
			// found: options (0), fma (1), xaero (2); options replaces ours
			checks++;
			// untick everything that's on, then Import: nothing happens and the list stays
			on(client, () -> {
				CakeUpdater.toggleImport(1);
				CakeUpdater.toggleImport(2);
				return CakeUpdater.confirmImport();
			});
			boolean nothingStaged = MoveIn.pending(CakeUpdater.gameDir()) == null;
			// tick fma again and import: only config/fma.json is staged
			on(client, () -> {
				CakeUpdater.toggleImport(1);
				return CakeUpdater.confirmImport();
			});
			sleep(500);
			MoveIn.Pending p = MoveIn.pending(CakeUpdater.gameDir());
			String staged = p == null ? "none" : String.join(",", p.copy());
			CakeUpdater.LOGGER.info("cakeupdater import list test: nothing ticked staged nothing={}, staged after ticking fma only: {}", nothingStaged, staged);
			if (nothingStaged && "config/fma.json".equals(staged)) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater import list test: only ticked lines are imported (PASS)");
			} else {
				CakeUpdater.LOGGER.error("cakeupdater import list test: expected nothing, then only config/fma.json (FAIL)");
			}
			screenshot(client, "cakeupdater-importlist-2.png");
			on(client, CakeUpdater::cancelImport);
			checks++;
			if (MoveIn.pending(CakeUpdater.gameDir()) == null) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater import list test: cancelled, nothing will be copied (PASS)");
			} else {
				CakeUpdater.LOGGER.error("cakeupdater import list test: the import is still staged after Cancel (FAIL)");
			}
			on(client, () -> {
				client.setScreen(null);
				return null;
			});
		} catch (Exception e) {
			CakeUpdater.LOGGER.error("cakeupdater import list test failed", e);
		}
		CakeUpdater.LOGGER.info("cakeupdater import list test done: {} of {}", passed, checks);
	}

	/**
	 * {@code -Dcakeupdater.selftest=music} with {@code -Dcakeupdater.selftest.musicUrl1=<url>} and {@code …musicUrl2=<url>}:
	 * two different music packs on a local server (the session serves them). In the dev run folder only: removes any
	 * earlier music pack, shows the join offer, clicks [Download music pack] (first download: the pack must be on, the
	 * size the server's, the record written), switches the address to the second file and clicks [Update music pack]
	 * (the pack is on and open: the swap must replace it and keep its place in the list), clicks again (up to date:
	 * nothing downloaded), then [Don't show again]. Screenshots cakeupdater-music-*.png.
	 */
	private static void musicTest(Minecraft client) {
		int passed = 0;
		int checks = 0;
		Config config = CakeUpdater.config();
		Path packDir = client.getResourcePackDirectory();
		Path gameDir = CakeUpdater.gameDir();
		try {
			sleep(4000);
			String url1 = System.getProperty("cakeupdater.selftest.musicUrl1");
			String url2 = System.getProperty("cakeupdater.selftest.musicUrl2");
			config.musicPack.url = url1;
			String id = "file/" + config.musicFileName();
			Path target = packDir.resolve(config.musicFileName());
			// a clean start: off, then the files gone
			on(client, () -> {
				java.util.List<String> ids = new java.util.ArrayList<>(client.getResourcePackRepository().getSelectedIds());
				return ids.remove(id) ? MusicPacks.select(client, ids) : java.util.concurrent.CompletableFuture.completedFuture(null);
			}).get();
			Files.deleteIfExists(target);
			Files.deleteIfExists(gameDir.resolve("config/cakeupdater/" + MusicPack.STATE));
			Files.deleteIfExists(gameDir.resolve("config/cakeupdater/" + MusicPack.OFFER_OFF));

			// 1. the offer, then [Download music pack]
			on(client, () -> {
				MusicPacks.onFirstJoin(client, config);
				return null;
			});
			sleep(3000);
			on(client, () -> {
				client.setScreen(new ChatScreen(""));
				return null;
			});
			sleep(1000);
			screenshot(client, "cakeupdater-music-offer.png");
			long size1 = MusicPack.head(url1).size();
			boolean ok1 = clickAndWait(client, "/cakeupdater music");
			boolean on1 = on(client, () -> client.getResourcePackRepository().getSelectedIds().contains(id));
			MusicPack.State state1 = MusicPack.readState(gameDir);
			checks++;
			if (ok1 && on1 && Files.exists(target) && Files.size(target) == size1 && state1 != null && state1.describes(url1, target)) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater music test: first download is on, {} bytes, recorded (PASS)", size1);
			} else {
				CakeUpdater.LOGGER.error("cakeupdater music test: first download ok={} on={} exists={} state={} (FAIL)", ok1, on1, Files.exists(target), state1 != null);
			}
			screenshot(client, "cakeupdater-music-done.png");

			// 2. a new version on the server while ours is on (its zip open): the update line, then [Update music pack]
			config.musicPack.url = url2;
			int indexBefore = on(client, () -> new java.util.ArrayList<>(client.getResourcePackRepository().getSelectedIds()).indexOf(id));
			on(client, () -> {
				client.setScreen(null);
				MusicPacks.onFirstJoin(client, config);
				return null;
			});
			sleep(3000);
			on(client, () -> {
				client.setScreen(new ChatScreen(""));
				return null;
			});
			sleep(1000);
			screenshot(client, "cakeupdater-music-update.png");
			long size2 = MusicPack.head(url2).size();
			boolean ok2 = clickAndWait(client, "/cakeupdater music");
			int indexAfter = on(client, () -> new java.util.ArrayList<>(client.getResourcePackRepository().getSelectedIds()).indexOf(id));
			checks++;
			if (ok2 && size2 != size1 && Files.size(target) == size2 && indexAfter == indexBefore && indexAfter >= 0
					&& !Files.exists(packDir.resolve(config.musicFileName() + ".part"))) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater music test: update swapped in ({} -> {} bytes), still on at {} (PASS)", size1, size2, indexAfter);
			} else {
				CakeUpdater.LOGGER.error("cakeupdater music test: update ok={} size={} (want {}) index {} -> {} (FAIL)", ok2, Files.size(target), size2, indexBefore, indexAfter);
			}
			screenshot(client, "cakeupdater-music-updated.png");

			// 3. up to date: nothing downloaded
			long modified = Files.getLastModifiedTime(target).toMillis();
			boolean ok3 = clickAndWait(client, "/cakeupdater music");
			checks++;
			if (ok3 && Files.getLastModifiedTime(target).toMillis() == modified) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater music test: up to date, nothing downloaded (PASS)");
			} else {
				CakeUpdater.LOGGER.error("cakeupdater music test: up to date ok={} file changed={} (FAIL)", ok3, Files.getLastModifiedTime(target).toMillis() != modified);
			}

			// 4. [Don't show again]
			on(client, () -> client.screen != null && client.screen.handleComponentClicked(
					CakeUpdater.button("cakeupdater.music.offer.off", "/cakeupdater music off", ChatFormatting.GRAY).getStyle()));
			sleep(1000);
			checks++;
			if (MusicPack.offerOff(gameDir)) {
				passed++;
				CakeUpdater.LOGGER.info("cakeupdater music test: offer turned off (PASS)");
			} else {
				CakeUpdater.LOGGER.error("cakeupdater music test: offer still on (FAIL)");
			}
			screenshot(client, "cakeupdater-music-end.png");
			on(client, () -> {
				client.setScreen(null);
				return null;
			});
		} catch (Throwable e) {
			CakeUpdater.LOGGER.error("cakeupdater music test failed", e);
		}
		CakeUpdater.LOGGER.info("cakeupdater music test done: {} of {}", passed, checks);
	}

	/** Clicks a chat button running {@code command} on an open chat screen, then waits for the music pack job to end. */
	private static boolean clickAndWait(Minecraft client, String command) throws Exception {
		on(client, () -> {
			if (!(client.screen instanceof ChatScreen)) {
				client.setScreen(new ChatScreen(""));
			}
			return null;
		});
		sleep(500);
		on(client, () -> client.screen.handleComponentClicked(
				CakeUpdater.button("cakeupdater.music.offer.get", command, ChatFormatting.GREEN).getStyle()));
		sleep(500);
		long until = System.currentTimeMillis() + 600_000;
		while (System.currentTimeMillis() < until && (MusicPacks.busy() || MusicPacks.lastResult == null)) {
			sleep(500);
		}
		sleep(3000); // the last reload's chat lines
		return Boolean.TRUE.equals(MusicPacks.lastResult);
	}

	private static <T> T on(Minecraft client, Supplier<T> task) throws Exception {
		return client.submit(task).get();
	}

	private static void sleep(long ms) throws InterruptedException {
		Thread.sleep(ms);
	}
}
