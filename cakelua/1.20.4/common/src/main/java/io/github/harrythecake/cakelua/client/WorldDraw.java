package io.github.harrythecake.cakelua.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.game.PackClient;
import io.github.harrythecake.cakelua.game.WorldElement;
import io.github.harrythecake.cakelua.packs.PackManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws every running pack's world drawings ({@code client.draw3d}) at the end of the world render. In strict mode
 * every drawing is depth-tested (blocks hide it, ADR 0017); {@code throughWalls} works only in open mode.
 */
public final class WorldDraw {
	private WorldDraw() {
	}

	public static void render(PoseStack pose, Camera camera) {
		Minecraft mc = Minecraft.getInstance();
		PackManager m = CakeLuaClient.manager();
		if (m == null || mc.level == null || mc.options.hideGui) return;
		List<PackClient> clients = m.runningClients();
		if (clients.isEmpty()) return;
		boolean open = McGameView.modeNow() == Mode.OPEN;
		Vec3 cam = camera.getPosition();
		double max2 = WorldElement.MAX_DISTANCE * WorldElement.MAX_DISTANCE;
		List<WorldElement> depth = new ArrayList<>();
		List<WorldElement> through = new ArrayList<>();
		for (PackClient pc : clients) {
			for (WorldElement el : pc.world()) {
				if (!el.visible) continue;
				double cx = el.kind == WorldElement.Kind.TEXT ? el.x1 : (el.x1 + el.x2) / 2;
				double cy = el.kind == WorldElement.Kind.TEXT ? el.y1 : (el.y1 + el.y2) / 2;
				double cz = el.kind == WorldElement.Kind.TEXT ? el.z1 : (el.z1 + el.z2) / 2;
				if (cam.distanceToSqr(cx, cy, cz) > max2) continue;
				(open && el.throughWalls ? through : depth).add(el);
			}
		}
		if (depth.isEmpty() && through.isEmpty()) return;
		pose.pushPose();
		pose.translate(-cam.x, -cam.y, -cam.z);
		draw(pose, camera, depth, true);
		draw(pose, camera, through, false);
		pose.popPose();
	}

	private static void draw(PoseStack pose, Camera camera, List<WorldElement> els, boolean depthTest) {
		if (els.isEmpty()) return;
		Matrix4f mat = pose.last().pose();
		if (depthTest) RenderSystem.enableDepthTest();
		else RenderSystem.disableDepthTest();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);

		Tesselator tess = Tesselator.getInstance();
		BufferBuilder b = tess.getBuilder();
		boolean anyFill = false;
		b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (WorldElement el : els) {
			if (el.kind != WorldElement.Kind.BOX || !el.fill) continue;
			anyFill = true;
			quads(b, mat, el);
		}
		if (anyFill) tess.end();
		else b.end().release();

		// lines as vanilla draws its block outline: the lines shader with normals (screen-space width)
		RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
		RenderSystem.lineWidth(2.5f);
		b.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
		boolean anyLine = false;
		Matrix3f normal = pose.last().normal();
		for (WorldElement el : els) {
			if (el.kind == WorldElement.Kind.LINE) {
				line(b, mat, normal, el.color, el.x1, el.y1, el.z1, el.x2, el.y2, el.z2);
				anyLine = true;
			} else if (el.kind == WorldElement.Kind.BOX && !el.fill) {
				box(b, mat, normal, el);
				anyLine = true;
			}
		}
		if (anyLine) tess.end();
		else b.end().release();
		RenderSystem.lineWidth(1);
		RenderSystem.enableCull();
		RenderSystem.enableDepthTest();

		Font font = Minecraft.getInstance().font;
		MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
		for (WorldElement el : els) {
			if (el.kind != WorldElement.Kind.TEXT || el.text == null) continue;
			pose.pushPose();
			pose.translate(el.x1, el.y1, el.z1);
			pose.mulPose(camera.rotation());
			float s = 0.025f * el.scale;
			pose.scale(-s, -s, s);
			Component c = Texts.component(el.text);
			float x = -font.width(c) / 2f;
			font.drawInBatch(c, x, 0, el.color, false, pose.last().pose(), buffers,
					depthTest ? Font.DisplayMode.NORMAL : Font.DisplayMode.SEE_THROUGH, el.background, LightTexture.FULL_BRIGHT);
			pose.popPose();
		}
		buffers.endBatch();
	}

	private static void quads(BufferBuilder b, Matrix4f m, WorldElement el) {
		float x1 = (float) Math.min(el.x1, el.x2), y1 = (float) Math.min(el.y1, el.y2), z1 = (float) Math.min(el.z1, el.z2);
		float x2 = (float) Math.max(el.x1, el.x2), y2 = (float) Math.max(el.y1, el.y2), z2 = (float) Math.max(el.z1, el.z2);
		int c = el.color;
		float[][] faces = {
				{x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2}, {x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1},
				{x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1}, {x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2},
				{x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1}, {x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2}};
		for (float[] f : faces) {
			for (int i = 0; i < 12; i += 3) vertex(b, m, c, f[i], f[i + 1], f[i + 2]);
		}
	}

	private static void box(BufferBuilder b, Matrix4f m, Matrix3f n, WorldElement el) {
		double x1 = Math.min(el.x1, el.x2), y1 = Math.min(el.y1, el.y2), z1 = Math.min(el.z1, el.z2);
		double x2 = Math.max(el.x1, el.x2), y2 = Math.max(el.y1, el.y2), z2 = Math.max(el.z1, el.z2);
		int c = el.color;
		line(b, m, n, c, x1, y1, z1, x2, y1, z1);
		line(b, m, n, c, x2, y1, z1, x2, y1, z2);
		line(b, m, n, c, x2, y1, z2, x1, y1, z2);
		line(b, m, n, c, x1, y1, z2, x1, y1, z1);
		line(b, m, n, c, x1, y2, z1, x2, y2, z1);
		line(b, m, n, c, x2, y2, z1, x2, y2, z2);
		line(b, m, n, c, x2, y2, z2, x1, y2, z2);
		line(b, m, n, c, x1, y2, z2, x1, y2, z1);
		line(b, m, n, c, x1, y1, z1, x1, y2, z1);
		line(b, m, n, c, x2, y1, z1, x2, y2, z1);
		line(b, m, n, c, x2, y1, z2, x2, y2, z2);
		line(b, m, n, c, x1, y1, z2, x1, y2, z2);
	}

	private static void line(BufferBuilder b, Matrix4f m, Matrix3f n, int c, double x1, double y1, double z1, double x2, double y2, double z2) {
		float dx = (float) (x2 - x1), dy = (float) (y2 - y1), dz = (float) (z2 - z1);
		float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1e-6f) return;
		dx /= len;
		dy /= len;
		dz /= len;
		int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, bl = c & 0xFF, a = (c >>> 24) & 0xFF;
		b.vertex(m, (float) x1, (float) y1, (float) z1).color(r, g, bl, a).normal(n, dx, dy, dz).endVertex();
		b.vertex(m, (float) x2, (float) y2, (float) z2).color(r, g, bl, a).normal(n, dx, dy, dz).endVertex();
	}

	private static void vertex(BufferBuilder b, Matrix4f m, int argb, float x, float y, float z) {
		b.vertex(m, x, y, z).color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF).endVertex();
	}
}
