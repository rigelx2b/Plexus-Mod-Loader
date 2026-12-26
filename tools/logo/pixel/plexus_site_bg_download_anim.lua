-- Plexus website download page background, animated seamless loop. Same style and size as plexus_site_bg_anim.lua
-- (240x150, x8 = 1920x1200), but a cut-away scene: a thin strip of sky and surface on top, and underground a mine
-- tunnel where a minecart carries the Plexus cube from left to right (exactly one wrap per loop), torches flicker
-- and ores glint. Dark: night sky with twinkling stars. Light: day sky with drifting clouds.
-- Script params: theme=dark|light, out=<path without extension>, frames=240, ms=100
local W, H = 240, 150
local THEME = app.params["theme"] or "dark"
local N = tonumber(app.params["frames"] or "240")
local MS = tonumber(app.params["ms"] or "100")
local TAU = 2 * math.pi
local floor, sin = math.floor, math.sin

local function hex(h)
  return {tonumber(h:sub(2,3),16), tonumber(h:sub(4,5),16), tonumber(h:sub(6,7),16)}
end
local function hexs(list) local r = {} for i, h in ipairs(list) do r[i] = hex(h) end return r end
local function mix(c1, c2, t)
  return {floor(c1[1] + (c2[1]-c1[1])*t + 0.5), floor(c1[2] + (c2[2]-c1[2])*t + 0.5), floor(c1[3] + (c2[3]-c1[3])*t + 0.5)}
end

local BRAND = hexs{"#22d3ee", "#818cf8", "#c084fc"}      -- logo cyan, indigo, purple
local WHITE = hex("#ffffff")

local P
if THEME == "dark" then
  P = {
    sky = hexs{"#060708", "#08091a", "#0c0e28", "#111437", "#171946"},
    star = hex("#3a3f6a"), starB = hex("#a9b3ee"),
    leaf = hexs{"#164344", "#0e2e31"}, trunk = hex("#0b0b18"),
    grass = hexs{"#23604f", "#184438"}, dirt = hexs{"#0d0e1c", "#0a0b17", "#11122a"},
    stone = hexs{"#13142c", "#101126", "#181a36"},
    wall = hexs{"#08091a", "#0a0b1f"},
    beam = hexs{"#3b2c24", "#2a1f19"}, rail = hex("#7c84b8"), tie = hex("#2a1f19"),
    cart = hexs{"#4a4f78", "#33375a", "#262944"}, wheel = hex("#a9b3ee"),
    flame = hexs{"#fff2b3", "#ffd166", "#ff9f43"}, glow = hex("#ff9f43"), glowA = 0.22,
    ore = 0.55,
  }
else
  P = {
    sky = hexs{"#f6f7f7", "#f0f4f8", "#e6f0f9", "#dbe9fa", "#cfe3fa"},
    cloud = hexs{"#ffffff", "#f2f5fb", "#dbe3f0"},
    leaf = hexs{"#6ea463", "#56864d"}, trunk = hex("#7a5a44"),
    grass = hexs{"#86bd6f", "#6ea55b"}, dirt = hexs{"#9b7657", "#8a6a4d", "#a8835f"},
    stone = hexs{"#8f919d", "#83858f", "#9c9eaa"},
    wall = hexs{"#5d5f6c", "#666876"},
    beam = hexs{"#8a6440", "#6e4f33"}, rail = hex("#c9ccd6"), tie = hex("#6e4f33"),
    cart = hexs{"#6b7088", "#555a70", "#444859"}, wheel = hex("#2f3242"),
    flame = hexs{"#fffbe0", "#ffd166", "#f2b33d"}, glow = hex("#ffd166"), glowA = 0.16,
    ore = 0.75,
  }
end

local cur
local function inb(x, y) return x>=0 and x<W and y>=0 and y<H end
local function set(x, y, c) if c and inb(x, y) then cur[y*W+x] = c end end
local function setw(x, y, c) if c and y>=0 and y<H then cur[y*W + (x % W)] = c end end
local function get(x, y) return cur[y*W+x] end
local seed = 4813
local function rnd() seed = (seed * 1103515245 + 12345) % 2147483648; return seed / 2147483648 end

-- ---------- Layout ----------
local SURF = 34                  -- mean surface height
local TUN_TOP, TUN_BOT = 92, 117 -- tunnel interior rows (floor row = TUN_BOT)
local RAIL_Y = TUN_BOT - 2

local stars = {}
if P.star then
  local PER = {24, 30, 40, 48, 60, 80}                      -- all divide N=240
  for i = 1, 26 do
    stars[i] = {x = floor(rnd()*W), y = floor(rnd()*(SURF - 8)), bright = rnd() < 0.25,
                per = PER[(i * 5) % #PER + 1], ph = (i * 37) % 24}
  end
end
local clouds = {}
if P.cloud then
  for i, c in ipairs{{150,8,22},{40,16,14},{210,20,12}} do clouds[i] = {x = c[1], y = c[2], w = c[3]} end
end

-- ---------- Static ground, built once ----------
local fg = {}
cur = fg
local top = {}
for x = 0, W-1 do
  local b = floor(x / 4)
  top[x] = floor(SURF + 3*sin(b*0.33 + 0.4) + 2*sin(b*0.9 + 1.0) + 0.5)
end
for x = 0, W-1 do
  for y = top[x], H-1 do
    local c
    if y == top[x] then c = P.grass[1]
    elseif y == top[x] + 1 then c = ((x * 3) % 4 == 0) and P.grass[2] or P.dirt[1]
    else
      local h = ((floor(x / 2) * 73856093) ~ (floor(y / 2) * 19349663)) % 100
      local depth = y - top[x]
      if depth < 16 then
        c = (h < 12) and P.dirt[2] or ((h < 18) and P.dirt[3] or P.dirt[1])
      elseif depth < 19 then
        c = (h < 45) and P.stone[1] or P.dirt[1]           -- ragged dirt / stone edge
      else
        c = (h < 14) and P.stone[2] or ((h < 22) and P.stone[3] or P.stone[1])
      end
    end
    set(x, y, c)
  end
  if x > 0 and top[x] < top[x-1] then for y = top[x], top[x-1] do set(x, y, P.grass[2]) end end
  if x > 0 and top[x] > top[x-1] then for y = top[x-1], top[x] do set(x - 1, y, P.grass[2]) end end
end
-- trees on the surface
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
local tx = 6
while tx < W - 6 do
  if rnd() < 0.5 then oak(tx) else spruce(tx) end
  tx = tx + 9 + floor(rnd() * 16)
end
-- the tunnel: a carved band with a darker back wall, a wavy roof, a floor and rails
local roof = {}
for x = 0, W-1 do roof[x] = TUN_TOP + floor(1.5*sin(x*0.11) + 1.2*sin(x*0.37 + 1.3) + 0.5) end
for x = 0, W-1 do
  for y = roof[x], TUN_BOT - 1 do
    local h = ((floor(x / 3) * 83492791) ~ (floor(y / 3) * 2654435761)) % 100
    set(x, y, (h < 30) and P.wall[2] or P.wall[1])
  end
  set(x, TUN_BOT, P.stone[2])
end
for x = 0, W-1 do
  if x % 4 == 0 or x % 4 == 1 then set(x, RAIL_Y + 1, P.tie) end
  set(x, RAIL_Y, P.rail)
end
-- wooden supports every 48 px (divides W, so the scene tiles)
local POSTS = {}
for px = 20, W - 1, 48 do POSTS[#POSTS + 1] = px end
for _, px in ipairs(POSTS) do
  for y = roof[px] - 1, RAIL_Y - 1 do set(px, y, P.beam[1]); set(px + 1, y, P.beam[2]) end
  for x = px - 3, px + 4 do set(x, roof[px] - 1, P.beam[1]); set(x, roof[px], P.beam[2]) end
end
-- ores in the stone above and below the tunnel
local ores = {{14,70,1},{52,82,3},{88,64,2},{122,78,1},{158,68,3},{196,84,2},{228,72,1},
              {34,128,2},{74,138,1},{110,131,3},{146,140,2},{184,127,1},{218,136,3}}
for _, o in ipairs(ores) do
  local c = mix(P.stone[1], BRAND[o[3]], P.ore)
  for _, d in ipairs{{0,0},{1,0},{0,1},{1,1}} do set(o[1] + d[1], o[2] + d[2], c) end
  set(o[1], o[2], mix(P.stone[1], BRAND[o[3]], math.min(1, P.ore + 0.3)))
end

local skyIdx = {}
for y = 0, H-1 do skyIdx[y] = math.min(#P.sky, 1 + floor(y / 7)) end

-- ---------- Animated layers ----------
local function drawStars(f)
  for _, s in ipairs(stars) do
    local v = (f + s.ph) % s.per
    local half = floor(s.per / 2)
    if s.bright then
      if v >= half and v < half + 2 then set(s.x, s.y, P.star) else set(s.x, s.y, P.starB) end
    else
      if v < 2 then set(s.x, s.y, P.starB) elseif not (v >= half and v < half + 3) then set(s.x, s.y, P.star) end
    end
  end
end

local function drawClouds(f)
  local off = floor(f * W / N)
  for _, c in ipairs(clouds) do
    local cx, cy, w = c.x + off, c.y, c.w
    for x = cx + 2, cx + w - 3 do setw(x, cy, P.cloud[1]) end
    for y = cy + 1, cy + 2 do for x = cx, cx + w - 1 do setw(x, y, (y == cy + 1) and P.cloud[1] or P.cloud[2]) end end
    for x = cx + 2, cx + w - 3 do setw(x, cy + 3, P.cloud[3]) end
  end
end

-- torches on each support: a flickering flame and a soft light on the back wall
local function drawTorches(f, T)
  for i, px in ipairs(POSTS) do
    local tx2, ty = px + 2, roof[px] + 9
    local s = sin(T*(13 + i) + i*1.9) + 0.5*sin(T*(29 + 2*i) + i)
    local R = 9 + floor(1.5 * s + 0.5)
    for y = ty - R, ty + R do for x = tx2 - R, tx2 + R do
      if inb(x, y) and y > roof[x] and y < RAIL_Y then
        local d = math.sqrt((x - tx2)^2 + (y - ty)^2)
        if d < R then set(x, y, mix(get(x, y), P.glow, P.glowA * (1 - d / R))) end
      end
    end end
    set(tx2, ty, P.beam[2]); set(tx2, ty + 1, P.beam[2])     -- stick
    set(tx2, ty - 1, P.flame[2]); set(tx2, ty - 2, (s > 0) and P.flame[1] or P.flame[3])
    if s > 0.6 then set(tx2, ty - 3, P.flame[3]) end
  end
end

-- the minecart with the Plexus cube: 14 px wide, one wrap per loop
local function drawCart(f)
  local x0 = floor(f * W / N) - 14
  local yb = RAIL_Y - 1                                    -- wheel row
  local bob = (floor(f / 3) % 4 == 0) and 1 or 0           -- rail joints
  local by = yb - 1 - bob
  -- cube (7 wide) sitting in the cart: top purple, left cyan, right indigo, white core glint
  local cx, cy = x0 + 3, by - 9
  for dy = 0, 2 do for dx = 3 - dy, 3 + dy do setw(cx + dx, cy + dy, BRAND[3]) end end
  for dy = 3, 7 do
    for dx = 0, 2 do setw(cx + dx, cy + dy, BRAND[1]) end
    for dx = 4, 6 do setw(cx + dx, cy + dy, BRAND[2]) end
    setw(cx + 3, cy + dy, mix(BRAND[2], WHITE, 0.25))
  end
  setw(cx + 3, cy + 3, WHITE)
  -- cart body
  for dx = 0, 13 do setw(x0 + dx, by - 4, P.cart[1]) end
  for dy = 3, 1, -1 do
    for dx = 1, 12 do setw(x0 + dx, by - dy, (dx == 1 or dx == 12) and P.cart[1] or P.cart[2]) end
  end
  for dx = 2, 11 do setw(x0 + dx, by, P.cart[3]) end
  -- wheels turn: the bright spoke moves round
  local spin = floor(f / 2) % 2
  for _, wx in ipairs{x0 + 3, x0 + 10} do
    setw(wx, yb - bob + 1, P.cart[3]); setw(wx + 1, yb - bob + 1, P.cart[3])
    setw(wx + spin, yb - bob + 1, P.wheel)
  end
end

local function drawOreGlints(f)
  local n = #ores
  for i, o in ipairs(ores) do
    local k = (f - floor((i - 1) * N / n) - 7) % N
    if k < 8 then
      local ox, oy, br = o[1], o[2], BRAND[o[3]]
      local level = (k < 2 or k >= 6) and 1 or 2
      local c = mix(P.stone[1], br, math.min(1, P.ore + 0.3))
      for _, d in ipairs{{0,0},{1,0},{0,1},{1,1}} do set(ox + d[1], oy + d[2], level == 2 and br or c) end
      if level == 2 then
        set(ox, oy, WHITE)
        local arm = mix(br, WHITE, 0.4)
        for _, d in ipairs{{-1,0},{2,1},{1,-1},{0,2}} do set(ox + d[1], oy + d[2], arm) end
      end
    end
  end
end

local function render(f)
  local T = TAU * f / N
  cur = {}
  for y = 0, H-1 do local c = P.sky[skyIdx[y]] for x = 0, W-1 do cur[y*W+x] = c end end
  if P.star then drawStars(f) end
  if P.cloud then drawClouds(f) end
  for k, c in pairs(fg) do cur[k] = c end
  drawTorches(f, T)
  drawCart(f)
  drawOreGlints(f)
  return cur
end

local strCache = {}
local function toImage(buf)
  local img = Image(W, H, ColorMode.RGB)
  local parts = {}
  for i = 0, W*H - 1 do
    local c = buf[i]
    local key = c[1]*65536 + c[2]*256 + c[3]
    local s = strCache[key]
    if not s then s = string.char(c[1], c[2], c[3], 255); strCache[key] = s end
    parts[i + 1] = s
  end
  local ok = pcall(function() img.bytes = table.concat(parts) end)
  if not ok then
    for y = 0, H-1 do for x = 0, W-1 do
      local c = buf[y*W+x]
      img:drawPixel(x, y, app.pixelColor.rgba(c[1], c[2], c[3], 255))
    end end
  end
  return img
end

local spr = Sprite(W, H, ColorMode.RGB)
for i = 1, N do
  if i > 1 then spr:newEmptyFrame(i) end
  spr:newCel(spr.layers[1], i, toImage(render(i - 1)), Point(0, 0))
  spr.frames[i].duration = MS / 1000
end
local out = app.params["out"] or ("plexus_site_bg_download_anim_" .. THEME)
spr:saveAs(out .. ".aseprite")
spr:saveCopyAs(out .. ".gif")
-- the first frame as a still PNG (reduced motion)
local still = Sprite(W, H, ColorMode.RGB)
still:newCel(still.layers[1], 1, toImage(render(0)), Point(0, 0))
still:saveCopyAs(out .. "_still.png")
still:close()
