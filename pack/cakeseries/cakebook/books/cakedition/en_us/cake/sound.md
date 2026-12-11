---
order: 9
---
# CakeSound

Lets you choose your music. Monumenta tells your game which music fits each place; CakeSound can follow it, play your own playlists instead, or stay quiet. Only music is changed: every other sound plays as the server sends it.

Open it with `/cakesound`, Mod Menu → CakeSound, or the **CakeSound** button in your inventory (under the CakeBook button).

## Tabs

- **Tracks:** every music track in your resource packs, plus your own. ▶ plays it, **+** adds it to the chosen playlist, ⇄ swaps it for another track wherever it would play. **Music folder** opens the folder for your own `.ogg` files; ⟳ reads it again.
- **Playlists:** make, play and order your playlists (in order, shuffle or repeat one). **Pin** plays one playlist everywhere on this server.
- **Places:** for each place you've been, follow Monumenta's music, play one of your playlists, or be silent.
- **Settings:** volume, the pause between tracks, a "now playing" message or a panel on your HUD, and whether boss and event music may interrupt your playlist (your playlist carries on afterwards).

Monumenta's own tracks come from Monumenta's music pack: Cakedition Updater offers to download it, see [Monumenta's music pack](updater.md#monumentas-music-pack).

## Keys and commands

No keys are set to start with; set them in Controls → CakeSound:
- Pause / resume: {key:key.cakesound.pause}
- Next track: {key:key.cakesound.next}
- Pin / unpin playlist: {key:key.cakesound.pin}

Commands: `/cakesound` (the screen), `/cakesound pause`, `/cakesound next`, `/cakesound pin <playlist>`, `/cakesound unpin`, `/cakesound reload`, `/cakesound help`.

Your playlists and swaps are saved on your PC (`config/cakesound/`); pack updates never change them.
