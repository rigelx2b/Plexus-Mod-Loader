package net.fabricmc.fabric.mixin.object.builder;

import net.fabricmc.fabric.impl.object.builder.FabricBlockEntityTypeImpl;
import net.fabricmc.fabric.impl.object.builder.FabricDefaultAttributeRegistryImpl;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.GameData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Plexus Mod Loader (ADR-0031), in place of Forgified Fabric API's FabricObjectBuilderImpl listeners on its NeoForge
// mod bus (FMLCommonSetupEvent, EntityAttributeModificationEvent). Fabric API applies attribute modifications and added
// valid blocks when the registries freeze after mod initialisation. Next to NeoForge that is the GameData.freezeData
// after both NeoForge's registration (postRegisterEvents, whose CommonHooks.modifyAttributes builds the attributes
// DefaultAttributes reads first) and the Fabric mods' initialisation (with the registries reopened, then frozen again
// with freezeData: NeoForgeRegistryOpening). The order differs by side: on a server Fabric mods initialise first
// (Minecraft's mod initialisation point comes before ServerModLoader.load), on a client NeoForge registers first
// (ClientModLoader.begin runs before Minecraft's constructor). The freezeData before NeoForge's registration is left
// out: NeoForge's attributes are not bound then. A freezeData after it but before the Fabric mods' initialisation finds
// no listener and no added block.
@Mixin(GameData.class)
abstract class GameDataMixin {
    @Unique
    private static boolean fabric$registrationEventsPosted;

    @Inject(method = "postRegisterEvents", at = @At("TAIL"))
    private static void markRegistrationEventsPosted(CallbackInfo info) {
        fabric$registrationEventsPosted = true;
    }

    @Inject(method = "freezeData", at = @At("TAIL"))
    private static void applyFabricObjectBuilders(CallbackInfo info) {
        if (!fabric$registrationEventsPosted) {
            return;
        }
        FabricDefaultAttributeRegistryImpl.invokeModify();
        for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            ((FabricBlockEntityTypeImpl) type).modifyValidBlocks();
        }
    }
}
