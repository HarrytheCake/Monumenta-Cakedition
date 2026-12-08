-- Bench: each setting adds one kind of load every tick. Watch "ms per tick" and "MB" in /cakelua, and the game's
-- FPS (F3). memory_mb over 64 should stop the pack (the per-pack memory limit).
local s = settings.all()

-- retained drawing: set up once, CakeLua draws it every frame (costs FPS, not Lua time)
local huds = {}
for i = 1, s.hud do
  huds[i] = client.hud.add{ kind = "text", x = 4 + (i % 8) * 60, y = 30 + math.floor(i / 8) * 10, text = "hud " .. i, scale = 0.75 }
end
local boxes = {}
for i = 1, s.boxes do
  boxes[i] = client.draw3d.box{ x1 = 0, y1 = 0, z1 = 0, x2 = 1, y2 = 1, z2 = 1, color = 0x8055FF55, visible = false }
end

-- memory: a table of strings of about memory_mb MB (counted every ~2 s)
local hold = {}
for i = 1, s.memory_mb * 16 do
  hold[i] = string.rep(string.char(65 + i % 26), 64 * 1024)
end

local status = client.hud.add{ kind = "text", anchor = "bottom_left", x = 4, y = 4, text = "bench", color = "yellow" }

events.on("tick", function(tick)
  local p = client.player.get()
  if not p then return end
  -- pure Lua math
  local x = 0
  for i = 1, s.math do x = x + (i % 7) * 0.5 end
  -- block reads in a cube around the player (strict mode: only what you can see)
  local seen, n = 0, 0
  local r = 5
  for dx = -r, r do
    for dy = -r, r do
      for dz = -r, r do
        if n >= s.blocks then break end
        n = n + 1
        if client.world.block(math.floor(p.x) + dx, math.floor(p.y) + dy, math.floor(p.z) + dz) then seen = seen + 1 end
      end
    end
  end
  -- entity lists
  local ents = 0
  for i = 1, s.entities do ents = #client.world.entities(32) end
  -- move the boxes around the player
  for i, b in ipairs(boxes) do
    local a = (tick / 20 + i) % (2 * math.pi)
    b:set{ visible = true, x1 = p.x + math.cos(a) * 6, y1 = p.y + (i % 4), z1 = p.z + math.sin(a) * 6,
      x2 = p.x + math.cos(a) * 6 + 0.5, y2 = p.y + (i % 4) + 0.5, z2 = p.z + math.sin(a) * 6 + 0.5 }
  end
  if tick % 20 == 0 then
    status:set{ text = string.format("bench: math %d, %d/%d blocks seen, %d entities, %d hud, %d boxes",
      s.math, seen, n, ents, #huds, #boxes) }
  end
end)

print("bench started: " .. json.encode(s))
