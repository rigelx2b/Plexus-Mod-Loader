package com.example.forgeonneoforgejarjar.library;

/** A plain library class, nested in the Forge test mod with Forge's jar-in-jar. */
public final class Greeting {

    private Greeting() {}

    /** The text the mod logs, to show that the nested library was loaded. */
    public static String text() {
        return "hello from the nested library";
    }
}
