package io.github.harrythecake.cakeupdater;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;

import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The music pack in game (1.9.0, Fabric 1.20.4 only so far): the join offer / update line, {@code /cakeupdater music}
 * (get it, update it, or turn it on) and the swap. {@link MusicPack} (core) does the web and file side.
 *
 * <p>The new file keeps the old one's name. While a pack is on, Minecraft keeps its zip open (sounds stream from it), so
 * on Windows it can't be replaced: an update first reloads resources without it, moves the download in, then turns it
 * on again at the same place in the list (two reloads). A first download goes in at the top of the list (one reload).
 */
final class MusicPacks {
	/** What a check found: the local copy (null = none), whether it's on, and what the server has. */
	record Check(MusicPack.Status status, Path local, boolean on, MusicPack.Remote remote) {}

	private static volatile boolean busy;
	/** For the self-test: the last /cakeupdater music finished (true = it worked). */
	static volatile Boolean lastResult;

	private MusicPacks() {}

	/** First join of each start: the offer while it's missing (until turned off), the update line while it's on. */
	static void onFirstJoin(Minecraft client, Config config) {
		if (!config.musicPack.enabled || config.musicUrl().isEmpty() || config.musicFileName() == null) {
			return;
		}
		Path gameDir = CakeUpdater.gameDir();
		Path packDir = client.getResourcePackDirectory();
		List<String> selected = new ArrayList<>(client.getResourcePackRepository().getSelectedIds());
		CompletableFuture.supplyAsync(() -> {
			Path local = MusicPack.findLocal(packDir, config.musicFileName(), config.musicPack.match);
			if (local == null && MusicPack.offerOff(gameDir)) {
				return null;
			}
			if (local != null && !selected.contains(packId(local))) {
				return null; // they have it and turned it off
			}
			return check(config, gameDir, local, selected);
		}, Util.ioPool()).whenComplete((found, error) -> {
			if (error != null) {
				CakeUpdater.LOGGER.warn("Music pack check failed: {}", String.valueOf(error.getCause() != null ? error.getCause() : error));
			} else if (found != null) {
				client.tell(() -> announce(client, config, found));
			}
		});
	}

	static void announce(Minecraft client, Config config, Check found) {
		if (client.player == null || busy) {
			return;
		}
		String title = config.musicPack.title;
		if (found.status() == MusicPack.Status.MISSING) {
			say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.offer",
					found.remote().megabytes()).withStyle(ChatFormatting.YELLOW)));
			say(client, Component.literal("  ")
					.append(CakeUpdater.button("cakeupdater.music.offer.get", "/cakeupdater music", ChatFormatting.GREEN))
					.append(" ")
					.append(CakeUpdater.button("cakeupdater.music.offer.off", "/cakeupdater music off", ChatFormatting.GRAY)));
		} else if (found.status() == MusicPack.Status.UPDATE) {
			say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.update", title,
							version(found.local()), found.remote().megabytes()).withStyle(ChatFormatting.YELLOW))
					.append(" ")
					.append(CakeUpdater.button("cakeupdater.music.update.click", "/cakeupdater music", ChatFormatting.GREEN)));
		} else {
			CakeUpdater.LOGGER.info("{} is up to date ({})", title, found.local());
		}
	}

	/** {@code /cakeupdater music}: download it when missing or not the newest, else make sure it's on. */
	static int command(Minecraft client, Config config) {
		String url = config.musicUrl();
		String fileName = config.musicFileName();
		if (url.isEmpty() || fileName == null) {
			say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.none").withStyle(ChatFormatting.GRAY)));
			return 1;
		}
		if (busy) {
			say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.busy").withStyle(ChatFormatting.GRAY)));
			return 1;
		}
		busy = true;
		lastResult = null;
		String title = config.musicPack.title;
		say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.checking", title).withStyle(ChatFormatting.GRAY)));
		Path gameDir = CakeUpdater.gameDir();
		Path packDir = client.getResourcePackDirectory();
		List<String> selected = new ArrayList<>(client.getResourcePackRepository().getSelectedIds());
		CompletableFuture.supplyAsync(() -> check(config, gameDir,
						MusicPack.findLocal(packDir, fileName, config.musicPack.match), selected), Util.ioPool())
				.thenCompose(found -> {
					if (found.status() != MusicPack.Status.CURRENT) {
						return install(client, config, found);
					}
					if (found.on()) {
						client.tell(() -> say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.current",
								title, version(found.local())).withStyle(ChatFormatting.GREEN))));
						return CompletableFuture.completedFuture(null);
					}
					return client.submit(() -> {
						PackRepository manager = client.getResourcePackRepository();
						manager.reload();
						List<String> ids = new ArrayList<>(manager.getSelectedIds());
						ids.remove(packId(found.local()));
						ids.add(packId(found.local()));
						return select(client, ids);
					}).thenCompose(f -> f).thenRun(() -> client.tell(() -> {
						say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.turnedon",
								title, version(found.local())).withStyle(ChatFormatting.GREEN)));
						say(client, Component.translatable("cakeupdater.music.tip").withStyle(ChatFormatting.GRAY));
					}));
				})
				.whenComplete((v, error) -> client.tell(() -> {
					busy = false;
					lastResult = error == null;
					if (error != null) {
						Throwable cause = error.getCause() != null ? error.getCause() : error;
						CakeUpdater.LOGGER.error("Music pack download failed", cause);
						client.gui.setOverlayMessage(Component.empty(), false);
						say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.failed",
								String.valueOf(cause.getMessage())).withStyle(ChatFormatting.RED)));
					}
				}));
		return 1;
	}

	static int off(Minecraft client) {
		try {
			MusicPack.turnOfferOff(CakeUpdater.gameDir());
		} catch (Exception e) {
			CakeUpdater.LOGGER.warn("Could not turn the music pack offer off: {}", e.toString());
		}
		say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.off").withStyle(ChatFormatting.GRAY)));
		return 1;
	}

	/** On a background thread: HEAD the address and compare. A copy we didn't download that matches is recorded as ours. */
	private static Check check(Config config, Path gameDir, Path local, Collection<String> selected) {
		String url = config.musicUrl();
		try {
			MusicPack.Remote remote = MusicPack.head(url);
			MusicPack.State state = MusicPack.readState(gameDir);
			MusicPack.Status status = MusicPack.status(url, local, state, remote);
			if (status == MusicPack.Status.CURRENT && (state == null || !state.describes(url, local))) {
				MusicPack.writeState(gameDir, MusicPack.State.of(url, local, remote));
			}
			CakeUpdater.LOGGER.info("Music pack: {} (local {}, server {} bytes, ETag {})", status, local, remote.size(), remote.etag());
			return new Check(status, local, local != null && selected.contains(packId(local)), remote);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("interrupted", e);
		} catch (Exception e) {
			throw new IllegalStateException(e.getMessage(), e);
		}
	}

	/** Download next to it, then swap it in (see the class comment) and turn it on. */
	private static CompletableFuture<Void> install(Minecraft client, Config config, Check found) {
		String url = config.musicUrl();
		String title = config.musicPack.title;
		Path packDir = client.getResourcePackDirectory();
		Path target = packDir.resolve(config.musicFileName());
		Path part = packDir.resolve(config.musicFileName() + ".part");
		long total = found.remote().size();
		client.tell(() -> say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.downloading",
				title, found.remote().megabytes()).withStyle(ChatFormatting.GRAY))));
		long[] shown = {-1};
		return CompletableFuture.supplyAsync(() -> {
			try {
				return MusicPack.download(url, part, bytes -> {
					long step = total > 0 ? bytes * 20 / total : bytes / 10_000_000; // every 5 % (or 10 MB)
					if (step != shown[0]) {
						shown[0] = step;
						long percent = total > 0 ? bytes * 100 / total : 0;
						client.tell(() -> client.gui.setOverlayMessage(Component.translatable("cakeupdater.music.progress",
								title, percent, Math.round(bytes / 1_000_000.0), found.remote().megabytes()), false));
					}
				});
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("interrupted", e);
			} catch (Exception e) {
				throw new IllegalStateException(e.getMessage(), e);
			}
		}, Util.ioPool()).thenCompose(remote -> client.submit(() -> {
			say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.installing").withStyle(ChatFormatting.GRAY)));
			String newId = packId(target);
			String oldId = found.local() != null ? packId(found.local()) : null;
			List<String> before = new ArrayList<>(client.getResourcePackRepository().getSelectedIds());
			int index = oldId != null ? before.indexOf(oldId) : -1;
			CompletableFuture<Void> released;
			if (Files.exists(target) && before.contains(newId)) {
				List<String> without = new ArrayList<>(before);
				without.remove(newId);
				released = select(client, without);
			} else {
				released = CompletableFuture.completedFuture(null);
			}
			return released
					.thenRunAsync(() -> move(part, target), Util.ioPool())
					.thenCompose(v -> client.submit(() -> {
						PackRepository manager = client.getResourcePackRepository();
						manager.reload();
						List<String> ids = new ArrayList<>(manager.getSelectedIds());
						ids.remove(newId);
						if (oldId != null && !oldId.equals(newId)) {
							ids.remove(oldId); // the copy got elsewhere stays in the folder, off
						}
						if (index >= 0 && index <= ids.size()) {
							ids.add(index, newId);
						} else {
							ids.add(newId);
						}
						try {
							MusicPack.writeState(CakeUpdater.gameDir(), MusicPack.State.of(url, target, remote));
						} catch (Exception e) {
							CakeUpdater.LOGGER.warn("Could not record the music pack download: {}", e.toString());
						}
						return select(client, ids);
					}).thenCompose(f -> f))
					.whenComplete((v, error) -> {
						if (error != null) {
							// whatever happened, the old copy (if any) goes back on
							client.tell(() -> {
								try {
									Files.deleteIfExists(part);
								} catch (Exception ignored) {
									// a leftover .part isn't a pack; the next download replaces it
								}
								PackRepository manager = client.getResourcePackRepository();
								manager.reload();
								List<String> ids = new ArrayList<>(manager.getSelectedIds());
								if (oldId != null && !ids.contains(oldId) && manager.isAvailable(oldId)) {
									ids.add(Math.max(0, Math.min(index, ids.size())), oldId);
									select(client, ids);
								}
							});
						}
					});
		}).thenCompose(f -> f)).thenRun(() -> client.tell(() -> {
			client.gui.setOverlayMessage(Component.empty(), false);
			String version = MusicPack.version(target);
			say(client, CakeUpdater.prefix().append(Component.translatable("cakeupdater.music.done", title,
					version != null ? version : "").withStyle(ChatFormatting.GREEN)));
			say(client, Component.translatable("cakeupdater.music.tip").withStyle(ChatFormatting.GRAY));
		}));
	}

	/** Replace the target with the download; the old zip can take a moment to be closed after the reload. */
	private static void move(Path part, Path target) {
		for (int attempt = 1; ; attempt++) {
			try {
				Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
				return;
			} catch (FileSystemException e) {
				if (attempt >= 20) {
					throw new IllegalStateException("could not replace " + target.getFileName() + ": " + e.getMessage(), e);
				}
				try {
					Thread.sleep(250);
				} catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
					throw new IllegalStateException("interrupted", ie);
				}
			} catch (Exception e) {
				throw new IllegalStateException("could not replace " + target.getFileName() + ": " + e.getMessage(), e);
			}
		}
	}

	/**
	 * Turns exactly these packs on, saves options.txt and reloads resources; completes when the reload is done (what
	 * {@code Options.updateResourcePacks} does, but with the reload's future, and always reloading).
	 */
	static CompletableFuture<Void> select(Minecraft client, List<String> ids) {
		PackRepository manager = client.getResourcePackRepository();
		manager.setSelected(ids);
		client.options.resourcePacks.clear();
		client.options.incompatibleResourcePacks.clear();
		for (Pack pack : manager.getSelectedPacks()) {
			if (!pack.isFixedPosition()) {
				client.options.resourcePacks.add(pack.getId());
				if (!pack.getCompatibility().isCompatible()) {
					client.options.incompatibleResourcePacks.add(pack.getId());
				}
			}
		}
		client.options.save();
		return client.reloadResourcePacks();
	}

	static boolean busy() {
		return busy;
	}

	private static String packId(Path zip) {
		return "file/" + zip.getFileName();
	}

	private static Component version(Path local) {
		String version = local != null ? MusicPack.version(local) : null;
		return version != null ? Component.literal(version) : Component.translatable("cakeupdater.music.version.unknown");
	}

	private static void say(Minecraft client, Component message) {
		client.gui.getChat().addMessage(message);
	}
}
