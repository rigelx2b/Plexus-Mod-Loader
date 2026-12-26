# ADR-0013: Order between rules, call redirects, access widening and a cache limit

- Status: accepted, 2026-10-21. [ADR-0018](0018-fabric-class-tweakers.md) amended the access widening rules

## Context

[ADR-0004](0004-transformation-engine.md) rejected all rules that change the same method, so a mod could not touch a method the loader already hooks. There was also no way to change a single call or to reach a private member, and the transformation cache grew without a limit.

## Decision

- A rule names the rules that must come before it on the same method in `after`. Rules on one method are accepted together only if `after` gives exactly one order. Otherwise they are all rejected (`PLEXUS-TRANSFORM-004`). There are no numeric priorities, since two mods could pick the same number.
- Call redirects, head hooks and return hooks can be combined and run in the declared order. Constant replacements cannot be combined with other rules, and neither can two redirects of the same call.
- `RedirectCall` replaces all matching calls in a method, or the n-th one, with a static hook of the same shape. It rejects `invokespecial` calls and constructors. With `methodReferences` it also replaces matching method references.
- `AccessWidening` has the meaning of Fabric's access wideners: `accessible`, `extendable` and `mutable`. Widenings of the same target are merged. A missing target is `PLEXUS-TRANSFORM-010`.
- Mods declare these in `transforms` and `accessWidenings`. `redirect_call` also needs the capability `internal.callsite.intercept`, and `accessWidenings` needs `internal.member.access`.
- The transformation cache is limited to 256 MiB by default (`-Dplexus.transformCacheMaxMegabytes`). The least recently used entries are removed first.

## Consequences

- A mod can change a method that a built-in rule also changes, as `transform-demo-mod` shows.
- A missing access widening target stops the start by default, because the mod's code would fail later with `IllegalAccessError`.
