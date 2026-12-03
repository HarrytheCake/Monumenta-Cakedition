-- For other script packs. A pack that lists Hello in its manifest
--   requires: { packs: { hello: ">=1.0" } }
-- can load this file with require("hello:greet"). It runs inside that pack's own Lua state (a copy, nothing shared),
-- so it can't use Hello's own scripts/ modules.
local M = {}

---@param name string
---@return string
function M.greet(name)
  return "Hello, " .. tostring(name) .. "!"
end

return M
