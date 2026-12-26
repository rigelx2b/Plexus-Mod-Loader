-- Plexus website home page bottom band, animated seamless loop that also tiles left to right (240x72). The page above
-- shows through a transparent sky; far hills, a grass line with trees and flowers, then dirt, stone with ores in the
-- logo colours, and the deepest rows darken into the footer's colour (#060708 in both modes).
-- Dark: fireflies drift and blink over the grass. Light: flowers sway. Both: ores glint.
-- Script params: theme=dark|light, out=<path without extension>, frames=120, ms=100
local W, H = 240, 72
local THEME = app.params["theme"] or "dark"
local N = tonumber(app.params["frames"] or "120")
local MS = tonumber(app.params["ms"] or "100")
local TAU = 2 * math.pi
local floor, sin, cos = math.floor, math.sin, math.cos

local function hex(h)
  return {tonumber(h:sub(2,3),16), tonumber(h:sub(4,5),16), tonumber(h:sub(6,7),16)}
end
local function hexs(list) local r = {} for i, h in ipairs(list) do r[i] = hex(h) end return r end
local function mix(c1, c2, t)
  return {floor(c1[1] + (c2[1]-c1[1])*t + 0.5), floor(c1[2] + (c2[2]-c1[2])*t + 0.5), floor(c1[3] + (c2[3]-c1[3])*t + 0.5)}
end

local BRAND = hexs{"#22d3ee", "#818cf8", "#c084fc"}
local WHITE = hex("#ffffff")
local FOOT = hex("#060708")                                 -- the footer, both modes

local P
if THEME == "dark" then
  P = {
    farHill = hexs{"#0e1024", "#12152e"},
    leaf = hexs{"#164344", "#0e2e31"}, trunk = hex("#0b0b18"),
    grass = hexs{"#23604f", "#184438"}, dirt = hexs{"#0f101f", "#0c0d1a", "#14152e"},
    stone = hexs{"#111226", "#0e0f20", "#16182f"},
    flower = hexs{"#c084fc", "#22d3ee", "#818cf8"},
    fly = hexs{"#fff2b3", "#b5f26b"},
    ore = 0.5,
  }
else
  P = {
    farHill = hexs{"#e4ecf6", "#d6e2f0"},
    leaf = hexs{"#6ea463", "#56864d"}, trunk = hex("#7a5a44"),
    grass = hexs{"#86bd6f", "#6ea55b"}, dirt = hexs{"#9b7657", "#8a6a4d", "#a8835f"},
    stone = hexs{"#7d7f8b", "#71737e", "#8a8c98"},
    flower = hexs{"#f472b6", "#facc15", "#ffffff"},
    ore = 0.7,
  }
end

local cur
local function inb(x, y) return x>=0 and x<W and y>=0 and y<H end
local function set(x, y, c) if c and inb(x, y) then cur[y*W+x] = c end end
local function setw(x, y, c) if c and y>=0 and y<H then cur[y*W + (x % W)] = c end end
local seed = 2711
local function rnd() seed = (seed * 1103515245 + 12345) % 2147483648; return seed / 2147483648 end

-- ---------- Static ground, built once (nil = transparent sky) ----------
local fg = {}
cur = fg
-- far hills: two soft silhouettes; periods divide W so the band tiles
local function hill(x, base, a1, p1, a2, p2, ph)
  return floor(base + a1 * sin(TAU * x / p1 + ph) + a2 * sin(TAU * x / p2 + 2 * ph) + 0.5)
end
local top = {}
for x = 0, W - 1 do
  local b = floor(x / 4) * 4
  top[x] = floor(36 + 2 * sin(TAU * b / 120 + 0.4) + 1.5 * sin(TAU * b / 48 + 1.0) + 0.5)
end
for x = 0, W - 1 do
  local h1 = hill(floor(x / 3) * 3, 22, 5, 240, 2, 60, 0.7)
  local h2 = hill(floor(x / 3) * 3, 28, 4, 120, 2, 40, 2.1)
  for y = h1, top[x] - 1 do set(x, y, P.farHill[1]) end
  for y = h2, top[x] - 1 do set(x, y, P.farHill[2]) end
end
-- ground layers
local DEEP0 = 52                                           -- first row of the fade into the footer
for x = 0, W - 1 do
  for y = top[x], H - 1 do
    local c
    local h = ((floor(x / 2) * 73856093) ~ (floor(y / 2) * 19349663)) % 100
    local depth = y - top[x]
    if y == top[x] then c = P.grass[1]
    elseif y == top[x] + 1 then c = ((x * 3) % 4 == 0) and P.grass[2] or P.dirt[1]
    elseif depth < 10 then c = (h < 12) and P.dirt[2] or ((h < 18) and P.dirt[3] or P.dirt[1])
    elseif depth < 13 then c = (h < 45) and P.stone[1] or P.dirt[1]
    else c = (h < 14) and P.stone[2] or ((h < 22) and P.stone[3] or P.stone[1]) end
    if y >= DEEP0 then
      -- darken into the footer colour in four steps, with an ordered dither between neighbouring steps
      local t = 4 * (y - DEEP0 + 1) / (H - DEEP0)
      local step = floor(t)
      local bayer = ({0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5})[(y % 4) * 4 + (x % 4) + 1] / 16
      if t - step > bayer then step = step + 1 end
      c = mix(c, FOOT, math.min(4, step) / 4)
    end
    set(x, y, c)
  end
  if x > 0 and top[x] < top[x-1] then for y = top[x], top[x-1] do set(x, y, P.grass[2]) end end
  if x > 0 and top[x] > top[x-1] then for y = top[x-1], top[x] do set(x - 1, y, P.grass[2]) end end
end
-- trees
local function spruce(x)
  local base = top[x + 1]
  set(x + 1, base - 1, P.trunk)
  for xx = x - 1, x + 3 do set(xx, base - 2, P.leaf[2]) end
  for xx = x, x + 2 do set(xx, base - 3, P.leaf[1]); set(xx, base - 4, P.leaf[2]) end
  set(x + 1, base - 5, P.leaf[1]); set(x + 1, base - 6, P.leaf[1])
end
local function oak(x)
  local base = top[x + 1]
  set(x + 1, base - 1, P.trunk); set(x + 1, base - 2, P.trunk)
  for y = base - 5, base - 3 do for xx = x, x + 2 do set(xx, y, (y == base - 5) and P.leaf[1] or P.leaf[2]) end end
  set(x + 1, base - 6, P.leaf[1])
end
local tx = 8
while tx < W - 8 do
  if rnd() < 0.5 then oak(tx) else spruce(tx) end
  tx = tx + 14 + floor(rnd() * 22)
end
-- ores
local ores = {}
for i = 1, 9 do
  local ox = 6 + floor((i - 1) * W / 9 + rnd() * 12)
  local oy = top[math.min(W - 1, ox)] + 15 + floor(rnd() * 5)
  ores[i] = {ox, oy, (i % 3) + 1}
  local c = mix(P.stone[1], BRAND[(i % 3) + 1], P.ore)
  for _, d in ipairs{{0,0},{1,0},{0,1},{1,1}} do set(ox + d[1], oy + d[2], c) end
end
-- flowers (positions only; drawn per frame)
local flowers = {}
for i = 1, 14 do
  local fx = floor(rnd() * W)
  flowers[i] = {x = fx, c = P.flower[(i % #P.flower) + 1], ph = rnd() * TAU}
end
-- fireflies: each drifts around a home point once per loop
local flies = {}
if P.fly then
  for i = 1, 9 do
    local hx = floor((i - 0.5) * W / 9)
    flies[i] = {x = hx, y = top[hx] - 6 - floor(rnd() * 8), ph = rnd() * TAU, k = 1 + (i % 2), blink = floor(rnd() * N)}
  end
end

-- ---------- Animated layers ----------
local function drawFlowers(f, T)
  for _, fl in ipairs(flowers) do
    local base = top[fl.x]
    local lean = (sin(T * 2 + fl.ph) > 0.4) and 1 or 0
    setw(fl.x, base - 1, P.grass[2])
    setw(fl.x + lean, base - 2, fl.c)
  end
end

local function drawFlies(f, T)
  for _, fl in ipairs(flies) do
    local x = fl.x + floor(6 * sin(T * fl.k + fl.ph) + 0.5)
    local y = fl.y + floor(2 * cos(T * 2 * fl.k + fl.ph) + 0.5)
    local b = (f - fl.blink) % N
    local on = (b % 30) < 18
    if on then
      setw(x, y, P.fly[1])
      if (b % 30) < 10 then setw(x + 1, y, P.fly[2]); setw(x - 1, y, P.fly[2]) end
    end
  end
end

local function drawOreGlints(f)
  local n = #ores
  for i, o in ipairs(ores) do
    local k = (f - floor((i - 1) * N / n)) % N
    if k < 8 then
      local ox, oy, br = o[1], o[2], BRAND[o[3]]
      local level = (k < 2 or k >= 6) and 1 or 2
      local c = mix(P.stone[1], br, math.min(1, P.ore + 0.3))
      for _, d in ipairs{{0,0},{1,0},{0,1},{1,1}} do setw(ox + d[1], oy + d[2], level == 2 and br or c) end
      if level == 2 then setw(ox, oy, WHITE) end
    end
  end
end

local function render(f)
  local T = TAU * f / N
  cur = {}
  for k, c in pairs(fg) do cur[k] = c end
  drawFlowers(f, T)
  if P.fly then drawFlies(f, T) end
  drawOreGlints(f)
  return cur
end

local strCache = {}
local CLEAR = string.char(0, 0, 0, 0)
local function toImage(buf)
  local img = Image(W, H, ColorMode.RGB)
  local parts = {}
  for i = 0, W*H - 1 do
    local c = buf[i]
    if c then
      local key = c[1]*65536 + c[2]*256 + c[3]
      local s = strCache[key]
      if not s then s = string.char(c[1], c[2], c[3], 255); strCache[key] = s end
      parts[i + 1] = s
    else
      parts[i + 1] = CLEAR
    end
  end
  img.bytes = table.concat(parts)
  return img
end

local spr = Sprite(W, H, ColorMode.RGB)
for i = 1, N do
  if i > 1 then spr:newEmptyFrame(i) end
  spr:newCel(spr.layers[1], i, toImage(render(i - 1)), Point(0, 0))
  spr.frames[i].duration = MS / 1000
end
local out = app.params["out"] or ("plexus_site_ground_anim_" .. THEME)
spr:saveAs(out .. ".aseprite")
spr:saveCopyAs(out .. ".gif")
local still = Sprite(W, H, ColorMode.RGB)
still:newCel(still.layers[1], 1, toImage(render(0)), Point(0, 0))
still:saveCopyAs(out .. "_still.png")
still:close()
