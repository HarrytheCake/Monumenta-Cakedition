# CakeChat

A client-side mod that improves the chat, for **Fabric and NeoForge** on Minecraft **1.20.4, 1.21.1 and 26.1.2**. Made for the [Monumenta Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition) modpack; it works on any server.

Chat windows and tabs with your own rules, unlimited history that survives server switches, compacted duplicate messages, timestamps, a find bar (Ctrl+F, plain or regex), copying a message (right-click), peek and hide keys. Chat windows stay where they are until you unlock them (settings → General, or `/cakechat edit`). Cakedition Updater can import your ChatPlus setup.

Settings: Mod Menu's configure button (Fabric), the mod list's Config button (NeoForge), or `/cakechat`. English, Simplified Chinese and Traditional Chinese.

Commands (client-side only, never sent to the server):

| Command | Does |
|---|---|
| `/cakechat` | opens the settings |
| `/cakechat edit` | lets you move and resize the chat windows (again to lock them) |
| `/cakechat reload` | reads `config/cakechat/config.json` again |
| `/cakechat tablist` | shows the tab list lines CakeChat reads for the guild channel (only to you) |
| `/cakechat help` | lists these commands in chat |

Editing from chat (Minecraft 1.20.4 so far). Changes save and apply at once:

| Command | Does |
|---|---|
| `/cakechat get [<setting>]` | shows every setting (or one); click a line to put its `set` command in the chat box |
| `/cakechat set <setting> <value>` | changes a setting, e.g. `/cakechat set compact.seconds 30`; text with spaces at its ends goes in `"quotes"` |
| `/cakechat window list` / `add` | lists the chat windows / adds one |
| `/cakechat window <window> get` / `set <setting> <value>` / `remove` | a window by number (`1` or `main` = the main window): its place and size, or remove it (asks first) |
| `/cakechat tab <window> list` / `add <name>` | lists a window's tabs / adds one (it shows every message until you give it a pattern) |
| `/cakechat tab <window> <tab> get` / `set <setting> <value>` / `move left\|right` / `remove` | a tab by number or name (`Trade`, `中文`, `"My tab"`): name, pattern, channel, prefix, server, priority, skipOthers, alwaysAdd; move it; remove it (asks first) |

Example, a party tab in the main window that joins `/join party` when clicked:
`/cakechat tab main add Party`, then `/cakechat tab main Party set pattern ^<party>` and `/cakechat tab main Party set channel party`.

Removing asks with a **[Confirm]** button in chat that works for one minute. Minecraft turns double spaces in what you type into one, so use `\s` in patterns where you need more than one space. A tab named `list` or `add` (or a number) is reached by its number.

## Background pictures (Minecraft 1.20.4 so far)

While the chat is open, each window can show a picture behind it, in place of the black strip behind each line. Set it per window in the settings (the window's **Background picture** group) or with `/cakechat window <n> set background …`:

| Picture | Shows |
|---|---|
| Automatic (default) | your chat choice in [CakeCosmetic](https://github.com/HarrytheCake/CakeCosmetic)'s gallery when CakeCosmetic is installed, else nothing |
| None | no picture, as before |
| From CakeCosmetic | CakeCosmetic's chat choice |
| Resource pack | the sprite `cakechat:background` (`assets/cakechat/textures/gui/sprites/background.png` + a nine-slice `.png.mcmeta`; CakeChat ships a plain dark panel) |
| My own file | a PNG from `config/cakechat/backgrounds/` (the window's **File** setting, e.g. `sunset.png`) |

Pictures are cropped to cover the window. **Background picture opacity** (General, default 85%) and **Picture dimming** (a dark layer so white text stays readable, default 35%) apply to every window. Another mod can supply pictures through `io.github.harrythecake.cakechat.api.ChatBackgroundApi` (JDK types only, so it can be called by reflection).

## Requirements

- Minecraft 1.20.4, 1.21.1 or 26.1.2
- Fabric: Fabric Loader 0.15+, [Fabric API](https://modrinth.com/mod/fabric-api); optional [Mod Menu](https://modrinth.com/mod/modmenu)
- NeoForge: 20.4 (1.20.4), 21.1 (1.21.1) or 26.1 (26.1.2)
- [YetAnotherConfigLib](https://modrinth.com/mod/yacl) for your loader and version (3.6+ on 1.20.4, 3.9+ on 26.1.2)
- Not together with ChatPlus (CakeChat replaces it)

## Building

```
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build
```

Builds Fabric and NeoForge jars for Minecraft 1.20.4, 1.21.1 and 26.1.2 into `build/libs/`
(`cakechat-<loader>-<mc>-<version>.jar`; `cakechat-<version>.jar` is the Fabric 1.20.4 one). Gradle runs on
JDK 25; each version compiles with its own Java (17, 21, 25). One version only: `-Pcake.versions=1.21.1`.

## License

Apache-2.0 (see [LICENSE](LICENSE) and [NOTICE](NOTICE)); versions up to and including 0.5.0 were released under MIT and stay under it.
