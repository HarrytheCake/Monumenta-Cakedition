package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.LengthLimit;
import org.jetbrains.annotations.Nullable;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Runs every script pack: one {@link ScriptPack} (one Lua state) each, all on the thread that calls {@link #tick()}
 * (the game's client thread). Owns the shared parts: the limits, the clock, the budget watchdog thread, the heap
 * watchdog and the per-tick budget.
 * <p>
 * <b>Tick budget.</b> {@link #tick()} runs due tasks of all packs until {@link Limits#tickBudgetMicros} has passed;
 * what's left waits for the next tick, and the next tick starts with the next pack, so a busy pack can't starve the
 * others. Running past the tick budget never stops a pack (only one call's own budget does): that would punish
 * whichever pack happened to run last.
 */
public final class ScriptEngine implements AutoCloseable {
	static {
		// The string cap lives in our Cobalt copy, which only this mod uses (it's relocated): one listener for all.
		LengthLimit.setListener(ScriptPack::onStringCap);
	}

	private final Limits limits;
	private final Clock clock;
	private final HeapWatchdog heapWatchdog;
	private final Interrupter interrupter;
	private final LogSink logSink;
	private final ExportResolver exportResolver;
	private final Consumer<Failure> failureListener;
	private final List<LibraryInstaller> installers;
	private final SafeLibraries.OsClocks osClocks;
	private final Map<String, ScriptPack> packs = new LinkedHashMap<>();
	private long tick;
	private long rotation;

	private ScriptEngine(Builder b) {
		limits = b.limits;
		clock = b.clock;
		heapWatchdog = new HeapWatchdog(b.memory != null ? b.memory : JvmMemorySource.shared(), limits);
		logSink = b.logSink;
		exportResolver = b.exportResolver;
		failureListener = b.failureListener;
		installers = List.copyOf(b.installers);
		osClocks = new SafeLibraries.OsClocks(b.epochSeconds, b.zone, clock, clock.nanoTime());
		interrupter = new Interrupter(clock);
	}

	public static Builder builder() {
		return new Builder();
	}

	/** The globals every script pack starts with before any {@link LibraryInstaller} (for the API reference). */
	public static List<String> baseGlobals() {
		return SafeLibraries.GLOBALS;
	}

	/** Add a script pack (not started: call {@link ScriptPack#start()}). Ids are unique. */
	public ScriptPack add(String id, PackFiles files) {
		if (!ModulePath.isPackId(id)) throw new IllegalArgumentException("bad script pack id: " + id);
		if (packs.containsKey(id)) throw new IllegalArgumentException("script pack already added: " + id);
		ScriptPack pack = new ScriptPack(this, id, files);
		packs.put(id, pack);
		return pack;
	}

	/** Stop and forget a script pack. */
	public boolean remove(String id) {
		ScriptPack pack = packs.remove(id);
		if (pack == null) return false;
		pack.stop();
		return true;
	}

	public @Nullable ScriptPack pack(String id) {
		return packs.get(id);
	}

	public Collection<ScriptPack> packs() {
		return Collections.unmodifiableCollection(packs.values());
	}

	/**
	 * One game tick: the heap watchdog, then due tasks of every running pack within the tick budget.
	 */
	public void tick() {
		tick++;
		if (heapWatchdog.check()) {
			stopAll(Failure.Kind.WATCHDOG, "the game's memory stayed above " + Math.round(limits.heapThreshold() * 100)
					+ " % after garbage collection, so every script pack was stopped");
			heapWatchdog.reset();
			return;
		}

		List<ScriptPack> running = new ArrayList<>();
		for (ScriptPack pack : packs.values()) {
			if (pack.status() == ScriptPack.Status.RUNNING) running.add(pack);
		}
		if (running.isEmpty()) return;

		long end = clock.nanoTime() + limits.tickBudgetNanos();
		int n = running.size();
		int first = (int) Math.floorMod(rotation, (long) n);
		int reached = 0;
		for (int i = 0; i < n; i++) {
			if (clock.nanoTime() - end >= 0) break;
			reached++;
			running.get((first + i) % n).runDue(tick, end);
		}
		// Next tick: start with the first pack this one didn't reach, else with the next pack.
		rotation = first + (reached < n ? reached : 1);

		// The per-pack memory count: a share of the values to look at, one pack after another.
		int values = limits.memoryStepValues();
		for (int i = 0; i < n && values > 0; i++) {
			values -= running.get((first + i) % n).countMemory(tick, values);
		}
	}

	/** Stop every running pack with the same failure (the heap watchdog). */
	public void stopAll(Failure.Kind kind, String message) {
		for (ScriptPack pack : packs.values()) {
			if (pack.status() != ScriptPack.Status.RUNNING) continue;
			pack.stopWith(new Failure(pack.id(), kind, message, null, -1, "", true));
		}
	}

	/** The number of the last {@link #tick()} (0 before the first). */
	public long tickNumber() {
		return tick;
	}

	public Limits limits() {
		return limits;
	}

	public Clock clock() {
		return clock;
	}

	/** The heap watchdog's latest reading (0–1, or -1), for the pack list. */
	public double heapShare() {
		return heapWatchdog.lastShare();
	}

	Interrupter interrupter() {
		return interrupter;
	}

	LogSink logSink() {
		return logSink;
	}

	ExportResolver exportResolver() {
		return exportResolver;
	}

	List<LibraryInstaller> installers() {
		return installers;
	}

	SafeLibraries.OsClocks osClocks() {
		return osClocks;
	}

	void reportFailure(Failure failure) {
		try {
			failureListener.accept(failure);
		} catch (RuntimeException ignored) {
			// A broken listener must not break the engine.
		}
	}

	/** Stop every pack and the budget watchdog thread. */
	@Override
	public void close() {
		for (ScriptPack pack : packs.values()) pack.stop();
		interrupter.close();
	}

	public static final class Builder {
		private Limits limits = Limits.DEFAULT;
		private Clock clock = Clock.SYSTEM;
		private @Nullable MemorySource memory;
		private LongSupplier epochSeconds = () -> System.currentTimeMillis() / 1000;
		private ZoneId zone = ZoneId.systemDefault();
		private LogSink logSink = LogSink.NONE;
		private ExportResolver exportResolver = ExportResolver.NONE;
		private Consumer<Failure> failureListener = f -> {
		};
		private final List<LibraryInstaller> installers = new ArrayList<>();

		private Builder() {
		}

		public Builder limits(Limits v) { limits = Objects.requireNonNull(v); return this; }

		public Builder clock(Clock v) { clock = Objects.requireNonNull(v); return this; }

		/** Default: {@link JvmMemorySource#shared()}. */
		public Builder memory(MemorySource v) { memory = Objects.requireNonNull(v); return this; }

		/** The wall clock behind {@code os.time()} and {@code os.date()}, in seconds since 1970. */
		public Builder epochSeconds(LongSupplier v) { epochSeconds = Objects.requireNonNull(v); return this; }

		public Builder zone(ZoneId v) { zone = Objects.requireNonNull(v); return this; }

		public Builder logSink(LogSink v) { logSink = Objects.requireNonNull(v); return this; }

		public Builder exportResolver(ExportResolver v) { exportResolver = Objects.requireNonNull(v); return this; }

		public Builder failureListener(Consumer<Failure> v) { failureListener = Objects.requireNonNull(v); return this; }

		public Builder install(LibraryInstaller v) { installers.add(Objects.requireNonNull(v)); return this; }

		public ScriptEngine build() {
			return new ScriptEngine(this);
		}
	}
}
