# CakeCloud (prototype)

Syncs your **CakeConfighub profiles** (shared settings: key bindings, options, mods' settings) between your PCs through a CakeCloud server. It syncs **only when you press Sync now**. Pins and device-only settings never leave the PC.

> **This is a prototype, not a finished mod.** There is no CakeCloud service yet. The only server is the **local
> test server** in `server/`, and it is **for local testing only**: it listens on `127.0.0.1` (this PC) and nothing
> else, talks plain HTTP without encryption, and its accounts are pairing codes, not Minecraft accounts. Don't put it
> on a network or use it to keep anything you care about.

- Minecraft 1.20.4, Fabric. Needs Fabric API. Syncs nothing without **CakeConfighub 0.2.0** (shared settings), which isn't released yet.
- Licence: Apache-2.0 (see `LICENSE`, `NOTICE`).

## Try it

1. Start the test server: `server\run.cmd --pair "My PCs"`. It prints a pairing code (works once, for 10 minutes). Type `help` in its console for its other commands (`pair`, `code`, `accounts`, `revoke`, `delete`, `stop`).
2. In game: `/cakecloud` (or Mod Menu → CakeCloud). Keep the server address `http://127.0.0.1:8253`, enter the code and press **Pair**.
3. Press **Sync now**: on that screen, with `/cakecloud sync`, or on CakeConfighub's Shared settings page.
4. On a second install (another Cake folder, i.e. another PC): get a code with `code My PCs` in the server console, pair, and Sync now.

The newest change per setting wins. If the server is down, nothing changes on your PC.

## Commands

| Command | What it does |
|---|---|
| `/cakecloud` | opens the settings screen (server, pairing code, Sync now, sign out) |
| `/cakecloud sync` | Sync now |
| `/cakecloud status` | shows the server, the account and the last sync |
| `/cakecloud help` | lists these commands |

## Building

`JAVA_HOME=<JDK 25> ./gradlew build` builds the mod (`build/libs/cakecloud-<version>.jar`) and the test server
(`server/build/libs/cakecloud-server-<version>.jar`) and runs the tests. CakeCloud compiles against CakeConfighub
0.2.0's API, which isn't released yet: inside the Cakedition repo it takes CakeConfighub's sources from git; anywhere
else (this mirror, its CI) it uses the compile-only stub in `confighub-api/stub` (`-Pconfighub_stub=true`), which never
ends up in the jar. Releases (`v<version>` on GitHub) are built that way.

## Where things are

- Your profiles stay in CakeConfighub's shared folder (`%APPDATA%/.cake/confighub/`). CakeCloud reads and writes them only through CakeConfighub.
- CakeCloud keeps this PC's token and its sync state in `%APPDATA%/.cake/cloud/` (macOS `~/Library/Application Support/cake/cloud/`, Linux `~/.local/share/cake/cloud/`), even when you move the Cake folder elsewhere (for example into OneDrive), so the token never travels with a shared folder. The token is per PC; the server stores only a hash of it.
- The test server keeps its data in `server/run-data/`.
