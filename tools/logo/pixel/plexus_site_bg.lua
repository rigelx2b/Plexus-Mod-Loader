-- Plexus website hero background, chunky Minecraft mood. 240x150 (x8 = 1920x1200): one pixel reads as one block.
-- Dark = night with a blocky aurora in the brand gradient (cyan -> indigo -> purple); light = day.
-- Brand-coloured ores sit in the dirt. The left-middle (hero text) stays calm.
-- Script params: theme=dark|light, out=<path without extension>
local W, H = 240, 150
local THEME = app.params["theme"] or "dark"

local function hex(h)
  return {tonumber(h:sub(2,3),16), tonumber(h:sub(4,5),16), tonumber(h:sub(6,7),16)}
end
local function hexs(list) local r = {} for i, h in ipairs(list) do r[i] = hex(h) end return r end
local function clamp(v) if v < 0 then return 0 elseif v > 1 then return 1 end return v end
local function mix(c1, c2, t)
  return {math.floor(c1[1] + (c2[1]-c1[1])*t + 0.5), math.floor(c1[2] + (c2[2]-c1[2])*t + 0.5), math.floor(c1[3] + (c2[3]-c1[3])*t + 0.5)}
end

local BRAND = hexs{"#22d3ee", "#818cf8", "#c084fc"}      -- logo cyan, indigo, purple

local P
if THEME == "dark" then
  P = {
    -- stepped sky bands, top = site background (#060708)
    sky = hexs{"#060708", "#08091a", "#0c0e28", "#111437", "#171946", "#1e1d55", "#262363", "#2f2970"},
    star = hex("#3a3f6a"), starB = hex("#a9b3ee"),
    aurora = 0.42,
    orb = hexs{"#e4ecff", "#c3d1f5", "#a3b2e4"}, halo = hexs{"#2b2b78", "#363a92"},
    cloud = hexs{"#2b2d70", "#22245c", "#1a1b4a"},
    far = hex("#1c1b4c"), farTop = hex("#2c2b6c"), snow = hex("#8a92d4"),
    mid = hex("#110f2c"), midTop = hex("#1e2350"),
    leaf = hexs{"#164344", "#0e2e31"}, trunk = hex("#0b0b18"),
    grass = hexs{"#23604f", "#184438"}, dirt = hexs{"#0d0e1c", "#0a0b17", "#11122a"},
    ore = 0.55,
  }
else
  P = {
    sky = hexs{"#f6f7f7", "#f0f4f8", "#e6f0f9", "#dbe9fa", "#cfe3fa", "#c3dcf8", "#b7d4f6", "#accdf3"},
    aurora = nil,
    orb = hexs{"#fff6cf", "#ffd166", "#f2b33d"}, halo = hexs{"#fbefcb", "#f8e3a6"},
    cloud = hexs{"#ffffff", "#f2f5fb", "#dbe3f0"},
    far = hex("#b4c1e4"), farTop = hex("#c8d3ef"), snow = hex("#ffffff"),
    mid = hex("#8db389"), midTop = hex("#a7cb9a"),
    leaf = hexs{"#6ea463", "#56864d"}, trunk = hex("#7a5a44"),
    grass = hexs{"#86bd6f", "#6ea55b"}, dirt = hexs{"#9b7657", "#8a6a4d", "#a8835f"},
    ore = 0.75,
  }
end

local buf = {}
local function inb(x, y) return x>=0 and x<W and y>=0 and y<H end
local function set(x, y, c) if c and inb(x, y) then buf[y*W+x] = c end end
local function get(x, y) return buf[y*W+x] end
local seed = 2611
local function rnd() seed = (seed * 1103515245 + 12345) % 2147483648; return seed / 2147483648 end

-- ---------- Sky: hard stepped bands, long calm top ----------
local bandStart = 22
for y = 0, H-1 do
  local i = 1
  if y >= bandStart then i = math.min(#P.sky, 2 + math.floor(((y - bandStart) / (H - 40 - bandStart))^1.3 * (#P.sky - 1))) end
  for x = 0, W-1 do
    local c = P.sky[i]
    -- one checker row between bands keeps the steps soft but square
    set(x, y, c)
  end
end

-- stars (dark)
if P.star then
  for i = 1, 60 do
    local x, y = math.floor(rnd()*W), math.floor(rnd()*80)
    set(x, y, (rnd() < 0.2) and P.starB or P.star)
  end
end

-- ---------- Aurora curtains (dark) ----------
-- A bright lower hem that rises into vertical rays, cyan at the hem -> indigo -> purple at the tips (brand colours,
-- in the order a real aurora goes green -> violet). Solid stepped tones only; 2px columns keep it blocky.
if P.aurora then
  local TONES = {          -- index 1 = hem (bottom) ... 6 = ray tips
    hex("#1d6f8c"), hex("#1a5579"), hex("#1f3f72"), hex("#25306a"), hex("#29265f"), hex("#201c4f"),
  }
  local DIM = {            -- the fold behind: same ramp, darker
    hex("#1f7f9e"), hex("#1a5f88"), hex("#22437f"), hex("#2a2d72"), hex("#2c2462"), hex("#211c50"),
  }
  local function ray(seedv) return 0.5 + 0.5*math.sin(seedv*12.9898) * math.cos(seedv*4.1414) end
  local function curtain(tones, hemY, amp, phase, hBase, hVar, x0)
    for gx = x0, W - 1, 2 do
      local g = math.floor(gx / 2)
      local yb = math.floor(hemY + amp*math.sin(g*0.07 + phase) + (amp*0.4)*math.sin(g*0.19 + phase*2) + 0.5)
      local h = math.floor(hBase + hVar*ray(g + phase*10) + 4*math.sin(g*0.11 + phase) + 0.5)
      if h > 0 then
        for x = gx, math.min(gx + 1, W - 1) do
          for k = 0, h - 1 do
            local y = yb - k
            local idx
            if k == 0 then idx = 1
            elseif k <= 2 then idx = 2
            else idx = 3 + math.floor((k - 3) / math.max(1, (h - 3)) * 3) end
            set(x, y, tones[math.min(6, idx)])
          end
        end
      end
    end
  end
  -- (single curtain: a second fold left sky-coloured holes between the two)
  curtain(TONES, 46, 4, 0.6, 10, 10, 96)   -- main curtain
end

-- ---------- Square moon / sun ----------
local MX, MY, MS = 32, 88, 10
for r = 2, 1, -1 do
  for y = MY - r, MY + MS - 1 + r do for x = MX - r, MX + MS - 1 + r do set(x, y, P.halo[3 - r]) end end
end
for y = MY, MY + MS - 1 do for x = MX, MX + MS - 1 do
  local d = math.min(x - MX, y - MY, MX + MS - 1 - x, MY + MS - 1 - y)
  if THEME == "dark" then set(x, y, P.orb[1])
  else set(x, y, (d >= 2) and P.orb[1] or P.orb[2]) end
end end
if THEME == "dark" then
  for _, p in ipairs{{2,2},{3,2},{5,4},{2,5},{5,6},{6,6}} do set(MX + p[1], MY + p[2], P.orb[3]) end
  for y = MY, MY + MS - 1 do set(MX + MS - 1, y, P.orb[2]) end
  for x = MX, MX + MS - 1 do set(x, MY + MS - 1, P.orb[2]) end
end

-- ---------- Flat block clouds (kept out of the hero-text zone) ----------
local function cloud(cx, cy, w)
  -- Minecraft-style flat slab: light top row, body, shaded underside; edges notched in 2-block steps
  local a, b = 2 * (1 + math.floor(rnd()*2)), 2 * (1 + math.floor(rnd()*2))
  for x = cx + a, cx + w - 1 - b do set(x, cy, P.cloud[1]) end
  for y = cy + 1, cy + 2 do for x = cx, cx + w - 1 do set(x, y, (y == cy + 1) and P.cloud[1] or P.cloud[2]) end end
  for x = cx + b, cx + w - 1 - a do set(x, cy + 3, P.cloud[3]) end
end
cloud(140, 50, 26); cloud(196, 72, 18); cloud(58, 26, 14); cloud(4, 66, 16)

-- ---------- Far mountains (1 px = 1 block), snowy peaks ----------
local farTop, midTop, frontTop = {}, {}, {}
for x = 0, W-1 do
  local b = math.floor(x / 2)
  farTop[x] = math.floor(104 + 9*math.sin(b*0.12 + 0.6) + 5*math.sin(b*0.31 + 2.1) + 2*math.sin(b*0.8) + 0.5)
  midTop[x] = math.floor(119 + 4*math.sin(x*0.05 + 1.7) + 2*math.sin(x*0.17) + 0.5)
  local fb = math.floor(x / 4)
  frontTop[x] = math.floor(131 + 3*math.sin(fb*0.33 + 0.4) + 2*math.sin(fb*0.9 + 1.0) + 0.5)
end
for x = 0, W-1 do
  for y = farTop[x], H-1 do
    local c = (y == farTop[x]) and P.farTop or P.far
    if farTop[x] < 100 and y < farTop[x] + 2 then c = P.snow end
    set(x, y, c)
  end
end

-- ---------- Mid hills + square trees ----------
for x = 0, W-1 do
  for y = midTop[x], H-1 do set(x, y, (y == midTop[x]) and P.midTop or P.mid) end
end
local function oak(x)
  local base = midTop[x + 1]
  set(x + 1, base - 1, P.trunk); set(x + 1, base - 2, P.trunk)
  for y = base - 5, base - 3 do for xx = x, x + 2 do set(xx, y, (y == base - 5) and P.leaf[1] or P.leaf[2]) end end
  set(x + 1, base - 6, P.leaf[1])
end
local function spruce(x)
  local base = midTop[x + 1]
  set(x + 1, base - 1, P.trunk)
  for xx = x - 1, x + 3 do set(xx, base - 2, P.leaf[2]) end
  for xx = x, x + 2 do set(xx, base - 3, P.leaf[1]); set(xx, base - 4, P.leaf[2]) end
  set(x + 1, base - 5, P.leaf[1]); set(x + 1, base - 6, P.leaf[1])
end
local tx = 3
while tx < W - 4 do
  if rnd() < 0.5 then oak(tx) else spruce(tx) end
  tx = tx + 7 + math.floor(rnd() * 13)
end

-- ---------- Front ground: grass + dirt blocks, brand-coloured ores ----------
for x = 0, W-1 do
  local top = frontTop[x]
  for y = top, H-1 do
    local c
    if y == top then c = P.grass[1]
    elseif y == top + 1 then c = ((x * 3) % 4 == 0) and P.grass[2] or P.dirt[1]
    else
      local h = ((math.floor(x / 2) * 73856093) ~ (math.floor(y / 2) * 19349663)) % 100
      c = (h < 12) and P.dirt[2] or ((h < 18) and P.dirt[3] or P.dirt[1])
    end
    set(x, y, c)
  end
  -- grass sides on block steps
  if x > 0 and frontTop[x] < frontTop[x-1] then for y = frontTop[x], frontTop[x-1] do set(x, y, P.grass[2]) end end
  if x > 0 and frontTop[x] > frontTop[x-1] then for y = frontTop[x-1], frontTop[x] do set(x - 1, y, P.grass[2]) end end
end
local ores = {{22,140,1},{58,145,3},{96,138,2},{131,146,1},{170,141,3},{204,144,2},{226,139,1},{76,147,2}}
for _, o in ipairs(ores) do
  local c = mix(P.dirt[1], BRAND[o[3]], P.ore)
  for _, d in ipairs{{0,0},{1,0},{0,1},{1,1}} do
    local x, y = o[1] + d[1], o[2] + d[2]
    if y > frontTop[x] + 2 then set(x, y, c) end
  end
  if o[2] > frontTop[o[1]] + 2 then set(o[1], o[2], mix(P.dirt[1], BRAND[o[3]], math.min(1, P.ore + 0.3))) end
end

local spr = Sprite(W, H, ColorMode.RGB)
local img = Image(W, H, ColorMode.RGB)
for y = 0, H-1 do for x = 0, W-1 do
  local c = buf[y*W+x]
  img:drawPixel(x, y, app.pixelColor.rgba(c[1], c[2], c[3], 255))
end end
spr.cels[1].image = img
local out = app.params["out"] or ("plexus_site_bg_" .. THEME)
spr:saveAs(out .. ".aseprite")
spr:saveCopyAs(out .. ".png")
