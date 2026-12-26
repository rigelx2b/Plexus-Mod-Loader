-- Plexus website hero background, animated seamless loop. Same scene as plexus_site_bg.lua (240x150, x8 = 1920x1200).
-- Loop invariant: every motion is periodic in N frames (clouds wrap exactly once, birds twice, all sines use
-- integer multiples of T = 2*pi*f/N), so the last frame flows into the first.
-- Dark: twinkling stars, shooting stars, billowing aurora with a crest glow, breathing moon aura + glint, drifting
--       clouds, fireflies, ore glints.
-- Light: drifting clouds, a small flock of birds, breathing sun aura, ore glints.
-- Script params: theme=dark|light, out=<path without extension>, frames=480, ms=100
local W, H = 240, 150
local THEME = app.params["theme"] or "dark"
local N = tonumber(app.params["frames"] or "480")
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
    fireflies = true,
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
    bird = hex("#5d6c8f"),
  }
end

local cur  -- buffer being drawn into
local function inb(x, y) return x>=0 and x<W and y>=0 and y<H end
local function set(x, y, c) if c and inb(x, y) then cur[y*W+x] = c end end
local function setw(x, y, c) if c and y>=0 and y<H then cur[y*W + (x % W)] = c end end  -- wraps horizontally
local function get(x, y) return cur[y*W+x] end
local seed = 2611
local function rnd() seed = (seed * 1103515245 + 12345) % 2147483648; return seed / 2147483648 end

-- ---------- Random-driven layout, drawn in the same rnd() order as the static script ----------
local stars = {}
if P.star then
  local PER = {24, 30, 32, 40, 48, 60, 80, 96}            -- all divide N=480
  for i = 1, 60 do
    local x, y = floor(rnd()*W), floor(rnd()*80)
    local per = PER[(i * 7) % #PER + 1]
    stars[i] = {x = x, y = y, bright = rnd() < 0.2, per = per, ph = (i * 37) % per}
  end
end
local clouds = {}
for i, c in ipairs{{140,50,26},{196,72,18},{58,26,14},{4,66,16}} do
  local a, b = 2 * (1 + floor(rnd()*2)), 2 * (1 + floor(rnd()*2))
  clouds[i] = {x = c[1], y = c[2], w = c[3], a = a, b = b}
end
-- dark: lower the small high cloud so its drift passes through the curtain body and shows it is see-through
if P.aurora then clouds[3].y = 35 end

-- ---------- Static foreground (mountains, hills, trees, ground, ores), built once ----------
local fg = {}
cur = fg
local farTop, midTop, frontTop = {}, {}, {}
for x = 0, W-1 do
  local b = floor(x / 2)
  farTop[x] = floor(104 + 9*sin(b*0.12 + 0.6) + 5*sin(b*0.31 + 2.1) + 2*sin(b*0.8) + 0.5)
  midTop[x] = floor(119 + 4*sin(x*0.05 + 1.7) + 2*sin(x*0.17) + 0.5)
  local fb = floor(x / 4)
  frontTop[x] = floor(131 + 3*sin(fb*0.33 + 0.4) + 2*sin(fb*0.9 + 1.0) + 0.5)
end
for x = 0, W-1 do
  for y = farTop[x], H-1 do
    local c = (y == farTop[x]) and P.farTop or P.far
    if farTop[x] < 100 and y < farTop[x] + 2 then c = P.snow end
    set(x, y, c)
  end
end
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
  tx = tx + 7 + floor(rnd() * 13)
end
for x = 0, W-1 do
  local top = frontTop[x]
  for y = top, H-1 do
    local c
    if y == top then c = P.grass[1]
    elseif y == top + 1 then c = ((x * 3) % 4 == 0) and P.grass[2] or P.dirt[1]
    else
      local h = ((floor(x / 2) * 73856093) ~ (floor(y / 2) * 19349663)) % 100
      c = (h < 12) and P.dirt[2] or ((h < 18) and P.dirt[3] or P.dirt[1])
    end
    set(x, y, c)
  end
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

-- sky band index per row
local skyIdx = {}
local bandStart = 22
for y = 0, H-1 do
  local i = 1
  if y >= bandStart then i = math.min(#P.sky, 2 + floor(((y - bandStart) / (H - 40 - bandStart))^1.3 * (#P.sky - 1))) end
  skyIdx[y] = i
end

-- ---------- Animated layers ----------
local AUR = hexs{"#1d6f8c", "#1a5579", "#1f3f72", "#25306a", "#29265f", "#201c4f"}
local GLOW = hexs{"#2a93b3", "#1f6f98", "#244c8a", "#2d357c", "#30286a", "#241e56"}  -- travelling bright band
local function ray(v) return 0.5 + 0.5*sin(v*12.9898) * math.cos(v*4.1414) end

-- Translucent curtain: the aurora is emitted light, so it is ADDED onto whatever is behind it (sky bands, stars,
-- clouds) instead of covering it. Each tone becomes a light contribution = tone - average sky, so over plain sky
-- the curtain looks like the opaque version, while anything behind it stays visible and gets lit up.
local REF_BG = hex("#0a0b20")
local function lightOf(list)
  local r = {}
  for i, c in ipairs(list) do
    r[i] = {math.max(0, c[1] - REF_BG[1]), math.max(0, c[2] - REF_BG[2]), math.max(0, c[3] - REF_BG[3])}
  end
  return r
end
local AUR_C, GLOW_C = lightOf(AUR), lightOf(GLOW)
local MIX_C = {}
for i = 1, 6 do MIX_C[i] = mix(AUR_C[i], GLOW_C[i], 0.5) end
local function addLight(c, l)
  return {math.min(255, c[1] + l[1]), math.min(255, c[2] + l[2]), math.min(255, c[3] + l[3])}
end

local function drawAurora(T)
  local hemY, amp, phase, hBase, hVar, x0 = 46, 4, 0.6, 15, 3, 96
  -- Coherent billow: hem waves travel left->right at a similar phase speed, so the curtain reads as one cloth
  -- rippling in the wind. Curtain height is time-invariant; only a small fixed ray texture breaks the top edge.
  for gx = x0, W - 1, 2 do
    local g = floor(gx / 2)
    local wave = sin(g*0.07 + phase - 2*T)                  -- main fold
    local yb = floor(hemY + amp*wave + (amp*0.4)*sin(g*0.19 + phase*2 - 5*T) + 0.5)
    local h = floor(hBase + hVar*ray(g + phase*10) + 0.5)
    -- light rides on the fold's crest, with a half-step tone so it fades in and out instead of switching
    local tones = (wave > 0.85) and GLOW_C or ((wave > 0.55) and MIX_C or AUR_C)
    if h > 0 then
      for x = gx, math.min(gx + 1, W - 1) do
        for k = 0, h - 1 do
          local idx
          if k == 0 then idx = 1
          elseif k <= 2 then idx = 2
          else idx = 3 + floor((k - 3) / math.max(1, (h - 3)) * 3) end
          idx = math.min(6, idx)
          local y = yb - k
          if inb(x, y) then set(x, y, addLight(get(x, y), tones[idx])) end
        end
      end
    end
  end
end

local function drawStars(f)
  for _, s in ipairs(stars) do
    local v = (f + s.ph) % s.per
    local half = floor(s.per / 2)
    if s.bright then
      if v >= half and v < half + 2 then set(s.x, s.y, P.star)
      else
        set(s.x, s.y, P.starB)
        if v == 0 then for _, o in ipairs{{1,0},{-1,0},{0,1},{0,-1}} do set(s.x+o[1], s.y+o[2], P.star) end end
      end
    else
      if v < 2 then set(s.x, s.y, P.starB)
      elseif not (v >= half and v < half + 3) then set(s.x, s.y, P.star) end
    end
  end
end

local SHOOT = {{f0 = 70, x = 118, y = 3}, {f0 = 330, x = 236, y = 56}}
local function drawShootingStars(f)
  for _, s in ipairs(SHOOT) do
    local k = f - s.f0
    if k >= 0 and k < 8 then
      local hx, hy = s.x - 4*k, s.y + 2*k
      local L = math.min(12, 4*k + 2)
      for j = L, 1, -1 do
        local c = (j <= 3) and P.starB or ((j <= 7) and mix(P.star, P.starB, 0.4) or P.star)
        if k < 6 or j > 4 then set(hx + j, hy - floor((j + 1) / 2), c) end
      end
      if k < 6 then set(hx, hy, WHITE) end
    end
  end
end

local MX, MY, MS = 32, 88, 10
-- Breathing aura: a faint glow outside the halo (Chebyshev d > 7) whose outer edge eases in and out by `amp` px
-- (cosine, so it slows at both ends). Alpha falls off linearly to the edge, so each pixel also fades continuously.
-- k integer keeps the loop seamless: sun breathes every N/k = 4 s, moon every ~5.3 s.
local AURA = (THEME == "dark")
  and {k = 9,  amp = 3, col = hex("#5a62c4"), a = 0.32}
  or  {k = 12, amp = 3, col = P.orb[2],       a = 0.40}
local function drawAura(T)
  local inner = 7
  local R = inner + 1 + AURA.amp * 0.5 * (1 - math.cos(AURA.k * T))   -- inner+1 .. inner+1+amp
  local cx, cy = MX + MS / 2, MY + MS / 2
  local r = math.ceil(R) + 1
  for y = MY - r, MY + MS - 1 + r do for x = MX - r, MX + MS - 1 + r do
    if inb(x, y) then
      local ax, ay = math.abs(x + 0.5 - cx), math.abs(y + 0.5 - cy)
      local d = math.max(ax, ay)
      if ax > inner and ay > inner then d = d + 0.6 end   -- fade corners faster: softer, less boxy
      if d > inner and d < R then
        set(x, y, mix(get(x, y), AURA.col, AURA.a * (R - d) / (R - inner)))
      end
    end
  end end
end

-- moon corner glint: 4 times per loop, a 6-frame twinkle on the top-right corner
local function drawMoonGlint(f)
  local k = f % floor(N / 4) - 20
  if k < 0 or k >= 6 then return end
  local gx, gy = MX + MS - 2, MY + 1
  local len = (k >= 2 and k < 4) and 3 or 1
  set(gx, gy, WHITE)
  for i = 1, len do
    local c = (i == 1) and P.orb[1] or mix(P.halo[2], P.orb[1], 0.5)
    set(gx + i, gy, c); set(gx - i, gy, c); set(gx, gy + i, c); set(gx, gy - i, c)
  end
end

local function drawOrb(T, f)
  drawAura(T)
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
    drawMoonGlint(f)
  end
end

local function drawClouds(f)
  local off = floor(f * W / N)                              -- exactly one wrap per loop
  for _, c in ipairs(clouds) do
    local cx, cy, w, a, b = c.x + off, c.y, c.w, c.a, c.b
    for x = cx + a, cx + w - 1 - b do setw(x, cy, P.cloud[1]) end
    for y = cy + 1, cy + 2 do for x = cx, cx + w - 1 do setw(x, y, (y == cy + 1) and P.cloud[1] or P.cloud[2]) end end
    for x = cx + b, cx + w - 1 - a do setw(x, cy + 3, P.cloud[3]) end
  end
end

local BIRD_UP   = {{-2,-1},{2,-1},{-1,0},{1,0},{0,1}}
local BIRD_FLAT = {{-2,0},{-1,0},{1,0},{2,0},{0,1}}
local FLOCK = {{0, 0}, {-6, -3}, {-6, 3}, {-12, -1}}
local function drawBirds(f, T)
  local off = floor(f * 2 * W / N)                          -- two wraps per loop
  for i, b in ipairs(FLOCK) do
    local x = 150 + b[1] + off
    local y = 34 + b[2] + floor(1.2*sin(T*16 + i*1.7) + 0.5)
    local shape = (floor((f + i*2) / 3) % 2 == 0) and BIRD_UP or BIRD_FLAT
    for _, p in ipairs(shape) do setw(x + p[1], y + p[2], P.bird) end
  end
end

local function drawOreGlints(f)
  local n = #ores
  for i, o in ipairs(ores) do
    local k = (f - floor((i - 1) * N / n) - 13) % N
    if k < 8 then
      local ox, oy, br = o[1], o[2], BRAND[o[3]]
      local ok = oy > frontTop[ox] + 2
      if ok then
        local level = (k < 2 or k >= 6) and 1 or 2
        local c = mix(P.dirt[1], br, math.min(1, P.ore + 0.3))
        for _, d in ipairs{{0,0},{1,0},{0,1},{1,1}} do set(ox + d[1], oy + d[2], level == 2 and br or c) end
        if level == 2 then
          set(ox, oy, WHITE)
          local arm = mix(br, WHITE, 0.4)
          for _, d in ipairs{{-1,0},{2,1},{1,-1},{0,2}} do
            local x, y = ox + d[1], oy + d[2]
            if inb(x, y) and y > frontTop[x] then set(x, y, arm) end
          end
        end
      end
    end
  end
end

local FLIES = {{120,114},{150,118},{176,112},{206,120},{226,115},{88,122},{40,125},{14,119}}
local FLY_HI, FLY_LO = mix(BRAND[1], WHITE, 0.55), mix(P.mid, BRAND[1], 0.45)
local function drawFireflies(T)
  for i, p in ipairs(FLIES) do
    local x = p[1] + floor(3*sin(T*(2 + i % 3) + i*1.1) + 0.5)
    local y = p[2] + floor(2*sin(T*(3 + i % 2) + i*2.3) + 0.5)
    local s = sin(T*(9 + i % 5) + i*0.7)
    if s > 0.85 then
      for _, o in ipairs{{1,0},{-1,0},{0,1},{0,-1}} do set(x+o[1], y+o[2], FLY_LO) end
      set(x, y, FLY_HI)
    elseif s > 0.3 then set(x, y, FLY_HI)
    elseif s > -0.2 then set(x, y, FLY_LO) end
  end
end

-- ---------- Frame render ----------
local function render(f)
  local T = TAU * f / N
  cur = {}
  for y = 0, H-1 do local c = P.sky[skyIdx[y]] for x = 0, W-1 do cur[y*W+x] = c end end
  if P.star then drawStars(f); drawShootingStars(f) end
  drawClouds(f)                          -- behind the aurora, so they show through the translucent curtain
  if P.aurora then drawAurora(T) end
  drawOrb(T, f)
  if P.bird then drawBirds(f, T) end
  for k, c in pairs(fg) do cur[k] = c end
  drawOreGlints(f)
  if P.fireflies then drawFireflies(T) end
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
local out = app.params["out"] or ("plexus_site_bg_anim_" .. THEME)
spr:saveAs(out .. ".aseprite")
spr:saveCopyAs(out .. ".gif")
