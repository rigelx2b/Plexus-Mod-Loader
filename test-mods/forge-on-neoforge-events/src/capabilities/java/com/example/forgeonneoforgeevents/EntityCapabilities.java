package com.example.forgeonneoforgeevents;

import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.capabilities.AutoRegisterCapability;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

/** A note on every entity, a Forge capability saved with it (ADR-0051 84). */
public final class EntityCapabilities {

    /** The capability's type. */
    @AutoRegisterCapability
    public interface Note {
        String text();

        void text(String text);
    }

    private static final Capability<Note> NOTE = CapabilityManager.get(new CapabilityToken<Note>() {});

    private EntityCapabilities() {}

    static void listen() {
        // Many mods ask before they attach, so that nothing is attached twice. The question must not start the event
        // again.
        AttachCapabilitiesEvent.Entities.BUS.addListener(event -> {
            if (!event.getObject().getCapability(NOTE).isPresent()) {
                event.addCapability(
                        Identifier.fromNamespaceAndPath("forge_on_neoforge_events", "note"), new Provider());
            }
        });
    }

    static String read(Entity entity) {
        return entity.getCapability(NOTE).map(Note::text).orElse("absent");
    }

    static void write(Entity entity, String text) {
        entity.getCapability(NOTE).ifPresent(note -> note.text(text));
    }

    static boolean registered() {
        return NOTE.isRegistered();
    }

    private static final class Provider implements ICapabilitySerializable<StringTag>, Note {
        private final LazyOptional<Note> optional = LazyOptional.of(() -> this);
        private String text = "new";

        @Override
        public String text() {
            return text;
        }

        @Override
        public void text(String value) {
            text = value;
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return NOTE.orEmpty(capability, optional);
        }

        @Override
        public StringTag serializeNBT(HolderLookup.Provider registries) {
            return StringTag.valueOf(text);
        }

        @Override
        public void deserializeNBT(HolderLookup.Provider registries, StringTag tag) {
            text = tag.value();
        }
    }
}
