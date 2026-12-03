-- Hello: CakeLua's example script pack. main.lua runs once when the pack starts (with the game, or after ⟳).
-- Everything here runs in this pack's own sandbox: its own globals, its own budget. print() goes to the pack's
-- log (/cakelua → the pack's errors and log) and to logs/cakelua.log.

-- require reaches only this pack's scripts/ folder: "text" is scripts/text.lua.
local text = require("text")

-- storage needs the "storage" permission (see cakelua.json5). storage.global is the same everywhere;
-- storage.server would be one per server or world.
local starts = (storage.global.get("starts") or 0) + 1
storage.global.set("starts", starts)

-- settings come from the manifest; the player changes them behind ⚙ in the pack list.
local message = text.greeting(settings.get("greeting"), settings.get("loud"), settings.get("style"))
for _ = 1, settings.get("repeats") do
  print(message .. " (start " .. starts .. ")")
end

-- Pack events: any pack may listen; only Hello may emit "hello:…" events. Each listener gets its own copy.
local heard = 0
events.on("hello:greeted", function(data, from)
  heard = heard + 1
  print("heard " .. from .. "'s greeting #" .. data.count)
  storage.global.set("heard", heard)
end)

-- wait(ticks) pauses this task; the rest of the game goes on. 20 ticks = 1 second.
for count = 1, 3 do
  wait(20)
  events.emit("hello:greeted", { count = count })
end
print("Hello is done greeting.")
