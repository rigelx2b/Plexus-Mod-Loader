package dev.plexusmodloader.compat.forge.fml;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import org.junit.jupiter.api.Test;

/**
 * The host's class processors for Forge mods against the processor FML's Mixin reads classes up to (ADR-0051 167):
 * {@code mixin} on FML 11, {@code mixin_frame_context} on FML 12. The placeholders of {@link FmlSharedMixin} stand in
 * for FML's, whose names and order {@link FmlSharedMixinPlaceholderTest} pins.
 */
class BeforeMixinProcessorTest {

    private static final List<ClassProcessor> HOST = List.of(
            new ForgeFluidTypeNames.Processor(Set.of()),
            new ForgeFrameTypeWidening.Processor(Set.of()),
            new ForgeDistCleaning.Processor(null, Set.of()));

    @Test
    void mixinOnFml12ReadsClassesTheHostChanged() {
        ClassProcessor mixin = FmlSharedMixin.placeholderProcessor();
        ClassProcessor reads = FmlSharedMixin.placeholderGeneratingProcessor();

        assertHostRunsBefore(reads, List.of(mixin, reads));
    }

    @Test
    void mixinOnFml11ReadsClassesTheHostChanged() {
        ClassProcessor mixin = FmlSharedMixin.placeholderProcessor();

        assertHostRunsBefore(mixin, List.of(mixin));
    }

    private static void assertHostRunsBefore(ClassProcessor reads, List<ClassProcessor> fml) {
        List<ClassProcessor> all = new ArrayList<>(fml);
        all.addAll(HOST);
        List<ClassProcessor> sorted = FmlSharedMixinPlaceholderTest.sort(all);
        for (ClassProcessor host : HOST) {
            assertTrue(
                    sorted.indexOf(host) < sorted.indexOf(reads),
                    () -> host.name() + " runs after " + reads.name() + ": "
                            + FmlSharedMixinPlaceholderTest.names(sorted));
        }
    }
}
