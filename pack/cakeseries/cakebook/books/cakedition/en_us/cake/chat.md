---
order: 2
---
# CakeChat

The pack's chat, made for Monumenta.

## Windows

You can have more than one chat window. Add windows and tabs in the settings.

Windows are locked, so you can't move them by accident. To move or resize one, type `/cakechat edit` (or turn on **Move and resize chat windows** in the settings), then, while the chat is open, drag a window by its tab bar and resize it from its top-right corner. `/cakechat edit` again locks them.

With [CakeUI](ui.md), the **Edit HUD** button at the right end of the tabs opens the HUD editor, where you can move the chat windows together with the rest of your HUD.

## Tabs and channels

The main window has tabs for Monumenta's channels: **All**, **Global**, **LFG**, **Trade**, **中文**, **Guild**, **Whisper** and **Runestone**. They only show on Monumenta.

- Clicking a channel tab joins that channel, so what you type goes there.
- In the open chat, {key:key.cakechat.previousTab} / {key:key.cakechat.nextTab} switch to the previous / next tab while the line you type in is empty (or hold Alt).
- **Guild** joins your guild's channel. CakeChat reads your guild's tag from the Guild part of the tab list ({key:key.playerlist}) when you click it. `/cakechat tablist` shows what it read.
- **All** takes you back to the channel you picked yourself.
- **Runestone** gathers the card game's `[RS]` lines. It has no channel of its own, so clicking it takes you back to your own channel, like All.
- CakeChat never leaves a channel for you, and sends `/join` only when you pick a tab yourself.

**Your own tabs:**

- **+** after the last tab adds a tab for a channel: type the channel's name, and the tab joins it when you pick it.
- **Right-click** a tab to **Mute** it (no unread mark), **Hide** it (it takes no messages until you turn **Hidden** off in its settings) or **Edit** it.
- **Drag** a tab along the bar to put it somewhere else.

A tab with messages you haven't seen yet shows a small dot. A message you've seen in one tab counts as read in every tab. In the settings you can show the number instead, or nothing: under **General** for every tab, or in a tab's own settings for just that tab.

## Background pictures

While the chat is open, a window can show a picture behind it instead of the black strip behind each line. Pick it in the window's settings under **Background picture**: **From CakeCosmetic** (the **Chat** page of the [CakeCosmetic](cosmetic.md) gallery, where you unlock and choose the pictures), **Resource pack** (the resource pack's chat panel), or **My own file** (a PNG you put in `config/cakechat/backgrounds/`). How strongly the picture shows and how much it is darkened are under **General**.

## History

The history has no limit and stays when you switch shards or reconnect (it isn't saved when you quit). Repeated lines are merged into one with a counter. Timestamps can be turned on in the settings.

## Find, copy, peek, hide

- **Ctrl+F** in the open chat searches every message; the matches are highlighted.
- **Right-click** a message to copy its text, with colour codes, or as JSON.
- Hold {key:key.cakechat.peek} to see the whole chat while playing.
- {key:key.cakechat.hide} hides or shows the chat (no key by default: set one in Controls).

## Settings

`/cakechat` or Mod Menu. Each tab has a pattern (which messages it shows), a prefix (put in front of what you send from it), a channel and the server it shows on.

You can also change everything by command: `/cakechat get` and `/cakechat set <setting> <value>`, `/cakechat window …` to add or change windows, `/cakechat tab …` to add, change, move or remove tabs. Removing a window or tab asks you to confirm first. `/cakechat help` lists them all.

## Coming from ChatPlus

Cakedition Updater can bring your ChatPlus windows and tabs over when it imports your old pack: see [Moving in from another pack](updater.md#moving-in-from-another-pack).
