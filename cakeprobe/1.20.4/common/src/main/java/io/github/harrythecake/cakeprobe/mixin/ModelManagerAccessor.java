package io.github.harrythecake.cakeprobe.mixin;

import java.util.Map;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The baked model registry, to name a resolved model by its id. */
@Mixin(ModelManager.class)
public interface ModelManagerAccessor {
	@Accessor("bakedRegistry")
	Map<ResourceLocation, BakedModel> cakeprobe$bakedRegistry();
}
