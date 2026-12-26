package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MixinMemberNotationTest {

    @Test
    void readsAnOwnerBeforeADot() {
        assertEquals("Lgame/Item;isEmpty()Z", MixinMemberNotation.canonical("game/Item.isEmpty()Z"));
        assertEquals("Lgame/Item;isEmpty()Z", MixinMemberNotation.canonical("game.Item.isEmpty()Z"));
        assertEquals(
                "Lgame/Player;hand(Lgame/Hand;)Lgame/Item;",
                MixinMemberNotation.canonical("game/Player.hand (Lgame/Hand;)Lgame/Item;"));
    }

    @Test
    void keepsTheOtherForms() {
        assertEquals("Lgame/Item;isEmpty()Z", MixinMemberNotation.canonical("Lgame/Item;isEmpty()Z"));
        assertEquals("Lgame/Item;count:I", MixinMemberNotation.canonical("Lgame/Item;count:I"));
        assertEquals("isEmpty", MixinMemberNotation.canonical("isEmpty"));
        assertEquals("/^get.*/", MixinMemberNotation.canonical("/^get.*/"));
    }
}
