# ADR-0023: Rename to Poly Mod Loader

- Status: accepted (2026-10-23); the name has since changed to Plexus / Plexus Mod Loader
- Related: [ADR-0012](0012-rename-to-polyloader.md), [ADR-0036](0036-drop-former-poly-names.md)

## Context

The project was called PolyLoader (ADR-0012). This record renamed the product to Poly and the loader to Poly Mod Loader, including the identifiers in code.

## Decision

The project is now called **Plexus**, and the loader **Plexus Mod Loader**. Java packages start with `dev.plexusmodloader`, Gradle modules with `plexus-`, and error codes with `PLEXUS-`.

## Consequences

- "PolyLoader", "Poly" and "Poly Mod Loader" in older changelog entries and in the file names of some decision records mean this project.
- A mod built with an SDK published under a former package name has to be rebuilt with the present SDK.
