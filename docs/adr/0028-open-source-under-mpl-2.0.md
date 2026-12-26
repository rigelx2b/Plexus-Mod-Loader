# ADR-0028: Publish the source under an open source license

- Status: accepted (2026-10-25); the present license is recorded in [ADR-0061](0061-license-plexus-under-mpl-2.0.md)

## Context

Releases up to 1.1.0 used a non-commercial license and came without source. A mod loader runs the code of every installed mod, so people should be able to read what the loader itself does.

## Decision

- The loader's source is public under an open source license. From 3.0.0 on this is the Mozilla Public License 2.0; see `LICENSE` in the repository root.
- MPL 2.0 works per file. Whoever distributes a changed Plexus file must offer the source of that file. Mods, modpacks and launchers keep their own licenses, and commercial use is allowed.
- `templates/` and `examples/` are under MIT No Attribution (MIT-0), so mod authors can copy from them freely.
- The name and logo are not covered by the source license. `TRADEMARKS.md` sets the rules; a fork uses its own name and logo.
- Third-party code keeps its license and is listed in `THIRD_PARTY_NOTICES.md`.

## Consequences

- Earlier releases keep the terms they were published under: releases after 1.1.0 up to 2.0.0 are MPL 2.0, and the 2.x releases from 2.1.0 on are MIT.
- New third-party code may be bundled only if its license allows distribution together with the project's license.
