-- Plexus Mod Loader loading animation (built on plexus_logo.lua geometry)
-- 32x32 pixel art, transparent background. Brand colors from the current logo.svg.
local W, H = 32, 32

local function hex(h)
  return {tonumber(h:sub(2,3),16), tonumber(h:sub(4,5),16), tonumber(h:sub(6,7),16)}
end

-- isometric cube (2:1 slopes)
local T, UR, C, UL = {16,2}, {28,8}, {16,14}, {4,8}
local LL, B, LR = {4,22}, {16,28}, {28,22}

-- band palettes: {light, mid, dark, deep}
local PAL = {
  hex4 = nil,
  [1] = {hex("#a5f3fc"), hex("#22d3ee"), hex("#0891b2"), hex("#075985")},  -- cyan:   Fabric / Quilt
  [2] = {hex("#e9d5ff"), hex("#c084fc"), hex("#8b5cf6"), hex("#5b21b6")},  -- purple: Forge / NeoForge
  [3] = {hex("#c7d2fe"), hex("#818cf8"), hex("#4f46e5"), hex("#3730a3")},  -- indigo: Plexus Native
}
local FACE = {top = hex("#1e2150"), left = hex("#161a40"), right = hex("#0f1230")}
local OUTLINE = hex("#0b0f19")

local function sub(a, b) return {a[1]-b[1], a[2]-b[2]} end
-- inverse of P = O + u*A + v*B
local function faceUV(px, py, O, A, Bv)
  local det = A[1]*Bv[2] - A[2]*Bv[1]
  local dx, dy = px - O[1], py - O[2]
  local u = (dx*Bv[2] - dy*Bv[1]) / det
  local v = (A[1]*dy - A[2]*dx) / det
  return u, v
end
local function segDist(px, py, a, b)
  local vx, vy = b[1]-a[1], b[2]-a[2]
  local t = ((px-a[1])*vx + (py-a[2])*vy) / (vx*vx + vy*vy)
  t = math.max(0, math.min(1, t))
  local qx, qy = a[1] + vx*t, a[2] + vy*t
  return math.sqrt((px-qx)^2 + (py-qy)^2)
end

-- faces: origin, axis A, axis B, edges {from, to, band, inner}
local FACES = {
  {name = "top",   O = UL, A = sub(T, UL),  Bv = sub(C, UL), edges = {
    {UL, C,  1, true}, {T, UR, 2, false}, {UL, T, 2, false}, {C, UR, 2, true}}},
  {name = "left",  O = UL, A = sub(C, UL),  Bv = sub(LL, UL), edges = {
    {UL, C,  1, true}, {LL, B, 1, false}, {UL, LL, 1, false}, {C, B, 3, true}}},
  {name = "right", O = C,  A = sub(UR, C),  Bv = sub(B, C),  edges = {
    {C, UR,  2, true}, {B, LR, 3, false}, {UR, LR, 3, false}, {C, B, 3, true}}},
}
-- at each vertex, which band turns there (wins the corner) and which band starts there (tucks under)
local WEAVE = {
  {V = B,  over = 3, under = 1},
  {V = UL, over = 1, under = 2},
  {V = UR, over = 2, under = 3},
}
local RIM_T, INNER_T = 3.3, 1.75

local face, band = {}, {}
for y = 0, H-1 do for x = 0, W-1 do
  local px, py = x + 0.5, y + 0.5
  for _, f in ipairs(FACES) do
    local u, v = faceUV(px, py, f.O, f.A, f.Bv)
    if u >= -0.001 and u <= 1.001 and v >= -0.001 and v <= 1.001 then
      face[y*W+x] = f.name
      local best, bestD = nil, 99
      for _, e in ipairs(f.edges) do
        local d = segDist(px, py, e[1], e[2])
        local lim = e[4] and INNER_T or RIM_T
        if d < lim then
          -- corner ownership: the band that turns at a nearby weave vertex wins
          local score = d
          for _, w in ipairs(WEAVE) do
            if math.sqrt((px-w.V[1])^2 + (py-w.V[2])^2) < 6 then
              if e[3] == w.over then score = score - 10 end
            end
          end
          if score < bestD then best, bestD = e[3], score end
        end
      end
      band[y*W+x] = best
      break
    end
  end
end end

local function getBand(x, y) if x<0 or x>=W or y<0 or y>=H then return nil end return band[y*W+x] end

-- weave gaps: where a starting band touches the band that turns over it, cut a 1px groove
local gap = {}
for y = 0, H-1 do for x = 0, W-1 do
  local b = band[y*W+x]
  if b then
    for _, w in ipairs(WEAVE) do
      if b == w.under and math.sqrt((x+0.5-w.V[1])^2 + (y+0.5-w.V[2])^2) < 7 then
        for _, o in ipairs{{1,0},{-1,0},{0,1},{0,-1}} do
          if getBand(x+o[1], y+o[2]) == w.over then gap[y*W+x] = true end
        end
      end
    end
  end
end end


-- ===== Loading animation: light pulses flow along each band into the core =====
-- band paths from start vertex to the core (same hooks as the logo)
local PATHS = {
  [1] = {B, LL, UL, C},
  [2] = {UL, T, UR, C},
  [3] = {UR, LR, B, C},
}
local function pathParam(px, py, pts)
  local total, lens = 0, {}
  for i = 1, #pts - 1 do
    local l = math.sqrt((pts[i+1][1]-pts[i][1])^2 + (pts[i+1][2]-pts[i][2])^2)
    lens[i] = l; total = total + l
  end
  local bestD, bestS, acc = 1e9, 0, 0
  for i = 1, #pts - 1 do
    local a, b = pts[i], pts[i+1]
    local vx, vy = b[1]-a[1], b[2]-a[2]
    local t = ((px-a[1])*vx + (py-a[2])*vy) / (vx*vx + vy*vy)
    t = math.max(0, math.min(1, t))
    local d = math.sqrt((px - (a[1]+vx*t))^2 + (py - (a[2]+vy*t))^2)
    if d < bestD then bestD, bestS = d, (acc + t*lens[i]) / total end
    acc = acc + lens[i]
  end
  return bestS
end

-- static base frame + per-pixel band position
local shadeIdx = {top = 2, left = 2, right = 3}
local function isGap(x, y) return x>=0 and x<W and y>=0 and y<H and gap[y*W+x] end
local function outside(x, y) return x<0 or x>=W or y<0 or y>=H or not face[y*W+x] end
local base, shade, pos = {}, {}, {}
for y = 0, H-1 do for x = 0, W-1 do
  local f = face[y*W+x]
  if f then
    local b = band[y*W+x]
    if gap[y*W+x] then base[y*W+x] = OUTLINE
    elseif b then
      local s = shadeIdx[f]
      if outside(x, y-1) or (f == "left" and outside(x-1, y)) then s = 1 end
      if isGap(x-1, y) or isGap(x+1, y) or isGap(x, y-1) or isGap(x, y+1) then s = 4 end
      shade[y*W+x] = s
      pos[y*W+x] = pathParam(x + 0.5, y + 0.5, PATHS[b])
      base[y*W+x] = PAL[b][s]
    else base[y*W+x] = FACE[f] end
  end
end end

local outline = {}
for y = 0, H-1 do for x = 0, W-1 do
  if not face[y*W+x] then
    for _, o in ipairs{{1,0},{-1,0},{0,1},{0,-1}} do
      local nx, ny = x+o[1], y+o[2]
      if nx>=0 and nx<W and ny>=0 and ny<H and face[ny*W+nx] then outline[#outline+1] = {x, y}; break end
    end
  end
end end

local WHITE = hex("#ffffff")
local N = tonumber(app.params["frames"] or "36")
local TAIL = 0.32

local function render(fi)
  local buf = {}
  for k, c in pairs(base) do buf[k] = c end

  local flash = nil
  for b = 1, 3 do
    local phase = (fi / N + (b - 1) / 3) % 1
    local head = phase * 1.45 - 0.08          -- runs past the core (>1) to trigger the flash
    if head > 1.0 and head < 1.18 then flash = b end
    for y = 0, H-1 do for x = 0, W-1 do
      local k = y*W+x
      if band[k] == b and pos[k] and not gap[k] then
        local behind = head - pos[k]
        if behind >= 0 and behind < TAIL then
          local q = 1 - behind / TAIL
          local s = shade[k]
          if q > 0.8 then buf[k] = WHITE
          elseif q > 0.45 then buf[k] = PAL[b][1]
          else buf[k] = PAL[b][math.max(1, s - 1)] end
        end
      end
    end end
  end

  -- core: steady spark, flashes in the color of the band whose pulse just arrived
  local cx, cy = 15, 13
  local ring = flash and PAL[flash][1] or hex("#a5f3fc")
  for _, p in ipairs{{0,0},{1,0},{0,1},{1,1}} do buf[(cy+p[2])*W + cx+p[1]] = WHITE end
  for _, p in ipairs{{0,-1},{1,-1},{-1,0},{2,0},{-1,1},{2,1},{0,2},{1,2}} do buf[(cy+p[2])*W + cx+p[1]] = ring end
  if flash then
    for _, p in ipairs{{0,-2},{1,-2},{-2,0},{3,0},{-2,1},{3,1},{0,3},{1,3},{-1,-1},{2,-1},{-1,2},{2,2}} do
      local k = (cy+p[2])*W + cx+p[1]
      if face[k] then buf[k] = PAL[flash][2] end
    end
  end

  for _, p in ipairs(outline) do buf[p[2]*W + p[1]] = OUTLINE end

  local img = Image(W, H, ColorMode.RGB)
  for y = 0, H-1 do for x = 0, W-1 do
    local c = buf[y*W+x]
    if c then img:drawPixel(x, y, app.pixelColor.rgba(c[1], c[2], c[3], 255)) end
  end end
  return img
end

local spr = Sprite(W, H, ColorMode.RGB)
local ms = tonumber(app.params["ms"] or "50")
for i = 1, N do
  if i > 1 then spr:newEmptyFrame(i) end
  spr:newCel(spr.layers[1], i, render(i - 1), Point(0, 0))
  spr.frames[i].duration = ms / 1000
end
local outp = app.params["out"] or "plexus_loading"
spr:saveAs(outp .. ".aseprite")
spr:saveCopyAs(outp .. ".gif")
