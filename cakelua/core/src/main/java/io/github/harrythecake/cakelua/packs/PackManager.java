package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.CakeLua;
import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.game.GameView;
import io.github.harrythecake.cakelua.game.PackClient;
import io.github.harrythecake.cakelua.game.PackScreen;
import io.github.harrythecake.cakelua.lib.Timers;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;
import io.github.harrythecake.cakelua.lib.PackLang;
import io.github.harrythecake.cakelua.lib.PackSettings;
import io.github.harrythecake.cakelua.lib.PackStorage;
import io.github.harrythecake.cakelua.sandbox.ExportResolver;
import io.github.harrythecake.cakelua.sandbox.Failure;
import io.github.harrythecake.cakelua.sandbox.Limits;
import io.github.harrythecake.cakelua.sandbox.ModulePath;
import io.github.harrythecake.cakelua.sandbox.Outcome;
import io.github.harrythecake.cakelua.sandbox.ScriptEngine;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * Everything between the files and the engine (M1): finds the script packs ({@link PackDiscovery}), reads the
 * player's choices ({@link PackConfig}), works out what can run and in which order ({@link LoadOrder}) and starts those
 * in one {@link ScriptEngine} with CakeLua's pack libraries ({@link PackLibraries}). Runs on the game's client thread
 * only: {@link #tick()} once per game tick.
 * <p>
 * Files: {@code <game>/cakelua/packs/} (packs), {@code <game>/cakelua/storage/} (storage),
 * {@code config/cakelua/config.json5} (on/off, allowed permissions), {@code config/cakelua/settings/<pack>.json}
 * (settings), {@code <game>/logs/cakelua.log}.
 */
public final class PackManager implements AutoCloseable {
	/** How often changed storage is written, in ticks (30 s). */
	public static final int FLUSH_TICKS = 600;

	/** What the game gives the pack manager. */
	public interface Host {
		/** The game folder ({@code .minecraft}). */
		Path gameDir();

		/** {@code config/cakelua}. */
		Path configDir();

		/** Every mod's {@code cakelua/packs/} folder in its jar (only mods that have one). */
		List<PackDiscovery.ModPacks> modPacks();

		/** An installed mod's version, or null. */
		@Nullable String modVersion(String modId);

		/** The server or world the player is in ({@code server_<address>}, {@code world_<folder>}), or null. */
		@Nullable String serverKey();

		/** A failure to show the player (toast); it's in {@code cakelua.log} already. */
		default void onFailure(Entry entry, Failure failure) {
		}

		/** A line for the game's own log. */
		default void log(String message) {
		}

		/** The game, for the client API (tests: a fake; none at all by default). */
		default GameView game() {
			return GameView.NONE;
		}
	}

	/** Where one script pack stands, for the pack list. */
	public enum State {
		/** Turned off. */
		OFF,
		/** Can't be read at all (no or broken manifest, duplicate id): see the reason. */
		BROKEN,
		/** Turned on, but can't run (API, requirements): see the reason. */
		BLOCKED,
		/** Turned on by the player, but an update asks for permissions they haven't allowed. */
		NEEDS_PERMISSION,
		RUNNING,
		/** Was running; a limit breach, too many script errors or a failed start stopped it (⟳ starts it again). */
		STOPPED,
	}

	/** One script pack in the list. */
	public final class Entry {
		final PackDiscovery.Candidate candidate;
		boolean on;
		@Nullable Reason reason;
		@Nullable ScriptPack pack;
		@Nullable PackSettings settings;
		@Nullable PackStorage storage;
		final @Nullable PackLang lang;
		final Timers timers = new Timers();
		@Nullable PackClient client;

		Entry(PackDiscovery.Candidate candidate) {
			this.candidate = candidate;
			this.lang = candidate.files() == null ? null : new PackLang(candidate.files());
		}

		public String id() {
			return candidate.id();
		}

		public PackDiscovery.Candidate candidate() {
			return candidate;
		}

		public @Nullable Manifest manifest() {
			return candidate.manifest();
		}

		public boolean on() {
			return on;
		}

		/** Why it's broken, blocked or waiting for permissions; null otherwise. */
		public @Nullable Reason reason() {
			return reason;
		}

		public @Nullable ScriptPack pack() {
			return pack;
		}

		public @Nullable PackSettings settings() {
			return settings;
		}

		public @Nullable PackStorage storage() {
			return storage;
		}

		/** The pack's HUD elements, world drawings and screen while it runs (null before its first start). */
		public @Nullable PackClient client() {
			return client;
		}

		public @Nullable PackLang lang() {
			return lang;
		}

		/** The pack's name in a language (its lang file's {@code pack.name}, else the manifest's name, else the id). */
		public String name(String language) {
			String n = lang == null ? null : lang.get(language, "pack.name");
			if (n != null) return n;
			return manifest() != null ? manifest().name() : id();
		}

		public State state() {
			if (candidate.problem() != null || candidate.manifest() == null) return State.BROKEN;
			if (!on) return State.OFF;
			if (reason != null) return reason.key().equals("permissions_new") ? State.NEEDS_PERMISSION : State.BLOCKED;
			if (pack == null) return State.BLOCKED;
			return pack.status() == ScriptPack.Status.RUNNING ? State.RUNNING : State.STOPPED;
		}
	}

	private final Host host;
	private final Limits limits;
	private final Consumer<ScriptEngine.Builder> engineOptions;
	private final CakeLuaLog log;
	private final PackEvents events = new PackEvents();
	private final Map<String, Entry> entries = new LinkedHashMap<>();
	private @Nullable ScriptEngine engine;
	private PackConfig config = PackConfig.empty();
	private long ticks;
	private long startNanos;
	/** The send gate (ADR 0012): the pack whose press handler is running right now, and whether it sent already. */
	private @Nullable String pressPack;
	private boolean pressUsed;

	/**
	 * @param engineOptions Extra engine settings (tests: a fake clock, a fake memory source).
	 */
	public PackManager(Host host, Limits limits, CakeLuaLog log, Consumer<ScriptEngine.Builder> engineOptions) {
		this.host = host;
		this.limits = limits;
		this.log = log;
		this.engineOptions = engineOptions;
	}

	/** {@code <game>/cakeseries/cakelua} (Cakedition ADR 0026; {@code <game>/cakelua} before, moved once). */
	public Path dataDir() {
		return io.github.harrythecake.cakelua.CakeSeriesDir.of(host.gameDir(), CakeLua.MOD_ID, this::note);
	}

	public Path packsDir() {
		return dataDir().resolve(PackDiscovery.FOLDER);
	}

	/** {@code config/cakelua}. */
	public Path configDir() {
		return host.configDir();
	}

	/** Every script pack found, mod jars first, then the packs folder. */
	public Collection<Entry> entries() {
		return Collections.unmodifiableCollection(entries.values());
	}

	public @Nullable Entry entry(String id) {
		return entries.get(id);
	}

	public @Nullable ScriptEngine engine() {
		return engine;
	}

	Host host() {
		return host;
	}

	PackEvents events() {
		return events;
	}

	/** Ticks since the manager started (the client API's clock: timers, per-tick allowances). */
	public long ticks() {
		return ticks;
	}

	long startNanos() {
		return startNanos;
	}

	public GameView game() {
		return host.game();
	}

	/** Find, check and start everything (again): storage is saved first, every running pack stops. */
	public void load() {
		stopAll();
		config = PackConfig.load(host.configDir(), this::note);

		List<PackDiscovery.Candidate> found = PackDiscovery.discover(packsDir(), host.modPacks(), limits.scriptFileMax());
		Map<String, Manifest> present = new LinkedHashMap<>();
		Set<String> on = new TreeSet<>();
		for (PackDiscovery.Candidate c : found) {
			Entry e = new Entry(c);
			// a broken duplicate keeps its own row (by location), never the id of the pack that won
			entries.put(c.usable() ? c.id() : "?" + c.location(), e);
			if (c.problem() != null) {
				e.reason = c.problem();
				note(c.location() + ": " + c.problem().english());
				continue;
			}
			if (!c.usable()) continue;
			e.on = config.isOn(c);
			present.put(c.id(), c.manifest());
			for (String w : c.manifest().warnings()) note(w);
			if (!e.on) continue;
			Set<String> missing = config.notAllowed(c.manifest());
			if (!missing.isEmpty()) {
				e.reason = Reason.of("permissions_new", String.join(", ", missing));
				note(c.id() + ": " + e.reason.english());
				continue;
			}
			on.add(c.id());
		}

		LoadOrder.Result order = LoadOrder.resolve(present, on, host::modVersion, CakeLua.API_VERSION);
		order.blocked().forEach((id, r) -> {
			entries.get(id).reason = r;
			note(id + " can't run: " + r.english());
		});

		ScriptEngine.Builder b = ScriptEngine.builder()
				.limits(limits)
				.logSink(log::line)
				.exportResolver(this::resolveExport)
				.failureListener(this::onFailure)
				.install(new PackLibraries(this))
				.install(new HelperLibraries(this))
				.install(new ClientLibraries(this))
				.install(new RiscvLibrary());
		engineOptions.accept(b);
		engine = b.build();
		startNanos = engine.clock().nanoTime();
		for (String id : order.order()) {
			Entry e = entries.get(id);
			e.settings = new PackSettings(host.configDir().resolve("settings").resolve(id + ".json"), e.manifest(), this::note);
			e.storage = new PackStorage(dataDir().resolve("storage").resolve(id), PackStorage.DEFAULT_LIMIT, this::note);
			e.pack = engine.add(id, e.candidate.files());
		}
		for (String id : order.order()) {
			Entry e = entries.get(id);
			Outcome o = e.pack.start();
			note(id + " " + e.manifest().version() + (o.status() == Outcome.Status.FAILED ? " failed to start" : " started"));
		}
		log.flush();
	}

	/** Start one stopped (or running) script pack again with a fresh Lua state (⟳, {@code /cakelua reload <pack>}). */
	public boolean restart(String id) {
		Entry e = entries.get(id);
		if (e == null || e.pack == null) return false;
		flush(e);
		events.forget(id);
		closeScreenOf(e);
		Outcome o = e.pack.start();
		note(id + (o.status() == Outcome.Status.FAILED ? " failed to start again" : " started again"));
		log.flush();
		return true;
	}

	/**
	 * Turn a script pack on or off, save the choice and load everything again (requirements may change).
	 * Turning on allows every permission its manifest asks for: the pack list shows them first.
	 */
	public void setOn(String id, boolean on) {
		Entry e = entries.get(id);
		if (e == null || e.manifest() == null) return;
		if (on) config.turnOn(id, e.manifest().permissions());
		else config.turnOff(id);
		try {
			config.save(host.configDir());
		} catch (IOException ex) {
			note("can't save " + PackConfig.FILE + ": " + ex.getMessage());
		}
		load();
	}

	/** One game tick: pack events reach their listeners, then the engine runs due tasks; storage is saved now and then. */
	public void tick() {
		ScriptEngine en = engine;
		if (en == null) return;
		ticks++;
		events.deliver(this::running, this::note);
		for (Entry e : entries.values()) {
			ScriptPack p = running(e.id());
			if (p != null) HelperLibraries.runTimers(e, ticks, p);
		}
		if (events.anyListens(GameEvent.TICK)) events.fire(GameEvent.TICK, this::running, this::note, ticks);
		en.tick();
		if (ticks % FLUSH_TICKS == 0) flush();
		if (ticks % 20 == 0) log.flush();
	}

	private @Nullable ScriptPack running(String id) {
		Entry e = entries.get(id);
		return e != null && e.pack != null && e.pack.status() == ScriptPack.Status.RUNNING ? e.pack : null;
	}

	/**
	 * A game event (the game side calls this): every listener gets it as a new task, run at the next engine tick.
	 * Press events go through {@link #press} instead.
	 */
	public void fire(GameEvent event, @Nullable Object... data) {
		if (engine == null || event.press) return;
		events.fire(event, this::running, this::note, data);
	}

	/** Whether any running pack listens (the game side skips building data nobody wants). */
	public boolean listens(GameEvent event) {
		return engine != null && events.anyListens(event);
	}

	/**
	 * A press for one pack ({@code key}, {@code command}): its handlers run at once, and each may use the send gate
	 * once in total for this press (ADR 0012).
	 *
	 * @return Whether the pack is running and has a handler.
	 */
	public boolean press(String packId, GameEvent event, @Nullable Object... data) {
		ScriptPack p = running(packId);
		if (p == null || !event.press) return false;
		List<LuaFunction> handlers = events.pressHandlers(packId, event);
		if (handlers.isEmpty()) return false;
		openGate(packId);
		try {
			for (LuaFunction fn : handlers) {
				if (running(packId) == null) break;
				p.call(fn, PackEvents.args(data));
			}
		} finally {
			closeGate();
		}
		log.flush();
		return true;
	}

	/** Running packs that listen for {@code command} (each gets {@code /<pack>} unless the name is taken), sorted. */
	public List<String> commandPacks() {
		if (engine == null) return List.of();
		List<String> out = new java.util.ArrayList<>();
		for (String id : events.packsListening(GameEvent.COMMAND)) if (running(id) != null) out.add(id);
		java.util.Collections.sort(out);
		return out;
	}

	/** A button pressed or Enter in an input on a pack's screen: the widget's handler runs at once, as a press. */
	public void screenPress(PackScreen screen, String widgetId, boolean submit) {
		ScriptPack p = running(screen.pack);
		PackScreen.Widget w = screen.widgets().stream().filter(x -> x.id.equals(widgetId)).findFirst().orElse(null);
		if (p == null || w == null || screen.closed()) return;
		LuaFunction fn = submit ? w.onSubmit() : w.onPress();
		if (fn == null) return;
		openGate(screen.pack);
		try {
			p.call(fn, PackEvents.args(widgetId, w.kind == PackScreen.Kind.INPUT ? w.value : null));
		} finally {
			closeGate();
		}
	}

	/**
	 * The player used a terminal widget on a pack's screen ({@code event}: key, char, paste, click, scroll). Its handler
	 * runs at once, so keys and characters reach the script in the order they were typed; {@code press} (Enter, a click)
	 * opens the send gate for that call, as for a button.
	 */
	public void terminalEvent(PackScreen screen, String widgetId, String event, boolean press, Object... values) {
		ScriptPack p = running(screen.pack);
		PackScreen.Widget w = screen.widget(widgetId);
		if (p == null || w == null || w.term == null || screen.closed()) return;
		LuaFunction fn = w.termHandler(event);
		if (fn == null) return;
		Object[] all = new Object[values.length + 1];
		all[0] = widgetId;
		System.arraycopy(values, 0, all, 1, values.length);
		if (press) openGate(screen.pack);
		try {
			p.call(fn, PackEvents.args(all));
		} finally {
			if (press) closeGate();
		}
	}

	/** Typing in an input on a pack's screen: kept, and its onChange (if any) runs as a task (not a press). */
	public void screenTyped(PackScreen screen, String widgetId, String text) {
		screen.typed(widgetId, text);
		ScriptPack p = running(screen.pack);
		PackScreen.Widget w = screen.widgets().stream().filter(x -> x.id.equals(widgetId)).findFirst().orElse(null);
		if (p == null || w == null || w.onChange() == null) return;
		p.spawn(w.onChange(), PackEvents.args(widgetId, w.value));
	}

	/** The pack's screen closed (Esc, another screen, the script): onClose runs as a task. */
	public void screenClosed(PackScreen screen) {
		Entry e = entries.get(screen.pack);
		if (e != null && e.client != null) e.client.screenClosed(screen);
		else screen.closedByGame();
		ScriptPack p = running(screen.pack);
		if (p != null && screen.onClose() != null) p.spawn(screen.onClose(), io.github.harrythecake.cakelua.shadow.cobalt.Constants.NONE);
	}

	private void openGate(String packId) {
		pressPack = packId;
		pressUsed = false;
	}

	private void closeGate() {
		pressPack = null;
		pressUsed = false;
	}

	/** Whether the pack may send now (inside its press handler, nothing sent yet for this press). */
	boolean canSend(String packId) {
		return packId.equals(pressPack) && !pressUsed;
	}

	/** Use the press's one send, or fail with the rule. */
	void useSend(Manifest m, String what) throws LuaError {
		ClientLibraries.need(m, Permission.SEND, what);
		if (!m.id().equals(pressPack)) {
			throw new LuaError(what + " works only while the player presses something: in an events.on(\"key\") or "
					+ "events.on(\"command\") handler, or a screen button's onPress (not after a wait)");
		}
		if (pressUsed) throw new LuaError(what + ": only one command or chat line per press");
		pressUsed = true;
	}

	/** Every running pack's game-side state (the renderer draws these). */
	public List<PackClient> runningClients() {
		List<PackClient> out = new ArrayList<>();
		for (Entry e : entries.values()) {
			if (e.client != null && running(e.id()) != null) out.add(e.client);
		}
		return out;
	}

	/** Save every pack's changed storage. */
	public void flush() {
		for (Entry e : entries.values()) flush(e);
		log.flush();
	}

	private void flush(Entry e) {
		if (e.storage == null) return;
		try {
			e.storage.flush();
		} catch (IOException ex) {
			note(e.id() + ": can't save storage: " + ex.getMessage());
		}
	}

	private void closeScreenOf(Entry e) {
		if (e.client != null && e.client.screen() != null) {
			PackScreen s = e.client.screen();
			host.game().closeScreen(s);
			e.client.screenClosed(s);
		}
	}

	private void stopAll() {
		flush();
		for (Entry e : entries.values()) closeScreenOf(e);
		if (engine != null) engine.close();
		engine = null;
		events.clear();
		entries.clear();
	}

	@Override
	public void close() {
		stopAll();
		log.close();
	}

	private @Nullable ExportResolver.Source resolveExport(String from, String packId, ModulePath.Name name) throws IOException {
		Entry f = entries.get(from);
		Entry t = entries.get(packId);
		if (f == null || t == null || f.manifest() == null || t.pack == null) return null;
		if (!f.manifest().requiredPacks().containsKey(packId)) return null;
		byte[] bytes = t.candidate.files().read(name.file());
		return bytes == null ? null : new ExportResolver.Source(packId + ":" + name.file(), bytes);
	}

	private void onFailure(Failure f) {
		log.failure(f);
		host.log("CakeLua: " + f);
		Entry e = entries.get(f.packId());
		if (e != null) {
			if (f.stopped()) {
				events.forget(f.packId());
				e.timers.clear();
				closeScreenOf(e);
				flush(e);
			}
			host.onFailure(e, f);
		}
	}

	void note(String text) {
		log.note(text);
		host.log("CakeLua: " + text);
	}

	/** For the pack list: the ids of every pack the player could turn on (usable ones). */
	public List<String> usableIds() {
		List<String> ids = new ArrayList<>();
		for (Entry e : entries.values()) {
			if (e.candidate.usable()) ids.add(e.id());
		}
		return ids;
	}
}
