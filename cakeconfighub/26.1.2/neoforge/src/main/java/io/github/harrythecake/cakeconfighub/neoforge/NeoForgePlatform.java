package io.github.harrythecake.cakeconfighub.neoforge;

import io.github.harrythecake.cakeconfighub.platform.Platform;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * NeoForge 26.1. Mod jars are read through FML's {@code JarContents} roots (a jar file is opened as a zip file system,
 * kept open; a folder in a dev run is used as is). The start run (Options constructor) may come before {@link ModList}
 * exists: then the mods are read from FML's {@link LoadingModList}.
 */
public final class NeoForgePlatform implements Platform {
	private static final Map<Path, FileSystem> JARS = new HashMap<>();

	@Override
	public String loader() {
		return "neoforge";
	}

	@Override
	public Path configDir() {
		return FMLPaths.CONFIGDIR.get();
	}

	@Override
	public Path gameDir() {
		return FMLPaths.GAMEDIR.get();
	}

	@Override
	public boolean isModLoaded(String modId) {
		if (ModList.get() != null) {
			return ModList.get().isLoaded(modId);
		}
		return early().map(l -> l.getModFileById(modId) != null).orElse(false);
	}

	@Override
	public List<ModAssetFolder> modAssetFolders(String sub) {
		List<ModAssetFolder> out = new ArrayList<>();
		List<IModFileInfo> files = ModList.get() != null ? ModList.get().getModFiles()
				: early().<List<IModFileInfo>>map(l -> new ArrayList<>(l.getModFiles())).orElse(List.of());
		for (IModFileInfo file : files) {
			for (IModInfo mod : file.getMods()) {
				String id = mod.getModId();
				for (Path root : file.getFile().getContents().getContentRoots()) {
					Path base = Files.isDirectory(root) ? root : jarRoot(root);
					if (base == null) {
						continue;
					}
					Path p = base.resolve("assets").resolve(id).resolve(sub);
					if (Files.isDirectory(p)) {
						out.add(new ModAssetFolder(id, p));
						break;
					}
				}
			}
		}
		out.sort(Comparator.comparing(ModAssetFolder::modId));
		return out;
	}

	private static synchronized Path jarRoot(Path jar) {
		FileSystem fs = JARS.get(jar);
		if (fs == null) {
			try {
				fs = FileSystems.newFileSystem(jar);
			} catch (IOException | RuntimeException e) {
				return null;
			}
			JARS.put(jar, fs);
		}
		return fs.getPath("/");
	}

	@Override
	public String modVersion(String modId) {
		if (ModList.get() != null) {
			return ModList.get().getModContainerById(modId).map(c -> c.getModInfo().getVersion().toString()).orElse(null);
		}
		return info(modId).map(m -> m.getVersion().toString()).orElse(null);
	}

	@Override
	public String modMetadata(String modId, String key) {
		if (ModList.get() != null) {
			return ModList.get().getModContainerById(modId).map(c -> c.getModInfo().getModProperties().get(key))
					.map(Object::toString).orElse(null);
		}
		return info(modId).map(m -> m.getModProperties().get(key)).map(Object::toString).orElse(null);
	}

	private static Optional<LoadingModList> early() {
		FMLLoader loader = FMLLoader.getCurrentOrNull();
		return Optional.ofNullable(loader == null ? null : loader.getLoadingModList());
	}

	private static Optional<IModInfo> info(String modId) {
		return early().map(l -> l.getModFileById(modId)).flatMap(f -> f.getMods().stream()
				.filter(m -> m.getModId().equals(modId)).findFirst().map(m -> (IModInfo) m));
	}
}
