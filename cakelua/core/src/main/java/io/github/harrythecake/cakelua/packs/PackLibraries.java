package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.CakeLua;
import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.lib.LuaData;
import io.github.harrythecake.cakelua.lib.PackSettings;
import io.github.harrythecake.cakelua.lib.PackStorage;
import io.github.harrythecake.cakelua.sandbox.LibraryInstaller;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.function.RegisteredFunction;

import java.util.List;
import java.util.Map;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;

/**
 * CakeLua's M1 libraries, added to every script pack's globals before {@code main.lua} runs:
 * <ul>
 *     <li>{@code cakelua}: {@code api}, {@code version}, {@code pack} (own id), {@code hasPermission(name)};</li>
 *     <li>{@code settings}: {@code get(id)}, {@code all()} (the manifest's settings, the player's values);</li>
 *     <li>{@code storage} (permission {@code storage}): {@code global} and {@code server}, each with {@code get},
 *     {@code set}, {@code keys}, {@code clear}; {@code server.available()}; {@code used()}, {@code limit()};</li>
 *     <li>{@code events}: {@code on}, {@code off}, {@code emit} for pack events ({@link PackEvents}).</li>
 * </ul>
 * Everything handed to a script is a copy; nothing here calls back into Lua. Error texts made here stay ASCII:
 * Cobalt's {@code LuaError(String)} keeps only Latin-1 characters. {@code api/} (generated from
 * {@code ApiDocs}) documents them; a test keeps the two in step.
 */
public final class PackLibraries implements LibraryInstaller {
	/** The globals this installer adds (on top of {@code SafeLibraries.GLOBALS}). */
	public static final List<String> GLOBALS = List.of("cakelua", "settings", "storage", "events");

	/** Every global CakeLua adds to the safe base library (this installer, the helpers, the client API). */
	public static List<String> allGlobals() {
		List<String> all = new java.util.ArrayList<>(GLOBALS);
		all.addAll(HelperLibraries.GLOBALS);
		all.addAll(ClientLibraries.GLOBALS);
		all.addAll(RiscvLibrary.GLOBALS);
		return all;
	}

	private final PackManager manager;

	PackLibraries(PackManager manager) {
		this.manager = manager;
	}

	@Override
	public void install(ScriptPack pack, LuaState state, LuaTable globals) throws LuaError {
		PackManager.Entry e = manager.entry(pack.id());
		if (e == null || e.manifest() == null) throw new LuaError("no manifest for " + pack.id());
		Manifest m = e.manifest();
		manager.events().forget(pack.id());

		LuaTable cakelua = new LuaTable();
		cakelua.rawset("api", valueOf(CakeLua.API_VERSION));
		String version = manager.host().modVersion(CakeLua.MOD_ID);
		cakelua.rawset("version", LuaData.text(version == null ? "?" : version));
		cakelua.rawset("pack", LuaData.text(m.id()));
		cakelua.rawset("hasPermission", RegisteredFunction.of("hasPermission", (s, p) -> {
			Permission perm = Permission.byId(LuaData.string(p.checkLuaString()));
			return valueOf(perm != null && m.has(perm));
		}).create());
		globals.rawset("cakelua", cakelua);

		globals.rawset("settings", settings(e));
		globals.rawset("storage", storage(e, m));
		globals.rawset("events", events(pack.id(), m));
	}

	private static LuaTable settings(PackManager.Entry e) {
		LuaTable t = new LuaTable();
		t.rawset("get", RegisteredFunction.of("get", (s, id) -> {
			String name = LuaData.string(id.checkLuaString());
			PackSettings ps = e.settings();
			Object v = ps == null ? null : ps.get(name);
			if (v == null) throw new LuaError("no setting '" + cut(name) + "' in cakelua.json5");
			return LuaData.toLua(v);
		}).create());
		t.rawset("all", RegisteredFunction.of("all", s -> {
			PackSettings ps = e.settings();
			return LuaData.toLua(ps == null ? Map.of() : ps.all());
		}).create());
		return t;
	}

	private LuaTable storage(PackManager.Entry e, Manifest m) {
		LuaTable t = new LuaTable();
		t.rawset("global", store(e, m, false));
		t.rawset("server", store(e, m, true));
		t.rawset("used", RegisteredFunction.of("used", s -> {
			check(m);
			return valueOf((double) e.storage().used());
		}).create());
		t.rawset("limit", RegisteredFunction.of("limit", s -> {
			check(m);
			return valueOf((double) e.storage().limit());
		}).create());
		return t;
	}

	private LuaTable store(PackManager.Entry e, Manifest m, boolean server) {
		String where = server ? "storage.server" : "storage.global";
		LuaTable t = new LuaTable();
		t.rawset("get", RegisteredFunction.of("get", (s, key) -> {
			String k = LuaData.string(key.checkLuaString());
			return LuaData.toLua(store(e, m, server, where).get(k));
		}).create());
		t.rawset("set", RegisteredFunction.of("set", (s, key, value) -> {
			String k = LuaData.string(key.checkLuaString());
			PackStorage.Store st = store(e, m, server, where);
			Object data = value.isNil() ? null : LuaData.toJava(value, e.storage().limit(), where + " value");
			st.set(k, data);
			return Constants.NIL;
		}).create());
		t.rawset("keys", RegisteredFunction.of("keys", s -> LuaData.toLua(store(e, m, server, where).keys())).create());
		t.rawset("clear", RegisteredFunction.of("clear", s -> {
			store(e, m, server, where).clear();
			return Constants.NIL;
		}).create());
		if (server) {
			t.rawset("available", RegisteredFunction.of("available", s -> {
				check(m);
				return valueOf(manager.host().serverKey() != null);
			}).create());
		}
		return t;
	}

	private PackStorage.Store store(PackManager.Entry e, Manifest m, boolean server, String where) throws LuaError {
		check(m);
		PackStorage storage = e.storage();
		if (storage == null) throw new LuaError("storage isn't ready");
		if (!server) return storage.global();
		PackStorage.Store st = storage.server(manager.host().serverKey());
		if (st == null) throw new LuaError(where + " needs a server or world, and none is loaded (check storage.server.available())");
		return st;
	}

	private static void check(Manifest m) throws LuaError {
		if (!m.has(Permission.STORAGE)) {
			throw new LuaError("storage needs the permission \"storage\" in cakelua.json5 (permissions: [\"storage\"])");
		}
	}

	private LuaTable events(String packId, Manifest m) {
		PackEvents events = manager.events();
		LuaTable t = new LuaTable();
		t.rawset("on", RegisteredFunction.of("on", (s, name, fn) -> {
			String n = LuaData.string(name.checkLuaString());
			GameEvent game = gameEvent(n);
			if (game != null) {
				if (game.permission != null && !m.has(game.permission)) {
					throw new LuaError("the event '" + n + "' needs the permission \"" + game.permission.id + "\" in cakelua.json5");
				}
				events.on(packId, game, fn.checkFunction());
			} else {
				events.on(packId, n, fn.checkFunction());
			}
			return Constants.NIL;
		}).create());
		t.rawset("off", RegisteredFunction.of("off", (s, name, fn) -> {
			String n = LuaData.string(name.checkLuaString());
			GameEvent game = gameEvent(n);
			return valueOf(game != null ? events.off(packId, game, fn.checkFunction()) : events.off(packId, n, fn.checkFunction()));
		}).create());
		t.rawset("emit", RegisteredFunction.of("emit", (s, name, data) -> {
			String n = LuaData.string(name.checkLuaString());
			PackEvents.checkName(n);
			Object copy = data.isNil() ? null : LuaData.toJava(data, PackEvents.MAX_DATA, "event data");
			events.emit(packId, n, copy);
			return Constants.NIL;
		}).create());
		return t;
	}

	/** A name without a colon is one of the game's events (or a mistake, which {@code checkName} reports). */
	private static @org.jetbrains.annotations.Nullable GameEvent gameEvent(String name) throws LuaError {
		if (name.contains(":")) return null;
		GameEvent e = GameEvent.byId(name);
		if (e == null) PackEvents.checkName(name);
		return e;
	}

	private static String cut(String s) {
		return s.length() > 64 ? s.substring(0, 64) + "..." : s;
	}
}
