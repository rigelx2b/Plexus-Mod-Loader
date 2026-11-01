[English](README.md) | [한국어](README.ko.md)

# tools/tick-probe

## What this module does
A Java agent that measures the execution time of a single method on each invocation. The `tickBenchmark` (server tick) and `frameBenchmark` (client frame) tasks attach it identically to both vanilla and Plexus Mod Loader runs (design document §14.4).

```
java -javaagent:tick-probe.jar=out=ticks.txt,target=net/minecraft/gametest/framework/GameTestServer.tickServer(Ljava/util/function/BooleanSupplier;)V ...
```

Passing the argument `jfr=true` also records a Java Flight Recorder event `plexus.TickProbe.Call` (`TimedCallEvent`) on each invocation. The event is recorded when the call finishes and has `callNanos` (elapsed time) and `index` (call sequence number), allowing slow ticks and normal ticks to be separated and compared in the recording. The tick benchmark task provides this identically to all variants when `-PtickBenchmarkTickEvents=true`. The default is off.

Passing the argument `control=stdin` accepts commands line by line from standard input. `mark` excludes calls recorded up to that point from the results. `dump` writes the result file immediately (and does not write it again upon subsequent exit). Because the client must terminate without a clean shutdown, `frameBenchmark` sends `mark` after entering the world and `dump` once the measurement duration has passed.

## What it owns
- `TickProbeAgent`: Reads arguments, wraps the target class when it is defined, and writes records to a file when the JVM exits.
- `TickWrapper`: Wraps the target method using the standard JDK Class-File API (`java.lang.classfile`). The original body is moved to a private method `<name>$tickProbe`, and a new method with the same name and access modifier calls it between two clock reads. Because the original code is copied as is and the new method has no branches, there is no need to compute stack map frames or load other classes.
- `TimedCallEvent`: A JFR event representing a single call when `jfr=true`. It is placed in the boot classpath jar alongside `TickRecorder`.
- `TickRecorder`: Collects the nanoseconds elapsed for each invocation. The file is written alongside and then moved so that partially written files are never visible. The agent appends a temporary jar containing only this class to the boot classpath. Therefore, all loaders, including the Plexus Mod Loader game classloader, see the same class.

## What it does not do
It is not part of Plexus Mod Loader and is not published. It does not alter the behavior of the target method. Result analysis (percentiles, JFR) is performed by `TickBenchmarkTask` in `build-logic`.

## Dependencies
Uses only the JDK 25 standard library (`java.instrument`, `java.lang.classfile`). Tests use JUnit.

## Key entry points
`TickProbeAgent.premain` (jar manifest `Premain-Class`)

## Build and test
```powershell
.\gradlew.bat :tools:tick-probe:test
.\gradlew.bat :plexus-bootstrap:tickBenchmark    # Actual measurement (approx. 7 min, no window; fixed heap with -PtickBenchmarkHeap=2g)
.\gradlew.bat :plexus-bootstrap:frameBenchmark   # Client frame measurement (game window opens 12 times)
```
`TickWrapperTest` wraps, loads, and executes classes compiled with javac. It verifies that the original body executes, each invocation is recorded, access modifiers are preserved, long arguments and return values are passed through unchanged, only calls after `mark` are written to the file, and that events accurately reflect the recorded time when `jfr=true`.

## Typical flow
Start with `-javaagent` → Add recorder jar to boot path → Wrap upon target class definition (`[tick-probe] timing …` on standard error) → Record each invocation → Shutdown hook writes to `out` file, one line per record

## Known limitations
- If the target is not loaded or the method does not exist, an empty file remains. `TickBenchmarkTask` treats this as a failure based on the `[tick-probe] timing` line and a minimum tick count.
- Static methods are not wrapped.
- The cost of measurement itself (two `System.nanoTime` calls and an array write per invocation) applies equally to both sides.
- When `jfr=true`, one additional JFR event is recorded per invocation. This is for profiling purposes, and tick times measured this way are not used as benchmark results.
