package io.github.harrythecake.cakelua.api;

import io.github.harrythecake.cakelua.CakeLua;
import io.github.harrythecake.cakelua.packs.Permission;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The one description of what scripts can use (Q21, Q35). Two files are generated from it into {@code cakelua/api/}:
 * {@code cakelua.lua} (LuaLS annotations: put it in your editor's workspace or {@code Lua.workspace.library} for
 * completion and checks) and {@code API.md} (the reference). {@code ./gradlew :core:generateApi} writes them; a test
 * fails when they are out of date or when this list and the real globals differ.
 */
public final class ApiDocs {
	/** A function parameter or a field: name, LuaLS type, what it is. */
	public record Param(String name, String type, String desc) {
	}

	/**
	 * @param permission The permission it needs, or null.
	 */
	public record Fn(String name, String desc, List<Param> params, List<Param> returns, String permission) {
	}

	/**
	 * A global table (or a table type reached through one).
	 *
	 * @param global    The global's name, or null for a type only reached through a field ({@code storage.global}).
	 * @param className The LuaLS class name.
	 */
	public record Lib(String global, String className, String desc, List<Param> fields, List<Fn> fns) {
	}

	/** CakeLua's own global functions (not in standard Lua, or changed). */
	public static final List<Fn> FUNCTIONS = List.of(
			fn("print", "Writes the values (with tostring, separated by tabs) to the script pack's log: the pack list's log view and logs/cakelua.log. At most 200 lines per tick, 4 096 characters per line.",
					List.of(p("...", "any", "Values to print.")), List.of(), null),
			fn("require", "Loads a module once and returns what it returned. \"util.math\" is this pack's scripts/util/math.lua; \"otherpack:util\" is another script pack's exports/util.lua (that pack must be in requires.packs of cakelua.json5 and be running; its code runs in this pack's own state).",
					List.of(p("name", "string", "Letters, digits, _ and - separated by dots, optionally after \"<pack id>:\".")), List.of(p("module", "any", "What the module returned (true if nothing).")), null),
			fn("wait", "Pauses the task that is running for that many game ticks (20 per second); other code goes on meanwhile. Only a task itself may wait (main.lua, an event handler), not a coroutine the script made.",
					List.of(p("ticks", "integer?", "Ticks to wait, at least 1 (default 1).")), List.of(), null),
			fn("waitUntil", "Waits one tick at a time until the condition returns a true value.",
					List.of(p("condition", "fun(): any", "Checked once per tick.")), List.of(), null));

	/** CakeLua's libraries. */
	public static final List<Lib> LIBS = List.of(
			new Lib("cakelua", "cakelua", "About CakeLua and this script pack.",
					List.of(p("api", "integer", "The script-pack API version this CakeLua offers (" + CakeLua.API_VERSION + ")."),
							p("version", "string", "CakeLua's version."),
							p("pack", "string", "This script pack's id.")),
					List.of(fn("hasPermission", "Whether this pack's manifest declares the permission.",
							List.of(p("name", "string", "A permission: " + String.join(", ", Permission.ids()) + ".")), List.of(p("declared", "boolean", "")), null))),
			new Lib("settings", "cakelua.settings", "The settings the manifest declares, with the player's values (changed behind the gear in the pack list).",
					List.of(),
					List.of(fn("get", "One setting's value: a boolean (switch), a number (slider) or a string (choice id, text). Errors for an id the manifest doesn't declare.",
									List.of(p("id", "string", "The setting's id.")), List.of(p("value", "boolean|number|string", "")), null),
							fn("all", "Every setting's value, by id (a copy).", List.of(), List.of(p("values", "table<string, boolean|number|string>", "")), null))),
			new Lib("storage", "cakelua.storage", "This pack's saved data: storage.global (everywhere) and storage.server (one per server address or single-player world), about 1 MB together. Values are plain data: nil, booleans, numbers, strings and tables whose keys are all strings or exactly 1..n; they are copied in and out. Saved every 30 seconds, on reload and when the game closes.",
					List.of(p("global", "cakelua.Store", "The same everywhere."), p("server", "cakelua.ServerStore", "One per server or world.")),
					List.of(fn("used", "Bytes in use (storage.global plus the storage.server in use).", List.of(), List.of(p("bytes", "number", "")), "storage"),
							fn("limit", "The most bytes storage may use.", List.of(), List.of(p("bytes", "number", "")), "storage"))),
			new Lib(null, "cakelua.Store", "A store of key → value.",
					List.of(),
					List.of(fn("get", "The value saved under the key (a copy), or nil.", List.of(p("key", "string", "1–128 characters.")), List.of(p("value", "any", "")), "storage"),
							fn("set", "Saves a copy of the value under the key; nil removes it. Errors when the value isn't plain data or storage would be over its limit.",
									List.of(p("key", "string", "1–128 characters."), p("value", "any", "Plain data.")), List.of(), "storage"),
							fn("keys", "Every key in the store.", List.of(), List.of(p("keys", "string[]", "")), "storage"),
							fn("clear", "Removes every key.", List.of(), List.of(), "storage"))),
			new Lib(null, "cakelua.ServerStore : cakelua.Store", "storage.server: the functions of cakelua.Store for the server or world the player is in (they error when none is loaded: title screen, menus), plus available().",
					List.of(),
					List.of(fn("available", "Whether a server or world is loaded.", List.of(), List.of(p("available", "boolean", "")), "storage"))),
			new Lib("events", "cakelua.events", "Pack events between script packs. A name is \"<pack id>:<event>\"; a pack may only emit under its own id. Each listener gets its own copy of the data as a new task at the next tick: handler(data, fromPack). (The game's own events come with a later CakeLua.)",
					List.of(),
					List.of(fn("on", "Calls the handler for every such event (also the pack's own). At most 256 handlers per pack.",
									List.of(p("name", "string", "\"<pack id>:<event>\"."), p("handler", "fun(data: any, from: string)", "")), List.of(), null),
							fn("off", "Stops calling the handler.", List.of(p("name", "string", ""), p("handler", "function", "")), List.of(p("removed", "boolean", "")), null),
							fn("emit", "Sends an event to every listener (copied; at most 64 KiB of data, 64 events per tick).",
									List.of(p("name", "string", "\"<this pack's id>:<event>\"."), p("data", "any?", "Plain data.")), List.of(), null))));

	/** Standard Lua 5.2 globals scripts get as they are (or limited as said). */
	public static final List<String> STANDARD = List.of("_G", "_VERSION", "assert", "error", "getmetatable", "ipairs", "load",
			"next", "pairs", "pcall", "rawequal", "rawget", "rawlen", "rawset", "select", "setmetatable", "tonumber", "tostring",
			"type", "xpcall", "bit32", "coroutine", "math", "os", "string", "table", "utf8");

	private ApiDocs() {
	}

	private static Param p(String name, String type, String desc) {
		return new Param(name, type, desc);
	}

	private static Fn fn(String name, String desc, List<Param> params, List<Param> returns, String permission) {
		return new Fn(name, desc, params, returns, permission);
	}

	/** Every global documented here: standard + CakeLua's functions + library tables. */
	public static List<String> globals() {
		List<String> all = new ArrayList<>(STANDARD);
		FUNCTIONS.forEach(f -> all.add(f.name()));
		LIBS.stream().filter(l -> l.global() != null).forEach(l -> all.add(l.global()));
		return all;
	}

	/** {@code cakelua.lua}: LuaLS annotations. */
	public static String annotations() {
		StringBuilder sb = new StringBuilder();
		sb.append("---@meta cakelua\n");
		sb.append("-- CakeLua API ").append(CakeLua.API_VERSION).append(": LuaLS annotations, generated by ApiDocs (./gradlew :core:generateApi). Don't edit.\n");
		sb.append("-- Set your editor's Lua runtime to 5.2. Not available to scripts: io, debug, package, string.dump, os beyond time/clock/date.\n\n");
		for (Fn f : FUNCTIONS) {
			if (f.name().equals("print") || f.name().equals("require")) {
				// LuaLS knows these; only the description differs
				sb.append("-- ").append(f.name()).append(": ").append(f.desc()).append("\n\n");
				continue;
			}
			function(sb, f, "");
		}
		for (Lib l : LIBS) {
			sb.append(comment(l.desc()));
			sb.append("---@class ").append(l.className()).append('\n');
			for (Param x : l.fields()) sb.append("---@field ").append(x.name()).append(' ').append(x.type()).append(' ').append(x.desc()).append('\n');
			String table = l.global() != null ? l.global() : l.className().split(" ")[0].replace(".", "_");
			sb.append(l.global() != null ? "" : "local ").append(table).append(" = {}\n\n");
			for (Fn f : l.fns()) function(sb, f, table + ".");
		}
		return sb.toString();
	}

	private static void function(StringBuilder sb, Fn f, String prefix) {
		sb.append(comment(f.desc() + (f.permission() != null ? " Needs the permission \"" + f.permission() + "\"." : "")));
		List<String> names = new ArrayList<>();
		for (Param x : f.params()) {
			sb.append("---@param ").append(x.name()).append(' ').append(x.type());
			if (!x.desc().isEmpty()) sb.append(' ').append(x.desc());
			sb.append('\n');
			names.add(x.name());
		}
		for (Param r : f.returns()) sb.append("---@return ").append(r.type()).append(' ').append(r.name()).append('\n');
		sb.append("function ").append(prefix).append(f.name()).append('(').append(String.join(", ", names)).append(") end\n\n");
	}

	private static String comment(String text) {
		return "--- " + text + "\n";
	}

	/** {@code API.md}: the reference. */
	public static String reference() {
		StringBuilder sb = new StringBuilder();
		sb.append("# CakeLua API ").append(CakeLua.API_VERSION).append(" reference\n\n");
		sb.append("Generated by `ApiDocs` (`./gradlew :core:generateApi`); don't edit by hand. Editor support: `cakelua.lua` next to this file (LuaLS annotations).\n\n");
		sb.append("A script pack's manifest says `api: ").append(CakeLua.API_VERSION).append("`. Scripts run in Lua 5.2 (Cobalt), each pack in its own sandbox.\n\n");
		sb.append("## Standard Lua\n\n");
		sb.append("Available as in Lua 5.2: `").append(String.join("`, `", STANDARD)).append("`.\n\n");
		sb.append("Limits and changes: `load` takes text only (no binary chunks); `os` has only `time`, `clock` (seconds since CakeLua started) and `date`; ")
				.append("`string.dump`, `setfenv`, `getfenv`, `loadstring`, the global `unpack` (use `table.unpack`), `table.getn/maxn/foreach/foreachi` and `string.gfind` are gone; ")
				.append("`io`, `debug` and `package` don't exist. Every string is at most 1 MiB; `table.unpack` and `table.sort` take at most 100 000 elements; ")
				.append("patterns may have at most 200 captures and repeats; at most 1 000 coroutines alive. ")
				.append("One call may run 1 million instructions and 50 ms (starting a pack: 10 million and 500 ms); going over any limit stops the pack.\n\n");
		sb.append("## Functions\n\n");
		for (Fn f : FUNCTIONS) fnMd(sb, f, "");
		for (Lib l : LIBS) {
			String title = l.global() != null ? "`" + l.global() + "`" : "`" + l.className().split(" ")[0] + "`";
			sb.append("## ").append(title).append("\n\n").append(l.desc()).append("\n\n");
			for (Param x : l.fields()) sb.append("- `").append(l.global()).append('.').append(x.name()).append("` (").append(x.type().replace("|", "\\|")).append("): ").append(x.desc()).append('\n');
			if (!l.fields().isEmpty()) sb.append('\n');
			String prefix = l.global() != null ? l.global() + "."
					: l.className().startsWith("cakelua.ServerStore") ? "storage.server." : "storage.global.";
			for (Fn f : l.fns()) fnMd(sb, f, prefix);
		}
		sb.append("## Permissions\n\nDeclared in the manifest (`permissions: [...]`), shown in the pack list before a pack is turned on. Calling something that needs an undeclared permission is an error.\n\n");
		for (Permission p : Permission.values()) sb.append("- `").append(p.id).append("`").append(p.warn ? " (marked with a warning)" : "").append('\n');
		sb.append("\nIn API ").append(CakeLua.API_VERSION).append(" only `storage` has functions; the others are for the client API to come.\n");
		return sb.toString();
	}

	private static void fnMd(StringBuilder sb, Fn f, String prefix) {
		List<String> names = f.params().stream().map(Param::name).toList();
		sb.append("### `").append(prefix).append(f.name()).append('(').append(String.join(", ", names)).append(")`");
		if (!f.returns().isEmpty()) sb.append(" → ").append(String.join(", ", f.returns().stream().map(r -> "`" + r.type() + "`").toList()));
		sb.append("\n\n").append(f.desc());
		if (f.permission() != null) sb.append(" Needs the permission `").append(f.permission()).append("`.");
		sb.append("\n\n");
		for (Param x : f.params()) {
			sb.append("- `").append(x.name()).append("` (").append(x.type().replace("|", "\\|")).append(")");
			if (!x.desc().isEmpty()) sb.append(": ").append(x.desc());
			sb.append('\n');
		}
		if (!f.params().isEmpty()) sb.append('\n');
	}

	/** Writes {@code cakelua.lua} and {@code API.md} into the folder (args[0]). */
	public static void main(String[] args) throws IOException {
		Path dir = Path.of(args.length > 0 ? args[0] : "api");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("cakelua.lua"), annotations(), StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("API.md"), reference(), StandardCharsets.UTF_8);
		System.out.println("CakeLua API files written to " + dir.toAbsolutePath());
	}
}
