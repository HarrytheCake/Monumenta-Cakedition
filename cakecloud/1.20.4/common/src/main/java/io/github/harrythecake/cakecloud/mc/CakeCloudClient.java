package io.github.harrythecake.cakecloud.mc;

import io.github.harrythecake.cakecloud.CakeCloud;
import io.github.harrythecake.cakecloud.CloudService;
import io.github.harrythecake.cakecloud.confighub.Confighub;
import io.github.harrythecake.cakecloud.local.CakePaths;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/**
 * The game's side of {@link CloudService}: one background thread for the presses (pair, Sync now, sign out), so the
 * game never waits for the server; the answer comes back on the render thread. One press at a time.
 */
public final class CakeCloudClient {
	private static CloudService service;
	private static final AtomicBoolean BUSY = new AtomicBoolean();
	private static volatile CloudService.Message last;
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "CakeCloud");
		t.setDaemon(true);
		return t;
	});

	private CakeCloudClient() {
	}

	public static synchronized CloudService service() {
		if (service == null) {
			// the Cake folder as CakeConfighub resolves it (its public cakeFolder()); without CakeConfighub, the same rules here
			java.nio.file.Path cake = Confighub.cakeFolder();
			service = new CloudService(cake != null ? CakePaths.of(cake) : CakePaths.forGame(Minecraft.getInstance().gameDirectory.toPath()),
					Clock.systemUTC());
			// a sync that changed this PC's profiles: CakeConfighub applies the newer values at its next tick
			service.onProfilesChanged(() -> Minecraft.getInstance().execute(Confighub::requestPull));
			CakeCloud.LOG.info("[CakeCloud] Cake folder {}, cloud folder {}, CakeConfighub {}", service.paths().cakeRoot(), service.paths().cloudDir(),
					Confighub.describe());
		}
		return service;
	}

	/**
	 * At client start: adds "Sync now" to CakeConfighub's Shared settings page (when CakeConfighub 0.2.0+ is there).
	 * Nothing else: no network until a press.
	 */
	public static void init() {
		Confighub.addSyncAction("cakecloud.action.sync", CakeCloudClient::syncFromPage);
		CakeCloud.LOG.info("[CakeCloud] CakeConfighub {}", Confighub.describe());
	}

	/** The Shared settings page's button: Sync now, the answer as a toast (and in chat when in a world). */
	public static void syncFromPage() {
		Minecraft mc = Minecraft.getInstance();
		boolean started = run(() -> service().sync(), CakeCloudClient::announce);
		if (!started) {
			announce(CloudService.Message.error("cakecloud.working"));
		}
	}

	/** A press's answer where the player sees it: a toast, and the chat when in a world. */
	public static void announce(CloudService.Message m) {
		Minecraft mc = Minecraft.getInstance();
		SystemToast.addOrUpdate(mc.getToasts(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.translatable("cakecloud.name"),
				Component.translatable(m.key(), m.args().toArray()));
		if (mc.player != null) {
			mc.player.displayClientMessage(text(m), false);
		}
	}

	public static boolean busy() {
		return BUSY.get();
	}

	/** The last press's answer (null before the first). */
	public static CloudService.Message last() {
		return last;
	}

	/**
	 * Runs a press in the background; {@code done} gets its answer on the render thread. False (and nothing runs)
	 * while another press is still working.
	 */
	public static boolean run(Supplier<CloudService.Message> action, Consumer<CloudService.Message> done) {
		if (!BUSY.compareAndSet(false, true)) {
			return false;
		}
		WORKER.execute(() -> {
			CloudService.Message m;
			try {
				m = action.get();
			} catch (RuntimeException e) {
				CakeCloud.LOG.error("[CakeCloud] press failed", e);
				m = CloudService.Message.error("cakecloud.error.local");
			}
			CloudService.Message answer = m;
			Minecraft.getInstance().execute(() -> {
				last = answer;
				BUSY.set(false);
				if (done != null) {
					done.accept(answer);
				}
			});
		});
		return true;
	}

	/** The message as chat text: green when it went well, red when not. */
	public static Component text(CloudService.Message m) {
		return Component.translatable(m.key(), m.args().toArray()).withStyle(m.ok() ? ChatFormatting.GREEN : ChatFormatting.RED);
	}
}
