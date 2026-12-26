package net.fabricmc.fabric.api.datagen.v1;

import java.nio.file.Path;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.data.PackOutput;

/** Compile-time stand-in for Fabric API's {@code FabricPackOutput}; never packaged. */
public final class FabricPackOutput extends PackOutput {

    public FabricPackOutput(ModContainer modContainer, Path outputFolder, boolean strictValidation) {
        super(outputFolder);
        throw new UnsupportedOperationException("stub");
    }
}
