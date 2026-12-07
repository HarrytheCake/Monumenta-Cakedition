package io.github.harrythecake.cakelua.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Line of sight for strict mode (ADR 0017: a script learns nothing a vanilla player couldn't see). A block counts as
 * visible when a ray from the player's eyes reaches it first (its centre or one of its corners); an entity when a ray
 * reaches its eyes, centre or feet unblocked. Answers are kept {@link #KEEP_TICKS} ticks (like CakeDisplay's wall
 * check), and new block checks are capped per tick ({@link #NEW_BLOCK_CHECKS}): more return "not visible" until the
 * next tick.
 */
final class Sight {
	static final int KEEP_TICKS = 5;
	static final int NEW_BLOCK_CHECKS = 128;
	/** Strict block reads reach this far (blocks). */
	static final double BLOCK_REACH = 64;

	private record Seen(long tick, boolean visible) {
	}

	private final Map<Long, Seen> blocks = new HashMap<>();
	private final Map<Integer, Seen> entities = new HashMap<>();
	private long tick;
	private int newChecks;

	/** Once per client tick. */
	void tick(long now) {
		tick = now;
		newChecks = 0;
		if (now % 100 == 0) {
			blocks.values().removeIf(s -> now - s.tick > KEEP_TICKS);
			entities.values().removeIf(s -> now - s.tick > KEEP_TICKS);
		}
	}

	void clear() {
		blocks.clear();
		entities.clear();
	}

	boolean canSee(LocalPlayer player, BlockPos pos) {
		Vec3 eye = player.getEyePosition();
		Vec3 centre = Vec3.atCenterOf(pos);
		if (eye.distanceToSqr(centre) > BLOCK_REACH * BLOCK_REACH) return false;
		long key = pos.asLong();
		Seen s = blocks.get(key);
		if (s != null && tick - s.tick <= KEEP_TICKS) return s.visible;
		if (newChecks >= NEW_BLOCK_CHECKS) return false;
		newChecks++;
		boolean visible = rayReaches(player, eye, centre, pos);
		for (int i = 0; i < 8 && !visible; i++) {
			Vec3 corner = new Vec3(pos.getX() + ((i & 1) == 0 ? 0.05 : 0.95), pos.getY() + ((i & 2) == 0 ? 0.05 : 0.95),
					pos.getZ() + ((i & 4) == 0 ? 0.05 : 0.95));
			visible = rayReaches(player, eye, corner, pos);
		}
		blocks.put(key, new Seen(tick, visible));
		return visible;
	}

	private static boolean rayReaches(LocalPlayer player, Vec3 from, Vec3 to, BlockPos target) {
		BlockHitResult hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(target);
	}

	boolean canSee(LocalPlayer player, Entity e) {
		if (e == player) return true;
		Seen s = entities.get(e.getId());
		if (s != null && tick - s.tick <= KEEP_TICKS) return s.visible;
		Vec3 eye = player.getEyePosition();
		AABB box = e.getBoundingBox();
		boolean visible = clear(player, eye, e.getEyePosition()) || clear(player, eye, box.getCenter())
				|| clear(player, eye, new Vec3(box.getCenter().x, box.minY + 0.1, box.getCenter().z));
		entities.put(e.getId(), new Seen(tick, visible));
		return visible;
	}

	private static boolean clear(LocalPlayer player, Vec3 from, Vec3 to) {
		return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
	}

	static Sight get() {
		return INSTANCE;
	}

	private static final Sight INSTANCE = new Sight();

	static Minecraft mc() {
		return Minecraft.getInstance();
	}
}
