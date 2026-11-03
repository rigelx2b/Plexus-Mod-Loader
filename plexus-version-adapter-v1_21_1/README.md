[English](README.md) | [한국어](README.ko.md)

# plexus-version-adapter-v1_21_1

## What this module does
Contains Minecraft 1.21.1-specific knowledge. It includes client/server entry points and built-in transformation rules (branding, title screen mod counts, registry, interaction, life cycle, and event hooks).

## What it owns
`dev.plexusmodloader.game.version.v1_21_1.Minecraft1_21_1Adapter` and the `META-INF/services` registration.

## What it does not do
Does not support other versions. Does not place Minecraft names outside this module.

## Dependencies
`plexus-version-adapter-api`. Has no compile dependency on the Minecraft jar. Names are strings verified against the remapped Mojang 1.21.1 jar.

## Key entry points
`Minecraft1_21_1Adapter`

## Build and test
```powershell
.\gradlew.bat :plexus-version-adapter-v1_21_1:test
```

## Representative flows
`plexus:client_brand` (CLIENT) and `plexus:server_brand` (both) replace `"vanilla"` with `"plexus"`. The failure policy is DISABLE_RULE.

`plexus:client_title_mod_counts` (CLIENT, DISABLE_RULE) redirects the `GuiGraphics.drawString(Font, String, int, int, int)` call where `TitleScreen.render` draws the version text to `client.TitleScreenModCounts.onVersionText` in the game layer (`RedirectCall`, ADR-0013).

## Differences from 1.21.11 / 26.1

**This is an experimental version** (ADR-0019). Minecraft 1.21.1 runs on Mojang-remapped jars and Java 25.
Key target adjustments:
- Identifier changed from `net.minecraft.resources.Identifier` (26.x) to `net.minecraft.resources.ResourceLocation`.
- The network configuration phase exists (`ServerConfigurationPacketListenerImpl`, `CommonListenerCookie`, `ServerCommonPacketListenerImpl.handleCustomPayload(ServerboundCustomPayloadPacket)`), and `PlayerList.placeNewPlayer` takes `(Connection, ServerPlayer, CommonListenerCookie)V`, as in 1.21.11.
- `PlayerList.canPlayerLogin` takes `(SocketAddress, GameProfile)Component`.
- `PlayerList.respawn` takes `(ServerPlayer, boolean, Entity$RemovalReason)ServerPlayer`.
- `LivingEntity.hurt(DamageSource, float)Z` exists and `hurtServer` does not (1.21.11 has `hurtServer(ServerLevel, DamageSource, float)`).
- `Block.playerWillDestroy` returns `BlockState`.
- The creative screen uses `mouseClicked(double, double, int)`, `mouseReleased(double, double, int)`, `mouseDragged(double, double, int, double, double)` and `mouseScrolled(double, double, double, double)`.

These were checked with `javap` on the remapped 1.21.1 jars (2026-11-04).

## Limits

- The 1.21.11 client key, mouse button and mouse scroll rules (`plexus:client_key_input`, `plexus:client_mouse_button`, `plexus:client_mouse_scroll`) are not added. Their hooks need `InputCodes` and `MinecraftView`, which this module's game layer does not have, and 1.21.1 has different input method signatures (`KeyboardHandler.keyPress(long, int, int, int, int)`).
