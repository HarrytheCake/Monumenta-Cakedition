package io.github.harrythecake.cakelua.mixin;

import io.github.harrythecake.cakelua.client.CakeLuaClient;
import io.github.harrythecake.cakelua.client.PackKeys;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Readable names for script packs' keys and key categories in the Controls screen (they have no lang file entry). */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {
	@Inject(method = "getOrDefault", at = @At("HEAD"), cancellable = true)
	private void cakelua$packKeys(String key, String fallback, CallbackInfoReturnable<String> cir) {
		if (!key.startsWith("cakelua.key.") && !key.startsWith("cakelua.category.")) return;
		String name = PackKeys.translate(key, CakeLuaClient.language());
		if (name != null) cir.setReturnValue(name);
	}

	@Inject(method = "has", at = @At("HEAD"), cancellable = true)
	private void cakelua$hasPackKey(String key, CallbackInfoReturnable<Boolean> cir) {
		if ((key.startsWith("cakelua.key.") || key.startsWith("cakelua.category.")) && PackKeys.translate(key, CakeLuaClient.language()) != null) cir.setReturnValue(true);
	}
}
