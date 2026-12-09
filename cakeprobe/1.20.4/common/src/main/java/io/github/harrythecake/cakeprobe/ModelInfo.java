package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.harrythecake.cakeprobe.mixin.ModelManagerAccessor;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * The resolved model (design Q15): the model vanilla's item renderer picks for this stack, after overrides and
 * whatever resource-pack mods (CIT Resewn) change there, without calling those mods. Writes {@code model} (the baked
 * model's id when it is a registered model), {@code override} (the pick differs from the item's base model),
 * {@code sprites} (texture ids of its quads, all faces), {@code particle} and {@code customRenderer}.
 */
public final class ModelInfo {
	private static Map<ResourceLocation, BakedModel> lastRegistry;
	private static Map<BakedModel, ResourceLocation> reverse = new IdentityHashMap<>();

	private ModelInfo() {
	}

	public static JsonObject of(Minecraft mc, ItemStack stack) {
		JsonObject o = new JsonObject();
		try {
			ItemRenderer ir = mc.getItemRenderer();
			BakedModel base = ir.getItemModelShaper().getItemModel(stack);
			BakedModel model = ir.getModel(stack, mc.level, mc.player, 0);
			ResourceLocation id = idOf(mc, model);
			if (id != null) {
				o.addProperty("model", id.toString());
			}
			ResourceLocation baseId = idOf(mc, base);
			if (baseId != null && !baseId.equals(id)) {
				o.addProperty("baseModel", baseId.toString());
			}
			o.addProperty("override", model != base);
			Set<String> sprites = new LinkedHashSet<>();
			quads(model, null, sprites);
			for (Direction d : Direction.values()) {
				quads(model, d, sprites);
			}
			JsonArray arr = new JsonArray();
			sprites.forEach(arr::add);
			o.add("sprites", arr);
			o.addProperty("particle", model.getParticleIcon().contents().name().toString());
			o.addProperty("customRenderer", model.isCustomRenderer());
		} catch (RuntimeException e) {
			o.addProperty("error", e.toString());
		}
		return o;
	}

	private static void quads(BakedModel model, @Nullable Direction side, Set<String> out) {
		for (BakedQuad q : model.getQuads(null, side, RandomSource.create(42))) {
			out.add(q.getSprite().contents().name().toString());
		}
	}

	private static @Nullable ResourceLocation idOf(Minecraft mc, BakedModel model) {
		Map<ResourceLocation, BakedModel> reg = ((ModelManagerAccessor) mc.getModelManager()).cakeprobe$bakedRegistry();
		if (reg != lastRegistry) {
			// rebuilt after a resource reload (a new map instance)
			Map<BakedModel, ResourceLocation> r = new IdentityHashMap<>();
			if (reg != null) {
				reg.forEach((k, v) -> r.putIfAbsent(v, k));
			}
			reverse = r;
			lastRegistry = reg;
		}
		return reverse.get(model);
	}
}
