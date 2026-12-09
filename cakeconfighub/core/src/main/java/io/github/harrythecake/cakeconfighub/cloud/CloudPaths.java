package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.CakeConfighub;
import io.github.harrythecake.cakeconfighub.shared.SharedDirs;

import java.io.IOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the cloud's own files are (ADR 0025; was CakeCloud's {@code CakePaths}). The profiles stay CakeConfighub's
 * (the shared folder in the Cake folder); the cloud reaches them only through {@link io.github.harrythecake.cakeconfighub.shared.Storage}.
 * <p>
 * <b>The cloud's files</b> ({@code client.json}: this PC's device token; {@code sync-state.json}) are per PC, so they
 * are <b>never</b> in a picked Cake folder: the player may move that one into a cloud-synced folder (OneDrive, Dropbox,
 * …), which would copy the token to every PC and to the folder's provider. They are in {@code cloud/} next to this
 * PC's {@code device.json5} ({@link SharedDirs#deviceRoot}): the system's default Cake folder ({@code %APPDATA%/.cake/cloud}),
 * or the {@code -Dcakeconfighub.sharedDir} folder in dev runs and self-tests; {@code -Dcakeconfighub.cloudDir} moves
 * them (tests). That is the same place the standalone CakeCloud mod used since 2026-12-08, so its sign-in carries over.
 * Before 2026-12-08 CakeCloud kept them in {@code <Cake folder>/cloud/}: {@link #migrateOldCloudFiles} moves them once.
 *
 * @param cakeRoot the Cake folder CakeConfighub resolved for this instance (property, picked, default)
 * @param cloudDir where the cloud's own files are
 */
public record CloudPaths(Path cakeRoot, Path cloudDir) {
	/** Moves the cloud's own files (tests). */
	public static final String PROPERTY = "cakeconfighub.cloudDir";

	/** Where the cloud's files were before 2026-12-08: inside the Cake folder, which may be a shared one. */
	public Path oldCloudDir() {
		return cakeRoot.resolve("cloud");
	}

	/** This game's paths: the instance's Cake folder and the cloud folder for it. */
	public static CloudPaths forGame(SharedDirs.Resolved cake) {
		return of(cake, System.getProperty(PROPERTY), SharedDirs.deviceRoot(cake));
	}

	/** Testable form of {@link #forGame}: {@code property} = {@code -Dcakeconfighub.cloudDir}, {@code deviceRoot} = {@link SharedDirs#deviceRoot}. */
	public static CloudPaths of(SharedDirs.Resolved cake, String property, Path deviceRoot) {
		Path cloud = property != null && !property.isBlank() ? Path.of(property.strip()) : deviceRoot.resolve("cloud");
		return new CloudPaths(cake.root().toAbsolutePath().normalize(), cloud.toAbsolutePath().normalize());
	}

	/**
	 * Once, at the first use of the cloud in a game: when {@code <Cake folder>/cloud/client.json} (where CakeCloud kept
	 * it before 2026-12-08) exists and {@link #cloudDir} has none, moves it there together with {@code sync-state.json},
	 * and logs it. Nothing when {@code -Dcakeconfighub.cloudDir} is set (tests), or when both are the same folder.
	 *
	 * @return true when files were moved
	 */
	public boolean migrateOldCloudFiles() {
		return migrateOldCloudFiles(System.getProperty(PROPERTY));
	}

	boolean migrateOldCloudFiles(String property) {
		if (property != null && !property.isBlank()) {
			return false;
		}
		Path from = oldCloudDir().toAbsolutePath().normalize();
		Path to = cloudDir.toAbsolutePath().normalize();
		if (from.equals(to) || !Files.isRegularFile(from.resolve(CloudConfig.FILE))) {
			return false;
		}
		if (Files.exists(to.resolve(CloudConfig.FILE))) {
			CakeConfighub.LOGGER.warn("CakeConfighub cloud: an old {} is still in {} (the Cake folder); the one in {} is used and the old one "
					+ "is no longer read. It holds a device token: delete it if that folder is shared.", CloudConfig.FILE, from, to);
			return false;
		}
		List<String> moved = new ArrayList<>();
		try {
			Files.createDirectories(to);
			// the sync state first: client.json is the "not moved yet" mark, so an interrupted move is finished next time
			for (String name : List.of(SyncState.FILE, CloudConfig.FILE)) {
				Path f = from.resolve(name);
				if (Files.isRegularFile(f) && !Files.exists(to.resolve(name))) {
					Files.move(f, to.resolve(name));
					moved.add(name);
				}
			}
		} catch (IOException e) {
			CakeConfighub.LOGGER.warn("CakeConfighub cloud: can't move the cloud's files from {} to {}: {}", from, to, e.toString());
			return !moved.isEmpty();
		}
		try {
			Files.deleteIfExists(from);  // only when empty
		} catch (DirectoryNotEmptyException e) {
			// other files: left alone
		} catch (IOException e) {
			CakeConfighub.LOGGER.debug("CakeConfighub cloud: can't remove {}: {}", from, e.toString());
		}
		CakeConfighub.LOGGER.info("CakeConfighub cloud: moved this PC's cloud files {} from the Cake folder ({}) to {}: the token is per PC "
				+ "and must not travel with a shared Cake folder", moved, from, to);
		return true;
	}
}
