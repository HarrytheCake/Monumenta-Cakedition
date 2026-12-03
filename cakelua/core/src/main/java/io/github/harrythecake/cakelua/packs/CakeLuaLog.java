package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.sandbox.Failure;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * {@code logs/cakelua.log} (Q21): what script packs print, their failures with file, line and stack, and the pack
 * loader's notes. Started fresh each game session; stops writing (with a note) after {@link #MAX_BYTES}, so a
 * printing loop can't fill the disk. Buffered; {@link #flush()} runs every second and after every failure.
 */
public final class CakeLuaLog implements AutoCloseable {
	public static final long MAX_BYTES = 8L * 1024 * 1024;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

	private final @Nullable BufferedWriter out;
	private long written;
	private boolean full;

	/** @param file {@code <game>/logs/cakelua.log}, or null for no file (tests). */
	public CakeLuaLog(@Nullable Path file) {
		BufferedWriter w = null;
		if (file != null) {
			try {
				Files.createDirectories(file.getParent());
				w = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
			} catch (IOException e) {
				w = null;
			}
		}
		out = w;
	}

	/** A line from a script pack ({@code print}) or about it. */
	public synchronized void line(String pack, String text) {
		write("[" + LocalTime.now().format(TIME) + "] [" + pack + "] " + text);
	}

	/** A loader note (not from any one pack). */
	public synchronized void note(String text) {
		write("[" + LocalTime.now().format(TIME) + "] " + text);
	}

	public synchronized void failure(Failure f) {
		StringBuilder sb = new StringBuilder();
		sb.append('[').append(LocalTime.now().format(TIME)).append("] [").append(f.packId()).append("] ")
				.append(f.kind()).append(f.stopped() ? " (stopped)" : "").append(" at ").append(f.where()).append(": ").append(f.message());
		if (!f.stack().isEmpty()) sb.append('\n').append(f.stack().strip());
		write(sb.toString());
		flush();
	}

	private void write(String text) {
		if (out == null || full) return;
		try {
			String line = text.replace("\r", "") + System.lineSeparator();
			written += line.length();
			if (written > MAX_BYTES) {
				full = true;
				out.write("(cakelua.log is full: nothing more is written this session)" + System.lineSeparator());
				out.flush();
				return;
			}
			out.write(line);
		} catch (IOException e) {
			full = true;
		}
	}

	public synchronized void flush() {
		if (out == null) return;
		try {
			out.flush();
		} catch (IOException e) {
			full = true;
		}
	}

	@Override
	public synchronized void close() {
		if (out == null) return;
		try {
			out.close();
		} catch (IOException ignored) {
			// nothing more to do
		}
	}
}
