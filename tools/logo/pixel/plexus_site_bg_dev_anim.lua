-- Plexus website "For developers" page background, animated seamless loop. Same style and size as the other site
-- backgrounds (240x150): a mod maker's workshop. Plank walls, two windows (night sky with twinkling stars / day sky
-- with drifting clouds), a hanging lantern that flickers, a workbench with a monitor whose code scrolls, crates and
-- loader-coloured blocks on the floor, and the Plexus cube floating over a pedestal with sparks circling it.
-- The left part stays plain wall, where the page text sits.
-- Script params: theme=dark|light, out=<path without extension>, frames=120, ms=100
local W, H = 240, 150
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

local BRAND = hexs{"#22d3ee", "#818cf8", "#c084fc"}      -- logo cyan, indigo, purple
local LOADER = hexs{"#3b82f6", "#22d3ee", "#f97316", "#f59e0b"} -- Fabric, Quilt, Forge, NeoForge
local WHITE = hex("#ffffff")

local P
if THEME == "dark" then
  P = {
    sky = hexs{"#060708", "#08091a", "#0c0e28", "#111437", "#171946"},
    star = hex("#3a3f6a"), starB = hex("#a9b3ee"),
    plank = hexs{"#141229", "#17152f", "#110f24"}, seam = hex("#0a0918"), knot = hex("#0d0b1e"),
    beam = hexs{"#2a1f19", "#1f1712"},
    floor = hexs{"#1a1530", "#16122a"}, floorLine = hex("#0c0a1c"),
    frame = hexs{"#3b2c24", "#2a1f19"},
    bench = hexs{"#4a3428", "#33241b", "#241912"},
    crate = hexs{"#3d2d22", "#2c2018", "#1f1611"},
    case = hexs{"#2d3150", "#22253f"}, screen = hex("#05060f"),
    code = hexs{"#22d3ee", "#c084fc", "#818cf8", "#4ade80", "#4b5070"},
    stone = hexs{"#2a2c48", "#202238", "#33365a"},
    metal = hexs{"#4a4f78", "#33375a"},
    flame = hexs{"#fff2b3", "#ffd166", "#ff9f43"}, glow = hex("#ff9f43"), glowA = 0.24,
    screenGlow = hex("#22d3ee"), screenGlowA = 0.12,
    block = 0.55,
  }
else
  P = {
    sky = hexs{"#f6f7f7", "#f0f4f8", "#e6f0f9", "#dbe9fa", "#cfe3fa"},
    cloud = hexs{"#ffffff", "#f2f5fb", "#dbe3f0"},
    plank = hexs{"#d8bf9c", "#e0c8a6", "#cfb592"}, seam = hex("#b4966f"), knot = hex("#bfa07a"),
    beam = hexs{"#9a7451", "#86613f"},
    floor = hexs{"#b8936b", "#ab875f"}, floorLine = hex("#8c6b4a"),
    frame = hexs{"#8a6440", "#6e4f33"},
    bench = hexs{"#9a6f47", "#7f5a38", "#664629"},
    crate = hexs{"#b08155", "#946a43", "#7a5636"},
    case = hexs{"#4a4f78", "#3a3e60"}, screen = hex("#141833"),
    code = hexs{"#22d3ee", "#c084fc", "#a5b4fc", "#4ade80", "#6b7099"},
    stone = hexs{"#9c9eaa", "#8f919d", "#acaeba"},
    metal = hexs{"#6b7088", "#555a70"},
    flame = hexs{"#fffbe0", "#ffd166", "#f2b33d"}, glow = hex("#ffd166"), glowA = 0.16,
    screenGlow = hex("#22d3ee"), screenGlowA = 0.08,
    block = 0.85,
  }
end

local cur
local function inb(x, y) return x>=0 and x<W and y>=0 and y<H end
local function set(x, y, c) if c and inb(x, y) then cur[y*W+x] = c end end
local function get(x, y) return cur[y*W+x] end
local function rect(x0, y0, x1, y1, c) for y = y0, y1 do for x = x0, x1 do set(x, y, c) end end end
local seed = 9127
local function rnd() seed = (seed * 1103515245 + 12345) % 2147483648; return seed / 2147483648 end

-- ---------- Layout ----------
local CEIL = 7          -- ceiling beam rows 0..CEIL-1
local FLOOR = 120       -- first floor row
local WINDOWS = {{x0 = 128, y0 = 18, x1 = 166, y1 = 58}, {x0 = 186, y0 = 18, x1 = 224, y1 = 58}}
local BENCH = {x0 = 136, x1 = 200, top = 103}
local SCREEN = {x0 = 151, y0 = 80, x1 = 178, y1 = 96}    -- monitor case; the screen is inset by 2
local LANTERN = {x = 100, y = 24}
local PED = {x0 = 210, x1 = 224, top = 106}
local CUBE = {x = 214, y = 84}

local function inPane(x, y)
  for _, w in ipairs(WINDOWS) do
    if x > w.x0 + 2 and x < w.x1 - 2 and y > w.y0 + 2 and y < w.y1 - 2 then
      local mx, my = floor((w.x0 + w.x1) / 2), floor((w.y0 + w.y1) / 2)
      if x ~= mx and x ~= mx + 1 and y ~= my and y ~= my + 1 then return true end
    end
  end
  return false
end

-- ---------- Static room, built once (window panes left empty, the sky shows through) ----------
local fg = {}
cur = fg
local plankShade = {}
for i = 0, W // 8 do plankShade[i] = (rnd() < 0.3) and 2 or ((rnd() < 0.3) and 3 or 1) end
for y = CEIL, FLOOR - 1 do
  for x = 0, W - 1 do
    if not inPane(x, y) then
      local c = P.plank[plankShade[x // 8]]
      if x % 8 == 7 then c = P.seam end
      -- planks are joined end to end every 37 rows, offset per plank
      if (y + (x // 8) * 13) % 37 == 0 and x % 8 ~= 7 then c = P.seam end
      set(x, y, c)
    end
  end
end
for i = 1, 22 do
  local kx, ky = floor(rnd() * W), CEIL + 4 + floor(rnd() * (FLOOR - CEIL - 8))
  if kx % 8 > 1 and kx % 8 < 6 and not inPane(kx, ky) then set(kx, ky, P.knot); set(kx, ky + 1, P.knot) end
end
-- ceiling beam and a rail under it
rect(0, 0, W - 1, CEIL - 2, P.beam[2])
rect(0, CEIL - 1, W - 1, CEIL - 1, P.beam[1])
for x = 0, W - 1, 24 do rect(x, 0, x + 1, CEIL - 1, P.beam[1]) end
-- floor: horizontal boards
for y = FLOOR, H - 1 do
  for x = 0, W - 1 do
    local row = (y - FLOOR) // 5
    local c = P.floor[(row % 2) + 1]
    if (y - FLOOR) % 5 == 0 then c = P.floorLine end
    if (x + row * 29) % 46 == 0 then c = P.floorLine end
    set(x, y, c)
  end
end
rect(0, FLOOR, W - 1, FLOOR, P.beam[1])
-- windows: frame, sill and mullions
for _, w in ipairs(WINDOWS) do
  for y = w.y0, w.y1 do for x = w.x0, w.x1 do
    if not inPane(x, y) then
      local edge = (x <= w.x0 + 2 or x >= w.x1 - 2 or y <= w.y0 + 2 or y >= w.y1 - 2)
      set(x, y, edge and ((x == w.x0 or y == w.y0) and P.frame[2] or P.frame[1]) or P.frame[1])
    end
  end end
  rect(w.x0 - 2, w.y1 + 1, w.x1 + 2, w.y1 + 2, P.frame[1])
  rect(w.x0 - 2, w.y1 + 3, w.x1 + 2, w.y1 + 3, P.frame[2])
end
-- a shelf between the windows with books
rect(170, 66, 182, 66, P.frame[1]); rect(170, 67, 182, 67, P.frame[2])
for i, c in ipairs{LOADER[1], LOADER[3], BRAND[3], LOADER[2], BRAND[2]} do
  local bx, hgt = 170 + (i - 1) * 2 + (i > 3 and 1 or 0), 6 + (i % 2)
  rect(bx, 66 - hgt, bx + 1, 65, mix(P.plank[1], c, P.block * 0.8))
end
-- workbench
rect(BENCH.x0, BENCH.top, BENCH.x1, BENCH.top + 1, P.bench[1])
rect(BENCH.x0, BENCH.top + 2, BENCH.x1, BENCH.top + 3, P.bench[2])
for _, lx in ipairs{BENCH.x0 + 2, BENCH.x1 - 4} do rect(lx, BENCH.top + 4, lx + 2, FLOOR - 1, P.bench[3]) end
rect(BENCH.x0 + 2, FLOOR - 6, BENCH.x1 - 2, FLOOR - 5, P.bench[3])
-- monitor case and stand
rect(SCREEN.x0, SCREEN.y0, SCREEN.x1, SCREEN.y1, P.case[1])
rect(SCREEN.x0, SCREEN.y1, SCREEN.x1, SCREEN.y1, P.case[2])
rect(SCREEN.x0 + 2, SCREEN.y0 + 2, SCREEN.x1 - 2, SCREEN.y1 - 2, P.screen)
rect(163, SCREEN.y1 + 1, 166, BENCH.top - 2, P.case[2])
rect(159, BENCH.top - 1, 170, BENCH.top - 1, P.case[1])
-- keyboard and a mug
rect(176, BENCH.top - 1, 190, BENCH.top - 1, P.case[2])
for x = 177, 189, 2 do set(x, BENCH.top - 1, P.case[1]) end
rect(193, BENCH.top - 4, 196, BENCH.top - 1, P.metal[1]); set(197, BENCH.top - 3, P.metal[1])
-- pedestal
rect(PED.x0, PED.top, PED.x1, FLOOR - 1, P.stone[1])
rect(PED.x0 - 1, PED.top, PED.x1 + 1, PED.top + 1, P.stone[3])
rect(PED.x0, PED.top + 2, PED.x1, PED.top + 2, P.stone[2])
for y = PED.top + 4, FLOOR - 1, 4 do rect(PED.x0, y, PED.x1, y, P.stone[2]) end
-- crates and loader blocks on the floor (left of centre, low, out of the text's way)
local function crate(x0, y1, s)
  local y0 = y1 - s + 1
  rect(x0, y0, x0 + s - 1, y1, P.crate[1])
  rect(x0, y0, x0 + s - 1, y0, P.crate[3]); rect(x0, y1, x0 + s - 1, y1, P.crate[3])
  rect(x0, y0, x0, y1, P.crate[3]); rect(x0 + s - 1, y0, x0 + s - 1, y1, P.crate[3])
  for i = 1, s - 2 do set(x0 + i, y0 + i, P.crate[2]); set(x0 + s - 1 - i, y0 + i, P.crate[2]) end
end
local function block(x0, y1, s, c)
  local y0 = y1 - s + 1
  local base = mix(P.plank[1], c, P.block)
  rect(x0, y0, x0 + s - 1, y1, base)
  rect(x0, y0, x0 + s - 1, y0, mix(base, WHITE, 0.3)); rect(x0, y0, x0, y1, mix(base, WHITE, 0.15))
  rect(x0, y1, x0 + s - 1, y1, mix(base, {0, 0, 0}, 0.3)); rect(x0 + s - 1, y0, x0 + s - 1, y1, mix(base, {0, 0, 0}, 0.3))
end
crate(96, FLOOR - 1, 12); crate(108, FLOOR - 1, 9); crate(99, FLOOR - 13, 9)
block(118, FLOOR - 1, 6, LOADER[1]); block(124, FLOOR - 1, 6, LOADER[2])
block(121, FLOOR - 7, 6, LOADER[3]); block(203, FLOOR - 1, 5, LOADER[4])
-- lantern chain
for y = CEIL, LANTERN.y - 4 do if y % 2 == 0 then set(LANTERN.x, y, P.metal[2]) end end

local skyIdx = {}
for y = 0, H-1 do skyIdx[y] = math.min(#P.sky, 1 + floor((y - 18) / 8)) ; if skyIdx[y] < 1 then skyIdx[y] = 1 end end

local stars = {}
local clouds = {}
if P.star then
  local PER = {20, 24, 30, 40, 60}                           -- all divide N=120
  local i = 0
  while #stars < 18 and i < 400 do
    i = i + 1
    local x, y = floor(rnd() * W), floor(rnd() * H)
    if inPane(x, y) then
      stars[#stars + 1] = {x = x, y = y, bright = rnd() < 0.3, per = PER[(#stars * 3) % #PER + 1], ph = (#stars * 7) % 20}
    end
  end
else
  clouds = {{x = 0, y = 26, w = 16}, {x = 60, y = 40, w = 12}}
end

-- code on the monitor: 12 lines of coloured runs, scrolling one line pitch (2 px) every N/24 frames
local CODE = {
  {0, {5, 1}, {6, 3}}, {2, {4, 2}, {8, 5}}, {2, {3, 1}, {5, 4}, {4, 5}}, {4, {9, 3}}, {4, {6, 5}, {5, 2}},
  {2, {2, 5}}, {0, {2, 5}}, {0, {7, 2}, {4, 3}}, {2, {5, 1}, {10, 5}}, {2, {6, 4}}, {0, {2, 5}}, {0, {0, 5}},
}
local function drawCode(f)
  local sx0, sy0 = SCREEN.x0 + 3, SCREEN.y0 + 3
  local rows = SCREEN.y1 - 3 - sy0          -- visible rows
  local cycle = #CODE * 2
  local off = floor(f * cycle / N) % cycle
  for r = 0, rows - 1 do
    local vy = (r + off) % cycle
    if vy % 2 == 0 then
      local line = CODE[vy // 2 + 1]
      local x = sx0 + line[1]
      for k = 2, #line do
        local len, ci = line[k][1], line[k][2]
        for i = 0, len - 1 do if x + i <= SCREEN.x1 - 3 then set(x + i, sy0 + r, P.code[ci]) end end
        x = x + len + 1
      end
    end
  end
  -- blinking cursor on the bottom line
  if (f // 5) % 2 == 0 then set(sx0 + 1, SCREEN.y1 - 4, WHITE) end
  -- glow of the screen on the wall and bench
  local cx, cy, R = (SCREEN.x0 + SCREEN.x1) / 2, (SCREEN.y0 + SCREEN.y1) / 2, 22
  for y = floor(cy - R), floor(cy + R) do for x = floor(cx - R), floor(cx + R) do
    if inb(x, y) and not inPane(x, y) and (x < SCREEN.x0 or x > SCREEN.x1 or y < SCREEN.y0 or y > SCREEN.y1) then
      local d = math.sqrt((x - cx)^2 + ((y - cy) * 1.3)^2)
      if d < R then set(x, y, mix(get(x, y), P.screenGlow, P.screenGlowA * (1 - d / R))) end
    end
  end end
end

local function drawLantern(f, T)
  local lx, ly = LANTERN.x, LANTERN.y
  local s = sin(T * 7) + 0.5 * sin(T * 17 + 1.3)
  local R = 18 + floor(2 * s + 0.5)
  for y = ly - R, ly + R do for x = lx - R, lx + R do
    if inb(x, y) and y >= CEIL and y < FLOOR and not inPane(x, y) then
      local d = math.sqrt((x - lx)^2 + (y - ly)^2)
      if d < R then set(x, y, mix(get(x, y), P.glow, P.glowA * (1 - d / R))) end
    end
  end end
  rect(lx - 2, ly - 3, lx + 2, ly - 3, P.metal[1])        -- cap
  set(lx, ly - 4, P.metal[1])
  rect(lx - 2, ly - 2, lx - 2, ly + 2, P.metal[2]); rect(lx + 2, ly - 2, lx + 2, ly + 2, P.metal[2])
  rect(lx - 2, ly + 3, lx + 2, ly + 3, P.metal[1])
  rect(lx - 1, ly - 2, lx + 1, ly + 2, mix(P.flame[3], P.metal[2], 0.55))
  set(lx, ly + 1, P.flame[2]); set(lx, ly, (s > 0) and P.flame[1] or P.flame[2])
  if s > 0.5 then set(lx, ly - 1, P.flame[3]) end
end

local function drawCube(f, T)
  local cx, cy = CUBE.x, CUBE.y + floor(2 * sin(T) + 0.5)
  -- shadow on the pedestal, smaller when the cube is high
  local sw = (cy < CUBE.y) and 2 or 3
  rect(cx + 3 - sw, PED.top - 1, cx + 3 + sw, PED.top - 1, P.stone[2])
  for dy = 0, 2 do for dx = 3 - dy, 3 + dy do set(cx + dx, cy + dy, BRAND[3]) end end
  for dy = 3, 7 do
    for dx = 0, 2 do set(cx + dx, cy + dy, BRAND[1]) end
    for dx = 4, 6 do set(cx + dx, cy + dy, BRAND[2]) end
    set(cx + 3, cy + dy, mix(BRAND[2], WHITE, 0.25))
  end
  set(cx + 3, cy + 3, WHITE)
  -- four sparks circling once per loop
  for k = 0, 3 do
    local a = T + k * TAU / 4
    local px, py = cx + 3 + floor(10 * cos(a) + 0.5), cy + 4 + floor(4 * sin(a) + 0.5)
    local c = BRAND[(k % 3) + 1]
    if sin(a) > 0 or math.abs(cos(a)) > 0.6 then           -- behind the cube: hidden
      set(px, py, (f + k * 3) % 6 < 3 and WHITE or c)
    end
  end
end

local function drawSky(f)
  for _, s in ipairs(stars) do
    local v = (f + s.ph) % s.per
    local half = s.per // 2
    if s.bright then
      if not (v >= half and v < half + 2) then set(s.x, s.y, P.starB) else set(s.x, s.y, P.star) end
    elseif v < 2 then set(s.x, s.y, P.starB) elseif not (v >= half and v < half + 3) then set(s.x, s.y, P.star) end
  end
  if P.cloud then
    local x0 = WINDOWS[1].x0
    local span = WINDOWS[2].x1 - x0 + 30
    for _, c in ipairs(clouds) do
      local cx = x0 - 20 + (c.x + floor(f * span / N)) % span
      for y = c.y, c.y + 3 do for x = cx, cx + c.w - 1 do
        local ok = (y == c.y and x > cx + 2 and x < cx + c.w - 3) or (y > c.y and y < c.y + 3) or (y == c.y + 3 and x > cx + 1 and x < cx + c.w - 2)
        if ok and inPane(x, y) then set(x, y, (y == c.y + 3) and P.cloud[3] or ((y == c.y) and P.cloud[1] or P.cloud[2])) end
      end end
    end
  end
end

local function render(f)
  local T = TAU * f / N
  cur = {}
  for y = 0, H-1 do local c = P.sky[skyIdx[y]] for x = 0, W-1 do cur[y*W+x] = c end end
  drawSky(f)
  for k, c in pairs(fg) do cur[k] = c end
  drawLantern(f, T)
  drawCode(f)
  drawCube(f, T)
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
local out = app.params["out"] or ("plexus_site_bg_dev_anim_" .. THEME)
spr:saveAs(out .. ".aseprite")
spr:saveCopyAs(out .. ".gif")
local still = Sprite(W, H, ColorMode.RGB)
still:newCel(still.layers[1], 1, toImage(render(0)), Point(0, 0))
still:saveCopyAs(out .. "_still.png")
still:close()
