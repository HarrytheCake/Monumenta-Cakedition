package io.github.harrythecake.cakeconfighub;

import com.mojang.brigadier.CommandDispatcher;
import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.cloud.CloudService;
import io.github.harrythecake.cakeconfighub.shared.ChatReply;
import io.github.harrythecake.cakeconfighub.shared.Profile;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;
import io.github.harrythecake.cakeconfighub.shared.SharedSettings;
import io.github.harrythecake.cakeconfighub.shared.Value;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The cloud in CakeConfighub (ADR 0025; {@code -Dcakeconfighub.selftest=cloud}, title screen of the dev client), against
 * a <b>local</b> CakeCloud Go server it starts itself ({@code -Dcakeconfighub.goServer=<binary>}, {@code serve
 * --pairing} on 127.0.0.1, data in the scratch folder); never the deployed server, never Mojang (sign-in with Minecraft
 * is only checked to be offered). Needs {@code -Dcakeconfighub.sharedDir=<scratch>}, so the cloud's token goes to
 * {@code <scratch>/cloud}, never to {@code %APPDATA%/.cake/cloud}. Walks: the Cloud tab signed out (Sign in greyed
 * until a server is saved), Save, the pairing code, signed in (the This PC column now shows), Sync now on the tab and
 * in the Settings footer, then {@code /cakeconfighub cloud …} through the real command tree (status, slots, untick,
 * sync, signout, pair, delete with [Confirm]). Screenshots {@code screenshots/cakeconfighub-cloud-<language>-<step>.png}.
 * Logs "CakeConfighub cloud self-test: … (PASS|FAIL)" and ends with "CakeConfighub cloud self-test done".
 */
final class CloudSelfTest {
	static final boolean ON = CakeConfighub.SELF_TEST_MODE.equals("cloud");
	private static final String MAIN = "Main";
	private static final String TECH = "Tech packs";
	private static final Pattern AT = Pattern.compile("CakeCloud server \\S+ at (http://127\\.0\\.0\\.1:\\d+)");
	private static final Pattern CODE = Pattern.compile("Pairing code for \"[^\"]*\" \\(([a-z2-7]+)\\): (\\S+)");
	private static boolean started;
	private static boolean finished;
	private static int waited;
	private static int ticks;
	private static int failures;
	/** A step waiting for the cloud's background press to end (ticks waited). */
	private static int waitingSince = -1;
	private static SharedSettingsScreen page;
	private static Process server;
	private static Path data;
	private static String url;
	private static String account;
	private static final List<Component> chat = new ArrayList<>();

	private CloudSelfTest() {
	}

	private static void check(String what, boolean ok, Object detail) {
		if (!ok) {
			failures++;
		}
		CakeConfighub.LOGGER.info("CakeConfighub cloud self-test: {} {} ({})", what, detail, ok ? "PASS" : "FAIL");
	}

	private static void shot(Minecraft mc, String step) {
		String name = "cakeconfighub-cloud-" + mc.options.languageCode + "-" + step + ".png";
		Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), t -> {
		});
		CakeConfighub.LOGGER.info("CakeConfighub cloud self-test: screenshot {}", name);
	}

	static void tick(Minecraft mc) {
		if (!ON || finished) {
			return;
		}
		if (!started) {
			if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen) || ++waited < 60) {
				return;
			}
			started = true;
			SharedDirs.Resolved where = SharedSettings.cakeFolder();
			if (where.source() != SharedDirs.Source.PROPERTY) {
				check("a scratch Cake folder (-D" + SharedDirs.PROPERTY + ")", false, where.root());
				finish(mc);
				return;
			}
		}
		// a step that started a press waits here until its answer arrived (at most 30 s)
		if (waitingSince >= 0) {
			if (Cloud.busy() && ++waitingSince < 600) {
				return;
			}
			check("the press answered in time", !Cloud.busy(), waitingSince + " ticks");
			waitingSince = -1;
		}
		ticks++;
		try {
			step(mc);
		} catch (Exception | AssertionError e) {
			check("no exception", false, e.toString());
			CakeConfighub.LOGGER.error("CakeConfighub cloud self-test", e);
			finish(mc);
		}
	}

	/** The next step runs once the press that is working now has answered. */
	private static void awaitPress() {
		waitingSince = 0;
	}

	private static void step(Minecraft mc) throws Exception {
		switch (ticks) {
			case 1 -> {
				Path scratch = SharedSettings.cakeFolder().root();
				check("the pack switch: the cloud is on in a plain install", Cloud.enabled(), "");
				Path cloudDir = scratch.resolve("cloud");
				check("the cloud's files stay in the scratch folder", Cloud.service().paths().cloudDir().equals(cloudDir.toAbsolutePath().normalize()),
						Cloud.service().paths().cloudDir());
				startServer(scratch);
				// two profiles on this PC, "Main" the favorite; this instance joins "Main"
				SharedSettings.createProfile(MAIN);
				SharedSettings.createProfile(TECH);
				SharedSettings.storage().update(MAIN, p -> p.put("minecraft:fov", new Profile.Entry(Value.number(80), Instant.now().minusSeconds(600),
						"Other instance"), "", false));
				SharedSettings.setFavorite(MAIN);
				SharedSettingsClient.join(mc, MAIN, false);
				check("joined", SharedSettings.enabled(), SharedSettings.state().profile);
				check("This PC column hidden before signing in (one PC, not signed in)", !SharedSettings.marks().showThisPc(), "");
				page = new SharedSettingsScreen(new TitleScreen());
				mc.setScreen(page);
				page.showTab(SharedSettingsScreen.Tab.CLOUD);
			}
			case 20 -> {
				shot(mc, "1-signed-out");
				check("Cloud tab shown", tabButton(page, Component.translatable("cakeconfighub.ui.tab.cloud").getString()) != null, "");
				Button signIn = button(page, Component.translatable("cakeconfighub.cloud.screen.signin").getString());
				check("Sign in with Minecraft offered, greyed without a server", signIn != null && !signIn.active, signIn == null ? "missing" : "active=" + signIn.active);
				check("the pairing-code link", button(page, Component.translatable("cakeconfighub.cloud.screen.use_code").getString()) != null, "");
				EditBox box = editBox(page, 0);
				check("the server address field", box != null, "");
				box.setValue(url);
				press(page, "cakeconfighub.cloud.screen.server.save");
			}
			case 26 -> {
				check("Save stored the server", url.equals(Cloud.service().config().server), Cloud.service().config().server);
				Button signIn = button(page, Component.translatable("cakeconfighub.cloud.screen.signin").getString());
				check("Sign in with Minecraft usable once a server is saved", signIn != null && signIn.active, "");
				press(page, "cakeconfighub.cloud.screen.use_code");
			}
			case 30 -> {
				EditBox code = editBox(page, 1);
				check("the pairing-code field", code != null, "");
				code.setValue(pairingCode("Cloud Self Test"));
			}
			case 33 -> {
				// shots a few ticks after a change: the frame on screen is the one drawn before
				shot(mc, "2-pairing");
				press(page, "cakeconfighub.cloud.screen.pair");
				awaitPress();
			}
			case 34 -> {
				check("paired through the tab: signed in", Cloud.signedIn(), Cloud.last());
				account = Cloud.service().config().account;
				check("This PC column shows once signed in (ADR 0025)", SharedSettings.marks().showThisPc(), "");
				Button sync = button(page, Component.translatable("cakeconfighub.cloud.screen.sync").getString());
				check("signed in: Sync now on the tab", sync != null && sync.active, "");
				check("signed in: Web page, Sign out, Delete account…", button(page, Component.translatable("cakeconfighub.cloud.screen.web").getString()) != null
						&& button(page, Component.translatable("cakeconfighub.cloud.screen.unpair").getString()) != null
						&& button(page, Component.translatable("cakeconfighub.cloud.screen.delete").getString()) != null, "");
				CloudService.Overview o = Cloud.service().overview();
				check("the favorite is ticked by default, the other not",
						o.profiles().stream().anyMatch(p -> p.name().equals(MAIN) && p.ticked()) && o.profiles().stream().anyMatch(p -> p.name().equals(TECH) && !p.ticked()),
						o.profiles());
			}
			case 37 -> {
				shot(mc, "3-signed-in");
				press(page, "cakeconfighub.cloud.screen.sync");
				awaitPress();
			}
			case 38 -> {
				CloudService.Message m = Cloud.last();
				check("Sync now on the tab", m != null && m.ok() && m.key().endsWith("sync.done"), m);
				CloudService.Overview o = Cloud.service().overview();
				check("Main has slot 1 on the server", o.profiles().stream().anyMatch(p -> p.name().equals(MAIN) && p.slot() == 1), o.profiles());
				check("slots and kept-until known", o.max() > 0 && o.used() == 1 && o.keptUntil() != null, o.used() + "/" + o.max() + " " + o.keptUntil());
				check("last sync shown", Cloud.service().lastSync() != null, Cloud.service().lastSync());
			}
			case 40 -> {
				shot(mc, "4-synced");
				page.showTab(SharedSettingsScreen.Tab.SETTINGS);
			}
			case 50 -> {
				Button footer = button(page, Component.translatable("cakeconfighub.cloud.ui.footerSync").getString());
				check("Settings footer: Cloud: Sync now while signed in", footer != null && footer.active, "");
				shot(mc, "5-settings-footer");
				footer.onPress();
				awaitPress();
			}
			case 51 -> {
				CloudService.Message m = Cloud.last();
				check("Sync now from the Settings footer", m != null && m.ok() && m.key().endsWith("sync.same"), m);
				mc.setScreen(new TitleScreen());
				// the chat commands through the real /cakeconfighub tree (Fabric's tree has the same nodes); on the title screen
				// Fabric's client dispatcher doesn't exist, so chat buttons are off: the test stands in for "a client command"
				io.github.harrythecake.cakeconfighub.shared.SharedChat.setButtons(() -> ChatReply.Buttons.RUN);
				List<Component> help = run("cakeconfighub help");
				check("help lists the cloud commands", help.stream().anyMatch(c -> c.getString().startsWith("/cakeconfighub cloud sync")), help.size());
				List<Component> status = run("cakeconfighub cloud");
				check("cloud (bare) = status: signed in, the account", !status.isEmpty() && status.get(0).getString().contains("Cloud Self Test"),
						status.isEmpty() ? "" : status.get(0).getString());
				check("status says signed in", status.stream().anyMatch(c -> c.getString().contains(url)), status.isEmpty() ? "" : status.get(0).getString());
				check("status: the buttons", hasButton(SharedChatCommands.recentLines(), "/cakeconfighub cloud sync", ChatReply.Click.SUGGEST)
						&& hasButton(SharedChatCommands.recentLines(), "/cakeconfighub cloud slots", ChatReply.Click.RUN), "");
				List<Component> slots = run("cakeconfighub cloud slots");
				check("slots lists both profiles", slots.stream().anyMatch(c -> c.getString().contains(MAIN)) && slots.stream().anyMatch(c -> c.getString().contains(TECH)),
						slots.size());
				check("slots: tick buttons only fill the chat box", hasButton(SharedChatCommands.recentLines(), "/cakeconfighub cloud tick \"Tech packs\"", ChatReply.Click.SUGGEST), "");
				run("cakeconfighub cloud tick tech PACKS");
				check("cloud tick (case ignored)", Cloud.service().overview().profiles().stream().anyMatch(p -> p.name().equals(TECH) && p.ticked()), "");
				run("cakeconfighub cloud sync");
				awaitPress();
			}
			case 52 -> {
				CloudService.Message m = Cloud.last();
				check("cloud sync", m != null && m.ok() && m.key().endsWith("sync.done"), m);
				check("Tech packs on the server", Cloud.service().overview().profiles().stream().anyMatch(p -> p.name().equals(TECH) && p.slot() > 0), "");
				check("the answer came to chat", chat.stream().anyMatch(c -> c.getString().startsWith(CloudGlue.text(m).getString())), chat.size());
				run("cakeconfighub cloud signout");
				awaitPress();
			}
			case 53 -> {
				check("cloud signout", !Cloud.signedIn(), Cloud.last());
				run("cakeconfighub cloud pair " + pairingCode(null));
				awaitPress();
			}
			case 54 -> {
				check("cloud pair (same account again)", Cloud.signedIn() && account.equals(Cloud.service().config().account), Cloud.last());
				SharedChatCommands.clearRecent();
				run("cakeconfighub cloud delete");
				String confirm = buttonCommand(SharedChatCommands.recentLines(), "/cakeconfighub " + io.github.harrythecake.cakeconfighub.shared.SharedChat.CONFIRM);
				check("delete asks with [Confirm]", confirm != null && Cloud.signedIn(), confirm);
				if (confirm == null) {
					finish(mc);
					return;
				}
				run(confirm.substring(1));
				awaitPress();
			}
			case 55 -> {
				CloudService.Message m = Cloud.last();
				check("account deleted, signed out", m != null && m.ok() && m.key().endsWith("account.deleted") && !Cloud.signedIn(), m);
				check("this PC's profiles stay", SharedSettings.storage().read(MAIN) != null, "");
				page = new SharedSettingsScreen(new TitleScreen());
				mc.setScreen(page);
				page.showTab(SharedSettingsScreen.Tab.CLOUD);
			}
			case 70 -> {
				shot(mc, "6-deleted");
				check("signed out again: Sign in shown", button(page, Component.translatable("cakeconfighub.cloud.screen.signin").getString()) != null, "");
				check("nothing in the real cloud folder from this run", !Cloud.service().paths().cloudDir().startsWith(SharedDirs.defaultRoot(
						System.getProperty("os.name", ""), System.getenv(), System.getProperty("user.home", "."))), Cloud.service().paths().cloudDir());
				SharedSettings.leave();
				finish(mc);
			}
			default -> {
			}
		}
	}

	// ---- the local server ----

	private static void startServer(Path scratch) throws IOException {
		String bin = System.getProperty("cakeconfighub.goServer", "");
		if (bin.isBlank() || !Files.isRegularFile(Path.of(bin))) {
			throw new IOException("-Dcakeconfighub.goServer=<the Go server binary> (core/build/go/) is needed: " + bin);
		}
		data = scratch.resolve("go-server-data");
		Files.createDirectories(data);
		server = new ProcessBuilder(bin, "serve", "--data", data.toString(), "--listen", "127.0.0.1:0", "--pairing", "--sweep-every", "24h")
				.redirectErrorStream(true).start();
		BufferedReader out = new BufferedReader(new InputStreamReader(server.getInputStream(), StandardCharsets.UTF_8));
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		String line;
		while (url == null && System.nanoTime() < until && (line = out.readLine()) != null) {
			Matcher m = AT.matcher(line);
			if (m.find()) {
				url = m.group(1);
			}
		}
		check("local Go server started", url != null, url);
		if (url == null) {
			throw new IOException("the Go server didn't start");
		}
		Thread drain = new Thread(() -> {
			try {
				while (out.readLine() != null) {
					// the server's log
				}
			} catch (IOException ignored) {
				// stopped
			}
		}, "CakeConfighub cloud self-test server log");
		drain.setDaemon(true);
		drain.start();
	}

	/** A pairing code from the server's owner tool: a new account ({@code label}) or the one this PC had. */
	private static String pairingCode(String label) throws IOException, InterruptedException {
		List<String> cmd = new ArrayList<>(List.of(System.getProperty("cakeconfighub.goServer"), "pairing-code", "--data", data.toString()));
		cmd.addAll(label != null ? List.of("--label", label) : List.of("--account", account));
		Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
		String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		p.waitFor(20, TimeUnit.SECONDS);
		Matcher m = CODE.matcher(text);
		if (!m.find()) {
			throw new IOException("no pairing code in: " + text);
		}
		return m.group(2);
	}

	// ---- helpers ----

	/** Runs a command through the real {@code /cakeconfighub} tree; returns the lines it answered at once. */
	private static List<Component> run(String command) throws Exception {
		CommandDispatcher<Object> d = new CommandDispatcher<>();
		d.register(CakeConfighubCommand.build((Object source, Component c) -> chat.add(c), false));
		int before = chat.size();
		d.execute(command, new Object());
		List<Component> got = new ArrayList<>(chat.subList(before, chat.size()));
		CakeConfighub.LOGGER.info("CakeConfighub cloud self-test: /{} -> {}", command, got.stream().map(Component::getString).toList());
		return got;
	}

	private static boolean hasButton(List<ChatReply.Line> lines, String command, ChatReply.Click click) {
		for (ChatReply.Line l : lines) {
			for (ChatReply.Part p : l.parts()) {
				if (p instanceof ChatReply.Button b && b.command().equals(command) && b.click() == click) {
					return true;
				}
			}
		}
		return false;
	}

	private static String buttonCommand(List<ChatReply.Line> lines, String prefix) {
		for (ChatReply.Line l : lines) {
			for (ChatReply.Part p : l.parts()) {
				if (p instanceof ChatReply.Button b && b.command().startsWith(prefix)) {
					return b.command();
				}
			}
		}
		return null;
	}

	private static void press(Screen s, String key) {
		Button b = button(s, Component.translatable(key).getString());
		if (b == null) {
			throw new AssertionError("no button " + key);
		}
		b.onPress();
	}

	private static Button button(Screen s, String label) {
		for (GuiEventListener l : s.children()) {
			if (l instanceof Button b && b.getMessage().getString().equals(label)) {
				return b;
			}
		}
		return null;
	}

	private static EditBox editBox(Screen s, int n) {
		int i = 0;
		for (GuiEventListener l : s.children()) {
			if (l instanceof EditBox e && i++ == n) {
				return e;
			}
		}
		return null;
	}

	private static AbstractWidget tabButton(Screen s, String label) {
		for (GuiEventListener l : s.children()) {
			if (l instanceof CakeWidgets.PageTabButton b && b.tab().getTabTitle().getString().equals(label)) {
				return b;
			}
		}
		return null;
	}

	private static void finish(Minecraft mc) {
		finished = true;
		if (server != null) {
			server.destroy();
			try {
				server.waitFor(10, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			server.destroyForcibly();
		}
		mc.setScreen(new TitleScreen());
		if (failures == 0) {
			CakeConfighub.LOGGER.info("CakeConfighub cloud self-test: all PASS");
		} else {
			CakeConfighub.LOGGER.error("CakeConfighub cloud self-test: {} FAIL", failures);
		}
		CakeConfighub.LOGGER.info("CakeConfighub cloud self-test done");
	}
}
