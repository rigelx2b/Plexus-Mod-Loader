-- Plexus Mod Loader logo: three interlocking hook-bands forming one isometric block.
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

-- paint
local buf = {}
local shadeIdx = {top = 2, left = 2, right = 3}
local function isGap(x, y) return x>=0 and x<W and y>=0 and y<H and gap[y*W+x] end
local function outside(x, y) return x<0 or x>=W or y<0 or y>=H or not face[y*W+x] end
for y = 0, H-1 do for x = 0, W-1 do
  local f = face[y*W+x]
  if f then
    local b = band[y*W+x]
    if gap[y*W+x] then buf[y*W+x] = OUTLINE
    elseif b then
      local s = shadeIdx[f]
      -- light from top-left: highlight outer top/left rims
      if outside(x, y-1) or (f == "left" and outside(x-1, y)) then s = 1 end
      -- tuck shadow: the band that slides under another darkens right after the groove
      if isGap(x-1, y) or isGap(x+1, y) or isGap(x, y-1) or isGap(x, y+1) then s = 4 end
      buf[y*W+x] = PAL[b][s]
    else buf[y*W+x] = FACE[f] end
  end
end end

-- core spark where the three bands meet
local cx, cy = 15, 13
for _, p in ipairs{{0,0},{1,0},{0,1},{1,1}} do buf[(cy+p[2])*W + cx+p[1]] = hex("#ffffff") end
for _, p in ipairs{{0,-1},{1,-1},{-1,0},{2,0},{-1,1},{2,1},{0,2},{1,2}} do buf[(cy+p[2])*W + cx+p[1]] = hex("#a5f3fc") end

-- outer outline
local out = {}
for y = 0, H-1 do for x = 0, W-1 do
  if not face[y*W+x] then
    for _, o in ipairs{{1,0},{-1,0},{0,1},{0,-1}} do
      local nx, ny = x+o[1], y+o[2]
      if nx>=0 and nx<W and ny>=0 and ny<H and face[ny*W+nx] then out[#out+1] = {x, y}; break end
    end
  end
end end
for _, p in ipairs(out) do buf[p[2]*W + p[1]] = OUTLINE end

local spr = Sprite(W, H, ColorMode.RGB)
local img = Image(W, H, ColorMode.RGB)
for y = 0, H-1 do for x = 0, W-1 do
  local c = buf[y*W+x]
  if c then img:drawPixel(x, y, app.pixelColor.rgba(c[1], c[2], c[3], 255)) end
end end
spr.cels[1].image = img
local outp = app.params["out"] or "plexus_logo"
spr:saveAs(outp .. ".aseprite")
spr:saveCopyAs(outp .. ".png")
