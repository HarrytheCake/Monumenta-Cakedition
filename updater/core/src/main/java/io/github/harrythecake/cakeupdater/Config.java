package io.github.harrythecake.cakeupdater;

import com.google.gson.Gson;
import io.github.harrythecake.cakeupdater.platform.Services;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * config/cakeupdater/config.json5. Created with the defaults below on first launch;
 * modpack creators ship their own copy to point the mod at their pack.
 */
final class Config {
	String chatPrefix = "Cakedition";
	Packwiz packwiz = new Packwiz();
	List<ResourcePack> resourcePacks = new ArrayList<>(List.of(new ResourcePack()));
	BackupSettings backups = new BackupSettings();
	MemorySettings memory = new MemorySettings();
	MusicPackSettings musicPack = new MusicPackSettings();

	static final class Packwiz {
		static final String CAKEDITION_PACK_URL = "https://raw.githubusercontent.com/HarrytheCake/Monumenta-Cakedition/packwiz/pack/pack.toml";
		static final String CAKEDITION_GITLAB_URL = "https://gitlab.com/HarrytheCake/Monumenta-Cakedition/-/raw/packwiz/pack/pack.toml";
		static final String CAKEDITION_MODRINTH = "Yx4XUCFJ";

		boolean enabled = true;
		String packUrl = CAKEDITION_PACK_URL;
		/** Modrinth project whose newest version is the update (its .mrpack, with the packwiz pack inside). null: Cakedition's
		 * when packUrl is Cakedition's (config files from before 1.6.0 don't have this key), else none. "": none. */
		String modrinthProject;
		/** pack.toml addresses tried after packUrl. null: Cakedition's GitLab copy when packUrl is Cakedition's, else none. */
		List<String> fallbackUrls;
		/**
		 * GitHub's place among the pack addresses: "first" (as listed), "last" (every other address first: GitLab before
		 * GitHub), "never" (no GitHub address at all; the .mrpack's large files come from the GitLab copy too). Modrinth
		 * stays first either way. Mod jars a pack links from GitHub releases still come from there.
		 */
		String github = GITHUB_FIRST;

		static final String GITHUB_FIRST = "first";
		static final String GITHUB_LAST = "last";
		static final String GITHUB_NEVER = "never";

		/** The github setting, "first" for anything unknown. */
		String githubMode() {
			return GITHUB_LAST.equals(github) || GITHUB_NEVER.equals(github) ? github : GITHUB_FIRST;
		}

		boolean cakedition() {
			return CAKEDITION_PACK_URL.equals(packUrl);
		}

		String modrinth() {
			String project = modrinthProject != null ? modrinthProject : cakedition() ? CAKEDITION_MODRINTH : "";
			return project.trim();
		}

		/** packUrl, then the fallbacks, without blanks or repeats, with GitHub's addresses where {@link #github} puts them. */
		List<String> packUrls() {
			List<String> urls = new ArrayList<>();
			List<String> fallbacks = fallbackUrls != null ? fallbackUrls : cakedition() ? List.of(CAKEDITION_GITLAB_URL) : List.of();
			for (String url : java.util.stream.Stream.concat(java.util.stream.Stream.of(packUrl), fallbacks.stream()).toList()) {
				if (url != null && !url.isBlank() && !urls.contains(url.trim())) {
					urls.add(url.trim());
				}
			}
			return MrpackPack.orderByGitHub(urls, githubMode());
		}
	}

	static final class ResourcePack {
		boolean enabled = true;
		String modrinthProject = "Yj53Rs56";
		List<String> gameVersions = new ArrayList<>();
		List<String> versionTypes = new ArrayList<>(List.of("release"));
	}

	/** A resource pack from a plain web address (1.9.0): Monumenta's music pack. See {@link MusicPack}. */
	static final class MusicPackSettings {
		/** The join offer while it's missing, and the update check while it's on. */
		boolean enabled = true;
		/** null: Monumenta's music pack while the packwiz pack is Cakedition's, else none. "": none. */
		String url;
		/** Its name in resourcepacks/ (a plain .zip name). */
		String fileName = "MonumentaMusicPack.zip";
		/** A zip whose pack.mcmeta description has this text counts as the music pack too (a copy got elsewhere). */
		String match = "Monumenta Music Pack";
		/** Its name in chat. */
		String title = "Monumenta Music Pack";
	}

	/** The music pack's address, or "" when there is none (see {@link MusicPackSettings#url}). */
	String musicUrl() {
		if (musicPack.url != null) {
			return musicPack.url.trim();
		}
		return packwiz.cakedition() ? MusicPack.MONUMENTA_URL : "";
	}

	/** Its file name in resourcepacks/, or null when it isn't a plain zip name. */
	String musicFileName() {
		return MusicPack.safeFileName(musicPack.fileName);
	}

	static final class BackupSettings {
		boolean enabled = true;
		int keep = 5;
		/** An "auto" backup every so many minutes of play (in a world, not paused); 0 = off. */
		int autoMinutes = 30;
		int keepAuto = 6;
	}

	static final class MemorySettings {
		boolean enabled = true;
		int minGb = 3;
		int maxGb = 12;
		String guideUrl = "https://github.com/HarrytheCake/Monumenta-Cakedition/wiki/Install-Guide#before-you-start";
	}

	private static final String TEMPLATE = """
			// Cakedition Updater settings.
			// Modpack creators: ship your own copy of this file in your pack at config/cakeupdater/config.json5.
			// Comments are allowed; trailing commas are not.
			{
			  // Name used in chat ("[Cakedition] ...") and in the updater window title.
			  "chatPrefix": "Cakedition",

			  // Modpack updates through packwiz-installer.
			  "packwiz": {
			    "enabled": true,
			    // Modrinth project whose newest version is the update: its .mrpack must carry the packwiz pack in
			    // config/cakeupdater/packwiz/ (Cakedition's tools/mrpack.py adds it). Tried first; "" = don't use Modrinth.
			    "modrinthProject": "Yx4XUCFJ",
			    // Public URL of your pack.toml (on GitHub: the raw.githubusercontent.com link), used when Modrinth fails.
			    // On Windows these and chatPrefix must not contain & ^ | < > % (they pass through cmd).
			    "packUrl": "https://raw.githubusercontent.com/HarrytheCake/Monumenta-Cakedition/packwiz/pack/pack.toml",
			    // Copies of the same pack.toml, tried in order when packUrl fails.
			    "fallbackUrls": ["https://gitlab.com/HarrytheCake/Monumenta-Cakedition/-/raw/packwiz/pack/pack.toml"],
			    // GitHub's place among these addresses: "first" (as listed), "last" (GitLab and the others first),
			    // "never" (no GitHub at all; the large files of a Modrinth update come from the GitLab copy too).
			    // Modrinth stays first. Mods the pack downloads from GitHub releases still come from GitHub.
			    "github": "first"
			  },

			  // Resource packs to keep up to date from Modrinth. Only packs the player has turned on are checked.
			  // Use [] to turn resource pack updates off.
			  "resourcePacks": [
			    {
			      "enabled": true,
			      // Modrinth project ID or slug (the last part of the project's URL), e.g. "monumenta-mmo-resource-pack".
			      "modrinthProject": "Yj53Rs56",
			      // Minecraft versions the update must support. [] = the version the game is running.
			      "gameVersions": [],
			      // Release channels to accept: "release", "beta", "alpha".
			      "versionTypes": ["release"]
			    }
			  ],

			  // Monumenta's official music pack (the server's soundtrack), downloaded from Monumenta's own site when you
			  // choose to: a join message offers it while it's missing (until [Don't show again]), and a newer version is
			  // offered while it's on. /cakeupdater music gets it or updates it at any time.
			  "musicPack": {
			    "enabled": true,
			    // Where it's downloaded from. Leave it out for Monumenta's (Cakedition only); "" = none.
			    "url": "https://files.playmonumenta.com/resource-packs/MonumentaMusicPack.zip",
			    // Its file name in resourcepacks/.
			    "fileName": "MonumentaMusicPack.zip",
			    // A zip whose pack description contains this counts as the music pack too (a copy you got elsewhere).
			    "match": "Monumenta Music Pack",
			    "title": "Monumenta Music Pack"
			  },

			  // Every game close saves the server list and configs, and the save from before a modpack update is kept
			  // in cakeseries/cakeupdater-backups/. Restore it from Mod Menu, /cakeupdater backups or the chat message after an update.
			  "backups": {
			    "enabled": true,
			    // How many backups to keep (the oldest are deleted).
			    "keep": 5,
			    // Also a backup every this many minutes of play (configs, options.txt, server list and your waypoint
			    // lists; not maps). Skipped when nothing changed. 0 = off.
			    "autoMinutes": 30,
			    // How many of those to keep (counted apart from the backups before updates).
			    "keepAuto": 6
			  },

			  // A chat warning when Minecraft's maximum memory (set in the launcher) is outside this range.
			  // It shows once, and again only after the setting changes. 0 = no limit on that side.
			  "memory": {
			    "enabled": true,
			    "minGb": 3,
			    "maxGb": 12,
			    // Page explaining how to change it, linked from the warning ("" = no link).
			    "guideUrl": "https://github.com/HarrytheCake/Monumenta-Cakedition/wiki/Install-Guide#before-you-start"
			  }
			}
			""";

	static Config load() {
		Path file = Services.PLATFORM.configDir().resolve(CakeUpdaterMod.MOD_ID).resolve("config.json5");
		try {
			if (!Files.exists(file)) {
				Files.createDirectories(file.getParent());
				Files.writeString(file, TEMPLATE, StandardCharsets.UTF_8);
			}
			// Gson reads leniently, which allows the // comments.
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Config config = new Gson().fromJson(reader, Config.class);
				if (config == null) {
					return new Config();
				}
				if (config.packwiz == null) {
					config.packwiz = new Packwiz();
				}
				if (config.backups == null) {
					config.backups = new BackupSettings();
				}
				if (config.memory == null) {
					config.memory = new MemorySettings();
				}
				if (config.musicPack == null) {
					config.musicPack = new MusicPackSettings();
				}
				if (config.resourcePacks == null) {
					config.resourcePacks = new ArrayList<>();
				}
				config.resourcePacks.removeIf(pack -> pack == null || pack.modrinthProject == null);
				return config;
			}
		} catch (Exception e) {
			CakeUpdaterMod.LOGGER.error("Could not read {}, using defaults: {}", file, e.toString());
			return new Config();
		}
	}
}
