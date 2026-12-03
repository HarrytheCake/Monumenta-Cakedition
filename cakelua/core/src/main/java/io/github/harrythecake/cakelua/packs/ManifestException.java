package io.github.harrythecake.cakelua.packs;

/** A manifest that can't be used: its file, line and what's wrong (for the pack's author). */
public final class ManifestException extends Exception {
	public final String file;
	public final int line;
	public final String problem;

	public ManifestException(String file, int line, String problem) {
		super(file + (line > 0 ? ":" + line : "") + ": " + problem);
		this.file = file;
		this.line = line;
		this.problem = problem;
	}
}
