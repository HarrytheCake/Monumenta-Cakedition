package io.github.harrythecake.cakeconfighub.mixin;

import io.github.harrythecake.cakeconfighub.EarlyStart;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The early hook on Forge and NeoForge (design Q13): the {@code Options} constructor, right before it reads
 * options.txt, which there comes before mods are constructed and read their configs. Runs the start run (pack defaults,
 * shared settings' file sync) once; on Fabric preLaunch already ran it, so this does nothing. Not required: if it
 * doesn't apply, the first client tick runs the fallback ({@link EarlyStart#late}).
 */
@Mixin(Options.class)
public abstract class OptionsMixin {
	@Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;load()V"), require = 0)
	private void cakeconfighub$beforeLoad(CallbackInfo ci) {
		EarlyStart.run("options (before options.txt is read)");
	}
}
