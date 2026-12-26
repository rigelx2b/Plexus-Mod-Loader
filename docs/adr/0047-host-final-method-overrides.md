# ADR-0047: Open methods a host loader made final for the Fabric classes that override them

- Status: Accepted (2026-11-08)
- Amends: [ADR-0046](0046-fabric-api-provision.md) (Fabric API is also added next to MinecraftForge on 1.20.1 and 1.20.4)
- Related: [ADR-0013](0013-transform-order-callsite-access.md), [ADR-0018](0018-fabric-class-tweakers.md), [ADR-0021](0021-forge-on-polyloader.md), [ADR-0030](0030-refuse-fabric-mixins-that-do-not-fit-a-host-patch.md), [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md)

## Context

MinecraftForge 47.4.28 (Minecraft 1.20.1) and 49.2.13 (1.20.4) make `Ingredient.toNetwork(FriendlyByteBuf)` `final`, both in the patched class and through Forge's access transformer. In vanilla Minecraft the method is not final. Fabric API's `CustomIngredientImpl` extends `Ingredient` and overrides it to write its own format, so Fabric API stopped the game with `IncompatibleClassChangeError`. The check of ADR-0030 compared only Mixins and did not see this case.

A second problem appeared in the same setup. Forge's coremod script `field_to_method.js` redirects field reads to getters and refuses a field that is not `private`. Fabric class tweakers widen such fields, for example `Biome.climateSettings`, so the redirect was not applied.

## Decision

1. **Check before the mods load.** `HostFinalOverrides` reads the class files of each mod of another loader. It looks for methods that override a game method which the host's patched game declares `final` and vanilla does not.
2. **Open reviewed methods only.** `GameHost.overridableFinalMethods()` lists methods by exact owner, name and descriptor. `ForgeFinalMethods` has one entry, `Ingredient.toNetwork(FriendlyByteBuf)`, checked with `javap` on both patched jars and the vanilla jar. When a mod overrides a listed method, that method becomes overridable again, and the information code `PLEXUS-COMPAT-228` names the method and the classes. A mod that overrides a method not on the list is left out with `PLEXUS-COMPAT-224`, instead of stopping the game.
3. **Apply the change again after the host.** Forge's access transformer runs after the early transformation and makes the method `final` again. `ClassTransformExecutor.transformLate` therefore repeats the widenings that make a method overridable.
4. **Forge's field redirects see private fields.** `ForgeClassTransformer` runs the functions of `field_to_method.js` on a view of the class whose instance fields are `private`. The widened access is kept afterwards.
5. **Fabric API is added automatically next to MinecraftForge** on every supported version. It is not added next to NeoForge on 1.20.4 and 1.21.1.

## Consequences

- Fabric API and the mods that need it load next to Forge 47 and 49. Forge's own ingredients and vanilla ingredients keep Forge's `toNetwork`; only Fabric's custom ingredient writes its own format.
- Opening another method needs a new reviewed entry in the list.

## Limits

Both limits come from reading the code; they were not reproduced in a game.

- **Forge 47, writing.** For a client without Fabric's custom ingredient sync, `CustomIngredientImpl` falls back to `super.toNetwork`. Forge 47 sends a subclass of `Ingredient` to `CraftingHelper.write`, whose `getSerializer()` throws `IllegalStateException` for it. A vanilla or Forge-only client that joins such a server can fail when a recipe with a Fabric custom ingredient is sent.
- **Forge 47, reading.** Forge and Fabric API mark their custom ingredients with the same value, `-1`. Fabric API's reader throws `IllegalArgumentException` for a serializer it does not know, so a Forge custom ingredient sent to a client with Fabric API can fail.
