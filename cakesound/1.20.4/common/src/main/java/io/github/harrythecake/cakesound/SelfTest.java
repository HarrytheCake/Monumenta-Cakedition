package io.github.harrythecake.cakesound;

import io.github.harrythecake.cakesound.mixin.WeighedSoundEventsAccessor;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.client.sounds.Weighted;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Dev-client self-test ({@code -Dcakesound.selftest=world}, smoke.py {@code --world}) with Monumenta's music pack enabled
 * in the dev run: the catalog (titles, kinds, placeholders), then made-up sound packets handed to the client's packet
 * listener exactly as the server's would be: a cue plays and loops, the same cue doesn't restart it, a playlist place
 * rule, boss music parks the playlist and the server's stop resumes it at the same track, next, pin, silence, an own
 * {@code .ogg}, a replacement, a placeholder, a non-music sound left alone; the time bar (length read from the file,
 * time running, kept across parking), "next", the HUD panel ({@code cakesound-panel.png}); then the screen's four tabs
 * (screenshots {@code cakesound-<tab>.png}). Puts everything back. Ends with "cakesound self-test done: PASS|FAIL".
 */
public final class SelfTest {
	public static final boolean ENABLED = System.getProperty("cakesound.selftest") != null
			&& !"commands".equals(System.getProperty("cakesound.selftest")); // "commands": fabric/CommandSelfTest
	private static final String PLAYLIST = "CakeSound self-test";

	private static int ticks;
	private static int step;
	private static int wait;
	private static final List<String> failures = new ArrayList<>();

	private static String city;
	private static String place2;
	private static String boss;
	private static String placeholder;
	private static String own;
	private static String listTrack;
	private static int startedBefore;
	private static Path ownFile;
	private static boolean panelWas;

	private SelfTest() {
	}

	public static void tick(Minecraft mc) {
		if (step < 0 || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
			return;
		}
		ticks++;
		if (wait > 0) {
			wait--;
			return;
		}
		try {
			run(mc);
		} catch (Throwable e) {
			CakeSoundMod.LOG.error("cakesound self-test crashed", e);
			failures.add("crash: " + e);
			finish(mc);
		}
	}

	private static void run(Minecraft mc) throws Exception {
		Director d = CakeSound.DIRECTOR;
		switch (step) {
			case 0 -> {
				if (ticks < 120) {
					return;
				}
				Catalog c = CakeSound.catalog();
				check(c.size() > 100, "catalog has " + c.size() + " tracks");
				for (Catalog.Entry e : c.tracks(true)) {
					if (e.local()) {
						continue;
					}
					if (e.placeholder()) {
						placeholder = placeholder == null ? e.id() : placeholder;
					} else if (e.kind() == Kind.EVENT) {
						boss = boss == null ? e.id() : boss;
					} else if (city == null) {
						city = e.id();
					} else if (place2 == null) {
						place2 = e.id();
					}
				}
				check(city != null && place2 != null && boss != null, "place and event tracks found: " + city + ", " + place2 + ", " + boss);
				check(placeholder != null, "a placeholder found: " + placeholder);
				check(city != null && CakeSound.title(city).contains("-"), "title from the subtitle: " + CakeSound.title(city));
				check(!CakeSound.onServerSound(new ResourceLocation("minecraft", "entity.experience_orb.pickup")), "a non-music sound is left alone");
				check("overworld".equals(d.place()), "place is " + d.place());
				if (city == null || place2 == null || boss == null) {
					finish(mc);
					return;
				}
				startedBefore = MusicPlayer.started;
				cue(mc, city);
				next(40);
			}
			case 1 -> {
				Director.Playing p = d.current();
				check(p != null && p.track().equals(city) && p.source() == Director.Source.CUE, "the cue plays: " + p);
				TrackSound s = CakeSound.PLAYER.currentSound();
				check(s != null && mc.getSoundManager().isActive(s), "its sound is active");
				check(s != null && s.isLooping(), "it loops (gap 0)");
				check(MusicPlayer.started == startedBefore + 1, "started once");
				check(CakeSound.holdVanillaMusic(), "Minecraft's own music is held");
				cue(mc, city);
				next(10);
			}
			case 2 -> {
				check(MusicPlayer.started == startedBefore + 1, "the same cue doesn't restart it");
				Playlist list = CakeSound.playlists().create(PLAYLIST);
				list.tracks.add(place2);
				list.tracks.add(city);
				CakeSound.savePlaylists();
				CakeSound.places().set(d.place(), PlaceRule.playlist(list.name));
				CakeSound.savePlaces();
				next(60);
			}
			case 3 -> {
				Director.Playing p = d.current();
				check(p != null && p.source() == Director.Source.PLAYLIST && p.track().equals(place2), "the place's playlist plays its first track: " + p);
				listTrack = p == null ? null : p.track();
				Director.Next n = d.upNext();
				check(n != null && n.kind() == Director.NextKind.TRACK && city.equals(n.track()), "next is the playlist's second track: " + n);
				NowPlaying.Progress pr = NowPlaying.progress();
				check(pr != null && pr.length() > 10_000, "the track's length is known: " + (pr == null ? null : pr.text()));
				check(pr != null && pr.position() > 1_000 && pr.position() < 6_000, "the time runs: " + (pr == null ? null : pr.position()) + " ms after ~3 s");
				panelWas = CakeSound.settings().nowPlayingHud;
				CakeSound.settings().nowPlayingHud = true;
				cue(mc, city);
				next(10);
			}
			case 4 -> {
				Director.Playing p = d.current();
				check(p != null && p.source() == Director.Source.PLAYLIST, "place music doesn't interrupt a playlist");
				Screenshot.grab(mc.gameDirectory, "cakesound-panel.png", mc.getMainRenderTarget(), m -> {
				});
				cue(mc, boss);
				next(30);
			}
			case 5 -> {
				Director.Playing p = d.current();
				check(p != null && p.track().equals(boss) && p.kind() == Kind.EVENT, "event music interrupts: " + p);
				check(CakeSound.PLAYER.hasParked(), "the playlist track is parked");
				Director.Next n = d.upNext();
				check(n != null && n.kind() == Director.NextKind.RESUME && listTrack.equals(n.track()), "next says the playlist comes back: " + n);
				mc.getConnection().handleStopSoundEvent(new ClientboundStopSoundPacket(new ResourceLocation(boss), SoundSource.RECORDS));
				next(70);
			}
			case 6 -> {
				Director.Playing p = d.current();
				check(p != null && p.source() == Director.Source.PLAYLIST && p.track().equals(listTrack), "the server's stop resumes the parked track: " + p);
				check(!CakeSound.PLAYER.hasParked(), "nothing parked any more");
				NowPlaying.Progress pr = NowPlaying.progress();
				check(pr != null && pr.position() > 5_000, "the resumed track's time goes on from where it was: " + (pr == null ? null : pr.text()));
				check(p != null && CakeSound.PLAYER.currentSound() != null && mc.getSoundManager().isActive(CakeSound.PLAYER.currentSound()), "the resumed sound is active");
				check(d.next(), "next");
				next(30);
			}
			case 7 -> {
				Director.Playing p = d.current();
				check(p != null && city.equals(p.track()), "next plays the second track: " + p);
				CakeSound.places().set(d.place(), PlaceRule.SILENCE);
				check(CakeSound.pin(PLAYLIST), "pin");
				check(d.effectiveRule().mode == PlaceRule.Mode.PLAYLIST, "the pin beats the place rule");
				CakeSound.unpin();
				next(60);
			}
			case 8 -> {
				check(d.current() == null, "silence after unpinning");
				CakeSound.places().set(d.place(), null);
				CakeSound.savePlaces();
				ownFile = CakeSound.musicDir().resolve("selftest_own.ogg");
				Files.createDirectories(ownFile.getParent());
				try (InputStream in = soundFile(mc, city)) {
					Files.copy(in, ownFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				}
				CakeSound.rescanOwnTracks();
				own = LocalTracks.NAMESPACE + ":" + LocalTracks.PREFIX + LocalTracks.safeName("selftest_own.ogg");
				check(CakeSound.local().file(own) != null, "own track found: " + own);
				d.preview(own);
				next(30);
			}
			case 9 -> {
				Director.Playing p = d.current();
				TrackSound s = CakeSound.PLAYER.currentSound();
				check(p != null && own.equals(p.track()) && s != null && mc.getSoundManager().isActive(s), "the own track plays: " + p);
				d.stopPreview();
				CakeSound.replacements().replace.put(city, own);
				CakeSound.saveReplacements();
				cue(mc, city);
				next(30);
			}
			case 10 -> {
				Director.Playing p = d.current();
				check(p != null && own.equals(p.track()) && city.equals(p.event()), "the replacement plays for the cue: " + p);
				CakeSound.replacements().replace.remove(city);
				CakeSound.saveReplacements();
				cue(mc, placeholder);
				next(60);
			}
			case 11 -> {
				check(d.current() == null, "a placeholder cue = the music stops");
				CakeSoundScreen.showTab(CakeSoundScreen.Tab.TRACKS);
				mc.setScreen(new CakeSoundScreen(null));
				next(15);
			}
			case 12, 13, 14, 15 -> {
				CakeSoundScreen.Tab tab = CakeSoundScreen.Tab.values()[step - 12];
				check(mc.screen instanceof CakeSoundScreen scr && scr.rowCount() > 0, "the " + tab + " tab has rows");
				Screenshot.grab(mc.gameDirectory, "cakesound-" + tab.name().toLowerCase(java.util.Locale.ROOT) + ".png", mc.getMainRenderTarget(), m -> {
				});
				if (step < 15) {
					CakeSoundScreen.showTab(CakeSoundScreen.Tab.values()[step - 11]);
					mc.setScreen(new CakeSoundScreen(null));
				}
				next(15);
			}
			case 16 -> {
				mc.setScreen(null);
				check(d.playPlaylist(PLAYLIST, 1), "play the playlist from its second track");
				next(30);
			}
			case 17 -> {
				Director.Playing p = d.current();
				check(p != null && p.source() == Director.Source.PLAYLIST && city.equals(p.track()) && d.handActive(), "it plays from that track: " + p);
				Director.Next n = d.upNext();
				check(n != null && place2.equals(n.track()), "then the rest of the list: " + n);
				CakeSoundScreen.showPlaylist(PLAYLIST);
				mc.setScreen(new CakeSoundScreen(null));
				next(15);
			}
			case 18 -> {
				Screenshot.grab(mc.gameDirectory, "cakesound-playlist-open.png", mc.getMainRenderTarget(), m -> {
				});
				mc.setScreen(null);
				cue(mc, place2);
				next(30);
			}
			case 19 -> {
				Director.Playing p = d.current();
				check(p != null && p.source() == Director.Source.CUE && place2.equals(p.track()) && !d.handActive(), "new server music takes over: " + p);
				finish(mc);
			}
			default -> finish(mc);
		}
	}

	private static void next(int ticksToWait) {
		step++;
		wait = ticksToWait;
	}

	/** A sound packet as the server sends it (Monumenta: the record category at the player). */
	private static void cue(Minecraft mc, String id) {
		ClientboundSoundPacket packet = new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(new ResourceLocation(id))),
				SoundSource.RECORDS, mc.player.getX(), mc.player.getY(), mc.player.getZ(), 1, 1, 0);
		mc.getConnection().handleSoundEvent(packet);
	}

	private static InputStream soundFile(Minecraft mc, String event) throws Exception {
		WeighedSoundEvents events = mc.getSoundManager().getSoundEvent(new ResourceLocation(event));
		for (Weighted<Sound> w : ((WeighedSoundEventsAccessor) events).cakesound$list()) {
			if (w instanceof Sound s) {
				Optional<Resource> r = mc.getResourceManager().getResource(s.getPath());
				if (r.isPresent()) {
					return r.get().open();
				}
			}
		}
		throw new IllegalStateException("no sound file for " + event);
	}

	private static void check(boolean ok, String what) {
		if (ok) {
			CakeSoundMod.LOG.info("cakesound self-test: {} PASS", what);
		} else {
			failures.add(what);
			CakeSoundMod.LOG.error("cakesound self-test: {} FAIL", what);
		}
	}

	private static void finish(Minecraft mc) {
		step = -1;
		try {
			mc.setScreen(null);
			CakeSound.settings().nowPlayingHud = panelWas;
			Playlist p = CakeSound.playlists().get(PLAYLIST);
			if (p != null) {
				CakeSound.playlists().playlists.remove(p);
				CakeSound.savePlaylists();
			}
			if (CakeSound.places() != null) {
				CakeSound.places().set("overworld", null);
				CakeSound.places().pin = null;
				CakeSound.savePlaces();
			}
			if (city != null) {
				CakeSound.replacements().replace.remove(city);
				CakeSound.saveReplacements();
			}
			if (ownFile != null) {
				Files.deleteIfExists(ownFile);
				CakeSound.rescanOwnTracks();
			}
		} catch (Exception e) {
			failures.add("cleanup: " + e);
		}
		if (failures.isEmpty()) {
			CakeSoundMod.LOG.info("cakesound self-test done: PASS");
		} else {
			CakeSoundMod.LOG.error("cakesound self-test done: FAIL ({}): {}", failures.size(), failures);
		}
	}
}
