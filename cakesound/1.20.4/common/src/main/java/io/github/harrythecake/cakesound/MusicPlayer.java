package io.github.harrythecake.cakesound;

import com.mojang.blaze3d.audio.Channel;
import io.github.harrythecake.cakesound.mixin.SoundEngineAccessor;
import io.github.harrythecake.cakesound.mixin.SoundManagerAccessor;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

/**
 * The director's {@link Director.Output} in game: one {@link TrackSound} playing (faded), one parked (its channel paused
 * while event music plays), the player's pause (channel paused too). Notices when the playing track ends by itself and
 * tells the director. Render thread.
 */
final class MusicPlayer implements Director.Output {
	private TrackSound current;
	private TrackSound parked;
	private boolean currentPaused;
	/** The current sound reached a channel at least once (the engine skips every sound while the master volume is 0). */
	private boolean heard;
	private int age;
	/** How long the current track has been audible (paused, game-paused and not-yet-started time don't count). */
	private long playedNanos;
	private long parkedNanos;
	private long lastNanos;
	private boolean running;
	/** For the self-test: how many tracks started. */
	static int started;

	@Override
	public boolean play(Director.Playing playing, boolean loop) {
		Minecraft mc = Minecraft.getInstance();
		ResourceLocation id = ResourceLocation.tryParse(playing.track());
		boolean own = LocalTracks.isLocal(playing.track());
		if (id == null || (own ? CakeSound.local().file(playing.track()) == null : mc.getSoundManager().getSoundEvent(id) == null)) {
			CakeSoundMod.LOG.warn("CakeSound: can't play {} (no such sound; is its resource pack on?)", playing.track());
			return false;
		}
		fadeOut();
		TrackSound sound = new TrackSound(id, loop, own, ticks(CakeSound.settings().fadeInSeconds));
		mc.getSoundManager().play(sound);
		TrackLengths.of(sound); // starts reading its length now, for the time bar
		mc.getMusicManager().stopPlaying();
		current = sound;
		currentPaused = false;
		heard = false;
		age = 0;
		playedNanos = 0;
		running = false;
		started++;
		NowPlaying.started(mc, playing);
		return true;
	}

	@Override
	public void fadeOut() {
		if (current == null) {
			return;
		}
		if (currentPaused) {
			Minecraft.getInstance().getSoundManager().stop(current);
		} else {
			current.fadeOut(ticks(CakeSound.settings().fadeOutSeconds));
		}
		current = null;
		currentPaused = false;
	}

	@Override
	public void park() {
		if (current == null) {
			return;
		}
		if (parked != null) {
			Minecraft.getInstance().getSoundManager().stop(parked);
		}
		channel(current, Channel::pause);
		parkedNanos = playedNanos;
		parked = current;
		current = null;
		currentPaused = false;
	}

	@Override
	public boolean unpark() {
		TrackSound p = parked;
		parked = null;
		if (p == null || !Minecraft.getInstance().getSoundManager().isActive(p)) {
			return false;
		}
		fadeOut();
		channel(p, Channel::unpause);
		current = p;
		currentPaused = false;
		heard = true;
		age = 100;
		playedNanos = parkedNanos;
		return true;
	}

	@Override
	public void dropParked() {
		if (parked != null) {
			Minecraft.getInstance().getSoundManager().stop(parked);
			parked = null;
		}
	}

	@Override
	public void pause() {
		if (current != null) {
			channel(current, Channel::pause);
			currentPaused = true;
		}
	}

	@Override
	public boolean resume() {
		if (current == null || !Minecraft.getInstance().getSoundManager().isActive(current)) {
			return false;
		}
		channel(current, Channel::unpause);
		currentPaused = false;
		return true;
	}

	void tick(Minecraft mc) {
		age++;
		long nowNanos = System.nanoTime();
		if (running && lastNanos != 0) {
			playedNanos += nowNanos - lastNanos;
		}
		lastNanos = nowNanos;
		running = current != null && heard && !currentPaused && !mc.isPaused() && !current.fadingOut();
		SoundManager sounds = mc.getSoundManager();
		if (age % 10 == 0) {
			// the game's own unpause (menus) resumes every channel: held ones go back to held
			if (parked != null) {
				channel(parked, Channel::pause);
			}
			if (current != null && currentPaused) {
				channel(current, Channel::pause);
			}
		}
		if (current == null || currentPaused || current.fadingOut()) {
			return;
		}
		if (sounds.isActive(current)) {
			heard = true;
		} else if (heard && age > 20) {
			current = null;
			CakeSound.DIRECTOR.trackEnded();
		} else if (!heard && age > 20 && mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0) {
			// never started (master volume was 0, or no free channel): try the same sound again
			sounds.play(current);
			age = 0;
			playedNanos = 0;
		}
	}

	boolean active() {
		return current != null;
	}

	/** Everything off at once (leaving, CakeSound switched off). */
	void stopAll() {
		SoundManager sounds = Minecraft.getInstance().getSoundManager();
		if (current != null) {
			sounds.stop(current);
		}
		if (parked != null) {
			sounds.stop(parked);
		}
		current = null;
		parked = null;
		currentPaused = false;
	}

	/** Where the current track is, in ms (a looping track starts again at 0), or -1 when nothing plays. */
	long positionMs() {
		if (current == null) {
			return -1;
		}
		long nanos = playedNanos + (running ? System.nanoTime() - lastNanos : 0);
		long ms = nanos / 1_000_000;
		long length = lengthMs();
		return length > 0 && current.isLooping() ? ms % length : length > 0 ? Math.min(ms, length) : ms;
	}

	/** The current track's length in ms, or -1 (nothing plays, or not read yet). */
	long lengthMs() {
		return current == null ? -1 : TrackLengths.of(current);
	}

	/** For the self-test: a playlist track is parked. */
	boolean hasParked() {
		return parked != null;
	}

	/** For the self-test: the playing sound instance. */
	TrackSound currentSound() {
		return current;
	}

	private static void channel(TrackSound sound, Consumer<Channel> action) {
		Minecraft mc = Minecraft.getInstance();
		ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) mc.getSoundManager()).cakesound$engine())
				.cakesound$channels().get(sound);
		if (handle != null) {
			handle.execute(action);
		}
	}

	private static int ticks(double seconds) {
		return (int) Math.round(seconds * 20);
	}
}
