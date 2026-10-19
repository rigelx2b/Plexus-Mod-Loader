package dev.voidmodloader.game.layer.v26_2.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.voidmodloader.game.layer.v26_2.entity.VmlMob;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AnimationState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Draws a mod mob with its own box model and texture. */
final class VmlModelRenderer extends MobRenderer<VmlMob, VmlMobRenderState, VmlEntityModel> {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");

    private final Identifier texture;
    private final String typeName;
    private final AtomicBoolean reported = new AtomicBoolean();
    private final Set<String> reportedAnimations = ConcurrentHashMap.newKeySet();

    VmlModelRenderer(
            EntityRendererProvider.Context context,
            VmlEntityModel model,
            Identifier texture,
            float shadow,
            String typeName) {
        super(context, model, shadow);
        this.texture = texture;
        this.typeName = typeName;
    }

    @Override
    public VmlMobRenderState createRenderState() {
        return new VmlMobRenderState();
    }

    @Override
    public void extractRenderState(VmlMob mob, VmlMobRenderState state, float partialTicks) {
        super.extractRenderState(mob, state, partialTicks);
        AnimationState[] source = mob.animationStates();
        if (state.animations.length != source.length) {
            state.animations = new AnimationState[source.length];
            for (int i = 0; i < source.length; i++) {
                state.animations[i] = new AnimationState();
            }
        }
        for (int i = 0; i < source.length; i++) {
            state.animations[i].copyFrom(source[i]);
        }
    }

    @Override
    public Identifier getTextureLocation(VmlMobRenderState state) {
        return texture;
    }

    @Override
    public void submit(
            VmlMobRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            CameraRenderState camera) {
        super.submit(state, poseStack, submitNodeCollector, camera);
        if (reported.compareAndSet(false, true)) {
            LOGGER.info(
                    "[VML] Drew mod mob model {} ({} animated part(s), {} keyframe animation(s))",
                    typeName,
                    getModel().animatedParts(),
                    getModel().keyframeAnimations());
        }
        List<String> names = getModel().onDemandNames();
        for (int i = 0; i < state.animations.length && i < names.size(); i++) {
            if (state.animations[i].isStarted() && reportedAnimations.add(names.get(i))) {
                LOGGER.info("[VML] Played mod mob animation {} of {}", names.get(i), typeName);
            }
        }
    }
}
