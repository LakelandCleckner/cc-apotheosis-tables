-- apothtest.lua: checks the cc_apoth_tables peripherals. Usage: apothtest <playerName>
local player = ...
if not player then print("Usage: apothtest <playerName>") return end

local function show(t, indent)
  indent = indent or ""
  for k, v in pairs(t) do
    if type(v) == "table" then
      print(indent .. tostring(k) .. ":")
      show(v, indent .. "  ")
    else
      print(indent .. tostring(k) .. " = " .. tostring(v))
    end
  end
end

local function run(kind, fn)
  local found = false
  for _, name in ipairs(peripheral.getNames()) do
    if peripheral.getType(name) == kind then
      found = true
      print("== " .. name)
      local ok, res = pcall(fn, peripheral.wrap(name))
      if ok then show(res or {}) else print("ERROR: " .. tostring(res)) end
      print("(press a key)") os.pullEvent("key")
    end
  end
  if not found then print("-- no " .. kind .. " found") end
end

run("apoth_enchanting_table", function(t) return { stats = t.getStats(), opts = t.getOptions(player) } end)
run("apoth_reforging_table", function(t) local o = t.getOptions(player)
  if o.options then for _, op in pairs(o.options) do op.result = op.result and op.result.displayName end end
  return o end)
run("apoth_augmenting_table", function(t) return t.getAffixes(player) end)
run("apoth_gem_cutting_table", function(t) return t.getRecipe() end)
