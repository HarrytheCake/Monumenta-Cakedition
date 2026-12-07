-- CakeLua's client API example (see api/API.md). Everything here is set up once; CakeLua draws it every frame,
-- so the Lua side only runs a few times a second.

local info = client.hud.add{ kind = "text", anchor = "top_left", x = 4, y = 4, text = "", visible = false }
local health = client.hud.add{ kind = "bar", anchor = "top_left", x = 4, y = 15, width = 80, height = 3,
  color = "red", background = 0x80000000, visible = false }
local box = client.draw3d.box{ x1 = 0, y1 = 0, z1 = 0, x2 = 1, y2 = 1, z2 = 1, color = 0xC0FFFF55, visible = false }
local heard = 0

-- the HUD line and the box, every 5 ticks (a quarter of a second)
events.on("tick", function(tick)
  if tick % 5 ~= 0 then return end
  local p = client.player.get()
  if not p then
    info:set{ visible = false }
    health:set{ visible = false }
    box:set{ visible = false }
    return
  end
  info:set{ visible = true, text = text.join(
    text.of(p.name .. "  ", { color = "gold" }),
    text.of(string.format("%.0f %.0f %.0f", p.x, p.y, p.z)),
    text.of("  " .. i18n.t("mode." .. client.mode()), { color = "gray" })) }
  health:set{ visible = true, value = p.health / p.maxHealth }
  local t = client.world.target()
  if settings.get("box") and t and t.kind == "block" then
    box:set{ visible = true, x1 = t.x - 0.005, y1 = t.y - 0.005, z1 = t.z - 0.005,
      x2 = t.x + 1.005, y2 = t.y + 1.005, z2 = t.z + 1.005 }
  else
    box:set{ visible = false }
  end
end)

-- chat and titles (permission chat.read): only counted here
events.on("chat", function(msg)
  heard = heard + 1
end)
events.on("title", function(msg)
  print("title (" .. msg.kind .. "): " .. msg.text)
end)

events.on("join", function(data)
  client.chat.show(text.of(i18n.t("joined", i18n.t("mode." .. data.mode)), { color = "yellow" }))
end)

-- the menu: a press (key, command, button) opens it
local function openMenu()
  local screen
  screen = client.screen.open{
    title = i18n.t("menu.title"),
    width = 220, height = 110,
    widgets = {
      { id = "about", kind = "label", x = 8, y = 6, text = i18n.t("menu.about", heard) },
      { id = "item", kind = "item", x = 8, y = 22, item = "minecraft:cake", tooltip = "Cake!" },
      { id = "say", kind = "input", x = 30, y = 22, width = 182, height = 18, maxLength = 200,
        tooltip = i18n.t("menu.sayTip"),
        onSubmit = function(id, value)
          -- Enter is a press: one chat line may go to the server
          if value ~= "" and client.send.canSend() then
            client.send.chat(value)
            screen:close()
          end
        end },
      { id = "ding", kind = "button", x = 8, y = 50, width = 100, text = i18n.t("menu.ding"),
        onPress = function()
          client.sound.play("block.note_block.bell", 1, 1.5)
          client.title.actionbar(text.of(i18n.t("menu.dinged"), { color = "aqua" }))
        end },
      { id = "close", kind = "button", x = 112, y = 50, width = 100, text = i18n.t("menu.close"),
        onPress = function() screen:close() end },
    },
    onClose = function() print("menu closed") end,
  }
end

events.on("key", function(id)
  if id == "menu" then openMenu() end
end)

-- /demo (when the server has no /demo) and /cakelua run demo
events.on("command", function(words, raw)
  if words[1] == "ding" then
    client.sound.play("block.note_block.bell", 1, 1.5)
  else
    openMenu()
  end
end)

print("demo started (" .. client.mode() .. ")")
