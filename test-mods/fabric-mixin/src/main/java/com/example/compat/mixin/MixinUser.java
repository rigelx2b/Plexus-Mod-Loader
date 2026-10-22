package com.example.compat.mixin;

import com.example.compat.mixin.mixins.MthAccessor;
import com.example.compat.mixin.mixins.SharedConstantsInvoker;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Uses what the mod's mixins changed. Every line it prints depends on a mixin having been applied: without Mixin
 * the invoker and accessor interfaces are not implemented and the calculator returns 5 and 20.
 */
public final class MixinUser implements ModInitializer {

    @Override
    public void onInitialize() {
        String changed = SharedConstantsInvoker.callPrefixDebugFlagName("POLY_MIXIN");
        String unchanged = SharedConstantsInvoker.callPrefixDebugFlagName("PLAIN");
        System.out.println("[fabric_mixin] @Invoker and @Inject on SharedConstants: " + changed + ", " + unchanged);
        System.out.println("[fabric_mixin] @Accessor: Mth.SIN has " + MthAccessor.getSin().length + " entries");
        System.out.println("[fabric_mixin] @ModifyArg on a mod class: sum = " + Calculator.sum()
                + "; MixinExtras @WrapOperation: product = " + Calculator.product());
        System.out.println("[fabric_mixin] mixinextras is loaded: "
                + FabricLoader.getInstance().isModLoaded("mixinextras"));
    }
}
