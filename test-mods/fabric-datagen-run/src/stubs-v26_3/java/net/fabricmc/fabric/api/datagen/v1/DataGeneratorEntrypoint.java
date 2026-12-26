package net.fabricmc.fabric.api.datagen.v1;

/** Compile-time stand-in for Fabric API's {@code DataGeneratorEntrypoint}; never packaged. */
public interface DataGeneratorEntrypoint {

    void onInitializeDataGenerator(FabricDataGenerator fabricDataGenerator);
}
