package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.sandbox.PackFiles;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * A script pack in a folder: a folder in {@code <game>/cakelua/packs/}, or a folder inside a mod's jar (Fabric hands
 * those over as paths in the jar's file system). Read-only. Paths are checked with {@link PackPaths}; on the normal
 * file system no step of the path may be a link (so a pack can't point outside its folder), and every file is read
 * with a size cap.
 */
public final class PathPackFiles implements PackFiles {
	private final Path root;
	private final int maxBytes;
	private final boolean defaultFs;

	public PathPackFiles(Path root, int maxBytes) {
		this.root = root;
		this.maxBytes = maxBytes;
		this.defaultFs = root.getFileSystem() == FileSystems.getDefault();
	}

	public Path root() {
		return root;
	}

	@Override
	public byte @Nullable [] read(String path) throws IOException {
		if (!PackPaths.isSafe(path)) return null;
		Path p = root;
		for (String segment : path.split("/")) {
			p = p.resolve(segment);
			if (defaultFs && Files.isSymbolicLink(p)) return null;
		}
		if (!p.normalize().startsWith(root.normalize())) return null;
		if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) return null;
		// Windows junctions aren't symbolic links to Java: the real path must still be inside the real root.
		if (defaultFs && !p.toRealPath().startsWith(root.toRealPath())) return null;
		if (Files.size(p) > maxBytes) throw new IOException(path + " is bigger than " + maxBytes + " bytes");
		try (InputStream in = Files.newInputStream(p)) {
			byte[] bytes = in.readNBytes(maxBytes + 1);
			if (bytes.length > maxBytes) throw new IOException(path + " is bigger than " + maxBytes + " bytes");
			return bytes;
		}
	}
}
