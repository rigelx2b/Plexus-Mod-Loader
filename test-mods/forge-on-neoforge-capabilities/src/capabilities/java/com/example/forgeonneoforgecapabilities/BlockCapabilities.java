package com.example.forgeonneoforgecapabilities;

import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.AutoRegisterCapability;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

/** A note on every block entity, a Forge capability saved with it, and Forge's item capability (ADR-0051 170). */
public final class BlockCapabilities {

    /** The capability's type. */
    @AutoRegisterCapability
    public interface Note {
        String text();

        void text(String text);
    }

    private static final Capability<Note> NOTE = CapabilityManager.get(new CapabilityToken<Note>() {});

    private BlockCapabilities() {}

    static void listen() {
        // Many mods ask before they attach, so that nothing is attached twice. The question must not start the event
        // again.
        AttachCapabilitiesEvent.BlockEntities.BUS.addListener(event -> {
            if (!event.getObject().getCapability(NOTE).isPresent()) {
                event.addCapability(
                        Identifier.fromNamespaceAndPath("forge_on_neoforge_capabilities", "note"), new Provider());
            }
        });
    }

    static String read(BlockEntity block) {
        return block.getCapability(NOTE).map(Note::text).orElse("absent");
    }

    static void write(BlockEntity block, String text) {
        block.getCapability(NOTE).ifPresent(note -> note.text(text));
    }

    /** Puts {@code stack} into {@code block}'s first slot through Forge's item capability; what is left, or -1 without it. */
    static int insert(BlockEntity block, ItemStack stack, boolean simulate) {
        return block.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP)
                .map(items -> items.insertItem(0, stack, simulate).getCount())
                .orElse(-1);
    }

    /** Whether {@code block}, declared as any block entity, answers for energy, which nothing here has. */
    static boolean energy(BlockEntity block) {
        return block.getCapability(ForgeCapabilities.ENERGY, Direction.UP).isPresent();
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
