package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.ForeignPayloads;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraftforge.network.ForgePayload;
import net.minecraftforge.network.NetworkRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

/**
 * ADR-0026 40: Fabric API's networking and MinecraftForge's on one connection. Fabric API's codec owns {@code
 * minecraft:register}; before, Forge's channel list on that id was written with it and a player could not join ({@code
 * ForgePayload cannot be cast to RegistrationPayload}). Stand-ins for Forge's {@code ForgePayload}, {@code
 * NetworkRegistry} and {@code ForgeHooks}.
 */
class ForgeForeignPayloadsTest {

    private static final Object FABRIC_CODEC = "Fabric API's minecraft:register codec";
    private static final Identifier REGISTER = new Identifier("minecraft:register");

    /** Fabric API's own object for {@code minecraft:register}. */
    private record FabricRegistration() implements CustomPacketPayload {
        @Override
        public Type type() {
            return new Type("minecraft:register");
        }
    }

    @BeforeEach
    void installHost() {
        NetworkRegistry.channels().clear();
        NetworkRegistry.channels().put(REGISTER, "Forge's ChannelListManager");
        ForgeForeignPayloads.install(ForgeForeignPayloadsTest.class.getClassLoader());
    }

    @Test
    void forgesPayloadOnAnIdFabricOwnsIsWrittenWithForgesCodec() {
        Object codec = ForeignPayloads.encoderFor(new ForgePayload(REGISTER), FABRIC_CODEC);

        assertEquals("Forge's codec for minecraft:register", codec);
        assertSame(codec, ForeignPayloads.encoderFor(new ForgePayload(REGISTER), FABRIC_CODEC));
    }

    @Test
    void otherLoadersPayloadsKeepTheGamesChoice() {
        assertSame(FABRIC_CODEC, ForeignPayloads.encoderFor(new FabricRegistration(), FABRIC_CODEC));
    }

    @Test
    void forgesPayloadWithoutAChannelKeepsTheGamesChoice() {
        Object chosen = "the game's codec";

        assertSame(chosen, ForeignPayloads.encoderFor(new ForgePayload(new Identifier("forge_hello:none")), chosen));
    }

    /** Before 1.21.11 the game names the id's class {@code ResourceLocation}; the same stand-ins under that name. */
    @Test
    void theIdMayBeAResourceLocation() throws Exception {
        ClassLoader game = new ResourceLocationGame();
        Object register = game.loadClass("net.minecraft.resources.ResourceLocation")
                .getConstructor(String.class)
                .newInstance("minecraft:register");
        @SuppressWarnings("unchecked")
        Map<Object, Object> channels = (Map<Object, Object>) game.loadClass(NetworkRegistry.class.getName())
                .getMethod("channels")
                .invoke(null);
        channels.put(register, "Forge's ChannelListManager");
        Object payload = game.loadClass(ForgePayload.class.getName())
                .getConstructor(register.getClass())
                .newInstance(register);

        ForgeForeignPayloads.install(game);

        assertEquals("Forge's codec for minecraft:register", ForeignPayloads.encoderFor(payload, FABRIC_CODEC));
    }

    /** Defines the stand-ins itself, with {@code Identifier} renamed to {@code ResourceLocation}. */
    private static final class ResourceLocationGame extends ClassLoader {

        private static final String IDENTIFIER = "net/minecraft/resources/Identifier";
        private static final String RESOURCE_LOCATION = "net/minecraft/resources/ResourceLocation";

        ResourceLocationGame() {
            super(ForgeForeignPayloadsTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("net.minecraft.") && !name.startsWith("net.minecraftforge.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                return loaded != null ? loaded : renamed(name);
            }
        }

        private Class<?> renamed(String name) throws ClassNotFoundException {
            String path = name.replace('.', '/');
            String source = path.equals(RESOURCE_LOCATION) ? IDENTIFIER : path;
            try (InputStream in = getParent().getResourceAsStream(source + ".class")) {
                if (in == null) {
                    throw new ClassNotFoundException(name);
                }
                ClassWriter writer = new ClassWriter(0);
                new ClassReader(in)
                        .accept(
                                new ClassRemapper(
                                        writer,
                                        new SimpleRemapper(Opcodes.ASM9, Map.of(IDENTIFIER, RESOURCE_LOCATION))),
                                0);
                byte[] bytes = writer.toByteArray();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    @Test
    void onlyForgesPayloadsAreForgesOwn() {
        assertFalse(ForeignPayloads.foreign(new ForgePayload(REGISTER), "PLAY"));
        assertTrue(ForeignPayloads.foreign(new FabricRegistration(), "PLAY"));
    }
}
