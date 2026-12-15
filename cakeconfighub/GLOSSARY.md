# CakeConfighub glossary

**Config map**:
A data file (JSON5) describing one other mod's config file: where it is, its format, which options it holds (key path, type, range, label) and which versions of the mod it fits. CakeConfighub reads and writes that mod's options only through its map. Its **map id** is the file name without `.json5`.
_Avoid_: Adapter (no code per mod), schema

**Config hub**:
CakeConfighub's screen, where a player sets the UI/HUD options of every loaded mod that has a config map; Save writes them into each mod's own file and asks the mod to reload.
_Avoid_: Mod config menu, settings screen (that is each mod's own screen)

**Pack default**:
A value the pack wants for one option of another mod's config, listed in `config/cakeconfighub/pack-defaults.json5` with its earlier values (`history`); CakeConfighub writes it at startup only while the option is untouched, never over the player's own choice.
_Avoid_: Shipped default (that is a whole file yosbr puts in place once), forced setting

**Untouched**:
An option whose value in the file is missing or equals what CakeConfighub last wrote (the record), the current pack default, or one in its `history` (history only while the record has no value for that option). Any other value is the player's and is kept.
_Avoid_: Default (ambiguous), unchanged

**Record**:
`config/cakeconfighub/pack-defaults-applied.json5`, per player: the value CakeConfighub last wrote to each option through pack defaults. The hub's Save never writes to it.
_Avoid_: Cache, state file

**Shared settings** (共享设置):
The feature (0.2.0, planned) that keeps a player's key bindings, vanilla options and mods' options in a profile outside the game folder, so every instance on any Minecraft version or loader with CakeConfighub can use them.
_Avoid_: Global options, settings sync (names of other mods)

**Profile** (配置档案):
A named set of shared settings ("Main", "Tech packs"); each instance follows one profile or none. The only "profile" in the Cake mods (CakeLua's fair-play rules are *modes*).
_Avoid_: Preset (a fixed set the pack ships), account

**Shared folder**:
Where profiles live: `confighub/` in the Cake folder in app-data (`%APPDATA%/.cake/`), movable by the player.
_Avoid_: Global folder, AppData (the place, not the term)

**Setting id**:
The neutral name of one setting, the same in every version and loader (`minecraft:key.jump`, `minecraft:fov`, `zoomify:initialZoom`); maps say where it lives in each version's files.
_Avoid_: Key (ambiguous with key bindings and file keys), path

**Share map**:
A config map with `hub: false` that exists only so a mod's options get setting ids and travel through profiles (Sodium Extra, Mouse Tweaks, JEI, …); the hub page doesn't list it. Maps for the same mod in other versions or file layouts give the same ids through `shareAs` / `shareId`.
_Avoid_: Sync map, adapter

**Hotkey format** (快捷键格式 / 快捷鍵格式):
How a mod writes one of its own hotkeys in its config file (a config map option with `type: "key"` names it with `format`: `vanilla`, `malilib`, `rei`, `emi`). Every hotkey format is read into the same shared key value as vanilla key bindings (Minecraft's key name + Ctrl/Shift/Alt); several keys held together (MaLiLib's "M,A") are a **key list**; a hotkey the format or the shared value can't hold (EMI's action bound to two keys on two lines, a REI modifier bit it doesn't know) is a **combo** and stays each instance's own.
_Avoid_: Key format (sounds like a key of the file), keybind type

**Key list** (按键组合 / 按鍵組合):
A mod's hotkey that is several keys held together in order (MaLiLib's "M,A": hold M, press A), shared as a `keys` value of Minecraft's key names (modifier keys included as keys). A list that is just left Ctrl/Shift/Alt (in that order) and one key is a plain key + modifiers instead, so it still meets vanilla key bindings; any other key list meets only other key lists. Not EMI's action bound to two keys (two alternatives: a combo).
_Avoid_: Chord, multi-key (unclear whether the keys are alternatives or held together)

**Sync log** (同步日志 / 同步日誌):
`config/cakeconfighub/shared-log.txt` and the page's log tab: one line per sync and per change, each in the game's language at the time it was written.
_Avoid_: Debug log, latest.log (the game's own log)

**Join**:
Turning shared settings on in an instance: pick a profile and a direction, "use the profile's settings here" or "put this instance's settings into the profile"; the touched files are backed up first.
_Avoid_: Link, subscribe

**Join offer** (加入提示 / 加入提示):
The local chat line on the first world/server join of a game start that offers shared settings to an instance that has never joined a profile while profiles exist: [Use favorite profile X] (join X with "use the profile's settings here"), [Choose a profile…] (the Shared settings page), [Don't show again] (off for this instance). Never sent to the server; another mod can hold it for one start.
_Avoid_: Popup, notification (it is one chat line), prompt

**Welcome offer** (欢迎提示 / 歡迎提示):
The local chat line on the first world/server join of a game start on a PC with no profiles yet: [Set up…] opens the Welcome screen (find another instance's settings, make a profile from this instance's settings, or, signed in to a cloud, get one from CakeCloud), [Don't show again] (off for this PC). Never shows together with the join offer; done for good on this PC once a profile exists or was made here. Nothing is searched before a press.
_Avoid_: Onboarding (sounds like a tour), first-run wizard, popup

**Favorite profile** (首选配置档案 / 首選設定檔案):
The profile the join offer suggests on this PC, stored by name in this PC's `device.json5` (the system's Cake folder, never a picked one): the last profile joined in any instance, or one marked "★ Make favorite"; when that name is gone, the most recently changed profile.
_Avoid_: Default profile (sounds like something the pack ships), main profile ("Main" is a usual profile name)

**Sync**:
The exchange between an instance and its profile: newer profile values applied at game start, this instance's changes put back (found at exit and at the next start); per setting, the newest change wins.
_Avoid_: Upload/download (no network in the local storage)

**Pull**:
Applying the profile's newer values now, without waiting for the next start ("Pull now", `/cakeconfighub sync`).

**Pin**:
A setting marked "this instance only": neither applied from the profile nor put into it. On the redesigned pages (2026-12-09) a pin is an **unticked box** ("Stays in this instance"); a ticked box "travels with your profile". A setting this instance lists for the first time starts like the rest of its folder (unticked when every setting already seen there is unticked).
_Avoid_: Lock, exception

**Device-only**:
A setting that depends on the PC (window, render distance, graphics quality, …); kept per device inside the profile and left out of exports.

**Storage**:
Where profiles are read and written: the shared folder (or another mod's storage through the API), behind one interface. The cloud is **not** a storage: it copies the shared folder's profiles to and from a server on a press.
_Avoid_: Backend (in player-facing text), cloud (that is the copy on a server, below)

**Cloud** (云 / 雲端):
The CakeCloud client inside CakeConfighub (ADR 0025): this PC's ticked profiles kept on a CakeCloud server so the player's other PCs can get them, only when the player presses (Sign in, Sync now, Web page, Sign out, Delete account). "CakeCloud" names the server program and the service.
_Avoid_: Cloud storage, cloud sync (it never syncs by itself), CakeCloud mod (gone)

**Pack switch** (cloud):
`config/cakeconfighub/cloud.json5` with `enabled: false`: the pack removes the cloud entirely (no Cloud tab, no commands, no network). No file = the cloud is there.

**Signed in** (已登录 / 已登入):
This PC holds a token for a CakeCloud server (from "Sign in with Minecraft" or a pairing code), kept in this PC's own Cake folder (`.cake/cloud`), never in a picked one. Signing in also shows the This PC column.
_Avoid_: Paired (the protocol's word; players see "signed in"), logged in

**Slot** (cloud):
One of the profiles a server keeps per account (3 on the official server). A ticked profile takes a free slot at the next Sync now; when all are taken it waits until the player unticks one or picks a slot to **replace**.

**Tick** (cloud):
On the Cloud tab: ticked = kept on the server; unticked = this PC only (removed from the server at the next Sync now). The favorite profile starts ticked. Not the same as the Settings tab's ticks (those say what travels with the profile).

**Reload hook**:
What a mod gives CakeConfighub so it can re-read its config right after the hub saved it: `CakeConfighubApi.registerConfigReload`, or a class named by the metadata key `cakeconfighub:reload` with `public static void cakeconfighubReloadConfig()`. Never a command.
_Avoid_: Reload command (that is `/<mod> reload`, for players' hand edits)
