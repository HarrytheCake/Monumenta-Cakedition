-- A ComputerCraft-style terminal on a pack screen: a Lua prompt with line editing, history and colours.
-- Type a Lua expression or statement and press Enter; `print` writes to the terminal. Commands: help, clear,
-- colors, history, exit. Keys: ← → Home End Backspace Delete, ↑ ↓ history, Ctrl+V paste, Ctrl+C drop the line,
-- Ctrl+L clear. The code runs in this pack's sandbox: a loop that never ends trips the CPU limit and stops the pack
-- (start it again with ⟳ in /cakelua).

local COLS, ROWS = 51, 19
local PROMPT = "> "
local colors = client.screen.colors

local screen, term
local chars, pos = {}, 0     -- the line being typed (one string per character) and the cursor (characters before it)
local history = storage.global.get("history") or {}
local browse                 -- index into history while ↑/↓ browse it
local MAX_HISTORY = 50

-- region output

local function split(s)
  local t = {}
  for ch in tostring(s):gmatch(utf8.charpattern) do t[#t + 1] = ch end
  return t
end

local function newLine()
  local _, y = term.getCursorPos()
  if y >= ROWS then
    term.scroll(1)
    term.setCursorPos(1, ROWS)
  else
    term.setCursorPos(1, y + 1)
  end
end

-- writes text in a colour, wrapping at the right edge, then starts a new line
local function out(text, colour)
  term.setTextColor(colour or colors.white)
  for piece in (tostring(text) .. "\n"):gmatch("(.-)\n") do
    local cs = split(piece)
    local i = 1
    repeat
      local x = term.getCursorPos()
      local room = COLS - x + 1
      term.write(table.concat(cs, "", i, math.min(#cs, i + room - 1)))
      i = i + room
      newLine()
    until i > #cs
  end
end

local function show(v)
  if type(v) == "string" then return string.format("%q", v) end
  if type(v) ~= "table" then return tostring(v) end
  local parts, n = {}, 0
  for k, x in pairs(v) do
    n = n + 1
    if n > 8 then parts[#parts + 1] = "..." break end
    parts[#parts + 1] = (type(k) == "string" and k or "[" .. tostring(k) .. "]") .. " = " .. (type(x) == "table" and "{...}" or show(x))
  end
  return "{ " .. table.concat(parts, ", ") .. " }"
end

-- endregion
-- region the input line

local function drawLine()
  local _, y = term.getCursorPos()
  term.setCursorPos(1, y)
  term.setBackgroundColor(colors.black)
  term.clearLine()
  term.setTextColor(colors.yellow)
  term.write(PROMPT)
  local room = COLS - #PROMPT - 1
  local first = math.max(0, pos - room)           -- scroll the line sideways when it's wider than the terminal
  term.setTextColor(colors.white)
  term.write(table.concat(chars, "", first + 1, math.min(#chars, first + room + 1)))
  term.setCursorPos(#PROMPT + pos - first + 1, y)
end

local function setLine(text)
  chars = split(text or "")
  pos = #chars
  drawLine()
end

local function insert(text)
  for _, ch in ipairs(split(text)) do
    pos = pos + 1
    table.insert(chars, pos, ch)
  end
  drawLine()
end

-- endregion
-- region running a line

local commands = {}

function commands.help()
  out("Type Lua and press Enter, e.g.  1 + 2  or  print(client.player.get().name)", colors.lightGray)
  out("Commands: help, clear, colors, history, exit", colors.lightGray)
  out("Keys: arrows, Home/End, Backspace/Delete, Up/Down history,", colors.lightGray)
  out("      Ctrl+V paste, Ctrl+C drop the line, Ctrl+L clear, Esc close", colors.lightGray)
end

function commands.clear()
  term.setBackgroundColor(colors.black)
  term.clear()
  term.setCursorPos(1, 1)
end

function commands.colors()
  local names = { "white", "orange", "magenta", "lightBlue", "yellow", "lime", "pink", "gray",
    "lightGray", "cyan", "purple", "blue", "brown", "green", "red", "black" }
  local hex = "0123456789abcdef"
  for i, name in ipairs(names) do
    local d = hex:sub(i, i)
    local label = string.format(" %-10s", name)
    term.blit("  " .. label, "00" .. string.rep((i <= 7 or i == 9) and "f" or "0", #label), d .. d .. string.rep(d, #label))
    newLine()
  end
end

function commands.history()
  for i, line in ipairs(history) do out(string.format("%3d  %s", i, line), colors.lightGray) end
end

function commands.exit()
  screen:close()
end

local env = setmetatable({
  print = function(...)
    local t = {}
    for i = 1, select("#", ...) do t[i] = tostring((select(i, ...))) end
    out(table.concat(t, "  "))
  end,
}, { __index = _G })

local function run(line)
  local word = line:match("^%s*(%S+)%s*$")
  if word and commands[word] then
    commands[word]()
    return
  end
  local fn, err = load("return " .. line, "=lua", "t", env)
  if not fn then fn, err = load(line, "=lua", "t", env) end
  if not fn then
    out(err, colors.red)
    return
  end
  local results = table.pack(pcall(fn))
  if not results[1] then
    out(tostring(results[2]), colors.red)
  elseif results.n > 1 then
    local shown = {}
    for i = 2, results.n do shown[#shown + 1] = show(results[i]) end
    out(table.concat(shown, ", "), colors.lime)
  end
end

local function enter()
  local line = table.concat(chars)
  term.setCursorPos(#PROMPT + #chars + 1, select(2, term.getCursorPos()))
  newLine()
  browse = nil
  if line:match("%S") then
    if history[#history] ~= line then
      history[#history + 1] = line
      if #history > MAX_HISTORY then table.remove(history, 1) end
      storage.global.set("history", history)
    end
    run(line)
  end
  if screen:isOpen() then setLine("") end
end

-- endregion
-- region keys

local function onKey(_, key, held, mods)
  if mods.ctrl and key == "c" then
    term.setTextColor(colors.red)
    term.setCursorPos(#PROMPT + #chars + 1, select(2, term.getCursorPos()))
    term.write("^C")
    newLine()
    setLine("")
  elseif mods.ctrl and key == "l" then
    commands.clear()
    drawLine()
  elseif key == "enter" then
    enter()
  elseif key == "backspace" and pos > 0 then
    table.remove(chars, pos)
    pos = pos - 1
    drawLine()
  elseif key == "delete" and pos < #chars then
    table.remove(chars, pos + 1)
    drawLine()
  elseif key == "left" then
    pos = math.max(0, pos - 1)
    drawLine()
  elseif key == "right" then
    pos = math.min(#chars, pos + 1)
    drawLine()
  elseif key == "home" then
    pos = 0
    drawLine()
  elseif key == "end" then
    pos = #chars
    drawLine()
  elseif key == "tab" then
    insert("  ")
  elseif key == "up" and #history > 0 then
    browse = math.max(1, (browse or #history + 1) - 1)
    setLine(history[browse])
  elseif key == "down" and browse then
    browse = browse + 1
    if browse > #history then
      browse = nil
      setLine("")
    else
      setLine(history[browse])
    end
  end
end

local function onChar(_, ch)
  insert(ch)
end

local function onPaste(_, text)
  insert(text:match("^[^\r\n]*"))
end

-- a click on the input line moves the cursor there
local function onClick(_, button, x, y)
  local _, cy = term.getCursorPos()
  if button == 1 and y == cy then
    local first = math.max(0, pos - (COLS - #PROMPT - 1))
    pos = math.max(0, math.min(#chars, x - #PROMPT - 1 + first))
    drawLine()
  end
end

-- endregion

local function open()
  screen = client.screen.open{
    title = i18n.t("title"),
    width = COLS * 6, height = ROWS * 9,
    widgets = {
      { id = "term", kind = "terminal", x = 0, y = 0, cols = COLS, rows = ROWS,
        onKey = onKey, onChar = onChar, onPaste = onPaste, onClick = onClick },
    },
  }
  term = screen:term("term")
  term.setCursorBlink(true)
  commands.clear()
  out("CakeLua Terminal " .. cakelua.version .. "  (" .. client.mode() .. " mode)", colors.yellow)
  out("Type help for help.", colors.lightGray)
  chars, pos, browse = {}, 0, nil
  drawLine()
end

events.on("key", function(id)
  if id == "open" then open() end
end)

-- /terminal (when the server has no /terminal) and /cakelua run terminal
events.on("command", function()
  open()
end)
