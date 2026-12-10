# CakeBook

A client-side mod for **Fabric and NeoForge** on Minecraft **1.20.4, 1.21.1 and 26.1.2**: a guide book and small wiki you read in game.

It was made for the [Monumenta Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition) modpack, and any modpack or resource pack can ship its own books.

## What it does

- **Books.** Pages written in Markdown, with contents, links between pages, pictures, and the player's own key bindings shown in the text. Each page can be translated; missing translations fall back to English.
- **Your notes.** Write notes in game, insert where you're standing (area and shard with Unofficial Monumenta Mod), and link to book pages or other notes.
- **One search** over every page and note, in English and Chinese.

Open it with the book button in the pause menu or next to your inventory, a key (B at first; change it in Controls), `/cakebook`, or Mod Menu.

Languages: English, 简体中文, 繁體中文.

## Commands

All of them run on your side only and are never sent to the server.

| Command | Does |
|---|---|
| `/cakebook` | Open the book where you left it |
| `/cakebook open <page>` | Open a page, e.g. `help/notes` |
| `/cakebook search <words>` | Open the book with a search |
| `/cakebook note <title>` | Start a new note |
| `/cakebook reload` | Read the books again |
| `/cakebook folder` | Open the folder for your own books |
| `/cakebook help` | List these commands in chat |

## Writing a book

A book is a folder of Markdown files, one per page and language:

```
<book>/book.json             {"title": {"en_us": "Pack guide"}, "order": 0, "icon": "minecraft:cake"}
<book>/en_us/index.md        the first page
<book>/en_us/mods/sodium.md  page "mods/sodium"
<book>/zh_cn/...             translations
<book>/images/map.png        pictures
```

Put it in `cakeseries/cakebook/books/` in the game folder (`cakebook/books/` before 0.2.1; CakeBook moves it once) (best for modpacks: pack updates replace the pages) or in a resource pack at `assets/<namespace>/cakebook/`. Links work like links between Markdown files on GitHub. The built-in **CakeBook help** book explains the format in full.

## For mod developers

Since 0.2.0 other mods can add a book made in code, with links that run their own actions (`io.github.harrythecake.cakebook.CakeBookApi`, version 1; only JDK types, so you can call it by reflection without depending on CakeBook):

- `registerBook(id, () -> files)`: `files` maps book-relative names to text, exactly like a books folder (`book.json`, `en_us/index.md`, `en_us/things/one.md`, …). CakeBook asks for them when it next needs the books after a resource reload, a language change or `refresh(id)`, so the pages can show the player's current state. A provided book replaces a resource-pack or folder book with the same id.
- `refresh(id)`: make the pages again; an open book shows the new page in place.
- `registerAction(scheme, rest -> …)`: a page link `scheme:rest` runs your action on a click (CakeBook itself runs no commands for it).
- `open(link)`: shows the book at `book:<id>/<path>` or `note:<id>`.

Example user: [CakeMonu](https://github.com/HarrytheCake/CakeMonu)'s "Monumenta quests" book.

## Outside the game

CakeBook downloads nothing and sends nothing. It reads books from resource packs and the `cakeseries/cakebook/books` folder, saves notes in `config/cakebook/notes/`, opens web links in your browser only after you confirm, and `/cakebook folder` opens a folder in your file manager.

## Building

One Gradle build makes all six jars (the Cake multiloader layout): `JAVA_HOME=<JDK 25> ./gradlew build` → `build/libs/cakebook-<fabric|neoforge>-<mc>-<version>.jar` (JUnit tests included), plus `cakebook-<version>.jar` = the Fabric 1.20.4 jar under its old name. One version only: `-Pcake.versions=1.21.1`. Dev client: `./gradlew :<mc>:<fabric|neoforge>:runClient`; with `-Pcake.runJvmArgs=-Dcakebook.selftest=help` it opens the book, the note editor, the inventory and the pause menu once a world is joined and logs what it found.

## License

Apache-2.0 (see [LICENSE](LICENSE) and [NOTICE](NOTICE)); versions up to and including 0.1.2 were released under MIT and stay under it.
