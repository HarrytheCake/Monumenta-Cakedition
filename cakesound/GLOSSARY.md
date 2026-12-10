# CakeSound glossary

Design: `docs/cakesound-design.md` (local). Decision: ADR 0020.

- **Music** (as CakeSound means it): the server's sound events on the music list: `epic:music.*` by default (the Official Monumenta Music Pack's 148 events), more in config. Every other sound is left alone. _Avoid_: soundtrack (fine in player text, not for the list), BGM.
- **Music pack**: the Official Monumenta Music Pack, the resource pack holding Monumenta's tracks; CakeUpdater downloads it from Monumenta's site. _Avoid_: pack (in this project "pack" is the Cakedition modpack), sound pack.
- **Cue** (提示): a music sound the server sent, intercepted before it plays and read as "this should play now". _Avoid_: trigger (a cue is one kind of trigger), request.
- **Trigger**: anything that makes CakeSound pick what plays: a cue, a stop, a place change.
- **Track** (曲目): one playable piece of music: a music event from a resource pack, or one of the player's own `.ogg` files (`cakesound:local/<name>`). _Avoid_: song (player text only), sound.
- **Own track**: an `.ogg` in `<game>/cakeseries/cakesound/music/`.
- **Event music**: a cue whose file sits in `boss/`, `strike/` or `dungeon/`: a fight or event started; it interrupts a playlist or pin (setting). **Place music**: a cue from `city/`, `overworldandplots/`, `misc/` or `custom/`; it follows the place rule. Which folder is which kind: the editable **kind list**.
- **Place** (地点): where the player is, by world name: a shard (`valley`, `isles`, …), an instance of a shard (`<shard><n>`), or any other world; saved per server. _Avoid_: area, region, zone (kept for coordinate areas inside a shard, later).
- **Place rule**: what plays in a place: *Monumenta's* (follow cues; the default), a playlist, or silence.
- **Playlist** (歌单): a named list of tracks, played in order or shuffled, repeating.
- **Pin** (固定): one playlist playing everywhere, over every place rule, until unpinned. Event music still interrupts it (setting).
- **Parked**: the playlist or pin track paused while event music plays; it resumes when the event music stops.
- **Loop**: a cued track starting again when it ends, after the **gap** (0 s by default; "Like Monumenta" = no loop, wait for the next cue).
- **Fade**: the volume ramp on every switch (out 2 s, in 1 s).
- **Stop**: the server's `/stopsound` for a music event (or the whole music/record category): the track fades out and the place rule takes over.
- **Placeholder**: a music event whose files are all under 1 KB (the music pack's slots for unreleased dungeons and for overworld/plots music); hidden from the Tracks tab.
- **Replacement**: an event id → another track; the server's cue for that event plays the replacement.
- **Now playing**: the toast (and with CakeUI, the HUD element) with the track's composer – title, taken from the event's subtitle; it is also the music's CC BY-SA credit.
- **Vanilla music**: Minecraft's own background music (its `MusicManager`); held while CakeSound plays and, unless the player turns it on, between tracks.
