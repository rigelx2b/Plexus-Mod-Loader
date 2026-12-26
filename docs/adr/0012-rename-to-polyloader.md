# ADR-0012: One project name in every identifier

- Status: accepted, 2026-10-21. The name chosen here is no longer used

## Context

The project name appears in Java packages, Gradle modules, plugin IDs, the metadata file name, error codes and the loader's own mod ID. A name that changes only in the documents would leave two names in use.

## Decision

The project has one name, and every identifier follows it. The present name is Plexus, and the loader is Plexus Mod Loader:

- Java packages and Maven group: `dev.plexusmodloader`
- Gradle modules: `plexus-*`
- Metadata file: `plexus.mod.json`
- Error codes: `PLEXUS-*`
- Mod ID and namespace of the loader: `plexus`
- Folder for reports and caches: `.plexus/`

## Consequences

- A rename changes only the prefix of an error code. Its number and meaning stay the same.
- Older changelog entries still use the names of their time. [ADR-0036](0036-drop-former-poly-names.md) covers the former names.
