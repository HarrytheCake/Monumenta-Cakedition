package io.github.harrythecake.cakemonu.fabric;

import ch.njol.unofficialmonumentamod.AbilityHandler;
import ch.njol.unofficialmonumentamod.ChannelHandler;
import ch.njol.unofficialmonumentamod.UnofficialMonumentaModClient;
import io.github.harrythecake.cakemonu.AbilitySource;
import io.github.harrythecake.cakemonu.CakeMonu;
import io.github.harrythecake.cakemonu.CakeMonuPlugin;
import io.github.harrythecake.cakemonu.CakeUIBridge;
import io.github.harrythecake.cakemonu.IconLayout;
import io.github.harrythecake.cakemonu.IconPlacement;
import io.github.harrythecake.cakemonu.SettingsScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Dev-client self-test ({@code -Dcakemonu.selftest=world}, needs UMM (and for the HUD editor part CakeUI) in
 * {@code 1.20.4/fabric/run/mods}): in a world, adds three made-up abilities (single player sends none), gives
 * one its own place, checks UMM's bar shrank and the icon is drawn on its own, moves and resizes it like
 * CakeUI's HUD editor would, checks the saved file, shoots {@code cakemonu-selftest-*.png}, opens the settings
 * screen; with CakeUI, right-clicks the moved icon in CakeUI's HUD editor (CakeMonu's settings open over it and
 * close back to it), then checks the Cake button column left of the inventory ({@link InventoryColumnCheck}); then
 * puts everything back. Ends with the log line "cakemonu self-test done: PASS|FAIL".
 */
final class SelfTest {
	static final boolean ENABLED = "world".equals(System.getProperty("cakemonu.selftest"));
	private static final String CLASS = "selftest";
	private static final String PLACED = CLASS + "/self-test 1";

	private static int ticks;
	private static int step;
	private static final List<String> failures = new ArrayList<>();
	private static double[] barBefore;
	private static boolean ummBarWasOn;
	private static net.minecraft.client.gui.screens.Screen editor;
	private static List<InventoryColumnCheck.Pressable> column = List.of();

	private SelfTest() {
	}

	static void tick(Minecraft mc) {
		if (step < 0 || mc.player == null || mc.level == null) {
			return;
		}
		ticks++;
		try {
			run(mc);
		} catch (Exception | LinkageError e) {
			CakeMonu.LOG.error("cakemonu self-test crashed", e);
			failures.add("crashed: " + e);
			finish(mc);
		}
	}

	private static void run(Minecraft mc) throws Exception {
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		AbilitySource src = CakeMonu.source();
		switch (step) {
			case 0 -> {
				if (ticks < 60) {
					return;
				}
				check(src.state() == AbilitySource.State.READY, "UMM bridge ready (state " + src.state() + ")");
				if (src.state() != AbilitySource.State.READY) {
					finish(mc);
					return;
				}
				ummBarWasOn = UnofficialMonumentaModClient.options.abilitiesDisplay_enabled;
				UnofficialMonumentaModClient.options.abilitiesDisplay_enabled = true;
				CakeMonu.clearAll();
				addAbilities();
				next();
			}
			case 1 -> {
				if (ticks < 10) {
					return;
				}
				check(src.current().size() == 3, "three abilities known (" + src.current().size() + ")");
				barBefore = src.barBox(sw, sh);
				check(barBefore != null, "UMM's bar box");
				CakeMonu.setPlaced(PLACED, true, sw, sh);
				check(CakeMonu.layout().has(PLACED), "ability got its own place");
				next();
			}
			case 2 -> {
				if (ticks < 10) {
					return;
				}
				int size = src.iconSize();
				int gap = src.iconGap();
				double[] bar = src.barBox(sw, sh);
				double along = src.horizontal() ? bar[2] : bar[3];
				double alongBefore = src.horizontal() ? barBefore[2] : barBefore[3];
				check(Math.abs(alongBefore - (3 * size + 2 * gap)) < 0.5, "bar had 3 icons (" + alongBefore + ")");
				check(Math.abs(along - (2 * size + gap)) < 0.5, "bar shrank to 2 icons (" + along + ")");
				check(Boolean.FALSE.equals(UmmAbilities.visibility(PLACED, true)), "placed ability left out of the bar");
				check(UmmAbilities.visibility(CLASS + "/self-test 0", true) == null, "other abilities stay UMM's");
				check(UmmAbilities.drawnLastFrame == 1, "placed icon drawn on its own (" + UmmAbilities.drawnLastFrame + ")");
				double[] box = CakeMonu.layout().get(PLACED).box(sw, sh, size);
				check(!overlaps(box, bar), "first place doesn't cover the bar");
				// like CakeUI's HUD editor: move it to the middle at 64 px, Done
				if (CakeUIBridge.editorAvailable()) {
					check(CakeMonuPlugin.testMove(PLACED, sw / 2.0 - 32, sh / 2.0 - 32, 64, sw, sh),
							"HUD editor movable moved and saved it");
				} else {
					CakeMonu.LOG.info("cakemonu self-test: CakeUI not in run/mods, moving through the layout instead");
					CakeMonu.layout().put(PLACED, IconPlacement.fromBox(sw / 2.0 - 32, sh / 2.0 - 32, 64, sw, sh, 0, size));
					CakeMonu.save();
				}
				IconLayout saved = IconLayout.read(CakeMonu.layoutFile());
				IconPlacement p = saved.get(PLACED);
				check(p != null && p.size == 64 && p.anchorX == 0.5 && p.anchorY == 0.5, "saved file has the new place (" + p + ")");
				next();
			}
			case 3 -> {
				if (ticks == 20) {
					Screenshot.grab(mc.gameDirectory, "cakemonu-selftest-hud.png", mc.getMainRenderTarget(), m -> {
					});
				}
				if (ticks < 30) {
					return;
				}
				check(UmmAbilities.drawnLastFrame == 1, "moved icon still drawn");
				// every ability placed: UMM's bar switches itself off
				CakeMonu.setPlaced(CLASS + "/self-test 0", true, sw, sh);
				CakeMonu.setPlaced(CLASS + "/self-test 2", true, sw, sh);
				check(UmmAbilities.allPlaced(), "all placed");
				mc.setScreen(new SettingsScreen(null));
				next();
			}
			case 4 -> {
				if (ticks == 20) {
					Screenshot.grab(mc.gameDirectory, "cakemonu-selftest-settings.png", mc.getMainRenderTarget(), m -> {
					});
				}
				if (ticks < 30) {
					return;
				}
				check(mc.screen instanceof SettingsScreen, "settings screen open");
				check(UmmAbilities.drawnLastFrame == 3, "three icons drawn (" + UmmAbilities.drawnLastFrame + ")");
				mc.setScreen(null);
				if (!CakeUIBridge.editorAvailable()) {
					CakeMonu.LOG.info("cakemonu self-test: CakeUI not in run/mods, HUD editor right-click and inventory column skipped");
					finish(mc);
					return;
				}
				check(CakeUIBridge.openEditor(null), "HUD editor opened");
				next();
			}
			case 5 -> {
				if (ticks < 20) {
					return;
				}
				// a right-click on the moved icon, through the editor's own mouse handler
				editor = mc.screen;
				double[] box = CakeMonu.layout().get(PLACED).box(sw, sh, src.iconSize());
				// near its top-left corner: the icon sits at the screen's centre, where the editor's crosshair piece is
				editor.mouseClicked(box[0] + 4, box[1] + 4, 1);
				check(mc.screen instanceof SettingsScreen, "right-click on the icon in the HUD editor opened CakeMonu's settings ("
						+ (mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()) + ")");
				check(mc.screen instanceof SettingsScreen st && PLACED.equals(st.focus()), "settings opened at that ability");
				next();
			}
			case 6 -> {
				if (ticks == 20) {
					Screenshot.grab(mc.gameDirectory, "cakemonu-selftest-editor-settings.png", mc.getMainRenderTarget(), m -> {
					});
				}
				if (ticks < 30) {
					return;
				}
				if (mc.screen != null) {
					mc.screen.onClose();
				}
				check(mc.screen == editor && editor != null, "closing the settings went back to the HUD editor");
				// two abilities back into UMM's bar (self-test 0 and 2): a right-click on the bar's second icon
				CakeMonu.setPlaced(CLASS + "/self-test 0", false, sw, sh);
				CakeMonu.setPlaced(CLASS + "/self-test 2", false, sw, sh);
				next();
			}
			case 7 -> {
				if (ticks < 20) {
					return;
				}
				double[] bar = src.barBox(sw, sh);
				check(bar != null, "UMM's bar is back with two icons");
				if (bar != null) {
					// the middle of the second half of the bar = the second icon, whatever the gap
					double x = src.horizontal() ? bar[0] + bar[2] * 0.75 : bar[0] + bar[2] / 2;
					double y = src.horizontal() ? bar[1] + bar[3] / 2 : bar[1] + bar[3] * 0.75;
					editor.mouseClicked(x, y, 1);
					check(mc.screen instanceof SettingsScreen st && (CLASS + "/self-test 2").equals(st.focus()),
							"right-click on UMM's bar in the HUD editor opened the settings at the icon under the mouse ("
									+ (mc.screen instanceof SettingsScreen st2 ? st2.focus() : mc.screen == null ? "nothing" : mc.screen.getClass().getSimpleName()) + ")");
				}
				next();
			}
			case 8 -> {
				if (ticks == 20) {
					Screenshot.grab(mc.gameDirectory, "cakemonu-selftest-bar-settings.png", mc.getMainRenderTarget(), m -> {
					});
				}
				if (ticks < 30) {
					return;
				}
				if (mc.screen instanceof SettingsScreen) {
					mc.screen.onClose();
				}
				check(mc.screen == editor, "and closed back to the HUD editor");
				mc.setScreen(null);
				mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
				next();
			}
			case 9 -> {
				if (ticks == 20) {
					Screenshot.grab(mc.gameDirectory, "cakemonu-selftest-inventory-column.png", mc.getMainRenderTarget(), m -> {
					});
				}
				if (ticks < 30) {
					return;
				}
				column = InventoryColumnCheck.check(mc, SelfTest::check);
				next();
			}
			case 10 -> {
				// each of the column's buttons (but CakeBook's) opens its screen and the inventory comes back
				int i = (ticks - 1) / 20;
				int phase = (ticks - 1) % 20;
				if (i >= column.size()) {
					mc.setScreen(null);
					finish(mc);
					return;
				}
				var b = column.get(i);
				if (phase == 0) {
					if (!(mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) {
						mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
					}
					check(InventoryColumnCheck.press(mc, b), b.label() + " button found in the open inventory");
				} else if (phase == 10) {
					String name = mc.screen == null ? "nothing" : mc.screen.getClass().getName();
					check(name.startsWith(b.expected()), b.label() + " button opened " + name);
					if (mc.screen != null) {
						mc.screen.onClose();
					}
					check(mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen,
							b.label() + " screen closed back to the inventory");
				}
			}
			default -> {
			}
		}
	}

	private static void addAbilities() {
		AbilityHandler h = UnofficialMonumentaModClient.abilityHandler;
		synchronized (h) {
			h.abilityData.clear();
			for (int i = 0; i < 3; i++) {
				ChannelHandler.ClassUpdatePacket.AbilityInfo p = new ChannelHandler.ClassUpdatePacket.AbilityInfo();
				p.name = "Self-test " + i;
				p.className = CLASS;
				AbilityHandler.AbilityInfo a = new AbilityHandler.AbilityInfo(p);
				a.initialCooldown = 20 * 600;
				a.remainingCooldown = i == 1 ? 20 * 300 : 0;
				h.abilityData.add(a);
			}
		}
	}

	private static void finish(Minecraft mc) {
		try {
			CakeMonu.clearAll();
			AbilityHandler h = UnofficialMonumentaModClient.abilityHandler;
			synchronized (h) {
				h.abilityData.clear();
			}
			UnofficialMonumentaModClient.options.abilitiesDisplay_enabled = ummBarWasOn;
		} catch (RuntimeException | LinkageError e) {
			failures.add("clean-up: " + e);
		}
		step = -1;
		CakeMonu.LOG.info("cakemonu self-test done: {}{}", failures.isEmpty() ? "PASS" : "FAIL ", failures.isEmpty() ? "" : failures);
	}

	private static void next() {
		step++;
		ticks = 0;
	}

	private static void check(boolean ok, String what) {
		CakeMonu.LOG.info("cakemonu self-test: {} {}", ok ? "ok  " : "FAIL", what);
		if (!ok) {
			failures.add(what);
		}
	}

	private static boolean overlaps(double[] a, double[] b) {
		return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
	}
}
