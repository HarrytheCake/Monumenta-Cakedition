package io.github.harrythecake.cakedisplay.design;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/**
 * Draws built designs: every mob's quads in one batch (a render type that keeps the order they were given in, so
 * elements paint over the ones before them), then the images, then the texts. Callers give the bars far to near.
 */
public final class DesignRenderer {
	/** Quads and images sit one bar pixel behind the text (positive z is away from the camera). */
	private static final float BACK = 1f;
	private static final Matrix4f TEXT_MATRIX = new Matrix4f();

	private DesignRenderer() {
	}

	public static void quads(MultiBufferSource buffers, Matrix4f m, Built b, int light) {
		if (b.quads == 0) {
			return;
		}
		// vanilla's GUI fill type: translucent, depth-tested, drawn in the order given (text backgrounds are re-sorted,
		// which put a later element under an earlier one); no lightmap needed, the bars are full-bright anyway
		VertexConsumer v = buffers.getBuffer(RenderType.gui());
		for (int i = 0; i < b.quads; i++) {
			int top = b.quadColor[i * 2];
			int bottom = b.quadColor[i * 2 + 1];
			float x0 = b.quad[i * 4], y0 = b.quad[i * 4 + 1], x1 = b.quad[i * 4 + 2], y1 = b.quad[i * 4 + 3];
			v.vertex(m, x0, y1, BACK).color(bottom >> 16 & 0xFF, bottom >> 8 & 0xFF, bottom & 0xFF, bottom >>> 24).endVertex();
			v.vertex(m, x1, y1, BACK).color(bottom >> 16 & 0xFF, bottom >> 8 & 0xFF, bottom & 0xFF, bottom >>> 24).endVertex();
			v.vertex(m, x1, y0, BACK).color(top >> 16 & 0xFF, top >> 8 & 0xFF, top & 0xFF, top >>> 24).endVertex();
			v.vertex(m, x0, y0, BACK).color(top >> 16 & 0xFF, top >> 8 & 0xFF, top & 0xFF, top >>> 24).endVertex();
		}
	}

	public static void images(MultiBufferSource buffers, Matrix4f m, Built b, int light) {
		for (int i = 0; i < b.images; i++) {
			VertexConsumer v = buffers.getBuffer(RenderType.text(b.imageTexture[i]));
			int c = b.imageColor[i];
			int r = c >> 16 & 0xFF, g = c >> 8 & 0xFF, bl = c & 0xFF, a = c >>> 24;
			float x0 = b.image[i * 4], y0 = b.image[i * 4 + 1], x1 = b.image[i * 4 + 2], y1 = b.image[i * 4 + 3];
			v.vertex(m, x0, y1, BACK).color(r, g, bl, a).uv(0, 1).uv2(light).endVertex();
			v.vertex(m, x1, y1, BACK).color(r, g, bl, a).uv(1, 1).uv2(light).endVertex();
			v.vertex(m, x1, y0, BACK).color(r, g, bl, a).uv(1, 0).uv2(light).endVertex();
			v.vertex(m, x0, y0, BACK).color(r, g, bl, a).uv(0, 0).uv2(light).endVertex();
		}
	}

	public static void texts(MultiBufferSource buffers, Matrix4f m, Built b, Font font, int light) {
		for (int i = 0; i < b.texts; i++) {
			float s = b.textPlace[i * 3 + 2];
			TEXT_MATRIX.set(m).translate(0, b.textPlace[i * 3 + 1], 0).scale(s, s, 1);
			font.drawInBatch(b.text[i], b.textPlace[i * 3], 0, b.textColor[i], false, TEXT_MATRIX, buffers,
					Font.DisplayMode.NORMAL, 0, light);
		}
	}
}
