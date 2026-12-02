package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;

/**
 * The seam for CakeLua's own libraries (M2: the client API, bridges, the {@code cakelua} entrypoint): adds Lua
 * functions to a script pack's globals after the safe base library is in place and before {@code main.lua} runs.
 * <p>
 * Rules for installers: functions written in Java never call back into Lua outside the VM, never hand out Java
 * objects, and return copies of host data, never live references.
 */
@FunctionalInterface
public interface LibraryInstaller {
	void install(ScriptPack pack, LuaState state, LuaTable globals) throws LuaError;
}
