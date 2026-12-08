package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.riscv.Rv32;
import io.github.harrythecake.cakelua.sandbox.LibraryInstaller;
import io.github.harrythecake.cakelua.sandbox.Limits;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import io.github.harrythecake.cakelua.shadow.cobalt.function.RegisteredFunction;

import java.util.List;
import java.util.Locale;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;
import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.varargsOf;

/**
 * {@code riscv}: RISC-V computers for script packs, run in Java ({@link Rv32}) so a pack can emulate one quickly.
 * Pure computation: no permission, nothing reaches the game. Bounded: at most {@link #MAX_MACHINES} machines and
 * {@link #MAX_MEMORY} bytes of their memory per pack start, and {@code run} stops by itself before the call's time
 * limit (and after at most {@link #MAX_RUN_MILLIS} ms), so the script gets control back to {@code wait()}.
 */
final class RiscvLibrary implements LibraryInstaller {
	static final List<String> GLOBALS = List.of("riscv");
	/** Memory of all of a pack's machines together (bytes). */
	static final int MAX_MEMORY = 16 * 1024 * 1024;
	static final int MAX_MACHINES = 16;
	static final int MAX_RUN_MILLIS = 20;
	/** run() hands back this long before the call's time limit. */
	private static final long MARGIN_NANOS = 5_000_000;

	@Override
	public void install(ScriptPack pack, LuaState state, LuaTable globals) {
		int[] used = {0, 0}; // bytes, machines (for this start of the pack)
		LuaTable t = new LuaTable();
		t.rawset("maxMemory", valueOf(MAX_MEMORY));
		t.rawset("new", RegisteredFunction.of("new", (s, size) -> {
			long bytes = size.isNil() ? 1024 * 1024 : (long) size.checkDouble();
			if (bytes < 4 || bytes % 4 != 0) throw new LuaError("riscv.new: the memory size must be a multiple of 4, at least 4");
			if (used[1] >= MAX_MACHINES) throw new LuaError("riscv.new: at most " + MAX_MACHINES + " machines per script pack");
			if (used[0] + bytes > MAX_MEMORY) {
				throw new LuaError("riscv.new: the machines of one script pack may have " + MAX_MEMORY / (1024 * 1024) + " MiB of memory together ("
						+ (MAX_MEMORY - used[0]) + " bytes left)");
			}
			used[0] += (int) bytes;
			used[1]++;
			return machine(pack, new Rv32((int) bytes));
		}).create());
		globals.rawset("riscv", t);
	}

	private interface Body {
		Varargs run(Varargs args, int first) throws LuaError;
	}

	private static void fn(LuaTable t, String name, Body body) {
		t.rawset(name, RegisteredFunction.ofV(name, (s, args) -> body.run(args, args.first() == t ? 2 : 1)).create());
	}

	private static LuaTable machine(ScriptPack pack, Rv32 cpu) {
		LuaTable t = new LuaTable();
		fn(t, "memorySize", (args, i) -> valueOf(cpu.memorySize()));
		fn(t, "getReg", (args, i) -> valueOf(Integer.toUnsignedLong(cpu.reg(regIndex(args.arg(i))))));
		fn(t, "setReg", (args, i) -> {
			cpu.setReg(regIndex(args.arg(i)), word(args.arg(i + 1), "setReg"));
			return Constants.NONE;
		});
		fn(t, "getPc", (args, i) -> valueOf(Integer.toUnsignedLong(cpu.pc())));
		fn(t, "setPc", (args, i) -> {
			cpu.setPc(word(args.arg(i), "setPc"));
			return Constants.NONE;
		});
		fn(t, "write", (args, i) -> {
			long address = (long) args.arg(i).checkDouble();
			LuaString s = args.arg(i + 1).checkLuaString();
			byte[] data = new byte[s.length()];
			s.copyTo(0, data, 0, data.length);
			if (!cpu.write(address, data)) throw new LuaError("write: " + data.length + " bytes at " + address + " don't fit in memory (" + cpu.memorySize() + " bytes)");
			return Constants.NONE;
		});
		fn(t, "writeWords", (args, i) -> {
			long address = (long) args.arg(i).checkDouble();
			LuaTable words = args.arg(i + 1).checkTable();
			int n = words.length();
			if (n > cpu.memorySize() / 4) throw new LuaError("writeWords: more words than memory");
			byte[] data = new byte[n * 4];
			for (int k = 0; k < n; k++) {
				int w = word(words.rawget(k + 1), "writeWords");
				data[k * 4] = (byte) w;
				data[k * 4 + 1] = (byte) (w >>> 8);
				data[k * 4 + 2] = (byte) (w >>> 16);
				data[k * 4 + 3] = (byte) (w >>> 24);
			}
			if (!cpu.write(address, data)) throw new LuaError("writeWords: " + n + " words at " + address + " don't fit in memory");
			return Constants.NONE;
		});
		fn(t, "read", (args, i) -> {
			long address = (long) args.arg(i).checkDouble();
			long length = (long) args.arg(i + 1).checkDouble();
			if (length > Limits.STRING_MAX) throw new LuaError("read: at most " + Limits.STRING_MAX + " bytes at a time");
			byte[] data = cpu.read(address, (int) length);
			if (data == null) throw new LuaError("read: " + length + " bytes at " + address + " are outside memory");
			return LuaString.valueOf(data);
		});
		fn(t, "run", (args, i) -> {
			double steps = args.arg(i).checkDouble();
			if (steps < 0 || Double.isNaN(steps)) throw new LuaError("run: steps must be 0 or more");
			double millis = args.arg(i + 1).isNil() ? MAX_RUN_MILLIS : Math.max(0, Math.min(MAX_RUN_MILLIS, args.arg(i + 1).checkDouble()));
			long slice = Math.min((long) (millis * 1_000_000), pack.nanosLeftInCall() - MARGIN_NANOS);
			if (slice <= 0) return varargsOf(valueOf("time"), valueOf(0));
			Rv32.Stop stop = cpu.run((long) Math.min(steps, 1e15), System.nanoTime() + slice, System::nanoTime);
			LuaValue why = stop == Rv32.Stop.FAULT ? valueOf(ascii(cpu.fault())) : Constants.NIL;
			return varargsOf(valueOf(stop.name().toLowerCase(Locale.ROOT)), valueOf(cpu.done()), why);
		});
		return t;
	}

	private static int regIndex(LuaValue v) throws LuaError {
		int i = v.checkInteger();
		if (i < 0 || i > 31) throw new LuaError("a register number is 0-31");
		return i;
	}

	/** A 32-bit value from a number: 0..2^32-1 or a negative int (two's complement). */
	private static int word(LuaValue v, String fn) throws LuaError {
		double d = v.checkDouble();
		if (d != Math.floor(d) || d < -2147483648.0 || d > 4294967295.0) throw new LuaError(fn + ": a 32-bit whole number is needed");
		return (int) (long) d;
	}

	private static String ascii(String s) {
		return s.replaceAll("[^\\x20-\\x7E]", "?");
	}

}
