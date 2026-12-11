---
order: 9
---
# CakeSound

讓你自己選擇音樂。Monumenta 會告訴遊戲每個地方該放什麼音樂；CakeSound 可以照著放，也可以改放你自己的歌單，或者保持安靜。它只改音樂：其他所有聲音都照伺服器傳來的播放。

開啟方式：`/cakesound`、Mod Menu → CakeSound，或物品欄裡的 **CakeSound** 按鈕（在 CakeBook 按鈕下方）。

## 分頁

- **曲目：** 你的資源包裡的所有音樂，加上你自己的。▶ 播放，**+** 加入選取的歌單，⇄ 在它會播放的地方換成另一首。**音樂資料夾** 開啟放你自己 `.ogg` 檔案的資料夾；⟳ 重新讀取。
- **歌單：** 建立、播放歌單並調整順序（依序播放、隨機或單曲循環）。**釘選** 讓一個歌單在這個伺服器的所有地方播放。
- **地點：** 你去過的每個地方，可以選擇跟隨 Monumenta 的音樂、播放你的某個歌單，或保持安靜。
- **設定：** 音量、兩首之間的間隔、「正在播放」提示或 HUD 上的面板，以及 Boss 和事件音樂能否打斷你的歌單（之後歌單會接著播放）。

Monumenta 自己的曲目來自 Monumenta 的音樂包：Cakedition Updater 會提供下載，見 [Monumenta 音樂包](updater.md#monumenta-音樂包)。

## 按鍵與指令

預設沒有設定按鍵；請在控制設定 → CakeSound 裡設定：
- 暫停 / 繼續音樂：{key:key.cakesound.pause}
- 下一首：{key:key.cakesound.next}
- 釘選 / 取消釘選歌單：{key:key.cakesound.pin}

指令：`/cakesound`（畫面）、`/cakesound pause`、`/cakesound next`、`/cakesound pin <歌單>`、`/cakesound unpin`、`/cakesound reload`、`/cakesound help`。

你的歌單和替換儲存在你的電腦上（`config/cakesound/`），模組包更新永遠不會改動它們。
