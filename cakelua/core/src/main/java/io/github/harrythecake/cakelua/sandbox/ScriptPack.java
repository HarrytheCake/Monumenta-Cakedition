package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaThread;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.NonResumableException;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import io.github.harrythecake.cakelua.shadow.cobalt.compiler.CompileException;
import io.github.harrythecake.cakelua.shadow.cobalt.compiler.LoadState;
import io.github.harrythecake.cakelua.shadow.cobalt.debug.DebugFrame;
import io.github.harrythecake.cakelua.shadow.cobalt.debug.DebugHelpers;
import io.github.harrythecake.cakelua.shadow.cobalt.debug.DebugHook;
import io.github.harrythecake.cakelua.shadow.cobalt.debug.DebugState;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaClosure;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;
import io.github.harrythecake.cakelua.shadow.cobalt.interrupt.InterruptAction;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;
import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.varargsOf;

/**
 * One script pack and its own Lua state (ADR 0016: one state per pack, nothing shared). Everything runs on the thread
 * that calls into it (the game's client thread); only {@link Interrupter} touches it from elsewhere, and only through
 * {@link LuaState#interrupt()}.
 * <p>
 * <b>Calls.</b> Every entry (starting the pack, a handler call, a waiting task going on) runs as a <i>task</i>: its own
 * Lua coroutine, run with {@link LuaThread#run}. A call has a budget: {@link Limits#callInstructions} instructions,
 * counted by a debug hook every {@link Limits#hookInterval}, and {@link Limits#callMillis} of wall-clock time, checked
 * by the same hook and by {@link Interrupter} (for time spent inside one library function).
 * <p>
 * <b>Breaches can't be caught.</b> On a limit breach the pack records it and raises the Lua state's interrupt flag.
 * At the next check the interrupt handler answers "suspend": Cobalt unwinds the whole Lua stack, every pcall and
 * coroutine included, and {@link LuaThread#run} returns. Where suspending isn't possible (inside pattern matching), the
 * handler throws an error to leave the library function, re-raises the flag, and suspends at the next check: a
 * {@code pcall} around it only buys one more instruction. The state is then thrown away: the pack is
 * {@link Status#STOPPED} until {@link #start()} builds a fresh one.
 */
public final class ScriptPack {
	public enum Status {
		/** Not started yet. */
		NEW,
		/** Running: calls and tasks go through. */
		RUNNING,
		/** Stopped by a limit breach, too many errors, a failed start, the heap watchdog or on request. */
		STOPPED,
	}

	/** Who is running Lua on this thread right now: the string cap's listener needs to know whose call it is. */
	private static final ThreadLocal<ScriptPack> CURRENT = new ThreadLocal<>();

	private static final int MAX_FAILURES = 20;
	private static final int MAX_LOG = 256;
	private static final Pattern FRAME = Pattern.compile("^\\t(.+?):(\\d+): in ", Pattern.MULTILINE);
	private static final Pattern MESSAGE_POSITION = Pattern.compile("^(.+?):(\\d+): ");

	private final ScriptEngine engine;
	private final String id;
	private final PackFiles files;
	private final Limits limits;
	private final Clock clock;
	private final DebugHook hook = new BudgetHook();

	private Status status = Status.NEW;
	private boolean starting;
	private @Nullable LuaState state;
	private @Nullable Failure stopReason;

	// The call that is running.
	private boolean inCall;
	private long deadline;
	private long callBudgetNanos;
	private long instructions;
	private long instructionLimit;
	private @Nullable Failure breach;
	private boolean suspendTried;
	private @Nullable LuaThread runningTask;
	/** The script file of the running task's own function: where a failure is when the stack no longer says. */
	private @Nullable String taskFile;
	private long pendingWait = -1;

	// Tasks: due ones run in order at the next tick; waiting ones become due at their tick.
	private final ArrayDeque<Task> due = new ArrayDeque<>();
	private final PriorityQueue<Task> waiting = new PriorityQueue<>(Comparator.<Task>comparingLong(t -> t.wakeTick).thenComparingLong(t -> t.seq));
	private final Set<LuaThread> taskThreads = Collections.newSetFromMap(new IdentityHashMap<>());
	private final List<WeakReference<LuaThread>> coroutines = new ArrayList<>();
	private long sequence;

	// Errors, failures, log, cost.
	private final ArrayDeque<Long> errorTimes = new ArrayDeque<>();
	private final ArrayDeque<Failure> failures = new ArrayDeque<>();
	private final ArrayDeque<String> log = new ArrayDeque<>();
	private long logTick = Long.MIN_VALUE;
	private int logLines;
	private int droppedLines;
	private long costTick = Long.MIN_VALUE;
	private long costThisTick;
	private double averageCost;
	private long totalNanos;
	private long calls;

	// The per-pack memory count.
	private final MemoryCounter memory = new MemoryCounter();
	private long nextMemoryTick;

	ScriptPack(ScriptEngine engine, String id, PackFiles files) {
		this.engine = engine;
		this.id = id;
		this.files = files;
		this.limits = engine.limits();
		this.clock = engine.clock();
	}

	// region Public API

	public String id() {
		return id;
	}

	/**
	 * Nanoseconds left of the call running now (0 outside a call), for library code that works in Java without Lua
	 * instructions (the RISC-V CPU), so it can hand control back before the call's time limit stops the pack.
	 */
	public long nanosLeftInCall() {
		return inCall ? Math.max(0, deadline - clock.nanoTime()) : 0;
	}

	public Status status() {
		return status;
	}

	/** Why the pack is stopped, or null (running, never started, or stopped on request). */
	public @Nullable Failure stopReason() {
		return stopReason;
	}

	/** The last failures, oldest first. */
	public List<Failure> failures() {
		return List.copyOf(failures);
	}

	/** The last printed lines, oldest first. */
	public List<String> log() {
		return List.copyOf(log);
	}

	public int waitingTasks() {
		return waiting.size() + due.size();
	}

	/** The last per-pack memory count in bytes (an estimate), or -1 before the first count finished. */
	public long memoryBytes() {
		return memory.lastBytes();
	}

	/** Time this pack used, for the pack list (M1). */
	public Cost cost() {
		return new Cost(averageCost, totalNanos, calls);
	}

	/**
	 * @param averageNanosPerTick Smoothed time per tick in which the pack ran.
	 * @param totalNanos          Time used since the engine started.
	 * @param calls               Calls run since the engine started.
	 */
	public record Cost(double averageNanosPerTick, long totalNanos, long calls) {
	}

	/**
	 * Start the pack (or start it again after it stopped): a fresh Lua state, the safe libraries, then
	 * {@code scripts/main.lua} under the start-up budget ({@link Limits#loadInstructions}, {@link Limits#loadMillis}).
	 *
	 * @return How {@code main.lua} ended; on failure the pack is stopped.
	 */
	public Outcome start() {
		dropState();
		status = Status.RUNNING;
		stopReason = null;
		errorTimes.clear();
		starting = true;
		try {
			LuaState s;
			LuaTable host;
			try {
				s = newState();
				host = SafeLibraries.install(this, s, limits, engine.osClocks());
			} catch (LuaError e) {
				return failStart(internalFailure("could not build the Lua state: " + e.getMessage()));
			}
			state = s;

			Outcome prelude = run(compileOrFail(SafeLibraries.PRELUDE.getBytes(StandardCharsets.UTF_8), SafeLibraries.PRELUDE_NAME), varargsOf(host), true);
			if (status != Status.RUNNING) return Outcome.failed(stopReason);
			if (prelude.status() != Outcome.Status.DONE) return failStart(internalFailure("CakeLua's base library did not start: " + prelude));

			for (LibraryInstaller installer : engine.installers()) {
				try {
					installer.install(this, s, s.globals());
				} catch (LuaError | RuntimeException e) {
					return failStart(internalFailure("a CakeLua library failed to install: " + e));
				}
			}

			byte[] main;
			try {
				main = files.read(ModulePath.MAIN);
			} catch (IOException e) {
				return failStart(failure(Failure.Kind.ERROR, "could not read " + ModulePath.MAIN + ": " + e.getMessage(), ModulePath.MAIN, -1, "", true));
			}
			if (main == null) return failStart(failure(Failure.Kind.ERROR, "the script pack has no " + ModulePath.MAIN, null, -1, "", true));
			if (main.length > limits.scriptFileMax()) {
				return failStart(failure(Failure.Kind.ERROR, ModulePath.MAIN + " is too big (the limit is " + limits.scriptFileMax() + " bytes)", ModulePath.MAIN, -1, "", true));
			}
			Outcome outcome = run(compileOrFail(main, ModulePath.MAIN), Constants.NONE, true);
			if (status != Status.RUNNING) return Outcome.failed(stopReason);
			return outcome;
		} finally {
			starting = false;
		}
	}

	/** Stop the pack on request (no failure): its Lua state and every task are dropped. */
	public void stop() {
		dropState();
		status = Status.STOPPED;
		stopReason = null;
	}

	/** Call a global function now, under one call's budget. */
	public Outcome call(String globalName, LuaValue... args) {
		LuaState s = state;
		if (status != Status.RUNNING || s == null) return Outcome.refused(stopReason);
		LuaValue fn = s.globals().rawget(globalName);
		if (!(fn instanceof LuaFunction function)) {
			Failure f = scriptError("no function '" + globalName + "' in the script pack's globals", null, -1, "");
			return Outcome.failed(f);
		}
		return run(function, varargsOf(args), false);
	}

	/** Call a function now, under one call's budget (M1: event handlers). */
	public Outcome call(LuaFunction function, Varargs args) {
		if (status != Status.RUNNING || state == null) return Outcome.refused(stopReason);
		return run(function, args, false);
	}

	/**
	 * Run Lua source in this pack (tests; later {@code /cakelua eval} in single-player dev mode).
	 *
	 * @param chunkName The name errors use for it.
	 */
	public Outcome runChunk(String chunkName, String source) {
		if (status != Status.RUNNING || state == null) return Outcome.refused(stopReason);
		LuaFunction fn = compileOrFail(source.getBytes(StandardCharsets.UTF_8), chunkName);
		if (fn == null) return Outcome.failed(failures.peekLast());
		return run(fn, Constants.NONE, false);
	}

	/**
	 * {@code /cakelua eval}: the text as an expression ({@code return <text>}) when it compiles as one, else as
	 * statements. Errors count like any script error.
	 */
	public Outcome eval(String source) {
		LuaState s = state;
		if (status != Status.RUNNING || s == null) return Outcome.refused(stopReason);
		try {
			LuaFunction fn = compile(s, ("return " + source).getBytes(StandardCharsets.UTF_8), "=eval");
			return run(fn, Constants.NONE, false);
		} catch (CompileException | LuaError e) {
			return runChunk("=eval", source);
		}
	}

	/** Queue a function to run at the next {@link ScriptEngine#tick()} (as a task: it may wait). */
	public boolean spawn(LuaFunction function, Varargs args) {
		LuaState s = state;
		if (status != Status.RUNNING || s == null) return false;
		if (waitingTasks() >= limits.maxWaitingTasks()) return false;
		Task task = newTask(s, function, args);
		due.add(task);
		return true;
	}

	/** The pack's globals, for CakeLua's own code (never hand this to another pack). Null while not running. */
	public @Nullable LuaTable globals() {
		LuaState s = state;
		return s == null ? null : s.globals();
	}

	// endregion

	// region Running

	/** Run due tasks while the tick budget lasts. @return false when tasks were left for the next tick. */
	boolean runDue(long tick, long budgetEnd) {
		if (status != Status.RUNNING) return true;
		while (!waiting.isEmpty() && waiting.peek().wakeTick <= tick) due.add(waiting.poll());
		while (!due.isEmpty()) {
			if (clock.nanoTime() - budgetEnd >= 0) return false;
			Task task = due.poll();
			if (task.thread.getStatus() == LuaThread.Status.DEAD) {
				taskThreads.remove(task.thread);
				continue;
			}
			runTask(task, false);
			if (status != Status.RUNNING) return true;
		}
		return true;
	}

	private Outcome run(@Nullable LuaFunction function, Varargs args, boolean load) {
		LuaState s = state;
		if (function == null) return Outcome.failed(failures.peekLast());
		if (status != Status.RUNNING || s == null) return Outcome.refused(stopReason);
		return runTask(newTask(s, function, args), load);
	}

	private Task newTask(LuaState s, LuaFunction function, Varargs args) {
		LuaThread thread = new LuaThread(s, function);
		thread.getDebugState().setHook(hook, false, false, false, limits.hookInterval());
		taskThreads.add(thread);
		return new Task(thread, args, sequence++, scriptFile(function));
	}

	/** The script file a Lua function was compiled from ({@code scripts/main.lua}), or null (Java functions). */
	private static @Nullable String scriptFile(LuaFunction function) {
		if (!(function instanceof LuaClosure closure)) return null;
		String source = closure.getPrototype().source.toString();
		if (source.startsWith("@")) source = source.substring(1);
		return source.startsWith(ModulePath.SCRIPTS) || source.startsWith(ModulePath.EXPORTS) ? source : null;
	}

	private Outcome runTask(Task task, boolean load) {
		try {
			return runTaskOnce(task, load);
		} finally {
			taskFile = null;
		}
	}

	private Outcome runTaskOnce(Task task, boolean load) {
		LuaState s = state;
		if (status != Status.RUNNING || s == null) return Outcome.refused(stopReason);
		if (task.thread.getStatus() != LuaThread.Status.INITIAL && task.thread.getStatus() != LuaThread.Status.SUSPENDED) {
			taskThreads.remove(task.thread);
			return Outcome.done(Constants.NONE);
		}

		ScriptPack previous = CURRENT.get();
		CURRENT.set(this);
		long started = clock.nanoTime();
		callBudgetNanos = load ? limits.loadNanos() : limits.callNanos();
		deadline = started + callBudgetNanos;
		instructions = 0;
		instructionLimit = load ? limits.loadInstructions() : limits.callInstructions();
		breach = null;
		suspendTried = false;
		pendingWait = -1;
		runningTask = task.thread;
		taskFile = task.file;
		inCall = true;
		engine.interrupter().arm(s, deadline);

		Varargs result = null;
		LuaError error = null;
		Throwable internal = null;
		try {
			Varargs args = task.args;
			task.args = Constants.NONE;
			result = LuaThread.run(task.thread, args);
		} catch (LuaError e) {
			error = e;
		} catch (Throwable t) {
			internal = t;
		} finally {
			engine.interrupter().disarm();
			inCall = false;
			runningTask = null;
			if (previous == null) CURRENT.remove();
			else CURRENT.set(previous);
			account(clock.nanoTime() - started);
		}

		if (internal != null && breach == null) {
			if (internal instanceof OutOfMemoryError) {
				breach(Failure.Kind.MEMORY, "the game ran out of memory while this script pack was running");
			} else {
				breach(Failure.Kind.ERROR, "internal error: " + internal);
			}
		}

		if (breach != null) {
			Failure f = breach;
			if (f.file() == null && error != null) {
				String[] parts = splitTraceback(error.getMessage());
				f = located(f, parts[1], parts[0]);
			}
			stopWith(f);
			return Outcome.failed(f);
		}

		if (error != null) {
			taskThreads.remove(task.thread);
			return Outcome.failed(scriptError(error));
		}

		if (result == null) {
			// Cobalt only suspends when our interrupt handler asks, which needs a breach.
			Failure f = internalFailure("the script pack was suspended without a reason");
			stopWith(f);
			return Outcome.failed(f);
		}

		if (task.thread.getStatus() == LuaThread.Status.DEAD) {
			taskThreads.remove(task.thread);
			return Outcome.done(result);
		}

		if (pendingWait > 0) {
			task.wakeTick = engine.tickNumber() + pendingWait;
			waiting.add(task);
			return Outcome.waiting();
		}

		// A coroutine.yield() straight out of a task: the script expected some resumer that doesn't exist.
		String traceback = DebugHelpers.traceback(task.thread, 0);
		taskThreads.remove(task.thread);
		String[] where = where(traceback, "");
		return Outcome.failed(scriptError("a task can't yield: use wait(ticks) to pause it", where[0], parseLine(where[1]), traceback));
	}

	private void account(long nanos) {
		calls++;
		totalNanos += nanos;
		long tick = engine.tickNumber();
		if (tick != costTick) {
			if (costTick != Long.MIN_VALUE) averageCost = averageCost * 0.95 + costThisTick * 0.05;
			costTick = tick;
			costThisTick = 0;
		}
		costThisTick += nanos;
	}

	private @Nullable LuaFunction compileOrFail(byte[] source, String chunkName) {
		LuaState s = state;
		if (s == null) return null;
		try {
			return compile(s, source, chunkName);
		} catch (CompileException | LuaError e) {
			String message = e.getMessage() == null ? e.toString() : e.getMessage();
			String[] where = where("", message);
			scriptError(message, where[0], parseLine(where[1]), "");
			return null;
		}
	}

	private static LuaFunction compile(LuaState s, byte[] source, String chunkName) throws CompileException, LuaError {
		// Cobalt already refuses binary chunks (no bytecode format is set); this says why.
		if (source.length > 0 && source[0] == 0x1B) throw new LuaError(chunkName + ": binary chunks can't be loaded");
		String name = chunkName.startsWith("=") || chunkName.startsWith("@") ? chunkName : "@" + chunkName;
		return LoadState.load(s, new ByteArrayInputStream(source), valueOf(name), s.globals());
	}

	// endregion

	// region Called from Lua (SafeLibraries)

	/** {@code require}'s file lookup: returns the compiled module, or nil and a message. */
	Varargs findModule(LuaState s, LuaString nameValue) {
		String name = SafeLibraries.utf8(nameValue);
		String shown = name.length() > 64 ? name.substring(0, 64) + "…" : name;
		ModulePath.Name parsed = ModulePath.parse(name);
		if (parsed == null) {
			return varargsOf(Constants.NIL, valueOf("invalid module name '" + shown
					+ "' (letters, digits, _ and - separated by dots, like \"util.math\")"));
		}
		byte[] bytes;
		String chunkName;
		try {
			if (parsed.pack() == null) {
				chunkName = parsed.file();
				bytes = files.read(chunkName);
			} else {
				ExportResolver.Source source = engine.exportResolver().resolve(id, parsed.pack(), parsed);
				if (source == null) {
					return varargsOf(Constants.NIL, valueOf("module '" + shown + "' not found: script pack '" + parsed.pack()
							+ "' must be in requires.packs of cakelua.json5, be running, and have the file " + parsed.file()));
				}
				chunkName = source.chunkName();
				bytes = source.bytes();
			}
		} catch (IOException e) {
			return varargsOf(Constants.NIL, valueOf("module '" + shown + "' could not be read"));
		}
		if (bytes == null) return varargsOf(Constants.NIL, valueOf("module '" + shown + "' not found (no file " + parsed.file() + ")"));
		if (bytes.length > limits.scriptFileMax()) {
			return varargsOf(Constants.NIL, valueOf("module '" + shown + "' is too big (the limit is " + limits.scriptFileMax() + " bytes)"));
		}
		try {
			return compile(s, bytes, chunkName);
		} catch (CompileException | LuaError e) {
			return varargsOf(Constants.NIL, valueOf("error loading module '" + shown + "':\n\t" + e.getMessage()));
		}
	}

	LuaThread newCoroutine(LuaState s, LuaFunction function) throws LuaError {
		int max = limits.maxCoroutines();
		if (coroutines.size() >= max) {
			coroutines.removeIf(ref -> {
				LuaThread t = ref.get();
				return t == null || t.getStatus() == LuaThread.Status.DEAD;
			});
		}
		if (coroutines.size() >= max) {
			throw new LuaError("too many coroutines (the limit is " + max + " alive at once)");
		}
		LuaThread thread = new LuaThread(s, function);
		coroutines.add(new WeakReference<>(thread));
		return thread;
	}

	boolean isTask(LuaThread thread) {
		return taskThreads.contains(thread);
	}

	void beforeWait(LuaThread current, long ticks) throws LuaError {
		if (current != runningTask) {
			throw new LuaError("wait only works directly in a task, not inside a coroutine the script made");
		}
		if (waitingTasks() >= limits.maxWaitingTasks()) {
			throw new LuaError("too many waiting tasks (the limit is " + limits.maxWaitingTasks() + ")");
		}
		pendingWait = ticks;
	}

	void printLine(String line) {
		long tick = engine.tickNumber();
		if (tick != logTick) {
			if (droppedLines > 0) addLog("(" + droppedLines + " more printed lines in one tick were left out)");
			logTick = tick;
			logLines = 0;
			droppedLines = 0;
		}
		if (++logLines > limits.logLinesPerTick()) {
			droppedLines++;
			return;
		}
		if (line.length() > limits.logLineMax()) line = line.substring(0, limits.logLineMax()) + "…";
		addLog(line);
	}

	private void addLog(String line) {
		if (log.size() >= MAX_LOG) log.removeFirst();
		log.addLast(line);
		engine.logSink().line(id, line);
	}

	// endregion

	// region Limits

	private LuaState newState() {
		LuaState s = LuaState.builder()
				.interruptHandler(this::onInterrupt)
				.errorReporter(this::onInternalError)
				.build();
		s.getMainThread().getDebugState().setHook(hook, false, false, false, limits.hookInterval());
		return s;
	}

	/** The debug hook: counts instructions and checks the clock every {@link Limits#hookInterval} instructions. */
	private final class BudgetHook implements DebugHook {
		@Override
		public void onCount(LuaState s, DebugState ds, DebugFrame frame) {
			if (!inCall || breach != null) return;
			instructions += limits.hookInterval();
			if (instructions > instructionLimit) {
				breach(Failure.Kind.CPU, "used more than " + instructionLimit + " instructions in one call");
			} else if (clock.nanoTime() - deadline >= 0) {
				breach(Failure.Kind.CPU, timeMessage());
			}
		}
	}

	private String timeMessage() {
		return "ran longer than " + callBudgetNanos / 1_000_000 + " ms in one call";
	}

	private InterruptAction onInterrupt() throws LuaError {
		if (breach == null) {
			if (inCall && clock.nanoTime() - deadline >= 0) {
				breach(Failure.Kind.CPU, timeMessage());
			} else {
				return InterruptAction.CONTINUE;
			}
		}
		if (!suspendTried) {
			suspendTried = true;
			return InterruptAction.SUSPEND;
		}
		// Inside a library function that can't suspend: leave it with an error, then suspend at the next check.
		suspendTried = false;
		LuaState s = state;
		if (s != null) s.interrupt();
		throw new LuaError("script pack stopped: " + breach.message(), 0);
	}

	private void onInternalError(Throwable error, Supplier<String> message) {
		if (!inCall || breach != null) return;
		if (error instanceof OutOfMemoryError) {
			breach(Failure.Kind.MEMORY, "the game ran out of memory while this script pack was running");
		} else if (error instanceof NonResumableException) {
			// A wait or yield inside a library callback (string.gsub's function, …): a script error, not ours.
			return;
		} else {
			breach(Failure.Kind.ERROR, "internal error: " + error);
		}
	}

	/** The string cap ({@link io.github.harrythecake.cakelua.shadow.cobalt.LengthLimit}) was hit on this thread. */
	static void onStringCap(long length) {
		ScriptPack pack = CURRENT.get();
		if (pack != null && pack.inCall && pack.breach == null) {
			pack.breach(Failure.Kind.MEMORY, "built a string longer than " + Limits.STRING_MAX + " bytes"
					+ (length >= 0 ? " (" + length + ")" : ""));
		}
	}

	/** Record a breach and make the Lua state stop at its next check. */
	private void breach(Failure.Kind kind, String message) {
		LuaState s = state;
		String traceback = "";
		LuaThread current = s == null ? null : s.getCurrentThread();
		if (current != null) {
			try {
				traceback = DebugHelpers.traceback(current, 0);
			} catch (RuntimeException e) {
				traceback = "";
			}
		}
		String[] where = where(traceback, "");
		breach = failure(kind, message, where[0], parseLine(where[1]), traceback, true);
		if (s != null) s.interrupt();
	}

	// endregion

	// region Failures

	/** A script error from a dead task. */
	private Failure scriptError(LuaError error) {
		LuaValue value = error.getValue();
		String message;
		if (value instanceof LuaString str) {
			message = SafeLibraries.utf8(str);
		} else if (value.isNumber()) {
			message = value.toString();
		} else if (value.isNil()) {
			message = "nil";
		} else {
			// Never call __tostring from host code: describe the value by its type only.
			message = "(error object is a " + value.typeName() + " value)";
		}
		String[] parts = splitTraceback(error.getMessage());
		String[] where = whereError(message, parts[1]);
		return scriptError(message, where[0], parseLine(where[1]), parts[1]);
	}

	private Failure scriptError(String message, @Nullable String file, int line, String stack) {
		long now = clock.nanoTime();
		errorTimes.addLast(now);
		while (!errorTimes.isEmpty() && now - errorTimes.peekFirst() > limits.errorWindowNanos()) errorTimes.removeFirst();
		boolean tooMany = errorTimes.size() >= limits.errorsToStop();
		boolean stop = starting || tooMany;
		Failure f = failure(Failure.Kind.ERROR, tooMany && !starting ? message + " (" + limits.errorsToStop() + " errors within "
				+ limits.errorWindowMillis() / 1000 + " s: the script pack was stopped)" : message, file, line, stack, stop);
		if (stop) {
			stopWith(f);
		} else {
			record(f);
		}
		return f;
	}

	private Failure internalFailure(String message) {
		return failure(Failure.Kind.ERROR, message, null, -1, "", true);
	}

	private Failure failure(Failure.Kind kind, String message, @Nullable String file, int line, String stack, boolean stopped) {
		// No script frame left to name (a tail call such as "return string.find(…)" replaced it): name the file of
		// the function the task started with, without a line.
		if (file == null && taskFile != null) return new Failure(id, kind, message, taskFile, -1, stack, stopped);
		return new Failure(id, kind, message, file, line, stack, stopped);
	}

	private static Failure withStopped(Failure f) {
		return f.stopped() ? f : new Failure(f.packId(), f.kind(), f.message(), f.file(), f.line(), f.stack(), true);
	}

	private static Failure located(Failure f, String stack, String message) {
		String[] where = whereError(message, stack);
		return new Failure(f.packId(), f.kind(), f.message(), where[0], parseLine(where[1]), stack, f.stopped());
	}

	/** A start-up failure that isn't a script error or a breach (those stop the pack themselves while starting). */
	private Outcome failStart(Failure f) {
		stopWith(withStopped(f));
		return Outcome.failed(stopReason);
	}

	void stopWith(Failure f) {
		dropState();
		status = Status.STOPPED;
		stopReason = f;
		record(f);
	}

	private void record(Failure f) {
		if (failures.size() >= MAX_FAILURES) failures.removeFirst();
		failures.addLast(f);
		engine.reportFailure(f);
	}

	/**
	 * Go on with this pack's memory count (the engine calls it between calls, never during one).
	 *
	 * @return Values looked at.
	 */
	int countMemory(long tick, int maxValues) {
		LuaState s = state;
		if (status != Status.RUNNING || s == null || inCall) return 0;
		if (!memory.walking()) {
			if (tick < nextMemoryTick) return 0;
			nextMemoryTick = tick + limits.memoryEveryTicks();
			List<LuaThread> roots = new ArrayList<>(taskThreads);
			for (WeakReference<LuaThread> ref : coroutines) {
				LuaThread t = ref.get();
				if (t != null) roots.add(t);
			}
			memory.begin(s, roots);
		}
		long result = memory.step(maxValues, limits.packMemoryMax());
		if (result > limits.packMemoryMax()) {
			stopWith(failure(Failure.Kind.MEMORY, "this script pack holds more than " + (limits.packMemoryMax() / (1024 * 1024))
					+ " MB of Lua data (counted about " + (result / (1024 * 1024)) + " MB), so it was stopped", null, -1, "", true));
		}
		return maxValues;
	}

	private void dropState() {
		memory.reset();
		state = null;
		due.clear();
		waiting.clear();
		taskThreads.clear();
		coroutines.clear();
		breach = null;
		inCall = false;
		runningTask = null;
	}

	/** Splits a filled-in LuaError message into its message and its "stack traceback:" part. */
	private static String[] splitTraceback(@Nullable String text) {
		if (text == null) return new String[]{"", ""};
		int i = text.indexOf("stack traceback:");
		if (i < 0) return new String[]{text, ""};
		return new String[]{text.substring(0, i).stripTrailing(), text.substring(i)};
	}

	/**
	 * Where it happened, from a traceback taken at that moment (level 0, so its first script frame is the place): the
	 * first frame in a script file (not {@code [C]}, not CakeLua's own {@code [cakelua]}); else a {@code file:line:}
	 * prefix of the message.
	 */
	private static String[] where(String traceback, String message) {
		String[] found = fromTraceback(traceback);
		return found != null ? found : fromMessage(message);
	}

	/**
	 * Where a Lua error happened: the {@code file:line:} prefix Lua put on the message (the place the script chose with
	 * {@code error(msg, level)}), else the first script frame of the error's traceback (which starts one level up).
	 */
	private static String[] whereError(String message, String traceback) {
		String[] found = fromMessageOrNull(message);
		if (found != null) return found;
		found = fromTraceback(traceback);
		return found != null ? found : new String[]{null, null};
	}

	private static String @Nullable [] fromTraceback(String traceback) {
		Matcher m = FRAME.matcher(traceback);
		while (m.find()) {
			String file = m.group(1);
			if (!file.equals("[C]") && !file.equals("[cakelua]")) return new String[]{file, m.group(2)};
		}
		return null;
	}

	private static String[] fromMessage(String message) {
		String[] found = fromMessageOrNull(message);
		return found != null ? found : new String[]{null, null};
	}

	private static String @Nullable [] fromMessageOrNull(String message) {
		Matcher p = MESSAGE_POSITION.matcher(message);
		if (p.find() && !p.group(1).equals("[cakelua]") && p.group(1).indexOf('\n') < 0) return new String[]{p.group(1), p.group(2)};
		return null;
	}

	private static int parseLine(@Nullable String line) {
		if (line == null) return -1;
		try {
			return Integer.parseInt(line);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	// endregion

	private static final class Task {
		final LuaThread thread;
		final long seq;
		final @Nullable String file;
		Varargs args;
		long wakeTick;

		Task(LuaThread thread, Varargs args, long seq, @Nullable String file) {
			this.thread = thread;
			this.args = args;
			this.seq = seq;
			this.file = file;
		}
	}

}
