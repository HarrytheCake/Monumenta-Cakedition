package io.github.harrythecake.cakesound.mixin;

import java.util.List;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.client.sounds.Weighted;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A sound event's files (their folder gives the cue's kind; their size finds placeholders). */
@Mixin(WeighedSoundEvents.class)
public interface WeighedSoundEventsAccessor {
	@Accessor("list")
	List<Weighted<Sound>> cakesound$list();
}
