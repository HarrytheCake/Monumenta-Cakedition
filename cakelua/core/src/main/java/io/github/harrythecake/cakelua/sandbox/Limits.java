package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.LengthLimit;

/**
 * Every limit a script pack runs under (ADR 0016: "limits nobody can raise"). {@link #DEFAULT} is what the game uses;
 * tests build smaller ones with {@link #builder()}.
 * <p>
 * The string cap is not here: it lives in our patched Cobalt ({@link LengthLimit}, {@link #STRING_MAX} bytes) and is
 * the same for every script pack.
 *
 * @param callInstructions  Lua instructions one call may run (a handler, one resume of a waiting task).
 * @param callMillis        Wall-clock time one call may take, including time spent inside library functions.
 * @param loadInstructions  Lua instructions for starting a script pack (running {@code scripts/main.lua}).
 * @param loadMillis        Wall-clock time for starting a script pack.
 * @param tickBudgetMicros  Time all script packs together get per game tick; work left over waits for the next tick.
 * @param hookInterval      Instructions between two budget checks.
 * @param maxCoroutines     Coroutines a script pack may have alive at once ({@code coroutine.create} / {@code wrap}).
 * @param maxWaitingTasks   Tasks a script pack may have waiting ({@code wait}, {@code waitUntil}) at once.
 * @param unpackMax         Values one {@code table.unpack} may return.
 * @param sortMax           Elements one {@code table.sort} may sort.
 * @param moveMax           Elements one {@code table.move}, {@code table.insert} or {@code table.remove} may shift.
 * @param concatMax         Elements one {@code table.concat} may join.
 * @param patternComplexity Captures and quantifiers one string pattern may have (C Lua's matchdepth, 200).
 * @param scriptFileMax     Bytes of one script file (and of one {@code load} chunk).
 * @param heapThreshold     Share of the heap in use after GC above which the heap watchdog stops every script pack.
 * @param heapSamples       Readings (each after a different GC) over the threshold in a row before it trips.
 * @param errorsToStop      Script errors within {@link #errorWindowMillis} that stop a script pack.
 * @param errorWindowMillis The window for {@link #errorsToStop}.
 * @param logLinesPerTick   Lines a script pack may print per tick; the rest are counted, not kept.
 * @param logLineMax        Characters of one printed line; longer lines are cut.
 * @param packMemoryMax     Estimated bytes one script pack's Lua values may hold (the per-pack memory count); over it,
 *                          only that pack stops.
 * @param memoryEveryTicks  Ticks between the starts of two memory counts of one pack.
 * @param memoryStepValues  Lua values the memory count looks at per tick (for all packs together).
 */
public record Limits(
		long callInstructions,
		long callMillis,
		long loadInstructions,
		long loadMillis,
		long tickBudgetMicros,
		int hookInterval,
		int maxCoroutines,
		int maxWaitingTasks,
		int unpackMax,
		int sortMax,
		int moveMax,
		int concatMax,
		int patternComplexity,
		int scriptFileMax,
		double heapThreshold,
		int heapSamples,
		int errorsToStop,
		long errorWindowMillis,
		int logLinesPerTick,
		int logLineMax,
		long packMemoryMax,
		int memoryEveryTicks,
		int memoryStepValues
) {
	/** The longest string a script may build, in bytes (1 MiB). */
	public static final int STRING_MAX = LengthLimit.DEFAULT_MAX;

	public static final Limits DEFAULT = builder().build();

	public Limits {
		if (callInstructions < 1 || loadInstructions < 1) throw new IllegalArgumentException("instruction budgets must be positive");
		if (callMillis < 1 || loadMillis < 1) throw new IllegalArgumentException("time budgets must be positive");
		if (tickBudgetMicros < 1) throw new IllegalArgumentException("tick budget must be positive");
		if (hookInterval < 1) throw new IllegalArgumentException("hook interval must be positive");
		if (heapThreshold <= 0 || heapThreshold > 1) throw new IllegalArgumentException("heap threshold must be in (0, 1]");
		if (heapSamples < 1 || errorsToStop < 1) throw new IllegalArgumentException("counts must be positive");
		if (packMemoryMax < 1 || memoryEveryTicks < 1 || memoryStepValues < 1) throw new IllegalArgumentException("memory count settings must be positive");
	}

	public long callNanos() {
		return callMillis * 1_000_000L;
	}

	public long loadNanos() {
		return loadMillis * 1_000_000L;
	}

	public long tickBudgetNanos() {
		return tickBudgetMicros * 1_000L;
	}

	public long errorWindowNanos() {
		return errorWindowMillis * 1_000_000L;
	}

	public static Builder builder() {
		return new Builder();
	}

	public Builder toBuilder() {
		Builder b = new Builder();
		b.callInstructions = callInstructions;
		b.callMillis = callMillis;
		b.loadInstructions = loadInstructions;
		b.loadMillis = loadMillis;
		b.tickBudgetMicros = tickBudgetMicros;
		b.hookInterval = hookInterval;
		b.maxCoroutines = maxCoroutines;
		b.maxWaitingTasks = maxWaitingTasks;
		b.unpackMax = unpackMax;
		b.sortMax = sortMax;
		b.moveMax = moveMax;
		b.concatMax = concatMax;
		b.patternComplexity = patternComplexity;
		b.scriptFileMax = scriptFileMax;
		b.heapThreshold = heapThreshold;
		b.heapSamples = heapSamples;
		b.errorsToStop = errorsToStop;
		b.errorWindowMillis = errorWindowMillis;
		b.logLinesPerTick = logLinesPerTick;
		b.logLineMax = logLineMax;
		b.packMemoryMax = packMemoryMax;
		b.memoryEveryTicks = memoryEveryTicks;
		b.memoryStepValues = memoryStepValues;
		return b;
	}

	public static final class Builder {
		private long callInstructions = 1_000_000;
		private long callMillis = 50;
		private long loadInstructions = 10_000_000;
		private long loadMillis = 500;
		private long tickBudgetMicros = 2_000;
		private int hookInterval = 128;
		private int maxCoroutines = 1_000;
		private int maxWaitingTasks = 1_000;
		private int unpackMax = 100_000;
		private int sortMax = 100_000;
		private int moveMax = 1_000_000;
		private int concatMax = 1_000_000;
		private int patternComplexity = 200;
		private int scriptFileMax = STRING_MAX;
		private double heapThreshold = 0.90;
		private int heapSamples = 2;
		private int errorsToStop = 5;
		private long errorWindowMillis = 10_000;
		private int logLinesPerTick = 200;
		private int logLineMax = 4_096;
		private long packMemoryMax = 64L * 1024 * 1024;
		private int memoryEveryTicks = 40;
		private int memoryStepValues = 20_000;

		private Builder() {
		}

		public Builder callInstructions(long v) { callInstructions = v; return this; }

		public Builder callMillis(long v) { callMillis = v; return this; }

		public Builder loadInstructions(long v) { loadInstructions = v; return this; }

		public Builder loadMillis(long v) { loadMillis = v; return this; }

		public Builder tickBudgetMicros(long v) { tickBudgetMicros = v; return this; }

		public Builder hookInterval(int v) { hookInterval = v; return this; }

		public Builder maxCoroutines(int v) { maxCoroutines = v; return this; }

		public Builder maxWaitingTasks(int v) { maxWaitingTasks = v; return this; }

		public Builder unpackMax(int v) { unpackMax = v; return this; }

		public Builder sortMax(int v) { sortMax = v; return this; }

		public Builder moveMax(int v) { moveMax = v; return this; }

		public Builder concatMax(int v) { concatMax = v; return this; }

		public Builder patternComplexity(int v) { patternComplexity = v; return this; }

		public Builder scriptFileMax(int v) { scriptFileMax = v; return this; }

		public Builder heapThreshold(double v) { heapThreshold = v; return this; }

		public Builder heapSamples(int v) { heapSamples = v; return this; }

		public Builder errorsToStop(int v) { errorsToStop = v; return this; }

		public Builder errorWindowMillis(long v) { errorWindowMillis = v; return this; }

		public Builder logLinesPerTick(int v) { logLinesPerTick = v; return this; }

		public Builder logLineMax(int v) { logLineMax = v; return this; }

		public Builder packMemoryMax(long v) { packMemoryMax = v; return this; }

		public Builder memoryEveryTicks(int v) { memoryEveryTicks = v; return this; }

		public Builder memoryStepValues(int v) { memoryStepValues = v; return this; }

		public Limits build() {
			return new Limits(callInstructions, callMillis, loadInstructions, loadMillis, tickBudgetMicros, hookInterval,
					maxCoroutines, maxWaitingTasks, unpackMax, sortMax, moveMax, concatMax, patternComplexity, scriptFileMax,
					heapThreshold, heapSamples, errorsToStop, errorWindowMillis, logLinesPerTick, logLineMax,
					packMemoryMax, memoryEveryTicks, memoryStepValues);
		}
	}
}
