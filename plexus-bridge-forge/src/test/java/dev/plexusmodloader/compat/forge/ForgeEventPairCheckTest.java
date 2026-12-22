package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.runtime.compat.ForgeOnNeoForgeScope;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Forge on NeoForge, F-N3: the event pairs hold for the NeoForge and Forge releases Plexus Mod Loader pins for Minecraft
 * 26.1, 26.1.1, 26.1.2, 26.2 and 26.3 (their {@code universal} jars, from {@code plexus.forgeEventJars}), and the runtime
 * hands over the Forge mods that use them.
 */
class ForgeEventPairCheckTest {

    /** Each Minecraft 26.x release's NeoForge and Forge universal jar name prefixes. */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void everyPairHolds(String neoForge, String forge) throws IOException {
        assertEquals(List.of(), ForgeEventPairCheck.missing(ForgeEventPairs.GAME_EVENTS, jar(neoForge), jar(forge)));
    }

    /**
     * NeoForge's player events declare {@code getEntity()} bridges returning less specific types; the check takes the
     * player getter of their superclass, as reflection does, and a pair is checked whichever games it is passed on in.
     */
    @Test
    void playerAndClientPairsAreChecked() throws IOException {
        List<ForgeEventPairs.Pair> pairs = ForgeEventPairs.GAME_EVENTS.stream()
                .filter(pair -> pair.neoForge().contains(".PlayerEvent$")
                        || pair.neoForge().contains(".PlayerTickEvent$")
                        || pair.where() == ForgeEventPairs.Where.CLIENT)
                .toList();
        assertEquals(14, pairs.size());
        assertEquals(List.of(), ForgeEventPairCheck.missing(pairs, jar("neoforge-26.2."), jar("forge-26.2-")));
    }

    /** A cancellable Forge event paired with a NeoForge event that cannot be cancelled, and a constructor not found. */
    @Test
    void aPairThatDoesNotHoldIsNamed() throws IOException {
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(
                "net.neoforged.neoforge.event.server.ServerStartingEvent",
                "net.minecraftforge.event.entity.EntityJoinLevelEvent",
                List.of(new ForgeEventPairs.Getter("getServer")));
        List<String> missing = ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.2."), jar("forge-26.2-"));
        assertEquals(1, missing.size());
        assertTrue(
                missing.getFirst().contains("no public <init>(Lnet/minecraft/server/MinecraftServer;)V"),
                missing::toString);
        assertTrue(missing.getFirst().contains("cancellable, but"), missing::toString);
    }

    @Test
    void aMissingGetterIsNamed() throws IOException {
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(
                "net.neoforged.neoforge.event.server.ServerStartingEvent",
                "net.minecraftforge.event.server.ServerStartingEvent",
                List.of(new ForgeEventPairs.Getter("getLevel")));
        assertEquals(
                List.of("net.neoforged.neoforge.event.server.ServerStartingEvent ->"
                        + " net.minecraftforge.event.server.ServerStartingEvent: no getLevel()"),
                ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.2."), jar("forge-26.2-")));
    }

    /** NeoForge's and Forge's reload listener events have what the host passes on, on every 26.x release. */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void reloadListenersHold(String neoForge, String forge) throws IOException {
        assertEquals(List.of(), ForgeEventPairCheck.missingReloadListeners(jar(neoForge), jar(forge)));
    }

    /** NeoForge's and Forge's key mapping registration events have what the host passes on, on every 26.x release. */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void keyMappingsHold(String neoForge, String forge) throws IOException {
        assertEquals(List.of(), ForgeEventPairCheck.missingKeyMappings(jar(neoForge), jar(forge)));
    }

    /**
     * ADR-0051 57: NeoForge's and Forge's new registry events have what the host passes on, on every 26.x release
     * (NeoForge's data pack registry event is {@code NewDatapackRegistryEvent} in 26.3).
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void newRegistriesHold(String neoForge, String forge) throws IOException {
        assertEquals(List.of(), ForgeEventPairCheck.missingNewRegistries(jar(neoForge), jar(forge)));
    }

    /** With the two jars swapped, NeoForge's events and Forge's are not found. */
    @Test
    void newRegistriesThatDoNotHoldAreNamed() throws IOException {
        List<String> missing = ForgeEventPairCheck.missingNewRegistries(jar("forge-26.2-"), jar("neoforge-26.2."));
        assertEquals(
                List.of(
                        "no net/neoforged/neoforge/registries/NewRegistryEvent",
                        "no NeoForge data pack registry event of " + ForgeEventPairCheck.NEOFORGE_DATA_PACK_REGISTRY,
                        "no net/minecraftforge/registries/NewRegistryEvent",
                        "no net/minecraftforge/registries/DataPackRegistryEvent$NewRegistry"),
                missing);
    }

    /**
     * ADR-0051 49: NeoForge's and Forge's client reload listener events have what the host passes on, on every 26.x
     * release.
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void clientReloadListenersHold(String neoForge, String forge) throws IOException {
        assertEquals(List.of(), ForgeEventPairCheck.missingClientReloadListeners(jar(neoForge), jar(forge)));
    }

    @Test
    void clientReloadListenersThatDoNotHoldAreNamed() throws IOException {
        assertEquals(
                List.of(
                        "no net/neoforged/neoforge/client/event/AddClientReloadListenersEvent",
                        "no net/minecraftforge/client/event/RegisterClientReloadListenersEvent"),
                ForgeEventPairCheck.missingClientReloadListeners(jar("forge-26.2-"), jar("neoforge-26.2.")));
    }

    /** ADR-0051 52: the layer tree of each release's {@code ForgeLayeredDraw.init} is one the host reads. */
    @ParameterizedTest
    @CsvSource({"forge-26.1-", "forge-26.1.1-", "forge-26.1.2-", "forge-26.2-", "forge-26.3-"})
    void guiLayersHold(String forge) throws IOException {
        assertEquals(null, ForgeEventPairCheck.missingGuiLayers(jar(forge)));
    }

    /** A jar without Forge's layer tree (NeoForge's) is named; the Forge mods naming the layer classes are left out. */
    @Test
    void guiLayersThatDoNotHoldAreNamed() throws IOException {
        assertEquals(
                "no net/minecraftforge/client/gui/overlay/ForgeLayeredDraw",
                ForgeEventPairCheck.missingGuiLayers(jar("neoforge-26.2.")));
    }

    @Test
    void keyMappingsThatDoNotHoldAreNamed() throws IOException {
        assertEquals(
                List.of(
                        "no net/neoforged/neoforge/client/event/RegisterKeyMappingsEvent",
                        "no net/minecraftforge/client/event/RegisterKeyMappingsEvent"),
                ForgeEventPairCheck.missingKeyMappings(jar("forge-26.2-"), jar("neoforge-26.2.")));
    }

    /** With the two jars swapped, neither event is found and the wrapper is named. */
    @Test
    void reloadListenersThatDoNotHoldAreNamed() throws IOException {
        assertEquals(
                List.of(
                        "no net/neoforged/neoforge/event/AddServerReloadListenersEvent",
                        "no net/minecraftforge/event/AddReloadListenerEvent",
                        "net/minecraftforge/event/AddReloadListenerEvent$WrappedStateAwareListener: no"
                                + " wrapped()Lnet/minecraft/server/packs/resources/PreparableReloadListener;"),
                ForgeEventPairCheck.missingReloadListeners(jar("forge-26.2-"), jar("neoforge-26.2.")));
    }

    /**
     * F-N4: NeoForge's registry event and Forge's registry event have what registration passes on, and Forge's {@code
     * ForgeRegistries} and {@code IForgeRegistry} what the host's views of the game's registries need.
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void registrationHolds(String neoForge, String forge) throws IOException {
        assertEquals(List.of(), ForgeEventPairCheck.missingRegistration(jar(neoForge), jar(forge)));
    }

    /**
     * With Forge's jar in NeoForge's place, NeoForge's registry event is not found, and the other way round, where Forge's
     * {@code RegistryObject} is missing too.
     */
    @Test
    void registrationThatDoesNotHoldIsNamed() throws IOException {
        Path neoForge = jar("neoforge-26.2.");
        Path forge = jar("forge-26.2-");
        assertEquals(
                List.of("no net/neoforged/neoforge/registries/RegisterEvent"),
                ForgeEventPairCheck.missingRegistration(forge, forge));
        assertEquals(
                List.of(
                        "no net/minecraftforge/registries/RegisterEvent",
                        "net/minecraftforge/registries/RegistryObject.class: 0 MappedRegistry.isIntrusive() call(s)",
                        "no net/minecraftforge/registries/ForgeRegistries.class",
                        "no net/minecraftforge/registries/IForgeRegistry"),
                ForgeEventPairCheck.missingRegistration(neoForge, neoForge));
    }

    /** The runtime's scope check lets a Forge mod register with Forge's {@code DeferredRegister} and a registry key. */
    @Test
    void theScopeCheckAllowsRegistrationWithARegistryKey() {
        for (String forge : List.of(
                "net/minecraftforge/registries/DeferredRegister",
                "net/minecraftforge/registries/RegistryObject",
                "net/minecraftforge/registries/RegisterEvent",
                "net/minecraftforge/registries/ForgeRegistries$Keys")) {
            assertTrue(ForgeOnNeoForgeScope.allowed(forge), forge);
        }
    }

    /** The runtime's scope check lets a Forge mod name every Forge event the host passes on. */
    @Test
    void theScopeCheckAllowsEveryPassedOnEvent() {
        for (ForgeEventPairs.Pair pair : ForgeEventPairs.GAME_EVENTS) {
            String forge = pair.forge().replace('.', '/');
            assertTrue(ForgeOnNeoForgeScope.allowed(forge), forge);
        }
    }

    /**
     * ADR-0051 25 and 55: Forge's {@code ItemTooltipEvent} has a shape that holds on every 26.x release. On 26.1.2 Forge
     * builds it with the tooltip display that NeoForge {@code 26.1.2.122}'s event has no getter for, and the shape that
     * holds there takes the display from the stack the way the game does.
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void theTooltipEventHasAShapeOnEveryRelease(String neoForge, String forge) throws IOException {
        List<ForgeEventPairs.Shaped> everyRelease = ForgeEventPairs.RELEASE_EVENTS.stream()
                .filter(shaped -> !shaped.forge().equals(TAGS_UPDATED))
                // ADR-0051 80: Forge 26.3 has no such event, so no mod built for it names one.
                .filter(shaped ->
                        !(forge.startsWith("forge-26.3-") && shaped.forge().equals(ENDER_ENTITY)))
                // ADR-0051 169: NeoForge 26.3 has no furnace fuel event; a mod that names Forge's is left out there.
                .filter(shaped -> !(forge.startsWith("forge-26.3-")
                        && shaped.forge().equals("net.minecraftforge.event.furnace.FurnaceFuelBurnTimeEvent")))
                .toList();
        assertEquals(java.util.Map.of(), ForgeEventPairCheck.unshaped(everyRelease, jar(neoForge), jar(forge)));
    }

    private static final String ENDER_ENTITY = "net.minecraftforge.event.entity.EntityTeleportEvent$EnderEntity";

    private static final String TAGS_UPDATED = "net.minecraftforge.event.TagsUpdatedEvent";

    /**
     * ADR-0051 62: Forge's tag update event is built from NeoForge's {@code ClientPacketReceived}, which NeoForge has
     * from {@code 26.1.2.122} on; on {@code 26.1} and {@code 26.1.1} that shape does not hold, and why is named
     * (ADR-0051 163 adds the shape those two have).
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-, false",
        "neoforge-26.1.1., forge-26.1.1-, false",
        "neoforge-26.1.2., forge-26.1.2-, true",
        "neoforge-26.2., forge-26.2-, true",
        "neoforge-26.3., forge-26.3-, true"
    })
    void theTagUpdateEventHoldsWhereNeoForgeHasItsClientPacketEvent(String neoForge, String forge, boolean holds)
            throws IOException {
        List<ForgeEventPairs.Shaped> tags = ForgeEventPairs.RELEASE_EVENTS.stream()
                .filter(shaped -> shaped.forge().equals(TAGS_UPDATED))
                .map(shaped -> new ForgeEventPairs.Shaped(
                        shaped.forge(), List.of(shaped.shapes().getFirst())))
                .toList();
        assertEquals(1, tags.size());
        java.util.Map<String, String> unshaped = ForgeEventPairCheck.unshaped(tags, jar(neoForge), jar(forge));
        if (holds) {
            assertEquals(java.util.Map.of(), unshaped);
        } else {
            assertEquals(java.util.Set.of("net/minecraftforge/event/TagsUpdatedEvent"), unshaped.keySet());
            assertTrue(
                    unshaped.values().iterator().next().contains("TagsUpdatedEvent$ClientPacketReceived"),
                    unshaped::toString);
        }
    }

    /** ADR-0051 62: a negated getter must return {@code boolean}; one NeoForge lacks is named. */
    @Test
    void aNegatedGetterNeoForgeLacksIsNamed() throws IOException {
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(
                "net.neoforged.neoforge.event.TagsUpdatedEvent$ClientPacketReceived",
                TAGS_UPDATED,
                List.of(
                        new ForgeEventPairs.Getter("getRegistries"),
                        new ForgeEventPairs.Constant(true),
                        new ForgeEventPairs.Negated("isIntegratedServer")),
                ForgeEventPairs.Where.CLIENT);
        List<String> missing = ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.3."), jar("forge-26.3-"));
        assertEquals(1, missing.size(), missing::toString);
        assertTrue(missing.getFirst().contains("no isIntegratedServer()Z"), missing::toString);
    }

    /**
     * ADR-0051 163: the tags event has its own class for the client's packet from 26.1.2 on, and one class with a cause
     * on 26.1 and 26.1.1. A cause NeoForge does not have is named.
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-, 1",
        "neoforge-26.1.1., forge-26.1.1-, 1",
        "neoforge-26.1.2., forge-26.1.2-, 0",
        "neoforge-26.2., forge-26.2-, 0",
        "neoforge-26.3., forge-26.3-, 0"
    })
    void theTagsEventHasAShapeOnEveryRelease(String neoForge, String forge, int first) throws IOException {
        List<ForgeEventPairs.Pair> shapes = ForgeEventPairs.RELEASE_EVENTS.stream()
                .filter(shaped -> shaped.forge().equals(TAGS_UPDATED))
                .findFirst()
                .orElseThrow()
                .shapes();
        int holding = 0;
        while (!ForgeEventPairCheck.missing(List.of(shapes.get(holding)), jar(neoForge), jar(forge))
                .isEmpty()) {
            holding++;
        }
        assertEquals(first, holding);
        ForgeEventPairs.Pair caused = shapes.get(1);
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(
                caused.neoForge(),
                caused.forge(),
                caused.arguments(),
                caused.where(),
                List.of(),
                java.util.Optional.of(new ForgeEventPairs.OnlyWhen("getUpdateCause", "NO_SUCH_CAUSE")));
        assertTrue(ForgeEventPairCheck.missing(List.of(wrong), jar(neoForge), jar(forge))
                .toString()
                .contains("no getUpdateCause() that can be NO_SUCH_CAUSE"));
    }

    /**
     * The first shape of the tooltip event that holds on a release, which the host also picks as it tries the shapes in
     * the same order: the 4 getters on 26.1 and 26.1.1, the display from the stack on 26.1.2 (ADR-0051 55), and the
     * display getter on 26.2 and 26.3, where the shape with the display from the stack holds too but comes later.
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-, 0",
        "neoforge-26.1.1., forge-26.1.1-, 0",
        "neoforge-26.1.2., forge-26.1.2-, 2",
        "neoforge-26.2., forge-26.2-, 1",
        "neoforge-26.3., forge-26.3-, 1"
    })
    void theHostAndTheCheckPickTheSameTooltipShape(String neoForge, String forge, int first) throws IOException {
        ForgeEventPairs.Shaped tooltip = ForgeEventPairs.RELEASE_EVENTS.stream()
                .filter(shaped -> shaped.forge().endsWith("ItemTooltipEvent"))
                .findFirst()
                .orElseThrow();
        assertEquals(3, tooltip.shapes().size());
        int holding = -1;
        for (int i = 0; i < tooltip.shapes().size() && holding < 0; i++) {
            if (ForgeEventPairCheck.missing(List.of(tooltip.shapes().get(i)), jar(neoForge), jar(forge))
                    .isEmpty()) {
                holding = i;
            }
        }
        assertEquals(first, holding);
    }

    /**
     * ADR-0051 55: the display from the stack needs the NeoForge getter to return Minecraft's {@code ItemStack}; a getter
     * of another type does not hold, and says why.
     */
    @Test
    void theDisplayFromTheStackNeedsAStackGetter() throws IOException {
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(
                "net.neoforged.neoforge.event.entity.player.ItemTooltipEvent",
                "net.minecraftforge.event.entity.player.ItemTooltipEvent",
                List.of(
                        new ForgeEventPairs.Getter("getItemStack"),
                        new ForgeEventPairs.Getter("getEntity"),
                        new ForgeEventPairs.Getter("getToolTip"),
                        new ForgeEventPairs.Getter("getFlags"),
                        new ForgeEventPairs.Getter("getContext"),
                        new ForgeEventPairs.StackTooltipDisplay("getFlags")));
        List<String> missing =
                ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.1.2."), jar("forge-26.1.2-"));
        assertEquals(1, missing.size(), missing::toString);
        assertTrue(missing.getFirst().contains("getFlags() does not return an item stack"), missing::toString);
    }

    /**
     * ADR-0051 29: each screen and input event, the client command registration (ADR-0051 49) and the screen drawing
     * and chat events (ADR-0051 74) has one shape,
     * passed on in a client game only, and it holds on every 26.x release, so no Forge mod is left out for naming one.
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void theScreenAndInputEventsHoldOnEveryRelease(String neoForge, String forge) throws IOException {
        List<ForgeEventPairs.Shaped> input = ForgeEventPairs.RELEASE_EVENTS.stream()
                .filter(shaped -> shaped.forge().startsWith("net.minecraftforge.client.event."))
                .toList();
        // ADR-0051 M3 added the movement input and the camera angles.
        assertEquals(36, input.size());
        for (ForgeEventPairs.Shaped shaped : input) {
            assertEquals(1, shaped.shapes().size(), shaped.forge());
            assertTrue(shaped.shapes().getFirst().where().clientOnly(), shaped.forge());
        }
        // ADR-0051 77: the ones NeoForge posts to the mod buses.
        assertEquals(
                List.of(
                        "net.minecraftforge.client.event.TextureStitchEvent$Post",
                        "net.minecraftforge.client.event.ModelEvent$BakingCompleted"),
                input.stream()
                        .filter(shaped -> shaped.shapes().getFirst().where() == ForgeEventPairs.Where.CLIENT_MOD_BUS)
                        .map(ForgeEventPairs.Shaped::forge)
                        .toList());
        assertEquals(
                List.of(),
                ForgeEventPairCheck.missing(
                        input.stream().map(shaped -> shaped.shapes().getFirst()).toList(), jar(neoForge), jar(forge)));
    }

    /**
     * ADR-0051 65: Forge's {@code ScreenEvent$Opening} is built from NeoForge's current and new screen, writes the new
     * screen back and cancels NeoForge's event when Forge's listeners leave no screen; {@code Init$Pre} and {@code
     * Init$Post} get consumers that call NeoForge's {@code addListener} and {@code removeListener}.
     */
    @Test
    void theScreenOpeningAndInitShapes() {
        ForgeEventPairs.Pair opening = shape("ScreenEvent$Opening");
        assertEquals(
                List.of(new ForgeEventPairs.Getter("getCurrentScreen"), new ForgeEventPairs.Getter("getNewScreen")),
                opening.arguments());
        assertEquals(
                List.of(new ForgeEventPairs.ValueWrittenBack("getNewScreen", "setNewScreen", true)),
                opening.writeBacks());
        for (String init : List.of("ScreenEvent$Init$Pre", "ScreenEvent$Init$Post")) {
            assertEquals(
                    List.of(
                            new ForgeEventPairs.Getter("getScreen"),
                            new ForgeEventPairs.Getter("getListenersList"),
                            new ForgeEventPairs.ListenerConsumer("addListener"),
                            new ForgeEventPairs.ListenerConsumer("removeListener")),
                    shape(init).arguments(),
                    init);
        }
        // Their abstract superclass, which a listener for both names, is in the scope too.
        assertTrue(ForgeOnNeoForgeScope.allowed("net/minecraftforge/client/event/ScreenEvent$Init"));
    }

    /** A consumer over a NeoForge method that does not exist, or takes no single object, is named. */
    @Test
    void aListenerConsumerNeoForgeLacksIsNamed() throws IOException {
        ForgeEventPairs.Pair pre = shape("ScreenEvent$Init$Pre");
        List<ForgeEventPairs.Argument> arguments = new java.util.ArrayList<>(pre.arguments());
        arguments.set(3, new ForgeEventPairs.ListenerConsumer("dropListener"));
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(pre.neoForge(), pre.forge(), arguments, pre.where());
        List<String> missing = ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.2."), jar("forge-26.2-"));
        assertEquals(1, missing.size(), missing::toString);
        assertTrue(missing.getFirst().contains("no dropListener(object)V"), missing::toString);
    }

    /**
     * ADR-0051 66: NeoForge's and Forge's tooltip component factory events have what the host passes on, and Forge's
     * client item extensions have the one call the rule redirects and NeoForge's the members the host calls, on every
     * 26.x release.
     */
    @ParameterizedTest
    @CsvSource({
        "neoforge-26.1.0., forge-26.1-",
        "neoforge-26.1.1., forge-26.1.1-",
        "neoforge-26.1.2., forge-26.1.2-",
        "neoforge-26.2., forge-26.2-",
        "neoforge-26.3., forge-26.3-"
    })
    void tooltipFactoriesAndItemExtensionsHold(String neoForge, String forge) throws IOException {
        assertEquals(List.of(), ForgeEventPairCheck.missingTooltipComponentFactories(jar(neoForge), jar(forge)));
        assertEquals(List.of(), ForgeItemExtensionRules.missing(jar(neoForge), jar(forge)));
    }

    /** ADR-0051 66: jars swapped have neither event nor the members, and each is named. */
    @Test
    void tooltipFactoriesAndItemExtensionsThatDoNotHoldAreNamed() throws IOException {
        assertEquals(
                List.of(
                        "no net/neoforged/neoforge/client/event/RegisterClientTooltipComponentFactoriesEvent",
                        "no net/minecraftforge/client/event/RegisterClientTooltipComponentFactoriesEvent"),
                ForgeEventPairCheck.missingTooltipComponentFactories(jar("forge-26.2-"), jar("neoforge-26.2.")));
        List<String> missing = ForgeItemExtensionRules.missing(jar("forge-26.2-"), jar("neoforge-26.2."));
        assertEquals(3, missing.size(), missing::toString);
        assertTrue(missing.getFirst().contains("has no method"), missing::toString);
    }

    /**
     * ADR-0051 66: Forge's {@code GatherComponents} is built from NeoForge's stack, screen size, element list and width,
     * and writes the {@code int} width back; a primitive write-back that would cancel on {@code null}, or whose setter
     * NeoForge lacks, is named.
     */
    @Test
    void theTooltipGatherEventWritesItsWidthBack() throws IOException {
        ForgeEventPairs.Pair gather = shape("RenderTooltipEvent$GatherComponents");
        assertEquals(List.of(new ForgeEventPairs.ValueWrittenBack("getMaxWidth", "setMaxWidth")), gather.writeBacks());
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(
                gather.neoForge(),
                gather.forge(),
                gather.arguments(),
                gather.where(),
                List.of(
                        new ForgeEventPairs.ValueWrittenBack("getMaxWidth", "setMaxWidth", true),
                        new ForgeEventPairs.ValueWrittenBack("getScreenWidth", "setScreenWidth")));
        List<String> missing = ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.2."), jar("forge-26.2-"));
        assertEquals(1, missing.size(), missing::toString);
        assertTrue(missing.getFirst().contains("getMaxWidth() returns I, which is never null"), missing::toString);
        assertTrue(missing.getFirst().contains("no setScreenWidth(I)V"), missing::toString);
        assertTrue(ForgeOnNeoForgeScope.allowed("net/minecraftforge/client/event/RenderTooltipEvent$GatherComponents"));
    }

    private static ForgeEventPairs.Pair shape(String name) {
        return ForgeEventPairs.RELEASE_EVENTS.stream()
                .filter(shaped -> shaped.forge().endsWith("." + name))
                .findFirst()
                .orElseThrow()
                .shapes()
                .getFirst();
    }

    /**
     * ADR-0051 31: a pair that writes Forge's result back needs Forge's {@code resultHolder()} and NeoForge's setter of
     * a result enum with {@code FORCE_HANDLED} and {@code FORCE_UNHANDLED}; a setter NeoForge does not have is named.
     */
    @Test
    void aResultSetterNeoForgeLacksIsNamed() throws IOException {
        ForgeEventPairs.Pair pressed = ForgeEventPairs.RELEASE_EVENTS.stream()
                .filter(shaped -> shaped.forge().endsWith("ScreenEvent$MouseButtonPressed$Post"))
                .findFirst()
                .orElseThrow()
                .shapes()
                .getFirst();
        assertEquals(
                List.of(), ForgeEventPairCheck.missing(List.of(pressed), jar("neoforge-26.2."), jar("forge-26.2-")));
        List<ForgeEventPairs.Argument> arguments = new java.util.ArrayList<>(pressed.arguments());
        arguments.set(arguments.size() - 1, new ForgeEventPairs.HeldResult("setOutcome"));
        ForgeEventPairs.Pair wrong =
                new ForgeEventPairs.Pair(pressed.neoForge(), pressed.forge(), arguments, pressed.where());
        List<String> missing = ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.2."), jar("forge-26.2-"));
        assertEquals(1, missing.size(), missing::toString);
        assertTrue(missing.getFirst().contains("no setOutcome(enum)V"), missing::toString);
    }

    /**
     * ADR-0051 61: what Forge's listeners set is written back only through a Forge getter and a NeoForge setter of the
     * same type, or a Forge {@code Result} getter; a getter Forge lacks, a setter NeoForge lacks and a type that differs
     * are named.
     */
    @Test
    void aWriteBackThatDoesNotFitIsNamed() throws IOException {
        ForgeEventPairs.Pair rightClick = ForgeEventPairs.GAME_EVENTS.stream()
                .filter(pair -> pair.forge().endsWith("PlayerInteractEvent$RightClickBlock"))
                .findFirst()
                .orElseThrow();
        assertEquals(3, rightClick.writeBacks().size());
        ForgeEventPairs.Pair wrong = new ForgeEventPairs.Pair(
                rightClick.neoForge(),
                rightClick.forge(),
                rightClick.arguments(),
                rightClick.where(),
                List.of(
                        new ForgeEventPairs.ValueWrittenBack("getUseBlock", "setCancellationResult"),
                        new ForgeEventPairs.ResultWrittenBack("getCancellationResult", "setUseItem"),
                        new ForgeEventPairs.ValueWrittenBack("getOutcome", "setOutcome")));
        List<String> missing = ForgeEventPairCheck.missing(List.of(wrong), jar("neoforge-26.3."), jar("forge-26.3-"));
        assertEquals(1, missing.size(), missing::toString);
        assertTrue(
                missing.getFirst().contains("getUseBlock() returns Lnet/minecraftforge/common/util/Result;"),
                missing::toString);
        assertTrue(
                missing.getFirst()
                        .contains("getCancellationResult() does not return Lnet/minecraftforge/common/util/Result;"),
                missing::toString);
        assertTrue(missing.getFirst().contains("no getOutcome() on"), missing::toString);
        assertTrue(missing.getFirst().contains("no setOutcome(object)V"), missing::toString);
    }

    /** The jar check finds a Forge class named in a descriptor or as an inner class, and not a longer class name. */
    @Test
    void namedFindsAClassInTheConstantPool(@org.junit.jupiter.api.io.TempDir Path directory) throws IOException {
        Path jar = directory.resolve("mod.jar");
        try (java.util.jar.JarOutputStream out =
                new java.util.jar.JarOutputStream(java.nio.file.Files.newOutputStream(jar))) {
            out.putNextEntry(new java.util.jar.JarEntry("example/Listener.class"));
            out.write(java.lang.classfile.ClassFile.of()
                    .build(
                            java.lang.constant.ClassDesc.of("example.Listener"),
                            builder -> builder.withMethod(
                                    "tooltip",
                                    java.lang.constant.MethodTypeDesc.ofDescriptor(
                                            "(Lnet/minecraftforge/event/entity/player/ItemTooltipEvent;)V"),
                                    java.lang.reflect.AccessFlag.STATIC.mask(),
                                    method -> method.withCode(code -> code.return_()))));
            out.closeEntry();
        }
        String tooltip = "net/minecraftforge/event/entity/player/ItemTooltipEvent";
        assertEquals(java.util.Set.of(tooltip), ForgeEventPairCheck.named(jar, java.util.Set.of(tooltip)));
        assertEquals(
                java.util.Set.of(),
                ForgeEventPairCheck.named(jar, java.util.Set.of("net/minecraftforge/event/entity/player/ItemTooltip")));
    }

    /** The runtime's scope check lets a Forge mod name the release events; the host leaves it out where none holds. */
    @Test
    void theScopeCheckAllowsTheReleaseEvents() {
        for (ForgeEventPairs.Shaped shaped : ForgeEventPairs.RELEASE_EVENTS) {
            String forge = shaped.forge().replace('.', '/');
            assertTrue(ForgeOnNeoForgeScope.allowed(forge), forge);
        }
    }

    private static Path jar(String fileNamePrefix) {
        String jars = System.getProperty("plexus.forgeEventJars");
        return Arrays.stream(jars.split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith(fileNamePrefix))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + fileNamePrefix + "* in " + jars));
    }
}
