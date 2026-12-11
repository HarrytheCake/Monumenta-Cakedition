---
order: 9
---
# CakeSound

让你自己选择音乐。Monumenta 会告诉游戏每个地方该放什么音乐；CakeSound 可以照着放，也可以改放你自己的歌单，或者保持安静。它只改音乐：其他所有声音都照服务器发来的播放。

打开方式：`/cakesound`、Mod Menu → CakeSound，或物品栏里的 **CakeSound** 按钮（在 CakeBook 按钮下方）。

## 标签页

- **曲目：** 你的资源包里的所有音乐，加上你自己的。▶ 播放，**+** 加入选中的歌单，⇄ 在它会播放的地方换成另一首。**音乐文件夹** 打开放你自己 `.ogg` 文件的文件夹；⟳ 重新读取。
- **歌单：** 创建、播放歌单并调整顺序（顺序播放、随机或单曲循环）。**固定** 让一个歌单在这个服务器的所有地方播放。
- **地点：** 你去过的每个地方，可以选择跟随 Monumenta 的音乐、播放你的某个歌单，或保持安静。
- **设置：** 音量、两首之间的间隔、"正在播放"提示或 HUD 上的面板，以及 Boss 和事件音乐能否打断你的歌单（之后歌单会接着播放）。

Monumenta 自己的曲目来自 Monumenta 的音乐包：Cakedition Updater 会提供下载，见 [Monumenta 音乐包](updater.md#monumenta-音乐包)。

## 按键与命令

默认没有设置按键；请在控制设置 → CakeSound 里设置：
- 暂停 / 继续音乐：{key:key.cakesound.pause}
- 下一首：{key:key.cakesound.next}
- 固定 / 取消固定歌单：{key:key.cakesound.pin}

命令：`/cakesound`（界面）、`/cakesound pause`、`/cakesound next`、`/cakesound pin <歌单>`、`/cakesound unpin`、`/cakesound reload`、`/cakesound help`。

你的歌单和替换保存在你的电脑上（`config/cakesound/`），整合包更新永远不会改动它们。
