package io.github.harrythecake.cakelua.sandbox;

/**
 * Where a script pack's {@code print} goes (M1: {@code logs/cakelua.log} and the error screen). Lines arrive already
 * cut to {@link Limits#logLineMax} and limited to {@link Limits#logLinesPerTick} per tick.
 */
@FunctionalInterface
public interface LogSink {
	LogSink NONE = (pack, line) -> {
	};

	void line(String packId, String line);
}
