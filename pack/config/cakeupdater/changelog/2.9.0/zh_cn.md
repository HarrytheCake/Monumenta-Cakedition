**新增**
- 新增 CakeSound，我们的新模组，让你自己选择音乐：每个地方都可以跟随 Monumenta 的音乐、播放你自己的歌单（Monumenta 的曲目和你自己的 .ogg 文件）或保持安静。输入 /cakesound 或点击物品栏里的 CakeSound 按钮打开。
- 新增 CakeMonu，我们为 Monumenta 做的新模组：可以让 UMM 的任意技能图标在 HUD 上单独摆放（在 CakeUI 的 HUD 编辑器里移动），还能用流程图查看所有任务以及它们需要先完成的任务：/cakemonu quests。
- 新增 Monumenta 音乐包下载（约 160 MB，来自 Monumenta 自己的网站）：进入游戏时聊天栏会提供下载，只有你点击时才会下载。/cakeupdater music 可以随时下载、更新或启用它。
- 物品栏里 CakeBook 按钮下方新增一列按钮：CakeWiki、编辑 HUD（CakeUI）和 CakeSound。
- CakeChat 新增标签页按键：打开聊天时，如果输入框是空的（或按住 Alt），左右方向键可以切换标签页。可在控制设置 → CakeChat 里更改。
- CakeChat 新增“+”标签页，可以添加任意其他频道：输入频道名称，选中这个标签页时就会加入该频道。右键标签页可以静音、隐藏或编辑它；拖动标签页可以调整位置。
- 在 CakeUI 的 HUD 编辑器里右键某个模组的部件，会打开该模组自己的设置，例如右键技能图标或 UMM 的技能栏会打开 CakeMonu。
- CakeUI 的 HUD 编辑器新增“Tab 信息”部件（Tab 列表里的内容，例如分片和计时器），状态效果也可以显示为图标、名称或两者，并包括 Monumenta 自己的效果。
- 新增设置，选择整合包更新从 GitHub 下载的顺序：优先、在 GitLab 之后或从不：CakeConfighub → Cakedition 更新器 → 整合包更新 → 从 GitHub 下载。如果 GitHub 对你来说很慢或无法访问，会有帮助。
- 指南新增 CakeSound 和 CakeMonu 页面，并在 CakeChat、CakeUI、CakeWiki、CakeCosmetic 和 Cakedition Updater 页面加入了新功能。

**改动**
- 我们的模组命令统一改为 /<模组名>：/cakeupdate 改为 /cakeupdater，/cttranslate 改为 /caketranslator，/ctcollect 改为 /cakecollector，/wiki <页面> 改为 /cakewiki page <页面>。旧名称已不再可用。每个模组还新增了 /<模组名> help，会列出它的所有命令。
- 我们模组自己的文件移到了游戏文件夹里的 cakeseries 文件夹（例如指南的页面和 CakeWiki 保存的页面）。第一次启动时会自动搬过去；设置和你的笔记仍在原来的位置。
- CakeChat 更新到 0.6.0：在一个标签页里看过的消息，在其他标签页里不再算未读。
- CakeCosmetic 更新到 0.2.1：已解锁的图片会一直显示是哪些进度让你获得了它，隐藏的也一样。
- 新玩家现在开始时附魔光效为关闭（辅助功能设置 → 附魔光效闪烁强度）。已经在玩的玩家，设置保持不变。

**修复**
- 修复了在 CakeUI 的 HUD 编辑器里移动按钮后，同一界面上的其他按钮会停在最初位置的问题（例如物品栏里的按钮叠在一起）。
