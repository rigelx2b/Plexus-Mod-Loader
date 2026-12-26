# ADR-0030: Do not load a Fabric mod whose mixins cannot fit the host's patch

- Status: accepted (2026-10-25)
- Related: [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md), [ADR-0021](0021-forge-on-polyloader.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0027](0027-quilt-mods-on-poly-mod-loader.md)

## Context

Next to Forge or NeoForge, the mixins of Fabric and Quilt mods apply to classes the host has patched. A patch can remove or change the code a mixin needs. Plexus used to skip such injections and run the rest of the mod, which left mods half working and sent bug reports to authors whose mixins were correct.

## Decision

- Before dependencies are resolved, `HostPatchCheck` compares each mod's mixins with the host's patched classes, without defining any class.
- A mixin that can work as written is adapted: the injection follows a moved call, or a bridge handles added parameters. The log has `PLEXUS-COMPAT-226`, `212` for matching members and renamed locals, or `222` for extended receiver guards.
- If any mixin cannot work as written, the whole mod is not loaded (`PLEXUS-COMPAT-224`). Mods that require it are left out by the normal dependency check.
- The message lists every mixin that does not fit and why. It says that this is a limit of Plexus, not a bug in the mod, and asks for reports to Plexus. The title screen shows how many mods were left out for this reason.
- Nothing is skipped silently. Injection requirements and local capture settings stay as the mod wrote them. If the check misses a case and Mixin fails later, the game stops with `PLEXUS-COMPAT-225`, which names the mod to remove.
- `PLEXUS-COMPAT-138`, `213` and `214` belonged to the old behavior. They are no longer issued, and their numbers are not reused.

## Consequences

- Fewer mods load next to a host, but none runs with part of its mixins missing without notice.
- Games without a host loader are not affected.
- Fabric API modules that cannot be adapted need their own implementation; see [ADR-0031](0031-host-modules-for-fabric-api-on-neoforge.md). [ADR-0032](0032-host-covered-injections-and-neutral-arguments.md) adds one narrow exception, for handlers whose work the host already does.
