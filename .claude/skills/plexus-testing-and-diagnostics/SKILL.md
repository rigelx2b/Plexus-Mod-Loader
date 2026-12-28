---
name: plexus-testing-and-diagnostics
description: Use in Plexus Mod Loader when fixing any bug (an exception such as NullPointerException, wrong behaviour, even a small fix), because the steps for writing a reproducing test first are here. Also when checking a code change, adding unit, contract, game, integration or compatibility tests, choosing the number of a new error code (PLEXUS-METADATA, PLEXUS-DEPENDENCY, PLEXUS-COMPAT, PLEXUS-TRANSFORM and others), designing error messages, logs or diagnostic reports, or reading test failures, Gradle task failures, crash reports and latest.log. Read it before changing or searching code. Use it for "why does this fail?", "it crashed", "fix this bug", "add an error code", "add a test" and "check that this is done".
---

# Plexus Mod Loader testing and diagnostics

**Shared rules:** `plexus-architecture-and-code-style`. The main checks are in `AGENTS.md`, and all tasks are in `docs/DEVELOPMENT.md`.

## Overview

A test that did not run has not passed. An error must give the developer enough information to narrow down the cause.

## Kinds of tests and where they go

| Changed | Test |
|---|---|
| Small logic (metadata parsing, dependency graph, version ranges, cache invalidation) | Unit tests in the module's `src/test` (JUnit, run by `check`) |
| The contract of a public API, rules for registering, replacing and conflicts between systems | Contract tests |
| Bytecode transforms | Transform tests, as in `plexus-bytecode-and-internals` |
| Behaviour in the game (Native API, worlds, registration) | Mojang's game tests. For a mod, `:plexus-bootstrap:gameTests "-PplexusTests=<mod id>:*"`; for the Native API, `:plexus-bootstrap:nativeApiGameTests` |
| Start, and creating, saving and reopening a world | `serverBootSmokeTest`, `worldCreateSaveTest`, `clientWorldReloadTest` (window) |
| Running beside mods of other loaders | A fixture in `test-mods/` and `compatibilityMatrix`, as in `plexus-loader-compatibility` |
| Rules checked against real Forge and NeoForge jars | `realJarTests`. `check` skips these tests (`docs/DEVELOPMENT.md`) |
| Tasks in `build-logic` | `build-logic/src/test` and `-p build-logic check` |

Behaviour can differ between Minecraft versions. If you changed modules of a version, check the other versions too (`"-PplexusMinecraft=<version>"`), or write that you did not.

## Fixing a bug

1. **Write a failing test that reproduces it first**, and see it fail.
2. Fix the cause. Do not cover up the symptom.
3. Run that test, the related tests and the checks that fit the change ("Which checks to run" in `plexus-java-gradle-intellij`).

## Reading a failure

- Gradle: start with the first error. For a failed test, read the message and stack trace in `<module>/build/reports/tests/` or in the XML files in `<module>/build/test-results/`.
- Game runs: open the task's run folder, which is under `plexus-bootstrap/build/plexus/` for most tasks. Read `verified-run-output.log` if the task wrote one, `logs/latest.log` and `crash-reports/`. Look for the first `PLEXUS-*` code and for the cause of the first exception (`Caused by`). The next run of the task deletes the folder, so copy logs you still need.
- What the loader decided is in the `.plexus/` folder of the run: `startup-report.json` and `transformation-report.json`.
- Rule out the environment early: `JAVA_HOME` not set, PKIX certificate errors (both in `plexus-java-gradle-intellij`), or a task that needs the network running offline.
- If the computer froze or restarted during a task with windows, the graphics driver may be the cause. See the care with frame benchmarks in `plexus-performance-validation`.

## Failures that need tests

- Missing dependency, dependency cycle, duplicate ID
- Invalid metadata, damaged jar
- A call at the wrong loading stage
- Transform conflict, unsupported target class
- A dedicated server that reaches a client class
- Save compatibility: save, stop, start again, load

Use the fixtures that `test-mods/README.md` already lists before you write new ones.

## Error codes

- Codes look like `PLEXUS-<AREA>-<number>`. Use an area that exists; search the code for `"PLEXUS-` to see them.
- Some areas keep their codes in a `...ProblemCode` class (`MetadataProblemCode`, `DependencyProblemCode`, `SystemProblemCode`, `TransformProblemCode`). Others, such as `PLEXUS-COMPAT`, are written where they are reported.
- Before you choose a number, search the **whole repository**, including `docs/adr/` and `CHANGELOG.md`, for example with `rg "PLEXUS-COMPAT-2[0-9]{2}"`. Retired codes may be gone from the code and appear only there. Take the next number that was never used.
- Do not change what an existing code means. Mark a code that is no longer used as retired, and never reuse its number (for example `PLEXUS-COMPAT-104`).

## Error messages

Include what applies: error code, stage that failed, mod ID and version, Minecraft and Java version, system or rule ID, target class and method, cause, whether the loader tried to solve it, and possible solutions. A message for players ends with what they can do.

Leave out keys, tokens and credentials, personal data such as the full path of the user's home folder, and the contents of unrelated files. Use the log levels `TRACE`, `DEBUG`, `INFO`, `WARN` and `ERROR` consistently.

## Do not

- Remove a check or an assertion, or add `@Disabled`, to make tests pass
- Swallow exceptions broadly (`catch (Exception e) {}`)
- Record a failure as a success

## Reporting results

List the commands you ran, how many tests passed, failed and were skipped, whether the new tests really ran (their names are in the report), and which checks you could not run and why. Without this, do not write that something is verified.
