package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** ADR-0051 27: the opt-in diagnosis that names every reason of every Forge mod. */
class ForgeOnNeoForgeDiagnosisTest {

    private static final Path RUNS = Path.of("mods", "runs.jar");
    private static final Path SCOPED = Path.of("mods", "scoped.jar");
    private static final Path LINKED = Path.of("mods", "linked.jar");

    /** Each check's reasons stay with their check, in the order of the jars given; a jar without any fits. */
    @Test
    void findingsKeepEachChecksReasons() {
        List<ForgeOnNeoForgeDiagnosis.Finding> findings = ForgeOnNeoForgeDiagnosis.findings(
                List.of(RUNS, SCOPED, LINKED),
                List.of(RUNS),
                Map.of(SCOPED, List.of("net/minecraftforge/common/capabilities/Capability")),
                Map.of(SCOPED, List.of("requires absent 1.0, which is not installed")),
                Map.of(SCOPED, List.of("a mixin part"), LINKED, List.of("1 access transformer line(s)")));

        assertEquals(
                List.of(RUNS, SCOPED, LINKED),
                findings.stream().map(ForgeOnNeoForgeDiagnosis.Finding::jar).toList());
        assertTrue(findings.get(0).fits());
        assertTrue(findings.get(0).runs());
        ForgeOnNeoForgeDiagnosis.Finding scoped = findings.get(1);
        assertFalse(scoped.fits());
        assertFalse(scoped.runs());
        assertEquals(List.of("net/minecraftforge/common/capabilities/Capability"), scoped.scope());
        assertEquals(List.of("requires absent 1.0, which is not installed"), scoped.metadata());
        assertEquals(List.of("a mixin part"), scoped.link());
        assertEquals(List.of(), findings.get(2).scope());
        assertEquals(List.of("1 access transformer line(s)"), findings.get(2).link());
    }

    /** The log line has one field per check, split by {@code " | "}, and each check's reasons by {@code " ;; "}. */
    @Test
    void theLineSplitsChecksAndReasons() {
        ForgeOnNeoForgeDiagnosis.Finding finding =
                new ForgeOnNeoForgeDiagnosis.Finding(SCOPED, false, List.of("a", "b"), List.of(), List.of("c"));

        assertEquals(
                "Forge on NeoForge diagnosis: scoped.jar is left out | scope: a ;; b | metadata: - | link: c",
                finding.line());
        assertEquals(
                "Forge on NeoForge diagnosis: runs.jar runs | scope: - | metadata: - | link: -",
                new ForgeOnNeoForgeDiagnosis.Finding(RUNS, true, List.of(), List.of(), List.of()).line());
    }

    /** Off unless the property is {@code all}. */
    @Test
    void onlyAllTurnsItOn() {
        String before = System.getProperty(ForgeOnNeoForgeDiagnosis.PROPERTY);
        try {
            System.clearProperty(ForgeOnNeoForgeDiagnosis.PROPERTY);
            assertFalse(ForgeOnNeoForgeDiagnosis.enabled());
            System.setProperty(ForgeOnNeoForgeDiagnosis.PROPERTY, "on");
            assertFalse(ForgeOnNeoForgeDiagnosis.enabled());
            System.setProperty(ForgeOnNeoForgeDiagnosis.PROPERTY, "all");
            assertTrue(ForgeOnNeoForgeDiagnosis.enabled());
        } finally {
            if (before == null) {
                System.clearProperty(ForgeOnNeoForgeDiagnosis.PROPERTY);
            } else {
                System.setProperty(ForgeOnNeoForgeDiagnosis.PROPERTY, before);
            }
        }
    }
}
