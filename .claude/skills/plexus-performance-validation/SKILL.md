---
name: plexus-performance-validation
description: Use in Plexus Mod Loader when measuring FPS, frame time, server ticks (TPS, MSPT), start time, heap, garbage collection or allocation, when running or reading startupBenchmark, tickBenchmark, frameBenchmark and their variants for each loader, when planning JMH or JFR work, and when comparing before and after an optimization. Also when making or reviewing a claim such as "faster", "lighter" or "less lag", and before adding a cache, parallel work or an object pool.
---

# Plexus Mod Loader performance validation

**Shared rules:** `plexus-architecture-and-code-style`.

## Overview

Do not claim a gain that was not measured. If a difference is within the noise of the measurement, call it neither better nor worse. Claims come only from the benchmark tasks, with the numbers before and after (`AGENTS.md`).

`docs/DEVELOPMENT.md` describes the main benchmark tasks. The ones that compare with another loader are defined, with comments, at the end of `plexus-bootstrap/build.gradle.kts`. Keep the environment, the command, the number of runs and the raw results with every new measurement.

## Tools

All tasks belong to `:plexus-bootstrap`.

| What to measure | Task or tool |
|---|---|
| Start time, vanilla and Plexus Mod Loader | `startupBenchmark` |
| Server tick time, heap and garbage collection | `tickBenchmark` (headless). `-PtickBenchmarkHeap=2g` fixes the heap for memory comparisons; `-PtickBenchmarkRuns` and `-PtickBenchmarkTicks` set the length |
| Client frame time | `frameBenchmark` (windows). `-PframeBenchmarkRuns`, `-PframeBenchmarkSeconds`, `-PframeBenchmarkCooldown` |
| The cost of real mods on Plexus Mod Loader | `startupBenchmarkFabric`, `startupBenchmarkForge`, `startupBenchmarkNeoForge`, `startupBenchmarkQuilt` and the matching `tickBenchmark*` tasks. Vanilla runs without mods here, so this is **not a comparison with those loaders** |
| Against Fabric Loader, same mods, client frame time | `frameBenchmarkPureFabric` (windows) |
| Against NeoForge's own server, same mods | `startupBenchmarkPureNeoForge`, `tickBenchmarkPureNeoForge` (Minecraft 26.2 only) |
| Against Sinytra Connector on NeoForge, same Fabric mods | `startupBenchmarkConnector`, `tickBenchmarkConnector` (Minecraft 26.2 only) |
| A piece of logic alone (event dispatch, transform planning) | JMH, which this build does not have yet. Such a result would not stand for the performance of the whole game |
| CPU, allocation and garbage collection in a running JVM | JFR (`jfr` and `jcmd` are in the `bin` folder of JDK 25). `tickBenchmark` keeps a `run.jfr` for each run; `-PtickBenchmarkJfrSettings=profile` records more |

There is no task that compares with Forge's own launch or with Quilt Loader, and none that compares start or tick time with Fabric Loader. Compare with a loader only through a task that runs that loader itself.

### Care with frame benchmarks

The frame benchmarks open many game windows in a row, and that has crashed a graphics driver before. Run them **last and alone**, after the headless checks and the other benchmarks. Do not shorten the pause between windows (20 seconds by default). Tell the user before windows open.

## What to report: more than the average

| Measurement | In the task's JSON file |
|---|---|
| Frame time | p50, p95, p99 and maximum, mean FPS, 1% low FPS, share of frames over 33 ms |
| Server tick time | p50, p95, p99 and maximum, share of ticks over 50 ms |
| Memory | Peak heap, peak heap after a collection, number of collections, pause times |
| Start | Time until the server is ready and time until it exits |

Each file has the single runs, the median and the standard deviation. It has no allocation rate and no confidence interval. Read allocation from the JFR recording, and calculate an interval yourself if you need one.

## Environment to record

CPU, GPU, RAM, OS, JDK and JVM arguments, Minecraft version, graphics settings, world and seed, mods with versions, and the Plexus Mod Loader commit. The JSON files hold only part of this, so add the rest to the report.

## Scenarios: report each one on its own

Vanilla, Plexus Mod Loader without mods, with Plexus mods, with a set of another loader's mods, and mixed. Do not draw a conclusion that mixes the cost of the loader with the cost of the mods. The base tasks load the project's example and test mods, so check the mod list before you call a run "without mods".

## Runs and noise

- Keep warm-up apart from measurement. The tasks discard one warm-up run of each variant.
- State the number of runs. Five or more per variant is recommended, and the tasks use five by default. If you ran fewer, list that as a limitation.
- Report the spread with every median. If the ranges overlap, write "no significant difference".
- Compare variants in one session, taking turns, so that heat and background load affect them alike. The tasks do this. Two separate sessions are weaker evidence.
- Compare two versions of the code with the transform cache in the same state (cold or warm).
- Keep the command, the arguments and the raw data, so that others can repeat the measurement.

## Optimization rules

- Add an object pool, a global cache, asynchronous work or parallel work only with **measurements and a reason why it is thread-safe**.
- A cache needs a key, a rule for invalidation and a size limit.
- Change the world only on the right thread. State when an asynchronous result is applied and how it is synchronized.
- Run the functional tests and check saving and loading a world before and after (`worldCreateSaveTest`, `clientWorldReloadTest`), as in `plexus-testing-and-diagnostics`.
- Do not add an optimization that changes how mods of another loader behave, as in `plexus-loader-compatibility`.

## Report format

1. Environment table
2. A table of figures per scenario, with percentiles, number of runs and spread
3. Conclusion, significant or not
4. Limitations, including what was not measured
5. Where the raw data is

If nothing was run yet, call it a plan.
