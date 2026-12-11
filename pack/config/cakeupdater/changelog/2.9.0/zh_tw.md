**新增**
- 新增 CakeSound，我們的新模組，讓你自己選擇音樂：每個地方都可以跟隨 Monumenta 的音樂、播放你自己的歌單（Monumenta 的曲目和你自己的 .ogg 檔案）或保持安靜。輸入 /cakesound 或點擊物品欄裡的 CakeSound 按鈕開啟。
- 新增 CakeMonu，我們為 Monumenta 做的新模組：可以讓 UMM 的任意技能圖示在 HUD 上單獨擺放（在 CakeUI 的 HUD 編輯器裡移動），還能用流程圖查看所有任務以及它們需要先完成的任務：/cakemonu quests。
- 新增 Monumenta 音樂包下載（約 160 MB，來自 Monumenta 自己的網站）：進入遊戲時聊天欄會提供下載，只有你點擊時才會下載。/cakeupdater music 可以隨時下載、更新或啟用它。
- 物品欄裡 CakeBook 按鈕下方新增一列按鈕：CakeWiki、編輯 HUD（CakeUI）和 CakeSound。
- CakeChat 新增分頁按鍵：開啟聊天時，如果輸入框是空的（或按住 Alt），左右方向鍵可以切換分頁。可在控制設定 → CakeChat 裡變更。
- CakeChat 新增「+」分頁，可以新增任意其他頻道：輸入頻道名稱，選取這個分頁時就會加入該頻道。右鍵分頁可以靜音、隱藏或編輯它；拖曳分頁可以調整位置。
- 在 CakeUI 的 HUD 編輯器裡右鍵某個模組的部件，會開啟該模組自己的設定，例如右鍵技能圖示或 UMM 的技能列會開啟 CakeMonu。
- CakeUI 的 HUD 編輯器新增「Tab 資訊」部件（Tab 清單裡的內容，例如分片和計時器），狀態效果也可以顯示為圖示、名稱或兩者，並包括 Monumenta 自己的效果。
- 新增設定，選擇模組包更新從 GitHub 下載的順序：優先、在 GitLab 之後或從不：CakeConfighub → Cakedition 更新器 → 模組包更新 → 從 GitHub 下載。如果 GitHub 對你來說很慢或無法連線，會有幫助。
- 指南新增 CakeSound 和 CakeMonu 頁面，並在 CakeChat、CakeUI、CakeWiki、CakeCosmetic 和 Cakedition Updater 頁面加入了新功能。

**改動**
- 我們的模組指令統一改為 /<模組名>：/cakeupdate 改為 /cakeupdater，/cttranslate 改為 /caketranslator，/ctcollect 改為 /cakecollector，/wiki <頁面> 改為 /cakewiki page <頁面>。舊名稱已不能再用。每個模組也新增了 /<模組名> help，會列出它的所有指令。
- 我們模組自己的檔案移到了遊戲資料夾裡的 cakeseries 資料夾（例如指南的頁面和 CakeWiki 儲存的頁面）。第一次啟動時會自動搬過去；設定和你的筆記仍在原來的位置。
- CakeChat 更新到 0.6.0：在一個分頁裡看過的訊息，在其他分頁裡不再算未讀。
- CakeCosmetic 更新到 0.2.1：已解鎖的圖片會一直顯示是哪些進度讓你獲得了它，隱藏的也一樣。
- 新玩家現在開始時附魔光效為關閉（協助工具設定 → 附魔光效閃爍強度）。已經在玩的玩家，設定保持不變。

**修正**
- 修正了在 CakeUI 的 HUD 編輯器裡移動按鈕後，同一畫面上的其他按鈕會停在最初位置的問題（例如物品欄裡的按鈕疊在一起）。
