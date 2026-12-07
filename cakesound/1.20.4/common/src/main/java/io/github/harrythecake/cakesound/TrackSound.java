package io.github.harrythecake.cakesound;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;

/**
 * One playing track: on the Music slider (design Q4), everywhere at once (no position), faded in and out by its own
 * tick. An own track resolves to its file (streamed through {@code SoundBufferLibraryMixin}).
 */
final class TrackSound extends AbstractTickableSoundInstance {
	private final boolean own;
	private float level;
	private float inStep;
	private float outStep;
	private boolean fadingOut;

	TrackSound(ResourceLocation id, boolean loop, boolean own, int fadeInTicks) {
		super(SoundEvent.createVariableRangeEvent(id), SoundSource.MUSIC, SoundInstance.createUnseededRandom());
		this.own = own;
		this.looping = loop;
		this.delay = 0;
		this.relative = true;
		this.attenuation = SoundInstance.Attenuation.NONE;
		this.x = 0;
		this.y = 0;
		this.z = 0;
		this.level = fadeInTicks <= 0 ? 1 : 0;
		this.inStep = fadeInTicks <= 0 ? 1 : 1f / fadeInTicks;
	}

	@Override
	public WeighedSoundEvents resolve(SoundManager manager) {
		if (!own) {
			return super.resolve(manager);
		}
		WeighedSoundEvents events = new WeighedSoundEvents(getLocation(), null);
		Sound file = new Sound(getLocation().toString(), ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, true, false, 16);
		events.addSound(file);
		this.sound = file;
		return events;
	}

	@Override
	public float getVolume() {
		return (float) (level * CakeSound.settings().volume);
	}

	@Override
	public boolean canStartSilent() {
		return true; // fades in from 0
	}

	@Override
	public void tick() {
		if (fadingOut) {
			level -= outStep;
			if (level <= 0) {
				level = 0;
				stop();
			}
		} else if (level < 1) {
			level = Math.min(1, level + inStep);
		}
	}

	/** Fade to silence over this many ticks, then stop (0 = at once). */
	void fadeOut(int ticks) {
		if (ticks <= 0) {
			level = 0;
			stop();
			return;
		}
		fadingOut = true;
		outStep = Math.max(level, 0.01f) / ticks;
	}

	boolean fadingOut() {
		return fadingOut || isStopped();
	}
}
