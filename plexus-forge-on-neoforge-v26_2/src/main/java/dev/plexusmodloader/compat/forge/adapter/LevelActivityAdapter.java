package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.NoteBlockEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;

/**
 * Forge's {@code BlockEvent.CropGrowEvent} and {@code NoteBlockEvent} from NeoForge's, with the answer of a listener
 * written back.
 */
public final class LevelActivityAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game().addListener(EventPriority.NORMAL, false, CropGrowEvent.Pre.class, LevelActivityAdapter::growing);
        host.game().addListener(EventPriority.NORMAL, false, CropGrowEvent.Post.class, LevelActivityAdapter::grown);
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.level.NoteBlockEvent.Play.class,
                        LevelActivityAdapter::played);
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.level.NoteBlockEvent.Change.class,
                        LevelActivityAdapter::tuned);
    }

    private static void growing(CropGrowEvent.Pre event) {
        if (!(event.getLevel() instanceof Level level) || !BlockEvent.CropGrowEvent.Pre.BUS.hasListeners()) {
            return;
        }
        switch (BlockEvent.CropGrowEvent.Pre.BUS
                .fire(new BlockEvent.CropGrowEvent.Pre(level, event.getPos(), event.getState()))
                .getResult()) {
            case ALLOW -> event.setResult(CropGrowEvent.Pre.Result.GROW);
            case DENY -> event.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
            case DEFAULT -> {}
        }
    }

    private static void grown(CropGrowEvent.Post event) {
        if (BlockEvent.CropGrowEvent.Post.BUS.hasListeners()) {
            BlockEvent.CropGrowEvent.Post.BUS.post(new BlockEvent.CropGrowEvent.Post(
                    event.getLevel(), event.getPos(), event.getOriginalState(), event.getState()));
        }
    }

    private static void played(net.neoforged.neoforge.event.level.NoteBlockEvent.Play event) {
        if (!(event.getLevel() instanceof Level level) || !NoteBlockEvent.Play.BUS.hasListeners()) {
            return;
        }
        NoteBlockEvent.Play forge = new NoteBlockEvent.Play(
                level, event.getPos(), event.getState(), event.getVanillaNoteId(), event.getInstrument());
        if (NoteBlockEvent.Play.BUS.post(forge)) {
            event.setCanceled(true);
        }
        event.setInstrument(forge.getInstrument());
        writeNote(forge, event);
    }

    private static void tuned(net.neoforged.neoforge.event.level.NoteBlockEvent.Change event) {
        if (!(event.getLevel() instanceof Level level) || !NoteBlockEvent.Change.BUS.hasListeners()) {
            return;
        }
        int old = net.minecraft.util.Mth.clamp(
                event.getOldNote().ordinal() + event.getOldOctave().ordinal() * 12, 0, 24);
        NoteBlockEvent.Change forge =
                new NoteBlockEvent.Change(level, event.getPos(), event.getState(), old, event.getVanillaNoteId());
        if (NoteBlockEvent.Change.BUS.post(forge)) {
            event.setCanceled(true);
        }
        writeNote(forge, event);
    }

    private static void writeNote(NoteBlockEvent forge, net.neoforged.neoforge.event.level.NoteBlockEvent event) {
        if (forge.getVanillaNoteId() != event.getVanillaNoteId()) {
            event.setNote(
                    net.neoforged.neoforge.event.level.NoteBlockEvent.Note.valueOf(
                            forge.getNote().name()),
                    net.neoforged.neoforge.event.level.NoteBlockEvent.Octave.valueOf(
                            forge.getOctave().name()));
        }
    }
}
