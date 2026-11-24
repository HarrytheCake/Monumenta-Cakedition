package io.github.harrythecake.cakedisplay.design;

import io.github.harrythecake.cakedisplay.CakeDisplay;
import io.github.harrythecake.cakeui.api.CakeUIApi;
import io.github.harrythecake.cakeui.api.Expression;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.resources.ResourceLocation;

/**
 * Compiles a {@link Design} with CakeUI's expression language (API version 5). Only loaded when {@link CakeUILink#ready()}:
 * everything here touches CakeUI's classes.
 */
public final class CakeUIDesigns {
	private CakeUIDesigns() {
	}

	/** The design compiled against {@code values} (the one instance its expressions read); images from {@code folder}. */
	public static DesignProgram compile(Design design, MobValues values, Path folder) {
		Map<String, String> problems = new LinkedHashMap<>();
		Set<String> used = new HashSet<>();
		boolean[] game = {false};
		java.util.function.Function<String, Supplier<?>> locals = name -> {
			Supplier<?> s = values.local(name);
			if (s != null) {
				used.add(name);
			}
			return s;
		};
		List<Compiled> out = new ArrayList<>();
		for (int i = 0; i < design.elements.size(); i++) {
			Design.Element e = design.elements.get(i);
			Compiled c = new Compiled(e.type);
			String key = Integer.toString(i);
			c.x = expr(e, "x", "0", locals, problems, key, game);
			c.y = expr(e, "y", "0", locals, problems, key, game);
			boolean text = e.type.equals("text");
			String size = e.type.equals("image") ? "16" : "100";
			c.width = text ? null : expr(e, "width", size, locals, problems, key, game);
			c.height = text ? null : expr(e, "height", e.type.equals("image") ? "16" : "6", locals, problems, key, game);
			c.visible = e.get("visible") == null || e.get("visible").isBlank() ? null : expr(e, "visible", "true", locals, problems, key, game);
			c.color = expr(e, "color", switch (e.type) {
				case "rect" -> "#000000aa";
				case "bar" -> "#00c000";
				default -> "#ffffff";
			}, locals, problems, key, game);
			c.colorBottom = e.get("colorBottom") == null || e.get("colorBottom").isBlank() ? null
					: expr(e, "colorBottom", "#ffffff", locals, problems, key, game);
			c.background = e.get("background") == null || e.get("background").isBlank() ? null
					: expr(e, "background", "#00000000", locals, problems, key, game);
			c.value = expr(e, "value", "1", locals, problems, key, game);
			c.segments = expr(e, "segments", "0", locals, problems, key, game);
			c.scale = expr(e, "scale", "1", locals, problems, key, game);
			if (text) {
				String src = e.get("text", "");
				try {
					c.text = CakeUIApi.get().compileText(src, locals);
					game[0] |= c.text.usesGameValues();
				} catch (IllegalArgumentException ex) {
					problems.put(key + ".text", ex.getMessage());
					c.text = CakeUIApi.get().compileText("?", null);
				}
			}
			c.align = e.get("align", "left");
			if (e.type.equals("image")) {
				String src = e.get("src", "");
				c.image = src.isEmpty() ? null : DesignImages.load(folder, src, problems, key + ".src");
			}
			out.add(c);
		}
		boolean dynamic = game[0] || used.stream().anyMatch(MobValues::perFrame);
		return new Program(design.scale, dynamic, out, problems);
	}

	private static Expression expr(Design.Element e, String prop, String fallback,
			java.util.function.Function<String, Supplier<?>> locals, Map<String, String> problems, String key, boolean[] game) {
		String src = e.get(prop, fallback);
		try {
			Expression x = CakeUIApi.get().compileExpression(src, locals);
			game[0] |= x.usesGameValues();
			return x;
		} catch (IllegalArgumentException ex) {
			problems.put(key + "." + prop, ex.getMessage());
			return CakeUIApi.get().compileExpression(fallback, null);
		}
	}

	private static final class Compiled {
		final String type;
		Expression x, y, width, height, visible, color, colorBottom, background, value, segments, scale, text;
		String align;
		ResourceLocation image;
		final float[] box = new float[4];
		boolean shown;

		Compiled(String type) {
			this.type = type;
		}
	}

	private record Program(double scale, boolean dynamic, List<Compiled> elements, Map<String, String> problems)
			implements DesignProgram {
		@Override
		public void build(MobValues v, boolean showText, Built out) {
			out.clear();
			Font font = Minecraft.getInstance().font;
			for (Compiled c : elements) {
				c.shown = false;
				if (c.visible != null && !c.visible.truth()) {
					continue;
				}
				float x = (float) c.x.number();
				float y = (float) c.y.number();
				switch (c.type) {
					case "rect" -> {
						float w = (float) c.width.number();
						float h = (float) c.height.number();
						int top = c.color.color();
						out.quad(x, y, x + w, y + h, top, c.colorBottom == null ? top : c.colorBottom.color());
						box(c, x, y, w, h);
					}
					case "bar" -> {
						float w = (float) c.width.number();
						float h = (float) c.height.number();
						if (c.background != null) {
							int bg = c.background.color();
							out.quad(x, y, x + w, y + h, bg, bg);
						}
						float f = (float) Math.max(0, Math.min(1, c.value.number()));
						if (f > 0) {
							int top = c.color.color();
							int bottom = c.colorBottom == null ? top : c.colorBottom.color();
							float end = x + w * f;
							int parts = (int) c.segments.number();
							if (parts > 1) {
								// pieces with a 1-pixel gap between them (what's behind shows through)
								float step = w / parts;
								for (int i = 0; i < parts; i++) {
									float x0 = x + i * step + (i > 0 ? 0.5f : 0);
									float x1 = Math.min(end, x + (i + 1) * step - (i < parts - 1 ? 0.5f : 0));
									out.quad(x0, y, x1, y + h, top, bottom);
								}
							} else {
								out.quad(x, y, end, y + h, top, bottom);
							}
						}
						box(c, x, y, w, h);
					}
					case "text" -> {
						if (!showText) {
							continue;
						}
						String s = c.text.text();
						if (s.isEmpty()) {
							continue;
						}
						float sc = (float) c.scale.number();
						if (sc <= 0) {
							continue;
						}
						float w = font.width(s) * sc;
						float left = switch (c.align) {
							case "center" -> x - w / 2;
							case "right" -> x - w;
							default -> x;
						};
						if (c.background != null) {
							int bg = c.background.color();
							out.quad(left - 2, y - 1, left + w + 2, y - 1 + (font.lineHeight + 1) * sc, bg, bg);
						}
						out.text(s, left / sc, y, sc, c.color.color());
						box(c, left, y, w, (font.lineHeight - 1) * sc);
					}
					case "image" -> {
						float w = (float) c.width.number();
						float h = (float) c.height.number();
						out.image(c.image, x, y, x + w, y + h, c.color.color());
						box(c, x, y, w, h);
					}
					default -> {
					}
				}
			}
		}

		private static void box(Compiled c, float x, float y, float w, float h) {
			c.box[0] = x;
			c.box[1] = y;
			c.box[2] = w;
			c.box[3] = h;
			c.shown = true;
		}

		@Override
		public float[] box(int element) {
			if (element < 0 || element >= elements.size() || !elements.get(element).shown) {
				return null;
			}
			return elements.get(element).box.clone();
		}
	}

	/** CakeUI's layout folder, or null. */
	public static Path layoutFolder() {
		return CakeUIApi.get().layoutFolder();
	}

	public static boolean devMode() {
		return CakeUIApi.get().devMode();
	}

	/** Re-reads the design whenever CakeUI's layout reloads, and puts "Health bars…" into CakeUI's HUD editor. */
	public static void hook() {
		CakeUIApi.get().onReload(ActiveDesign::invalidate);
		CakeUIApi.get().addEditorLink(CakeDisplay.MOD_ID,
				() -> net.minecraft.network.chat.Component.translatable("cakedisplay.editor.open"),
				DesignEditorScreen::new);
	}
}
