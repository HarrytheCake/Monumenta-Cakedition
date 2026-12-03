-- A module of Hello's own: main.lua loads it with require("text").
local M = {}

---@param word string
---@param loud boolean
---@param style "plain"|"fancy"
---@return string
function M.greeting(word, loud, style)
  local s = word .. ", world!"
  if style == "fancy" then s = "~ " .. s .. " ~" end
  if loud then s = s:upper() end
  return s
end

return M
