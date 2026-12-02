package io.github.harrythecake.cakelua.sandbox;

/**
 * A monotonic clock in nanoseconds: budgets, the tick budget, the error window and {@code os.clock}. Tests pass a fake
 * one; the game uses {@link #SYSTEM}.
 */
@FunctionalInterface
public interface Clock {
	Clock SYSTEM = System::nanoTime;

	long nanoTime();
}
