package io.github.harrythecake.cakelua.client;

import io.github.harrythecake.cakelua.game.GameView;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.game.PackScreen;
import io.github.harrythecake.cakelua.game.TextData;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The client API's view of Minecraft 1.20.4 ({@link GameView}). Strict mode (every server, Realms, someone else's LAN
 * world) filters reads through {@link Sight}; open mode = this client runs the world itself (single player, also when
 * opened to LAN). Everything is built fresh as plain data.
 */
public final class McGameView implements GameView {
	/** Our own toast kind for scripts: one at a time, replaced by the next, shown 5 s. */
	private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(5000L);
	private static final int LORE_LINES = 32;

	/** Script titles mustn't come back as title events (a pack echoing titles would loop). */
	static boolean scriptTitle;

	private final RandomSource random = RandomSource.create();

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	@Override
	public boolean inWorld() {
		return mc().level != null && mc().player != null;
	}

	@Override
	public Mode mode() {
		return modeNow();
	}

	/** The client self-test only: pretend strict (or open) mode in its single-player world. */
	public static @Nullable Mode forced;

	public static Mode modeNow() {
		if (forced != null) return forced;
		Minecraft mc = mc();
		return mc.level != null && mc.hasSingleplayerServer() ? Mode.OPEN : Mode.STRICT;
	}

	@Override
	public String language() {
		return mc().getLanguageManager().getSelected();
	}

	// region player

	@Override
	public @Nullable Map<String, Object> player() {
		LocalPlayer p = mc().player;
		if (p == null || mc().level == null) return null;
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("name", p.getGameProfile().getName());
		m.put("uuid", p.getUUID().toString());
		m.put("x", p.getX());
		m.put("y", p.getY());
		m.put("z", p.getZ());
		m.put("yaw", (double) p.getYRot());
		m.put("pitch", (double) p.getXRot());
		m.put("health", (double) p.getHealth());
		m.put("maxHealth", (double) p.getMaxHealth());
		m.put("absorption", (double) p.getAbsorptionAmount());
		m.put("food", p.getFoodData().getFoodLevel());
		m.put("saturation", (double) p.getFoodData().getSaturationLevel());
		m.put("armor", p.getArmorValue());
		m.put("air", p.getAirSupply());
		m.put("level", p.experienceLevel);
		m.put("xp", (double) p.experienceProgress);
		m.put("slot", p.getInventory().selected + 1);
		m.put("gameMode", mc().gameMode == null ? "survival" : mc().gameMode.getPlayerMode().getName());
		m.put("onGround", p.onGround());
		m.put("sneaking", p.isShiftKeyDown());
		m.put("sprinting", p.isSprinting());
		m.put("swimming", p.isSwimming());
		m.put("flying", p.getAbilities().flying);
		m.put("dimension", p.level().dimension().location().toString());
		List<Object> effects = new ArrayList<>();
		for (MobEffectInstance e : p.getActiveEffects()) {
			ResourceLocation id = BuiltInRegistries.MOB_EFFECT.getKey(e.getEffect());
			effects.add(Map.of("id", id == null ? "?" : id.toString(), "amplifier", e.getAmplifier(), "duration", e.getDuration()));
		}
		m.put("effects", effects);
		return m;
	}

	@Override
	public @Nullable List<@Nullable Object> inventory() {
		LocalPlayer p = mc().player;
		if (p == null) return null;
		List<Object> out = new ArrayList<>(41);
		for (int i = 0; i < 36; i++) out.add(item(p.getInventory().getItem(i)));
		for (int i = 0; i < 4; i++) out.add(item(p.getInventory().armor.get(i)));
		out.add(item(p.getInventory().offhand.get(0)));
		return out;
	}

	static @Nullable Map<String, Object> item(ItemStack s) {
		if (s.isEmpty()) return null;
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
		m.put("count", s.getCount());
		m.put("name", s.getHoverName().getString());
		List<Object> lore = new ArrayList<>();
		CompoundTag display = s.getTagElement("display");
		if (display != null && display.contains("Lore", Tag.TAG_LIST)) {
			ListTag list = display.getList("Lore", Tag.TAG_STRING);
			for (int i = 0; i < list.size() && i < LORE_LINES; i++) {
				try {
					Component line = Component.Serializer.fromJson(list.getString(i));
					if (line != null) lore.add(line.getString());
				} catch (RuntimeException e) {
					// a broken lore line is skipped
				}
			}
		}
		m.put("lore", lore);
		if (s.isDamageableItem()) {
			m.put("damage", s.getDamageValue());
			m.put("maxDamage", s.getMaxDamage());
		}
		m.put("enchanted", s.isEnchanted());
		return m;
	}

	// endregion
	// region world

	@Override
	public @Nullable Map<String, Object> world() {
		ClientLevel level = mc().level;
		LocalPlayer p = mc().player;
		if (level == null || p == null) return null;
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("dimension", level.dimension().location().toString());
		m.put("time", level.getDayTime() % 24000);
		m.put("day", level.getDayTime() / 24000);
		m.put("raining", level.isRaining());
		m.put("thundering", level.isThundering());
		level.getBiome(p.blockPosition()).unwrapKey().ifPresent(k -> m.put("biome", k.location().toString()));
		ServerData server = mc().getCurrentServer();
		if (server != null && !mc().hasSingleplayerServer()) m.put("server", server.ip);
		return m;
	}

	@Override
	public @Nullable Map<String, Object> block(int x, int y, int z) {
		ClientLevel level = mc().level;
		LocalPlayer p = mc().player;
		if (level == null || p == null) return null;
		BlockPos pos = new BlockPos(x, y, z);
		if (!level.isLoaded(pos)) return null;
		if (modeNow() == Mode.STRICT && !Sight.get().canSee(p, pos)) return null;
		return block(level.getBlockState(pos), pos);
	}

	static Map<String, Object> block(BlockState state, BlockPos pos) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
		m.put("x", pos.getX());
		m.put("y", pos.getY());
		m.put("z", pos.getZ());
		Map<String, Object> props = new LinkedHashMap<>();
		for (Map.Entry<Property<?>, Comparable<?>> e : state.getValues().entrySet()) props.put(e.getKey().getName(), name(e.getKey(), e.getValue()));
		m.put("properties", props);
		return m;
	}

	@SuppressWarnings("unchecked")
	private static <T extends Comparable<T>> String name(Property<T> p, Comparable<?> v) {
		return p.getName((T) v);
	}

	@Override
	public List<Map<String, Object>> entities(double radius, @Nullable String type) {
		ClientLevel level = mc().level;
		LocalPlayer p = mc().player;
		if (level == null || p == null) return List.of();
		boolean strict = modeNow() == Mode.STRICT;
		double r2 = radius * radius;
		List<Entity> found = new ArrayList<>();
		for (Entity e : level.entitiesForRendering()) {
			if (e == p || e.isRemoved()) continue;
			if (e.distanceToSqr(p) > r2) continue;
			if (type != null && !type.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString())) continue;
			if (strict && e.isInvisible() && !e.isCurrentlyGlowing()) continue;
			found.add(e);
		}
		found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
		List<Map<String, Object>> out = new ArrayList<>();
		for (Entity e : found) {
			if (strict && !Sight.get().canSee(p, e)) continue;
			out.add(entity(e, p));
		}
		return out;
	}

	static Map<String, Object> entity(Entity e, LocalPlayer p) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", e.getId());
		m.put("type", BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
		m.put("name", e.getName().getString());
		m.put("x", e.getX());
		m.put("y", e.getY());
		m.put("z", e.getZ());
		m.put("yaw", (double) e.getYRot());
		m.put("pitch", (double) e.getXRot());
		m.put("distance", Math.sqrt(e.distanceToSqr(p)));
		m.put("player", e instanceof Player);
		if (e instanceof LivingEntity l) {
			m.put("health", (double) l.getHealth());
			m.put("maxHealth", (double) l.getMaxHealth());
		}
		m.put("glowing", e.isCurrentlyGlowing());
		m.put("hostile", e instanceof Enemy);
		return m;
	}

	@Override
	public @Nullable Map<String, Object> target() {
		HitResult hit = mc().hitResult;
		LocalPlayer p = mc().player;
		ClientLevel level = mc().level;
		if (hit == null || p == null || level == null || hit.getType() == HitResult.Type.MISS) return null;
		Map<String, Object> m;
		if (hit instanceof BlockHitResult b) {
			m = block(level.getBlockState(b.getBlockPos()), b.getBlockPos());
			m.put("kind", "block");
			m.put("face", b.getDirection().getName());
		} else if (hit instanceof EntityHitResult e) {
			m = entity(e.getEntity(), p);
			m.put("kind", "entity");
		} else {
			return null;
		}
		return m;
	}

	// endregion
	// region keys, effects

	@Override
	public boolean keyDown(String pack, String key) {
		return PackKeys.isDown(pack, key);
	}

	@Override
	public boolean playSound(String id, float volume, float pitch) {
		ResourceLocation rl = ResourceLocation.tryParse(id);
		if (rl == null || mc().getSoundManager().getSoundEvent(rl) == null) return false;
		mc().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(rl), pitch, volume));
		return true;
	}

	@Override
	public boolean particle(String id, double x, double y, double z, double dx, double dy, double dz, int count, double speed) {
		ResourceLocation rl = ResourceLocation.tryParse(id);
		LocalPlayer p = mc().player;
		if (rl == null || p == null) return false;
		ParticleType<?> type = BuiltInRegistries.PARTICLE_TYPE.get(rl);
		if (!(type instanceof SimpleParticleType simple)) return false;
		if (p.position().distanceToSqr(new Vec3(x, y, z)) > 64 * 64) return false;
		if (count == 0) {
			mc().particleEngine.createParticle(simple, x, y, z, dx * speed, dy * speed, dz * speed);
			return true;
		}
		for (int i = 0; i < count; i++) {
			mc().particleEngine.createParticle(simple, x + random.nextGaussian() * dx, y + random.nextGaussian() * dy, z + random.nextGaussian() * dz,
					random.nextGaussian() * speed, random.nextGaussian() * speed, random.nextGaussian() * speed);
		}
		return true;
	}

	@Override
	public void toast(TextData title, @Nullable TextData text) {
		SystemToast.addOrUpdate(mc().getToasts(), TOAST, Texts.component(title), text == null ? null : Texts.component(text));
	}

	@Override
	public void chatShow(TextData text) {
		// a marker bar beside the line says it came from a script pack (hover it), so a script can't pass as the server
		mc().gui.getChat().addMessage(Texts.component(text), null,
				new GuiMessageTag(0xFFAA00, null, Component.translatable("cakelua.chat.fromPack"), "CakeLua"));
	}

	@Override
	public void titleShow(@Nullable TextData title, @Nullable TextData subtitle, int fadeIn, int stay, int fadeOut) {
		scriptTitle = true;
		try {
			mc().gui.setTimes(fadeIn, stay, fadeOut);
			if (subtitle != null) mc().gui.setSubtitle(Texts.component(subtitle));
			mc().gui.setTitle(title == null ? Component.empty() : Texts.component(title));
		} finally {
			scriptTitle = false;
		}
	}

	@Override
	public void actionbarShow(TextData text) {
		scriptTitle = true;
		try {
			mc().gui.setOverlayMessage(Texts.component(text), false);
		} finally {
			scriptTitle = false;
		}
	}

	// endregion
	// region send, screens

	@Override
	public void sendChat(String text) {
		ClientPacketListener c = mc().getConnection();
		if (c != null) c.sendChat(text);
	}

	@Override
	public void sendCommand(String command) {
		ClientPacketListener c = mc().getConnection();
		if (c != null) c.sendCommand(command);
	}

	@Override
	public void openScreen(PackScreen screen) {
		mc().setScreen(new LuaScreen(screen));
	}

	@Override
	public void closeScreen(PackScreen screen) {
		if (mc().screen instanceof LuaScreen s && s.model() == screen) mc().setScreen(null);
	}

	// endregion
}
