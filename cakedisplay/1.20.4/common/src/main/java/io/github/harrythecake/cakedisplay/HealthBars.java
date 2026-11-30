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
import io.github.harrythecake.cakedisplay.design.ActiveDesign;
import io.github.harrythecake.cakedisplay.design.Built;
import io.github.harrythecake.cakedisplay.design.DesignProgram;
import io.github.harrythecake.cakedisplay.design.DesignRenderer;
import io.github.harrythecake.cakedisplay.design.MobValues;

/**
 * Health bars. While a living entity is drawn ({@code LivingEntityRendererMixin}) its bar is only recorded; after all
 * entities {@link #flush} draws every bar in two batches. Per frame and entity it only reads health values; the wall
 * check runs every {@link #SIGHT_TICKS} ticks and the text is rebuilt only when health changes.
 */
public final class HealthBars {
	/** How often the wall check runs per entity (AsteorBar checked every frame). */
	static final int SIGHT_TICKS = 5;
	static final float BAR_RAISE = Look.BAR_RAISE;

	private static final HealthText TEXT = new HealthText();
	private static final Map<Integer, long[]> SIGHT = new HashMap<>();  // id -> {checked at tick, visible 0/1}
	private static final Map<Integer, Long> DRAWN = new HashMap<>();  // id -> tick last drawn (for the self-test)
	private static final Map<Integer, Object[]> HIDDEN = new HashMap<>();  // id -> {name, list, hidden}
	/** Designs (style "cakeui"), built per mob only when its values change. */
	private static final Map<Integer, Built> DESIGNS = new HashMap<>();
	private static final java.util.Comparator<Pending> FAR_FIRST = (a, b) -> Double.compare(b.distance, a.distance);
	static long designBuilds;
	private static final Pending[] PENDING = new Pending[4096];
	private static int PENDING_COUNT;
	private static final Matrix4f TEXT_MATRIX = new Matrix4f();
	private static final Built PREVIEW_BUILT = new Built();
	private static final HealthText PREVIEW_TEXT = new HealthText();  // one entry, rebuilt per sample (screen only)
	private static Config lookFor;
	private static Look look;
	private static BarColors colors;
	/** {@link #colors} with the frame in the mark colour (invisible or glowing mobs). */
	private static BarColors marked;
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
		boolean invisible = entity.isInvisibleTo(mc.player);
		BarRules.Target t = new BarRules.Target(entity == mc.player, kind(entity), invisible,
				invisible && hasGear(entity), entity.isCurrentlyGlowing(), entity.distanceToSqr(cam), health, max,
				absorption);
		if (!BarRules.show(c, t)) {
			return;
		}
		HideList hides = c.hides();
		if (!hides.isEmpty() && hidden(hides, entity)) {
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
			HIDDEN.clear();  // asked again for the mobs still around
			DESIGNS.values().removeIf(v -> v.seen < tick - 100);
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
		DesignProgram program = ActiveDesign.program(c);
		float s = program != null ? (float) program.scale() : look(c).scale;
		pose.scale(-s, -s, s);  // as vanilla's name tags: x mirrored, y down
		p.matrix.set(pose.last().pose());
		pose.popPose();
		p.distance = t.distanceSq();
		p.marked = BarRules.marked(c, t);
		p.built = program == null ? null : design(entity, program, c, health, max, absorption, tick, t);
		if (p.built != null) {
			p.text = null;
			if (timing) {
				nanos += System.nanoTime() - start;
				bars++;
			}
			return;
		}
		p.health = BarRules.healthFraction(health, max);
		p.absorption = BarRules.absorptionFraction(absorption, max);
		p.text = c.showText || !look(c).bar ? TEXT.text(entity.getId(), health, max, absorption, tick) : null;
		if (timing) {
			nanos += System.nanoTime() - start;
			bars++;
		}
	}

	/** The mob's built design: the cached one while its values are the same, else built again. */
	private static Built design(LivingEntity entity, DesignProgram program, Config c, float health, float max,
			float absorption, long tick, BarRules.Target t) {
		Built b = DESIGNS.computeIfAbsent(entity.getId(), id -> new Built());
		b.seen = tick;
		boolean hurt = entity.hurtTime > 0;
		Object name = entity.getCustomName();
		boolean marked = BarRules.marked(c, t);
		int flags = (hurt ? 1 : 0) | (t.invisible() ? 2 : 0) | (t.glowing() ? 4 : 0) | (marked ? 8 : 0);
		if (!program.dynamic() && !b.changed(program, health, max, absorption, flags, name, c.showText)) {
			return b;
		}
		MobValues v = ActiveDesign.values();
		fill(v, entity, health, max, absorption, hurt);
		v.isInvisible = t.invisible();
		v.isGlowing = t.glowing();
		v.marked = marked;
		v.markColor = BarColors.parse(c.markColor, 0xFFC080FF);
		program.build(v, c.showText, b);
		b.remember(program, health, max, absorption, flags, name, c.showText);
		designBuilds++;
		return b;
	}

	/** The mob's values for a design. */
	static void fill(MobValues v, LivingEntity entity, float health, float max, float absorption, boolean hurt) {
		Minecraft mc = Minecraft.getInstance();
		v.health = health;
		v.maxHealth = max;
		v.absorption = absorption;
		v.texts();
		v.isPlayer = entity instanceof Player;
		v.isBoss = entity instanceof EnderDragon || entity instanceof WitherBoss;
		v.isHostile = entity instanceof net.minecraft.world.entity.monster.Enemy;
		v.kind = kind(entity).name().toLowerCase(java.util.Locale.ROOT);
		v.isInvisible = mc.player != null && entity.isInvisibleTo(mc.player);
		v.isGlowing = entity.isCurrentlyGlowing();
		v.marked = false;
		net.minecraft.network.chat.Component name = entity.getCustomName();
		v.hasName = name != null;
		v.name = name == null ? "" : name.getString();
		v.nameColor = name == null ? 0xFFFFFF : nameColor(name);
		v.type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
		v.distance = Math.sqrt(entity.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()));
		v.hurt = hurt;
	}

	/** Player, boss, armor stand, monster, neutral mob or the rest. */
	static BarRules.Kind kind(LivingEntity entity) {
		if (entity instanceof Player) {
			return BarRules.Kind.PLAYER;
		}
		if (entity instanceof EnderDragon || entity instanceof WitherBoss) {
			return BarRules.Kind.BOSS;
		}
		if (entity instanceof ArmorStand) {
			return BarRules.Kind.ARMOR_STAND;
		}
		if (entity instanceof net.minecraft.world.entity.monster.Enemy) {
			return BarRules.Kind.HOSTILE;
		}
		if (entity instanceof net.minecraft.world.entity.NeutralMob) {
			return BarRules.Kind.NEUTRAL;
		}
		return BarRules.Kind.PASSIVE;
	}

	/** Wears armor or holds an item: what vanilla still draws on an invisible mob. */
	static boolean hasGear(LivingEntity entity) {
		for (net.minecraft.world.item.ItemStack s : entity.getArmorSlots()) {
			if (!s.isEmpty()) {
				return true;
			}
		}
		return !entity.getMainHandItem().isEmpty() || !entity.getOffhandItem().isEmpty();
	}

	/** Hide list check, cached per entity while its custom name stays the same object and the list the same. */
	private static boolean hidden(HideList hides, LivingEntity entity) {
		net.minecraft.network.chat.Component name = entity.getCustomName();
		Object[] cached = HIDDEN.get(entity.getId());
		if (cached != null && cached[0] == name && cached[1] == hides) {
			return (Boolean) cached[2];
		}
		String type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
		boolean hit = hides.hides(type, name == null ? null : name.getString());
		if (HIDDEN.size() > 8192) {
			HIDDEN.clear();
		}
		HIDDEN.put(entity.getId(), new Object[] {name, hides, hit});
		return hit;
	}

	/** The first colour in a name (its own style or a part's), as 0xRRGGBB; white without one. */
	private static int nameColor(net.minecraft.network.chat.Component name) {
		int[] found = {-1};
		name.visit((style, text) -> {
			if (style.getColor() != null && !text.isEmpty()) {
				found[0] = style.getColor().getValue();
				return java.util.Optional.of(Boolean.TRUE);
			}
			return java.util.Optional.empty();
		}, net.minecraft.network.chat.Style.EMPTY);
		return found[0] < 0 ? 0xFFFFFF : found[0];
	}

	/** The designs recorded this frame, far to near (the design render type keeps the order it is given). */
	private static void flushDesigns(MultiBufferSource buffers, Font font, int light) {
		java.util.Arrays.sort(PENDING, 0, PENDING_COUNT, FAR_FIRST);
		for (int i = 0; i < PENDING_COUNT; i++) {
			if (PENDING[i].built != null) {
				DesignRenderer.quads(buffers, PENDING[i].matrix, PENDING[i].built, light);
			}
		}
		for (int i = 0; i < PENDING_COUNT; i++) {
			if (PENDING[i].built != null) {
				DesignRenderer.images(buffers, PENDING[i].matrix, PENDING[i].built, light);
			}
		}
		for (int i = 0; i < PENDING_COUNT; i++) {
			if (PENDING[i].built != null) {
				DesignRenderer.texts(buffers, PENDING[i].matrix, PENDING[i].built, font, light);
				PENDING[i].built = null;
			}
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
		Font font = Minecraft.getInstance().font;
		if (PENDING[0].built != null) {  // one style for all: designs or the built-in looks
			flushDesigns(buffers, font, LightTexture.FULL_BRIGHT);
			PENDING_COUNT = 0;
			if (timing) {
				nanos += System.nanoTime() - start;
			}
			return;
		}
		Look look = look(CakeDisplay.config());
		int light = LightTexture.FULL_BRIGHT;
		VertexConsumer v = buffers.getBuffer(RenderType.textBackground());
		for (int i = 0; i < PENDING_COUNT; i++) {
			Pending p = PENDING[i];
			drawQuads(v, p.matrix, look, p.marked ? marked : colors, font, p.health, p.absorption, p.text, light);
		}
		for (int i = 0; i < PENDING_COUNT; i++) {
			Pending p = PENDING[i];
			drawTexts(buffers, p.matrix, look, font, p.health, p.text, light);
			p.text = null;
		}
		PENDING_COUNT = 0;
		if (timing) {
			nanos += System.nanoTime() - start;
		}
	}

	/** The look for this config, and its colours, worked out again only when the config changes. */
	static Look look(Config c) {
		if (lookFor != c) {
			lookFor = c;
			look = Look.of(c);
			colors = new BarColors(look);
			marked = colors.marked(BarColors.parse(c.markColor, 0xFFC080FF));
		}
		return look;
	}

	/**
	 * One bar's quads, back to front one bar pixel apart (positive z is away from the camera; smaller steps fall below
	 * the depth buffer's precision a few blocks away and the bar covered the text). Units are bar pixels, y down.
	 */
	static void drawQuads(VertexConsumer v, Matrix4f m, Look look, BarColors colors, Font font, float health,
			float absorption, HealthText.Texts text, int light) {
		if (!look.bar) {
			if (look.textBox && text != null) {
				float ts = look.textScale;
				float w = font.width(text.health()) + (text.absorption() == null ? 0 : font.width("+") + font.width(text.absorption()) + 3);
				float x0 = -w / 2 * ts - 2;
				float y0 = look.textOffsetY - 1;
				quad(v, m, x0, y0, -x0, y0 + (font.lineHeight + 1) * ts, 1f, colors.textBox, colors.textBox, light);
			}
			return;
		}
		float hw = look.halfWidth;
		float hh = look.halfHeight;
		float b = look.borderWidth;
		float up = BAR_RAISE;
		float frame = b / 2;  // the frame is half of borderWidth thick, the absorption frame all of it
		if (frame > 0) {
			quad(v, m, -hw - frame, -hh - frame - up, hw + frame, hh + frame - up, 3f, colors.border, colors.border, light);
		}
		if (absorption > 0) {
			float x1 = -hw - b + (2 * hw + 2 * b) * absorption;
			quad(v, m, -hw - b, -hh - b - up, x1, hh + b - up, 2.5f, colors.absorption, colors.absorption, light);
		}
		quad(v, m, -hw, -hh - up, hw, hh - up, 2f, colors.background, colors.background, light);
		if (health > 0) {
			int col = colors.health(health);
			int top = BarColors.shade(col, look.shadeTop);
			int bottom = BarColors.shade(col, look.shadeBottom);
			float end = -hw + 2 * hw * health;
			if (look.segments > 1) {
				// the fill in pieces with a 1-pixel gap between them (the empty part shows through); notches drawn on top
				// let the absorption frame through, since translucent quads are re-sorted
				float step = 2 * hw / look.segments;
				for (int i = 0; i < look.segments; i++) {
					float x0 = -hw + i * step + (i > 0 ? 0.5f : 0);
					float x1 = Math.min(end, -hw + (i + 1) * step - (i < look.segments - 1 ? 0.5f : 0));
					if (x1 > x0) {
						quad(v, m, x0, -hh - up, x1, hh - up, 1f, top, bottom, light);
					}
				}
			} else {
				quad(v, m, -hw, -hh - up, end, hh - up, 1f, top, bottom, light);
			}
		}
	}

	/** One bar's texts: "health/max" centred, the absorption number yellow (left on the bar, else after the text). */
	static void drawTexts(MultiBufferSource buffers, Matrix4f m, Look look, Font font, float health,
			HealthText.Texts text, int light) {
		if (text == null) {
			return;
		}
		float ts = look.textScale;
		TEXT_MATRIX.set(m).translate(0, look.textOffsetY, 0).scale(ts, ts, 1);
		String h = text.health();
		int color = look.textByHealth ? Look.textColor(health) : 0xFFFFFFFF;
		String abs = text.absorption();
		float extra = !look.bar && abs != null ? font.width("+") + font.width(abs) + 3 : 0;
		float x = -(font.width(h) + extra) / 2f;
		font.drawInBatch(h, x, 0, color, false, TEXT_MATRIX, buffers, Font.DisplayMode.NORMAL, 0, light);
		if (abs != null) {
			if (look.bar) {
				font.drawInBatch(abs, (-look.halfWidth + 1) / ts, 0, 0xFFFFFF00, false, TEXT_MATRIX, buffers,
						Font.DisplayMode.NORMAL, 0, light);
			} else {
				float ax = x + font.width(h) + 3;
				font.drawInBatch("+", ax, 0, 0xFFFFFF00, false, TEXT_MATRIX, buffers, Font.DisplayMode.NORMAL, 0, light);
				font.drawInBatch(abs, ax + font.width("+"), 0, 0xFFFFFF00, false, TEXT_MATRIX, buffers,
						Font.DisplayMode.NORMAL, 0, light);
			}
		}
	}

	/**
	 * Draws a sample bar on a screen (the settings preview): same code as in the world, z flipped because on screens
	 * larger z is nearer. {@code pose} is the screen's pose with the bar's centre already translated in.
	 */
	public static void drawPreview(MultiBufferSource buffers, Matrix4f pose, Config c, float health, float max,
			float absorption) {
		DesignProgram program = ActiveDesign.program(c);
		if (program != null) {
			MobValues v = ActiveDesign.values();
			v.set(new MobValues());
			v.health = health;
			v.maxHealth = max;
			v.absorption = absorption;
			v.isHostile = true;
			v.texts();
			program.build(v, c.showText, PREVIEW_BUILT);
			Matrix4f m = new Matrix4f(pose).scale(1, 1, -1);
			Font font = Minecraft.getInstance().font;
			DesignRenderer.quads(buffers, m, PREVIEW_BUILT, LightTexture.FULL_BRIGHT);
			DesignRenderer.images(buffers, m, PREVIEW_BUILT, LightTexture.FULL_BRIGHT);
			DesignRenderer.texts(buffers, m, PREVIEW_BUILT, font, LightTexture.FULL_BRIGHT);
			return;
		}
		Look l = Look.of(c);
		BarColors cols = new BarColors(l);
		Font font = Minecraft.getInstance().font;
		Matrix4f m = new Matrix4f(pose).scale(1, 1, -1);
		HealthText.Texts text = c.showText || !l.bar ? PREVIEW_TEXT.text(0, health, max, absorption, 0) : null;
		int light = LightTexture.FULL_BRIGHT;
		float f = BarRules.healthFraction(health, max);
		drawQuads(buffers.getBuffer(RenderType.textBackground()), m, l, cols, font, f,
				BarRules.absorptionFraction(absorption, max), text, light);
		drawTexts(buffers, new Matrix4f(m).translate(0, 0, -0.01f), l, font, f, text, light);
	}

	/** One recorded bar: where (the full matrix) and what. Reused frame after frame. */
	private static final class Pending {
		final Matrix4f matrix = new Matrix4f();
		float health;
		float absorption;
		HealthText.Texts text;
		Built built;
		double distance;
		boolean marked;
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

	static long designBuilds() {
		return designBuilds;
	}

	/** Drops the built designs (the config or the design changed). */
	public static void forgetDesigns() {
		DESIGNS.clear();
	}

	static long textsBuilt() {
		return TEXT.built();
	}

	static long sightChecks() {
		return sightChecks;
	}
}
