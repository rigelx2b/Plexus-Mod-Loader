# ADR-0061: License Plexus Mod Loader 3.0.0 under MPL-2.0

- Status: Accepted (2026-12-08)
- Related: [ADR-0028](0028-open-source-under-mpl-2.0.md)

## Context

Version 2.0.0 was released under the Mozilla Public License 2.0 (ADR-0028). The 2.x releases from 2.1.0 on are under the MIT License.

## Decision

1. Plexus Mod Loader is licensed under MPL-2.0 from version 3.0.0. The root [`LICENSE`](../../LICENSE) holds the unmodified text.
2. Earlier releases keep their terms: 2.0.0 stays under MPL-2.0, and the 2.x releases from 2.1.0 on stay under MIT.
3. Templates and examples stay under MIT-0, so a mod can start from them without a notice.
4. Bundled third-party components keep their own licenses and notices ([`THIRD_PARTY_NOTICES.md`](../../THIRD_PARTY_NOTICES.md)).
5. Exhibit B of the license ("Incompatible With Secondary Licenses") is not applied. It appears only as part of the standard text.

The reason is file-level copyleft: whoever distributes a changed version of a covered file must make its source available, while files written independently do not have to use MPL-2.0.

## Consequences

- A mod, modpack or launcher does not change its license because it uses Plexus Mod Loader.
- Whoever distributes the loader in executable form must tell recipients where to get the matching source (MPL-2.0, section 3.2).
- New contributions are submitted under MPL-2.0.
- The license does not cover the project's names and logo. [`TRADEMARKS.md`](../../TRADEMARKS.md) says how forks may use them.
