-- Plexus Mod Loader site icons: 16x16 pixel art for the home page facts band and install steps.
-- Each icon is a grid of fill colours; a 1px dark outline is added around every filled shape (4-neighbour),
-- so the grids below only name the colours inside. 'k' inside a grid is an explicit outline pixel.
-- Run: Aseprite.exe -b --script-param out=<folder> --script plexus_site_icons.lua
-- Writes <out>/plexus_site_icons.aseprite (one frame per icon, tagged by name) and <out>/icon-<name>.png.
local OUT = app.params["out"] or "."
local W, H = 16, 16

local function hex(h)
  return Color{r = tonumber(h:sub(2, 3), 16), g = tonumber(h:sub(4, 5), 16), b = tonumber(h:sub(6, 7), 16), a = 255}
end

local PAL = {
  k = hex("#0b0f19"), -- outline
  -- loader blocks (site tag tones): Fabric blue, Quilt cyan, Forge orange, NeoForge yellow
  B = hex("#bfdbfe"), b = hex("#3b82f6"), n = hex("#1d4ed8"),
  C = hex("#a5f3fc"), c = hex("#22d3ee"), m = hex("#0891b2"),
  O = hex("#fed7aa"), o = hex("#f97316"), q = hex("#c2410c"),
  Y = hex("#fde68a"), y = hex("#f59e0b"), z = hex("#b45309"),
  -- grass and dirt
  G = hex("#86efac"), g = hex("#22c55e"), h = hex("#15803d"),
  L = hex("#c49166"), d = hex("#8a5a35"), D = hex("#5e3b22"),
  -- wood
  w = hex("#d29b62"), W = hex("#a86d38"), V = hex("#704419"),
  -- plexus indigo / window
  I = hex("#818cf8"), i = hex("#4f46e5"), S = hex("#1e2150"), a = hex("#6b72b8"),
  r = hex("#f87171"), e = hex("#e9d5ff"),
  -- game pad
  P = hex("#d4d4d8"), Q = hex("#a1a1aa"),
}

-- 16 rows of 16 characters; '.' is transparent.
local ICONS = {}
local ORDER = {}
local function icon(name, rows)
  assert(#rows == H, name .. ": " .. #rows .. " rows")
  for i, row in ipairs(rows) do assert(#row == W, name .. " row " .. i .. ": " .. #row) end
  ICONS[name] = rows
  ORDER[#ORDER + 1] = name
end

-- Four loaders: four bevelled blocks (Fabric, Quilt / Forge, NeoForge).
icon("loaders", {
  "................",
  ".BBBBBb..CCCCCc.",
  ".Bbbbbn..Ccccmm.",
  ".Bbbbbn..Ccccmm.",
  ".Bbbbbn..Ccccmm.",
  ".Bbbbbn..Ccccmm.",
  ".bnnnnn..cmmmmm.",
  "................",
  "................",
  ".OOOOOo..YYYYYy.",
  ".Oooooq..Yyyyyz.",
  ".Oooooq..Yyyyyz.",
  ".Oooooq..Yyyyyz.",
  ".Oooooq..Yyyyyz.",
  ".oqqqqq..yzzzzz.",
  "................",
})

-- Nine Minecraft versions: a grass block.
icon("versions", {
  "................",
  ".GGGGGGGGGGGGGG.",
  ".ggGgggggGgggGg.",
  ".gggggGgggggggg.",
  ".ghggghgggghggh.",
  ".dhdhddhdhdhdhd.",
  ".ddDdddddDddddD.",
  ".ddddLddddddLdd.",
  ".dDddddddDddddd.",
  ".ddddddLdddddDd.",
  ".dLdddDddddLddd.",
  ".ddddddddddddDd.",
  ".dDdLdddDdddddd.",
  ".ddddddddddLddd.",
  ".DDDDDDDDDDDDDD.",
  "................",
})

-- One launcher profile: a launcher window with a play button.
icon("launcher", {
  "................",
  ".IIIIIIIIIIIIII.",
  ".IrIYIIIIIIIIII.",
  ".kkkkkkkkkkkkkk.",
  ".SSSSSSSSSSSSSS.",
  ".SSSSSGSSSSSSSS.",
  ".SSSSSGgSSSSSSS.",
  ".SSSSSGggSSSSSS.",
  ".SSSSSGgggSSSSS.",
  ".SSSSSGggggSSSS.",
  ".SSSSSGgggSSSSS.",
  ".SSSSSGggSSSSSS.",
  ".SSSSSGgSSSSSSS.",
  ".SSSSSGSSSSSSSS.",
  ".SSSSSSSSSSSSSS.",
  "................",
})

-- Free and open source: an open chest with light inside.
icon("opensource", {
  "................",
  "..wwwwwwwwwwww..",
  "..WWWWWWWWWWWW..",
  ".kkkkkkkkkkkkkk.",
  ".YeYYyYYeYYyYeY.",
  ".kkkkkkkkkkkkkk.",
  ".wwwwwwkkwwwwww.",
  ".WWWWWkYYkWWWWW.",
  ".WWWWWkyykWWWWW.",
  ".WWWWWWkkWWWWWW.",
  ".VVVVVVVVVVVVVV.",
  ".wWWWWWWWWWWWWW.",
  ".WWWWWWWWWWWWWW.",
  ".WWWWWWWWWWWWWW.",
  ".VVVVVVVVVVVVVV.",
  "................",
})

-- Step 1: download the installer (an arrow into a tray).
icon("download", {
  "................",
  "......gGGg......",
  "......gGGg......",
  "......gGGg......",
  "......gGGg......",
  "...ggggGGgggg...",
  "....gGGGGGGg....",
  ".....gGGGGg.....",
  "......gGGg......",
  ".......gg.......",
  "................",
  ".I............I.",
  ".I............I.",
  ".IIIIIIIIIIIIII.",
  ".iiiiiiiiiiiiii.",
  "................",
})

-- Step 2: run the installer (a window with a progress bar).
icon("installer", {
  "................",
  ".IIIIIIIIIIIIII.",
  ".IrIYIIIIIIIIII.",
  ".kkkkkkkkkkkkkk.",
  ".SSSSSSSSSSSSSS.",
  ".SCcSaaaaaaaSSS.",
  ".SmcSSSSSSSSSSS.",
  ".SSSSaaaaaSSSSS.",
  ".SSSSSSSSSSSSSS.",
  ".SkkkkkkkkkkkkS.",
  ".SkGggggggaaakS.",
  ".SkkkkkkkkkkkkS.",
  ".SSSSSSSSSSSSSS.",
  ".SSSSSSSSSSSSSS.",
  "................",
  "................",
})

-- Step 3: pick the profile and play (a game pad).
icon("play", {
  "................",
  "................",
  "................",
  "................",
  "..PPPPPPPPPPPP..",
  ".PPPSPPPPPPPYPP.",
  ".PPSSSPPPPPrPgP.",
  ".PPPSPPPPPPPbPP.",
  ".PPPPPPPPPPPPPP.",
  ".PPPPQQQQQQPPPP.",
  ".PPPQ......QPPP.",
  "..PQ........QP..",
  "................",
  "................",
  "................",
  "................",
})

local function filled(rows, x, y)
  if x < 0 or y < 0 or x >= W or y >= H then return false end
  local ch = rows[y + 1]:sub(x + 1, x + 1)
  return ch ~= "."
end

local function paint(img, rows)
  for y = 0, H - 1 do
    for x = 0, W - 1 do
      local ch = rows[y + 1]:sub(x + 1, x + 1)
      if ch ~= "." then
        local col = PAL[ch]
        assert(col, "no colour " .. ch)
        img:drawPixel(x, y, col)
      elseif filled(rows, x - 1, y) or filled(rows, x + 1, y) or filled(rows, x, y - 1) or filled(rows, x, y + 1) then
        img:drawPixel(x, y, PAL.k)
      end
    end
  end
end

local sprite = Sprite(W, H, ColorMode.RGB)
local layer = sprite.layers[1]
layer.name = "icon"
for index, name in ipairs(ORDER) do
  local frame = index == 1 and sprite.frames[1] or sprite:newEmptyFrame()
  local img = Image(W, H, ColorMode.RGB)
  paint(img, ICONS[name])
  sprite:newCel(layer, frame, img, Point(0, 0))
  local tag = sprite:newTag(frame.frameNumber, frame.frameNumber)
  tag.name = name

  local single = Sprite(W, H, ColorMode.RGB)
  single.cels[1].image = img
  single:saveCopyAs(OUT .. "/icon-" .. name .. ".png")
  single:close()
end
sprite:saveAs(OUT .. "/plexus_site_icons.aseprite")
sprite:close()
