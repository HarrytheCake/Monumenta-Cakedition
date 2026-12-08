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
			new Lib("events", "cakelua.events", "Events. A name without a colon is one of the game's events (see the list below the libraries): tick, key, command, join, leave, world_change, screen_open, screen_close, death, respawn, chat, title, actionbar. A name \"<pack id>:<event>\" is a pack event between script packs; a pack may only emit under its own id, and each listener gets its own copy of the data as a new task at the next tick: handler(data, fromPack).",
					List.of(),
					List.of(fn("on", "Calls the handler for every such event (pack events: also the pack's own). At most 256 handlers per pack. chat, title and actionbar need the permission chat.read.",
									List.of(p("name", "string", "A game event's name, or \"<pack id>:<event>\"."), p("handler", "function", "Gets the event's data (see the event list).")), List.of(), null),
							fn("off", "Stops calling the handler.", List.of(p("name", "string", ""), p("handler", "function", "")), List.of(p("removed", "boolean", "")), null),
							fn("emit", "Sends an event to every listener (copied; at most 64 KiB of data, 64 events per tick).",
									List.of(p("name", "string", "\"<this pack's id>:<event>\"."), p("data", "any?", "Plain data.")), List.of(), null))),
			new Lib("json", "cakelua.json", "JSON for plain data (the same rules as storage values).",
					List.of(),
					List.of(fn("encode", "The value as compact JSON text.", List.of(p("value", "any", "Plain data.")), List.of(p("json", "string", "")), null),
							fn("decode", "Reads JSON (JSON5 is accepted too) into fresh tables.", List.of(p("json", "string", "")), List.of(p("value", "any", "")), null))),
			new Lib("text", "cakelua.text", "Text components for chat lines, titles, toasts, the HUD and screens. A text is a string, or a table {text = \"...\", color = \"gold\" | \"#ff8800\", bold, italic, underline, strike, obfuscated, hover = <text>, extra = {<text>, ...}}. No click actions.",
					List.of(),
					List.of(fn("of", "A text table from a string and a style.", List.of(p("text", "string", ""), p("style", "table?", "Like {color = \"gold\", bold = true}.")), List.of(p("text", "table", "")), null),
							fn("join", "One text made of the parts in order.", List.of(p("...", "string|table", "Texts.")), List.of(p("text", "table", "")), null),
							fn("plain", "All the text without styles.", List.of(p("text", "string|table", "")), List.of(p("plain", "string", "")), null),
							fn("colors", "The 16 colour names.", List.of(), List.of(p("names", "string[]", "")), null))),
			new Lib("vec", "cakelua.vec", "3D vectors {x, y, z} with + - * / and == (multiplying by a number scales). Every function also works as a method: v:length(). Vectors are new tables; tables like {x=, y=, z=} or {1, 2, 3} are accepted wherever a vector is.",
					List.of(),
					List.of(fn("new", "A vector.", List.of(p("x", "number", ""), p("y", "number", ""), p("z", "number", "")), List.of(p("v", "table", "")), null),
							fn("from", "A vector from {x=, y=, z=} or {1, 2, 3}.", List.of(p("t", "table", "")), List.of(p("v", "table", "")), null),
							fn("add", "a + b.", List.of(p("a", "table", ""), p("b", "table", "")), List.of(p("v", "table", "")), null),
							fn("sub", "a - b.", List.of(p("a", "table", ""), p("b", "table", "")), List.of(p("v", "table", "")), null),
							fn("scale", "a * factor.", List.of(p("a", "table", ""), p("factor", "number", "")), List.of(p("v", "table", "")), null),
							fn("dot", "The dot product.", List.of(p("a", "table", ""), p("b", "table", "")), List.of(p("d", "number", "")), null),
							fn("cross", "The cross product.", List.of(p("a", "table", ""), p("b", "table", "")), List.of(p("v", "table", "")), null),
							fn("length", "The length.", List.of(p("a", "table", "")), List.of(p("l", "number", "")), null),
							fn("distance", "The distance between two points.", List.of(p("a", "table", ""), p("b", "table", "")), List.of(p("d", "number", "")), null),
							fn("normalize", "Length 1 in the same direction (0, 0, 0 stays).", List.of(p("a", "table", "")), List.of(p("v", "table", "")), null),
							fn("lerp", "From a towards b: t = 0 is a, 1 is b.", List.of(p("a", "table", ""), p("b", "table", ""), p("t", "number", "")), List.of(p("v", "table", "")), null),
							fn("floor", "Each part rounded down (a block position).", List.of(p("a", "table", "")), List.of(p("v", "table", "")), null),
							fn("unpack", "x, y, z.", List.of(p("a", "table", "")), List.of(p("x", "number", ""), p("y", "number", ""), p("z", "number", "")), null))),
			new Lib("time", "cakelua.time", "Timers and clocks. A timer's function starts as a new task (it may wait). At most 256 timers per pack.",
					List.of(),
					List.of(fn("after", "Runs the function once after that many ticks.", List.of(p("ticks", "integer", "1 or more (20 per second)."), p("fn", "function", "")), List.of(p("id", "integer", "")), null),
							fn("every", "Runs the function every that many ticks.", List.of(p("ticks", "integer", ""), p("fn", "function", "")), List.of(p("id", "integer", "")), null),
							fn("cancel", "Stops a timer.", List.of(p("id", "integer", "")), List.of(p("cancelled", "boolean", "")), null),
							fn("ticks", "Ticks since CakeLua started its packs.", List.of(), List.of(p("ticks", "integer", "")), null),
							fn("seconds", "Seconds since CakeLua started its packs (for smooth animation).", List.of(), List.of(p("seconds", "number", "")), null))),
			new Lib("i18n", "cakelua.i18n", "The pack's own translations, assets/lang/<code>.json (flat \"key\": \"text\"), in the game's language, else en_us, else the key itself.",
					List.of(),
					List.of(fn("t", "The text for the key; each %s takes the next argument, %% is a percent sign.", List.of(p("key", "string", ""), p("...", "any", "Arguments.")), List.of(p("text", "string", "")), null),
							fn("has", "Whether the key has a text.", List.of(p("key", "string", "")), List.of(p("has", "boolean", "")), null),
							fn("language", "The game's language code (en_us, zh_cn, ...).", List.of(), List.of(p("code", "string", "")), null))),
			new Lib("client", "cakelua.client", "The game. Fair play (ADR 0017): strict mode on every server, Realms and someone else's LAN world (reads only in line of sight, no drawing through walls); open mode in your own single-player world. Reads return fresh copies; nothing a script changes in them reaches the game.",
					List.of(p("player", "cakelua.client.player", ""), p("world", "cakelua.client.world", ""), p("hud", "cakelua.client.hud", ""),
							p("draw3d", "cakelua.client.draw3d", ""), p("screen", "cakelua.client.screen", ""), p("sound", "cakelua.client.sound", ""),
							p("particles", "cakelua.client.particles", ""), p("chat", "cakelua.client.chat", ""), p("title", "cakelua.client.title", ""),
							p("keys", "cakelua.client.keys", ""), p("send", "cakelua.client.send", "")),
					List.of(fn("mode", "\"strict\" or \"open\".", List.of(), List.of(p("mode", "string", "")), null),
							fn("inWorld", "Whether a world is loaded (false on the title screen and in menus).", List.of(), List.of(p("inWorld", "boolean", "")), null),
							fn("toast", "Shows a toast (top right). At most 8 messages per tick together with chat.show and title.", List.of(p("title", "string|table", "A text."), p("text", "string|table?", "A second line.")), List.of(), null))),
			new Lib("client.player", "cakelua.client.player", "The player's own state (nil without a world).",
					List.of(),
					List.of(fn("get", "name, uuid, x, y, z, yaw, pitch, health, maxHealth, absorption, food, saturation, armor, air, level, xp (0-1), slot (1-9), gameMode, onGround, sneaking, sprinting, swimming, flying, dimension, effects = {{id, amplifier, duration}}.", List.of(), List.of(p("player", "table?", "")), null),
							fn("inventory", "41 slots: 1-9 hotbar, 10-36 main, 37-40 armor (feet to head), 41 offhand; empty slots are nil. An item is {id, count, name, lore = {lines}, damage, maxDamage, enchanted}.", List.of(), List.of(p("slots", "table?", "")), null),
							fn("held", "The item in the main hand, or in the offhand with \"offhand\".", List.of(p("hand", "string?", "\"main\" (default) or \"offhand\".")), List.of(p("item", "table?", "")), null))),
			new Lib("client.world", "cakelua.client.world", "The world around the player. Strict mode: only blocks and entities in line of sight (invisible entities only when glowing), blocks within 64 and entities within 64 blocks.",
					List.of(),
					List.of(fn("info", "dimension, time (of day, 0-23999), day, raining, thundering, biome, server (address or nil in single player).", List.of(), List.of(p("info", "table?", "")), null),
							fn("block", "{id, x, y, z, properties} of the block, or nil (not loaded, too far, or not visible in strict mode). At most 1024 per tick.", List.of(p("x", "number", ""), p("y", "number", ""), p("z", "number", "")), List.of(p("block", "table?", "")), null),
							fn("entities", "Entities around the player, nearest first: {id, type, name, x, y, z, yaw, pitch, distance, player, health, maxHealth, glowing, hostile}. At most 16 lists per tick.", List.of(p("radius", "number?", "At most 64 (strict) or 128 (open)."), p("type", "string?", "Only this type, like \"minecraft:zombie\".")), List.of(p("entities", "table", "")), null),
							fn("target", "What the crosshair points at: {kind = \"block\", ...block} or {kind = \"entity\", ...entity}, or nil.", List.of(), List.of(p("target", "table?", "")), null))),
			new Lib("client.hud", "cakelua.client.hud", "Things on the HUD: set up once, CakeLua draws them every frame (hidden with F1). Properties: kind (text, rect, bar, image, item), x, y, anchor (top_left, top, top_right, left, center, right, bottom_left, bottom, bottom_right; x/y count inwards from that edge), width, height, color, background, value (bar, 0-1), text, shadow, scale, image (\"textures/x.png\" = the pack's assets/textures/x.png), item (an item id), z (higher on top), visible. At most 256 per pack.",
					List.of(),
					List.of(fn("add", "Adds an element.", List.of(p("props", "table", "")), List.of(p("handle", "cakelua.Handle", "")), null),
							fn("clear", "Removes every element of this pack.", List.of(), List.of(), null),
							fn("count", "How many elements this pack has.", List.of(), List.of(p("count", "integer", "")), null))),
			new Lib("client.draw3d", "cakelua.client.draw3d", "Drawings in the world, set up once and drawn every frame (at most 256 blocks away, 512 per pack). Box and line: x1, y1, z1, x2, y2, z2, color, fill (box), throughWalls, visible. Text: x, y, z, text, color, scale, background, throughWalls, visible. throughWalls works only in open mode; in strict mode blocks hide them.",
					List.of(),
					List.of(fn("box", "A box from corner 1 to corner 2.", List.of(p("props", "table", "")), List.of(p("handle", "cakelua.Handle", "")), null),
							fn("line", "A line from point 1 to point 2.", List.of(p("props", "table", "")), List.of(p("handle", "cakelua.Handle", "")), null),
							fn("text", "A label facing the camera.", List.of(p("props", "table", "")), List.of(p("handle", "cakelua.Handle", "")), null),
							fn("clear", "Removes every drawing of this pack.", List.of(), List.of(), null),
							fn("count", "How many drawings this pack has.", List.of(), List.of(p("count", "integer", "")), null))),
			new Lib(null, "cakelua.Handle", "A HUD element or world drawing; h:set{...} and h:remove() (h.set{...} works too).",
					List.of(p("id", "integer", "The element's number (unique within the pack).")),
					List.of(fn("set", "Changes the given properties (not kind).", List.of(p("props", "table", "")), List.of(), null),
							fn("remove", "Removes it.", List.of(), List.of(p("removed", "boolean", "")), null))),
			new Lib("client.screen", "cakelua.client.screen", "A simple screen of the pack's own: {title, width, height, widgets = {...}, onClose}. A widget: {id, kind = \"label\" | \"button\" | \"image\" | \"item\" | \"input\" | \"terminal\", x, y, width, height, text, tooltip, color, image, item, value, maxLength, active, visible, onPress, onChange, onSubmit}; x and y count from the panel's top-left. onPress (button) and onSubmit (Enter in an input) are presses: they may send once. onChange runs as a task. "
							+ "A terminal is a grid of characters like ComputerCraft's, cols × rows cells of 6 × 9 pixels (default 51 × 19, at most 120 × 60, 4 per screen), drawn with screen:term(id); while it has the focus (the first terminal, or the one last clicked) the player's input reaches its handlers at once, in order: onKey(id, key, held, mods) with key a name like \"a\", \"5\", \"enter\", \"backspace\", \"left\", \"f1\" and mods {ctrl, shift, alt}; onChar(id, character); onPaste(id, text) (Ctrl+V); onClick(id, button, x, y) (button 1 left, 2 right, 3 middle; x, y the cell); onScroll(id, direction, x, y) (-1 up, 1 down). onKey for Enter and onClick are presses: they may send once. Esc still closes the screen.",
					List.of(p("colors", "table<string, integer>", "The 16 terminal colours by name, with ComputerCraft's values: white = 1, orange = 2, magenta = 4, lightBlue = 8, yellow = 16, lime = 32, pink = 64, gray = 128, lightGray = 256, cyan = 512, purple = 1024, blue = 2048, brown = 4096, green = 8192, red = 16384, black = 32768 (grey and lightGrey too).")),
					List.of(fn("open", "Opens it (instead of any screen this pack has open).", List.of(p("def", "table", "")), List.of(p("screen", "cakelua.ScreenHandle", "")), "screens"),
							fn("close", "Closes this pack's screen.", List.of(), List.of(), null),
							fn("isOpen", "Whether this pack's screen is showing.", List.of(), List.of(p("open", "boolean", "")), null))),
			new Lib(null, "cakelua.ScreenHandle", "An open screen.",
					List.of(),
					List.of(fn("set", "Changes a widget's properties (not id or kind).", List.of(p("id", "string", ""), p("props", "table", "")), List.of(), null),
							fn("get", "An input's text, or a widget's text without styles.", List.of(p("id", "string", "")), List.of(p("value", "string?", "")), null),
							fn("close", "Closes it.", List.of(), List.of(), null),
							fn("isOpen", "Whether it is still showing.", List.of(), List.of(p("open", "boolean", "")), null),
							fn("term", "A terminal widget's term functions.", List.of(p("id", "string", "")), List.of(p("term", "cakelua.Terminal", "")), null))),
			new Lib(null, "cakelua.Terminal", "A terminal widget, driven like ComputerCraft's term (positions start at 1; writing outside the grid is cut off). Every function works with : and with . A colour is a value from client.screen.colors or its name.",
					List.of(),
					List.of(fn("write", "Writes text at the cursor in the current colours and moves the cursor to the right (no wrapping, no new lines).", List.of(p("text", "string|number", "At most 4096 characters.")), List.of(), null),
							fn("blit", "Writes text with a colour for each character: fg and bg are hex digits as long as the text (0 = white … f = black).", List.of(p("text", "string", ""), p("fg", "string", ""), p("bg", "string", "")), List.of(), null),
							fn("clear", "Fills the grid with spaces in the background colour.", List.of(), List.of(), null),
							fn("clearLine", "Clears the cursor's line.", List.of(), List.of(), null),
							fn("scroll", "Moves everything up n lines (down if negative); new lines are blank.", List.of(p("n", "integer", "")), List.of(), null),
							fn("getCursorPos", "The cursor's column and line.", List.of(), List.of(p("x", "integer", ""), p("y", "integer", "")), null),
							fn("setCursorPos", "Moves the cursor.", List.of(p("x", "integer", ""), p("y", "integer", "")), List.of(), null),
							fn("getCursorBlink", "Whether the cursor blinks.", List.of(), List.of(p("blink", "boolean", "")), null),
							fn("setCursorBlink", "Shows a blinking cursor (or not).", List.of(p("blink", "boolean", "")), List.of(), null),
							fn("getSize", "Columns and lines.", List.of(), List.of(p("width", "integer", ""), p("height", "integer", "")), null),
							fn("isColor", "Always true.", List.of(), List.of(p("color", "boolean", "")), null),
							fn("isColour", "Always true.", List.of(), List.of(p("colour", "boolean", "")), null),
							fn("getTextColor", "The text colour.", List.of(), List.of(p("color", "integer", "")), null),
							fn("getTextColour", "The text colour.", List.of(), List.of(p("colour", "integer", "")), null),
							fn("setTextColor", "Sets the text colour.", List.of(p("color", "integer|string", "")), List.of(), null),
							fn("setTextColour", "Sets the text colour.", List.of(p("colour", "integer|string", "")), List.of(), null),
							fn("getBackgroundColor", "The background colour.", List.of(), List.of(p("color", "integer", "")), null),
							fn("getBackgroundColour", "The background colour.", List.of(), List.of(p("colour", "integer", "")), null),
							fn("setBackgroundColor", "Sets the background colour.", List.of(p("color", "integer|string", "")), List.of(), null),
							fn("setBackgroundColour", "Sets the background colour.", List.of(p("colour", "integer|string", "")), List.of(), null))),
			new Lib("riscv", "cakelua.riscv", "RISC-V computers run in Java: RV32IM (integer instructions plus multiply/divide), little-endian, one flat memory from address 0, no operating system. ecall and ebreak stop run() and hand control back to the script, which plays the operating system (read the registers, answer, run again). Pure computation: no permission, nothing reaches the game. At most 16 machines and 16 MiB of their memory per script pack (counted from the pack's start).",
					List.of(p("maxMemory", "integer", "The most memory (bytes) a script pack's machines may have together.")),
					List.of(fn("new", "A new machine with all registers, pc and memory 0.", List.of(p("memory", "integer?", "Memory in bytes, a multiple of 4 (1 MiB).")), List.of(p("machine", "cakelua.RiscvMachine", "")), null))),
			new Lib(null, "cakelua.RiscvMachine", "One RISC-V machine. Every function works with : and with . Registers and pc are read as 0 … 2^32-1 and may be set from a negative number too (two's complement).",
					List.of(),
					List.of(fn("run", "Runs until it has done that many instructions, an ecall or ebreak (pc then points after it), a fault (pc stays on the faulting instruction), or its time is up: at most `millis` (default and most 20), and always ending 5 ms before this call's time limit so the script can wait(). Call it once per tick (with a wait) for long programs.",
									List.of(p("steps", "number", "The most instructions to run."), p("millis", "number?", "The most milliseconds (20).")),
									List.of(p("stop", "string", "\"steps\", \"time\", \"ecall\", \"ebreak\" or \"fault\"."), p("done", "integer", "Instructions run."), p("fault", "string?", "What went wrong, for a fault.")), null),
							fn("getReg", "A register (0-31; x0 is always 0).", List.of(p("index", "integer", "")), List.of(p("value", "integer", "")), null),
							fn("setReg", "Sets a register (setting x0 does nothing).", List.of(p("index", "integer", ""), p("value", "integer", "")), List.of(), null),
							fn("getPc", "The program counter.", List.of(), List.of(p("pc", "integer", "")), null),
							fn("setPc", "Sets the program counter.", List.of(p("pc", "integer", "")), List.of(), null),
							fn("write", "Copies the bytes of a string into memory.", List.of(p("address", "integer", ""), p("bytes", "string", "")), List.of(), null),
							fn("writeWords", "Writes 32-bit words (little-endian), e.g. a program's instructions.", List.of(p("address", "integer", ""), p("words", "integer[]", "")), List.of(), null),
							fn("read", "Memory as a string of bytes (at most 1 MiB at a time).", List.of(p("address", "integer", ""), p("length", "integer", "")), List.of(p("bytes", "string", "")), null),
							fn("memorySize", "The machine's memory in bytes.", List.of(), List.of(p("bytes", "integer", "")), null))),
			new Lib("client.sound", "cakelua.client.sound", "Sounds only this player hears.",
					List.of(),
					List.of(fn("play", "Plays a sound the game knows (game sounds and resource packs) at the player. At most 16 per tick.", List.of(p("id", "string", "Like \"block.note_block.bell\"."), p("volume", "number?", "0-1 (1)."), p("pitch", "number?", "0.5-2 (1).")), List.of(p("played", "boolean", "False for an unknown sound.")), null))),
			new Lib("client.particles", "cakelua.client.particles", "Particles only this player sees.",
					List.of(),
					List.of(fn("spawn", "{id, x, y, z, dx, dy, dz, count (0-256), speed}: simple particles only (no block or item particles). At most 64 calls per tick.", List.of(p("props", "table", "")), List.of(p("spawned", "boolean", "")), null))),
			new Lib("client.chat", "cakelua.client.chat", "Chat lines only this player sees (never sent).",
					List.of(),
					List.of(fn("show", "Adds a line to the chat.", List.of(p("text", "string|table", "")), List.of(), null))),
			new Lib("client.title", "cakelua.client.title", "Titles and the action bar, only for this player.",
					List.of(),
					List.of(fn("show", "Shows a title and subtitle.", List.of(p("title", "string|table?", ""), p("subtitle", "string|table?", ""), p("times", "table?", "{fadeIn, stay, fadeOut} in ticks (10, 70, 20).")), List.of(), null),
							fn("actionbar", "Shows a line above the hotbar.", List.of(p("text", "string|table", "")), List.of(), null))),
			new Lib("client.keys", "cakelua.client.keys", "The pack's own keys, declared in cakelua.json5 (keys: [{id, name, default}]) and shown in the Controls screen under the pack's name. A pack added while the game runs gets its keys after a restart. Presses arrive as the key event.",
					List.of(),
					List.of(fn("isDown", "Whether the key is held down.", List.of(p("id", "string", "")), List.of(p("down", "boolean", "")), "keys"),
							fn("list", "The ids of the pack's keys.", List.of(), List.of(p("ids", "string[]", "")), null))),
			new Lib("client.send", "cakelua.client.send", "The send gate (ADR 0012): only while the player presses something of this pack (a key or command handler, a screen button's onPress, an input's onSubmit, a terminal's Enter key or click; not after a wait), and only one command or chat line per press. Never on a timer or event.",
					List.of(),
					List.of(fn("chat", "Sends a chat line to the server (at most 256 characters, one line).", List.of(p("text", "string", "")), List.of(), "send"),
							fn("command", "Sends a command (with or without the /).", List.of(p("command", "string", "")), List.of(), "send"),
							fn("canSend", "Whether a send would be allowed right now.", List.of(), List.of(p("can", "boolean", "")), null))));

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
		LIBS.stream().filter(l -> l.global() != null && !l.global().contains(".")).forEach(l -> all.add(l.global()));
		return all;
	}

	/** {@code cakelua.lua}: LuaLS annotations. */
	public static String annotations() {
		StringBuilder sb = new StringBuilder();
		sb.append("---@meta cakelua\n");
		sb.append("-- CakeLua API ").append(CakeLua.API_VERSION).append(": LuaLS annotations, generated by ApiDocs (./gradlew :core:generateApi). Don't edit.\n");
		sb.append("-- Set your editor's Lua runtime to 5.2 (not 5.3: no // or bitwise operators; use math.floor and bit32). Not available to scripts: io, debug, package, string.dump, os beyond time/clock/date.\n\n");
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
		sb.append("A script pack's manifest says `api: ").append(CakeLua.API_VERSION).append("`. Scripts run in Lua 5.2 (Cobalt, the Lua of CC: Tweaked), each pack in its own sandbox.\n\n");
		sb.append("Not Lua 5.3: there is no `//` (use `math.floor(a / b)`), no `&` `|` `~` `<<` `>>` (use `bit32`), and every number is a double (no integer type, no `math.type`). From 5.3 there are `utf8` and `string.pack`.\n\n");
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
			for (Param x : l.fields()) sb.append("- `").append(l.global() != null ? l.global() + "." : "handle.").append(x.name()).append("` (").append(x.type().replace("|", "\\|")).append("): ").append(x.desc()).append('\n');
			if (!l.fields().isEmpty()) sb.append('\n');
			String prefix = l.global() != null ? l.global() + "."
					: l.className().startsWith("cakelua.ServerStore") ? "storage.server."
					: l.className().equals("cakelua.Store") ? "storage.global." : "handle:";
			for (Fn f : l.fns()) fnMd(sb, f, prefix);
		}
		sb.append("## Permissions\n\nDeclared in the manifest (`permissions: [...]`), shown in the pack list before a pack is turned on. Calling something that needs an undeclared permission is an error.\n\n");
		for (Permission p : Permission.values()) sb.append("- `").append(p.id).append("`").append(p.warn ? " (marked with a warning)" : "").append('\n');
		sb.append("\n## Game events\n\nevents.on(name, handler). Press events run at once while the player presses (the handler may send once); the others reach every listener as a new task.\n\n");
		for (io.github.harrythecake.cakelua.game.GameEvent e : io.github.harrythecake.cakelua.game.GameEvent.values()) {
			sb.append("- `").append(e.id).append("`").append(e.press ? " (press)" : "")
					.append(e.permission != null ? " (permission `" + e.permission.id + "`)" : "").append(": ").append(e.data).append('\n');
		}
		sb.append("\n## Manifest keys\n\n`keys: [{ id: \"open\", name: \"Open the map\", default: \"g\" }]` (permission `keys`, at most 16): shown in the Controls screen under the pack's name; the pack's lang file may name them `key.<id>`.\n");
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
