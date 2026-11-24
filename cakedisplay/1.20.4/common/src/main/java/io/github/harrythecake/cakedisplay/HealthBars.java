package io.github.harrythecake.cakedisplay;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Health bars. While a living entity is drawn ({@code LivingEntityRendererMixin}) its bar is only recorded; after all
 * entities {@link #flush} draws every bar in two batches. Per frame and entity it only reads health values; the wall
 * check runs every {@link #SIGHT_TICKS} ticks and the text is rebuilt only when health changes.
 */
public final class HealthBars {
	/** How often the wall check runs per entity (AsteorBar checked every frame). */
	static final int SIGHT_TICKS = 5;
	/** The bar sits this many bar pixels above the text's line (measured against AsteorBar's look, 2026-11-24). */
	static final float BAR_RAISE = 1;

	private static final HealthText TEXT = new HealthText();
	private static final Map<Integer, long[]> SIGHT = new HashMap<>();  // id -> {checked at tick, visible 0/1}
	private static final Map<Integer, Long> DRAWN = new HashMap<>();  // id -> tick last drawn (for the self-test)
	private static final Pending[] PENDING = new Pending[4096];
	private static int PENDING_COUNT;
	private static final Matrix4f TEXT_MATRIX = new Matrix4f();
	private static Config colorsFor;
	private static BarColors colors;
	private static long lastForget;
	private static long sightChecks;
	private static Method irisShadowPass;
	private static Object irisApi;
	private static boolean irisLooked;
	static boolean timing;
	static long nanos;
	static long bars;

	private HealthBars() {
	}

	/** Records the entity's bar (drawn later by {@link #flush}). */
	public static void render(LivingEntity entity, PoseStack pose, MultiBufferSource buffers) {
		Minecraft mc = Minecraft.getInstance();
		Config c = CakeDisplay.config();
		if (!c.enabled || mc.player == null || mc.level == null || inShadowPass()) {
			return;
		}
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		float health = entity.getHealth();
		float max = entity.getMaxHealth();
		float absorption = entity.getAbsorptionAmount();
		BarRules.Target t = new BarRules.Target(entity == mc.player, entity instanceof Player,
				entity instanceof ArmorStand, entity instanceof EnderDragon || entity instanceof WitherBoss,
				entity.isInvisibleTo(mc.player), entity.distanceToSqr(cam), health, max, absorption);
		if (!BarRules.show(c, t)) {
			return;
		}
		long tick = mc.level.getGameTime();
		if (BarRules.needsSight(c) && !canSee(mc, entity, tick)) {
			return;
		}
		if (tick - lastForget > 100) {  // every 5 s: drop entities not drawn for a while
			lastForget = tick;
			TEXT.forget(tick - 100);
			SIGHT.values().removeIf(v -> v[0] < tick - 100);
			DRAWN.values().removeIf(v -> v < tick - 100);
		}
		long start = timing ? System.nanoTime() : 0;
		DRAWN.put(entity.getId(), tick);
		if (PENDING_COUNT >= PENDING.length) {
			PENDING_COUNT = 0;  // no flush came for many frames (the event was skipped): start over, never grow
		}
		Pending p = PENDING[PENDING_COUNT];
		if (p == null) {
			p = PENDING[PENDING_COUNT] = new Pending();
		}
		PENDING_COUNT++;
		pose.pushPose();
		pose.translate(0, entity.getBbHeight() + c.offsetY, 0);
		pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
		float s = (float) c.scale;
		pose.scale(-s, -s, s);  // as vanilla's name tags: x mirrored, y down
		p.matrix.set(pose.last().pose());
		pose.popPose();
		p.health = BarRules.healthFraction(health, max);
		p.absorption = BarRules.absorptionFraction(absorption, max);
		p.text = c.showText ? TEXT.text(entity.getId(), health, max, absorption, tick) : null;
		if (timing) {
			nanos += System.nanoTime() - start;
			bars++;
		}
	}

	/**
	 * Draws every bar recorded this frame: first all quads (one batch), then all texts (one batch), so the buffer
	 * source switches render type twice per frame instead of twice per mob. Called after the entities are drawn.
	 */
	public static void flush(MultiBufferSource buffers) {
		if (PENDING_COUNT == 0) {
			return;
		}
		long start = timing ? System.nanoTime() : 0;
		Minecraft mc = Minecraft.getInstance();
		Config c = CakeDisplay.config();
		if (colorsFor != c) {
			colorsFor = c;
			colors = new BarColors(c);
		}
		int light = LightTexture.FULL_BRIGHT;
		float hw = c.barHalfWidth;
		float hh = c.barHalfHeight;
		float b = c.borderWidth;
		float up = BAR_RAISE;
		VertexConsumer v = buffers.getBuffer(RenderType.textBackground());
		float frame = b / 2;  // the frame is half of borderWidth thick, the absorption frame all of it
		for (int i = 0; i < PENDING_COUNT; i++) {
			Pending p = PENDING[i];
			Matrix4f m = p.matrix;
			// back to front, one bar pixel apart (positive z is away from the camera here); smaller steps fall below the
			// depth buffer's precision a few blocks away and the bar covered the text
			if (frame > 0) {
				quad(v, m, -hw - frame, -hh - frame - up, hw + frame, hh + frame - up, 3f, colors.border, colors.border, light);
			}
			if (p.absorption > 0) {
				float x1 = -hw - b + (2 * hw + 2 * b) * p.absorption;
				quad(v, m, -hw - b, -hh - b - up, x1, hh + b - up, 2.5f, colors.absorption, colors.absorption, light);
			}
			quad(v, m, -hw, -hh - up, hw, hh - up, 2f, colors.background, colors.background, light);
			if (p.health > 0) {
				int col = colors.health(p.health);
				// darker at the top, brighter at the bottom
				quad(v, m, -hw, -hh - up, -hw + 2 * hw * p.health, hh - up, 1f, BarColors.shade(col, 0.85f), BarColors.shade(col, 1.15f), light);
			}
		}
		Font font = mc.font;
		float ts = (float) c.textScale;
		for (int i = 0; i < PENDING_COUNT; i++) {
			Pending p = PENDING[i];
			if (p.text != null) {
				TEXT_MATRIX.set(p.matrix).translate(0, (float) c.textOffsetY, 0).scale(ts, ts, 1);
				String h = p.text.health();
				font.drawInBatch(h, -font.width(h) / 2f, 0, 0xFFFFFFFF, false, TEXT_MATRIX, buffers,
						Font.DisplayMode.NORMAL, 0, light);
				if (p.text.absorption() != null) {
					font.drawInBatch(p.text.absorption(), (-hw + 1) / ts, 0, 0xFFFFFF00, false, TEXT_MATRIX, buffers,
							Font.DisplayMode.NORMAL, 0, light);
				}
			}
			p.text = null;
		}
		PENDING_COUNT = 0;
		if (timing) {
			nanos += System.nanoTime() - start;
		}
	}

	/** One recorded bar: where (the full matrix) and what. Reused frame after frame. */
	private static final class Pending {
		final Matrix4f matrix = new Matrix4f();
		float health;
		float absorption;
		HealthText.Texts text;
	}

	/** Bottom-left, bottom-right, top-right, top-left (y grows downwards), the order vanilla's text effects use. */
	private static void quad(VertexConsumer v, Matrix4f m, float x0, float y0, float x1, float y1, float z, int top, int bottom, int light) {
		v.vertex(m, x0, y1, z).color(bottom >> 16 & 0xFF, bottom >> 8 & 0xFF, bottom & 0xFF, bottom >>> 24).uv2(light).endVertex();
		v.vertex(m, x1, y1, z).color(bottom >> 16 & 0xFF, bottom >> 8 & 0xFF, bottom & 0xFF, bottom >>> 24).uv2(light).endVertex();
		v.vertex(m, x1, y0, z).color(top >> 16 & 0xFF, top >> 8 & 0xFF, top & 0xFF, top >>> 24).uv2(light).endVertex();
		v.vertex(m, x0, y0, z).color(top >> 16 & 0xFF, top >> 8 & 0xFF, top & 0xFF, top >>> 24).uv2(light).endVertex();
	}

	/** The player's line of sight to the entity, asked again only every SIGHT_TICKS ticks (spread by entity id). */
	private static boolean canSee(Minecraft mc, LivingEntity entity, long tick) {
		long[] s = SIGHT.get(entity.getId());
		if (s == null || tick - s[0] >= SIGHT_TICKS) {
			boolean visible = mc.player.hasLineOfSight(entity);
			sightChecks++;
			// the next check comes at a tick spread by id, so a crowd doesn't check all in the same tick
			long checkedAt = s == null ? tick - Math.floorMod(entity.getId(), SIGHT_TICKS) : tick;
			SIGHT.put(entity.getId(), new long[] {checkedAt, visible ? 1 : 0});
			return visible;
		}
		return s[1] == 1;
	}

	/** Iris draws entities a second time for shadows; no bars there. Through Iris's public API, by reflection. */
	private static boolean inShadowPass() {
		if (!irisLooked) {
			irisLooked = true;
			try {
				Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				irisApi = api.getMethod("getInstance").invoke(null);
				irisShadowPass = api.getMethod("isRenderingShadowPass");
			} catch (ReflectiveOperationException | LinkageError e) {
				irisApi = null;  // no Iris
			}
		}
		if (irisApi == null) {
			return false;
		}
		try {
			return (Boolean) irisShadowPass.invoke(irisApi);
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	/** For the self-test: was this entity's bar drawn at {@code tick} or later? */
	static boolean drawnSince(int id, long tick) {
		Long t = DRAWN.get(id);
		return t != null && t >= tick;
	}

	static long textsBuilt() {
		return TEXT.built();
	}

	static long sightChecks() {
		return sightChecks;
	}
}
