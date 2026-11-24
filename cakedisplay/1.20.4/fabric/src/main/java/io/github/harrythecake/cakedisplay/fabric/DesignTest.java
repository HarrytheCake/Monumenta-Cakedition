package io.github.harrythecake.cakedisplay.fabric;

import io.github.harrythecake.cakedisplay.CakeDisplay;
import io.github.harrythecake.cakedisplay.Config;
import io.github.harrythecake.cakedisplay.Look;
import io.github.harrythecake.cakedisplay.SelfTestAccess;
import io.github.harrythecake.cakedisplay.design.ActiveDesign;
import io.github.harrythecake.cakedisplay.design.Design;
import io.github.harrythecake.cakedisplay.design.DesignEditorScreen;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;

/**
 * Development only, part of the world self-test when CakeUI 0.5+ is there (ticks counted from SelfTest.DESIGN_AT):
 * Classic drawn as a design (to compare with the built-in Classic shot), a made-up design with rules, that unchanged
 * mobs are not built again, the editor (a drag, then Done saves the player's design), and CakeUI's HUD editor with
 * the "Health bars…" button. Leaves the dev run's config and design as they were.
 */
final class DesignTest {
	private static Config original;
	private static long buildsBefore;
	private static DesignEditorScreen editor;

	private DesignTest() {
	}

	static void tick(Minecraft mc, int t) {
		try {
			step(mc, t);
		} catch (Exception e) {
			SelfTest.reportFrom("design step " + t, false, e.toString());
			CakeDisplay.LOGGER.error("CakeDisplay design test", e);
		}
	}

	private static void step(Minecraft mc, int t) throws Exception {
		switch (t) {
			case 0 -> {
				original = CakeDisplay.config();
				Files.deleteIfExists(ActiveDesign.personalFile());
				ActiveDesign.invalidate();
				use(Look.CAKEUI);
			}
			case 5 -> {
				SelfTest.shotFrom(mc, "cakedisplay-design-classic.png");
				SelfTest.reportFrom("classic as a design", ActiveDesign.source() == ActiveDesign.Source.BUILT_IN,
						"source " + ActiveDesign.source() + ", " + ActiveDesign.design().elements.size() + " elements");
			}
			case 10 -> {
				ActiveDesign.savePersonal(madeUp());
				CakeDisplay.setConfig(CakeDisplay.config().copy());  // a new config object: the cache sees a new program
			}
			case 15 -> {
				SelfTest.shotFrom(mc, "cakedisplay-design-custom.png");
				SelfTest.reportFrom("own design used", ActiveDesign.source() == ActiveDesign.Source.PERSONAL,
						"source " + ActiveDesign.source());
				buildsBefore = SelfTestAccess.designBuilds();
			}
			case 35 -> {
				long builds = SelfTestAccess.designBuilds() - buildsBefore;
				// the husks don't change: nothing to build in 20 ticks
				SelfTest.reportFrom("designs built only on change", builds == 0, builds + " builds in 20 ticks");
			}
			case 40 -> {
				editor = new DesignEditorScreen(null);
				mc.setScreen(editor);
			}
			case 45 -> SelfTest.shotFrom(mc, "cakedisplay-editor.png");
			case 50 -> {
				Design before = editor.selfTestDesign().copy();
				editor.selfTestMove(1, 6, -3);
				String x = editor.selfTestDesign().elements.get(1).get("x");
				String y = editor.selfTestDesign().elements.get(1).get("y");
				float wantX = Float.parseFloat(before.elements.get(1).get("x")) + 6;
				float wantY = Float.parseFloat(before.elements.get(1).get("y")) - 3;
				SelfTest.reportFrom("editor drag moves an element", Float.parseFloat(x) == wantX && Float.parseFloat(y) == wantY,
						"x " + x + " y " + y);
			}
			case 55 -> SelfTest.shotFrom(mc, "cakedisplay-editor-moved.png");
			case 60 -> {
				editor.selfTestDone();
				String file = Files.readString(ActiveDesign.personalFile());
				SelfTest.reportFrom("editor saves the design", file.contains("x: -34") && Look.CAKEUI.equals(CakeDisplay.config().style),
						"style " + CakeDisplay.config().style);
			}
			case 70 -> {
				boolean opened = io.github.harrythecake.cakeui.api.CakeUIApi.get().openHudEditor(null);
				SelfTest.reportFrom("CakeUI's HUD editor opens", opened, "opened=" + opened);
			}
			case 75 -> {
				SelfTest.shotFrom(mc, "cakedisplay-hudeditor.png");
				boolean link = mc.screen != null && mc.screen.children().stream().anyMatch(w ->
						w instanceof net.minecraft.client.gui.components.Button b
								&& b.getMessage().getString().equals(net.minecraft.network.chat.Component.translatable("cakedisplay.editor.open").getString()));
				SelfTest.reportFrom("Health bars button in CakeUI's HUD editor", link, "found=" + link);
			}
			case 80 -> {
				// press it: our editor opens over the HUD editor
				mc.screen.children().stream().filter(w -> w instanceof net.minecraft.client.gui.components.Button b
								&& b.getMessage().getString().equals(net.minecraft.network.chat.Component.translatable("cakedisplay.editor.open").getString()))
						.findFirst().ifPresent(w -> ((net.minecraft.client.gui.components.Button) w).onPress());
			}
			case 85 -> SelfTest.reportFrom("the button opens the design editor", mc.screen instanceof DesignEditorScreen,
					"screen " + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()));
			case 90 -> {
				mc.screen.onClose();  // back to the HUD editor
			}
			case 95 -> {
				mc.setScreen(null);
				Files.deleteIfExists(ActiveDesign.personalFile());
				ActiveDesign.invalidate();
				CakeDisplay.setConfig(original);
				Config.saveAndApply(original);
			}
			default -> {
			}
		}
	}

	private static void use(String style) {
		Config c = CakeDisplay.config().copy();
		c.style = style;
		CakeDisplay.setConfig(c);
	}

	/** A made-up design: red bar for monsters, four parts when max health ≥ 20, the type over it, a text under it. */
	private static Design madeUp() {
		Design d = new Design();
		d.elements.add(new Design.Element("rect").set("name", "Frame").set("x", -41).set("y", -7).set("width", 82).set("height", 7)
				.set("color", "#000000c0"));
		d.elements.add(new Design.Element("bar").set("name", "Health").set("x", -40).set("y", -6).set("width", 80).set("height", 5)
				.set("value", "mob.healthFraction").set("color", "mob.isHostile ? #ff5050 : #50ff50")
				.set("colorBottom", "mob.isHostile ? #901010 : #108010").set("background", "#30303080")
				.set("segments", "mob.maxHealth >= 20 ? 4 : 0"));
		d.elements.add(new Design.Element("text").set("name", "Numbers").set("x", 0).set("y", -16).set("text", "{mob.healthText}")
				.set("align", "center").set("scale", 0.7).set("color", "mob.healthFraction < 0.5 ? #ff8080 : #ffffff"));
		d.elements.add(new Design.Element("text").set("name", "Type").set("x", 0).set("y", 2).set("text", "{mob.type}")
				.set("align", "center").set("scale", 0.5).set("color", "#c0c0ff").set("background", "#00000080")
				.set("visible", "!mob.isPlayer"));
		return d;
	}
}
