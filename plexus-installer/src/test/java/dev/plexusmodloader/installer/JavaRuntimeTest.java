package dev.plexusmodloader.installer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** installerJava17Test runs the installer's tests on Java 17; this fails if they ran on another Java. */
class JavaRuntimeTest {

    @Test
    @EnabledIfSystemProperty(named = "plexus.expectedJava", matches = "\\d+")
    void theTestsRunOnTheExpectedJava() {
        assertEquals(
                Integer.parseInt(System.getProperty("plexus.expectedJava")),
                Runtime.version().feature(),
                "java.home " + System.getProperty("java.home"));
    }
}
