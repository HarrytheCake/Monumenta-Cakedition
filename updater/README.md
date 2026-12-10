# Cakedition Updater

A client-side Fabric mod for Minecraft **1.20.4** that keeps a [packwiz](https://packwiz.infra.link/) modpack and its Modrinth resource packs up to date, from inside the game.

It was made for the [Monumenta Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition) modpack, and any packwiz pack can use it through its config file.

## What it does

**Modpack updates.** Each time you join a world or server, it checks whether the published pack has changed. If it has, a chat message offers two buttons:

- **Update when I close the game myself**: play on, and the update runs after you quit.
- **Update now (closes the game)**: disconnects cleanly, quits, and updates.

After the game exits, a terminal window runs packwiz-installer and tells you when you can start Minecraft again. The mod never restarts the game for you.

**Resource pack updates.** If a newer Modrinth version of an enabled resource pack exists (MonumentaRP by default), a separate chat message offers to update it. One click downloads it, checks its hash, puts it in the same place in your pack list and reloads resources. No restart needed.

**Backups.** Before every modpack update your server list and configs are saved, whether the update came from this mod, Prism's packwiz pre-launch command or your launcher updating a `.mrpack`. After the update a chat message offers **[Restore server list]** and **[Restore configs]**, and the Mod Menu settings button (or `/cakeupdater backups`) lists every backup. Configs are restored as the game closes, after every mod has saved its own files; the files a restore replaces are saved first. Backups live in `cakeseries/cakeupdater-backups/` (`cakeupdater-backups/` before 1.9.1; moved once) in the game folder.

**Default files.** Files in `config/cakeupdater/defaults/` are copied into the game folder when they don't exist yet, like YOSBR does for configs. Ship `servers.dat` this way in a `.mrpack`, and a launcher update will never replace a player's server list.

**Updating a `.mrpack` install.** packwiz-installer only manages files it installed itself, so on a `.mrpack` install's first update it would leave renamed jars next to their new versions (two copies of a mod, and the game won't start) and reset optional mods to the pack's defaults. Ship `config/cakeupdater/adoption.json` in the `.mrpack`: every file it installs, in `packwiz.json`'s form (the Cakedition pack's `tools/mrpack.py` writes it). Before that first update the mod writes `packwiz.json` from it, with each optional mod on exactly when its file is there, so mods update in place, removed mods go, the player's choices stay and files the pack didn't ship are never touched.

Chat text and the updater window are in English, Simplified Chinese and Traditional Chinese.

## Requirements

- Minecraft 1.20.4, 1.21.1 or 26.1.2, on Fabric (Loader 0.15+, with [Fabric API](https://modrinth.com/mod/fabric-api)) or NeoForge. The Monumenta Cakedition pack itself is Fabric 1.20.4; on any other game the mod doesn't check Cakedition's pack (its other features work).
- Optional on Fabric: [Mod Menu](https://modrinth.com/mod/modmenu) for the backups screen (`/cakeupdater backups` works without it; on NeoForge: Mods → Config)
- For modpack updates: an install made with packwiz-installer (it reads `packwiz.json`), or a `.mrpack` install that includes `config/cakeupdater/pack-version.txt` (and `adoption.json`, see above)
- For modpack updates: `packwiz-installer-bootstrap.jar` in the game folder. A packwiz install already has it, because the launcher's pre-launch command runs it. The mod never downloads it; if it's missing, the chat offers **[Open game folder]** and **[Download page]** instead of the update buttons.

## Commands

All are client-side; the chat buttons run them for you.

| Command | Effect |
|---|---|
| `/cakeupdater` | Show the update options, or "up to date" |
| `/cakeupdater onclose` | Update after you quit |
| `/cakeupdater now` | Quit now and update |
| `/cakeupdater cancel` | Cancel `onclose` |
| `/cakeupdater folder` | Open the game folder |
| `/cakeupdater backups` | Open the backups screen |
| `/cakeupdater restore servers <backup>` | Restore a backup's server list |
| `/cakeupdater restore configs <backup>` | Restore a backup's configs when the game closes |
| `/cakeupdater restore cancel` | Cancel a config restore |
| `/cakeupdater resourcepacks` | Apply pending resource pack updates |
| `/cakeupdater changelog` | Open what changed in the pack |
| `/cakeupdater quit` | Close the game (after a restore or an import) |
| `/cakeupdater import` | Import settings from another install (pick its folder) |
| `/cakeupdater import off` | Stop offering the import when you join |
| `/cakeupdater reload` | Read `config/cakeupdater/config.json5` again |
| `/cakeupdater help` | List these commands in chat |

Before 1.9.0 the command was `/cakeupdate`; that name is gone (no alias).

## Using it in your own modpack

On first launch the mod writes `config/cakeupdater/config.json5` with comments. Ship your own copy in the pack to point it at your pack:

```json5
{
  "chatPrefix": "MyPack",            // chat prefix and updater window title
  "packwiz": {
    "enabled": true,
    "packUrl": "https://raw.githubusercontent.com/you/your-pack/main/pack.toml",
    "fallbackUrls": ["https://gitlab.com/you/your-pack/-/raw/main/pack.toml"],  // tried in order when packUrl fails
    "github": "first"                // GitHub's place: "first", "last" (after the others) or "never" (1.9.0+)
  },
  "resourcePacks": [                 // [] turns resource pack updates off
    {
      "enabled": true,
      "modrinthProject": "Yj53Rs56", // Modrinth project ID or slug
      "gameVersions": [],            // [] = the running Minecraft version
      "versionTypes": ["release"]    // "release", "beta", "alpha"
    }
  ],
  "backups": { "enabled": true, "keep": 5 }  // backups kept per kind
}
```

Comments are allowed; trailing commas are not. On Windows, `packUrl` and `chatPrefix` must not contain `& ^ | < >`.

`"github": "never"` is for players who can't reach GitHub: the pack's GitHub addresses are skipped, and the large files a Modrinth update links from raw.githubusercontent.com are taken from the GitLab copy at the same commit. Mod jars the pack itself downloads from GitHub releases still come from there. Players can change it on CakeConfighub too.

## Platform status

Tested in game on Windows (Prism Launcher). The macOS (Terminal.app) and Linux terminal paths are written and unit-checked but not yet tried on real machines. With no terminal available (e.g. Flatpak), the updater runs without a window and shows a dialog when it's done.

## Building

```bash
JAVA_HOME=<JDK 25> ./gradlew build                         # every Minecraft version and loader
JAVA_HOME=<JDK 25> ./gradlew build -Pcake.versions=1.20.4  # one version
```

Gradle runs on JDK 25; each Minecraft version compiles with its own Java (17 / 21 / 25, found by Gradle's toolchains). The jars are written to `build/libs/`: `cakeupdater-<fabric|neoforge>-<minecraft>-<version>.jar`, plus `cakeupdater-<version>.jar` (the Fabric 1.20.4 one, the jar the Cakedition pack uses).

## Releases

GitHub Actions builds and tests every push. When `mod_version` in `gradle.properties` changes on `main`, it publishes release `v<version>` with the jar and its SHA-256 in the release notes. Download the mod from [Releases](https://github.com/HarrytheCake/CakeUpdater/releases).

This repository is a mirror of the [`updater/` folder](https://github.com/HarrytheCake/Monumenta-Cakedition/tree/packwiz/updater) of Monumenta-Cakedition, where development happens. Developer notes are in [AGENTS.md](AGENTS.md).

## License

Apache-2.0 (see [LICENSE](LICENSE) and [NOTICE](NOTICE)); versions up to and including 1.8.0 were released under MIT and stay under it.
