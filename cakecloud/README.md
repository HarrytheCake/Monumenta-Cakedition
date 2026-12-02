# CakeCloud (prototype)

Syncs your **CakeConfighub profiles** (shared settings: key bindings, options, mods' settings) between your PCs through a CakeCloud server. It syncs **only when you press Sync now**. Pins and device-only settings never leave the PC.

**Prototype:** the only server is a local test server that runs on this PC (`127.0.0.1`, plain HTTP). There is no real service yet.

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

## Where things are

- Your profiles stay in CakeConfighub's shared folder (`%APPDATA%/.cake/confighub/`). CakeCloud reads and writes them only through CakeConfighub.
- CakeCloud keeps this PC's token and its sync state in `%APPDATA%/.cake/cloud/`. The token is per PC; the server stores only a hash of it.
- The test server keeps its data in `server/run-data/`.
