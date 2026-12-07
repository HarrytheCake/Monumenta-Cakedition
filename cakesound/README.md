# CakeSound

A client-side music mod for Minecraft 1.20.4 (Fabric), made for the [Monumenta](https://www.playmonumenta.com/) server and the Monumenta Cakedition modpack. It also works on other servers and in single-player.

Whenever the server plays a music track, CakeSound plays the track itself instead:

- **Seamless loops:** a track loops with no gap until the music changes. You can set a pause between repeats, or play each track once like Monumenta does.
- **Fades** when the music changes, and when you switch shards.
- **Playlists**, played in order or shuffled.
- **Place rules:** choose per shard or world whether to hear the server's music, a playlist, or nothing. Instances count as their shard's instance.
- **Pin** a playlist so it plays everywhere on that server. Boss, strike and dungeon music still interrupt it; once that music stops, your playlist carries on where it left off.
- **Replacements:** play any other track whenever the server plays a given one. Your own `.ogg` files in `.minecraft/cakesound/music/` work too.
- **Now playing:** a toast when a new track starts, a time bar with the current and total time, and an optional scoreboard-style panel showing the track, its time and what plays next. You can set the panel's position and size in the settings, or drag and resize it in [CakeUI](https://github.com/HarrytheCake/CakeUI)'s HUD editor.

Open the screen with `/cakesound` or from Mod Menu. Keys for pause, next and pin are under Controls → CakeSound; they start unbound. `/cakesound help` lists every command.

CakeSound comes with no music. Monumenta's tracks come from its official music resource pack (CC BY-SA 4.0), and CakeSound shows each track's composer and title as the pack credits them.

CakeSound runs only on your computer. It never sends commands, chat or packets to the server. It only changes which tracks you hear and when.

Requires Fabric API. CakeUI (0.3.0 or newer) and CakeConfighub are optional.

License: Apache-2.0 (see `LICENSE` and `NOTICE`).
