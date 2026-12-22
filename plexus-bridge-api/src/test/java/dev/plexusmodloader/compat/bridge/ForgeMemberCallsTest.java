package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ForgeMemberCallsTest {

    private static final String SPEC =
            "Lnet/minecraftforge/fml/config/ModConfig$Type;Lnet/neoforged/fml/config/IConfigSpec;";

    @Test
    void configRegistryCallsGoToTheAdapterWithAnObjectReceiver() {
        for (String arguments : new String[] {
            "Ljava/lang/String;" + SPEC + ")V",
            "Ljava/lang/String;" + SPEC + "Ljava/lang/String;)V",
            "Lnet/minecraftforge/fml/ModContainer;" + SPEC + ")V",
            "Lnet/minecraftforge/fml/ModContainer;" + SPEC + "Ljava/lang/String;)V"
        }) {
            ForgeMemberCalls.Answer answer = ForgeMemberCalls.answer(
                            ForgeMemberCalls.CONFIG_REGISTRY, "register", "(" + arguments)
                    .orElseThrow();

            assertEquals(ForgeMemberCalls.ADAPTERS + "NeoForgeConfigAdapter", answer.owner());
            assertEquals("register", answer.name());
            assertEquals("(Ljava/lang/Object;" + arguments, answer.descriptor());
        }
    }

    /** ADR-0051 164. */
    @Test
    void aTagReadThroughAConditionContextGoesToTheAdapter() {
        String context = ForgeClassRenames.CONDITION + "$IContext";
        String arguments = "Lnet/minecraft/tags/TagKey;)Ljava/util/Collection;";
        ForgeMemberCalls.Answer answer =
                ForgeMemberCalls.answer(context, "getTag", "(" + arguments).orElseThrow();

        assertEquals(ForgeMemberCalls.ADAPTERS + "ConditionsAdapter", answer.owner());
        assertEquals("getTag", answer.name());
        assertEquals("(L" + context + ";" + arguments, answer.descriptor());
    }

    @Test
    void otherConfigRegistryCallsStay() {
        assertTrue(ForgeMemberCalls.answer(ForgeMemberCalls.CONFIG_REGISTRY, "register", "(Ljava/lang/String;)V")
                .isEmpty());
        assertTrue(ForgeMemberCalls.OWNERS.contains(ForgeMemberCalls.CONFIG_REGISTRY));
    }
}
