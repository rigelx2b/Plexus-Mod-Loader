package dev.voidmodloader.game.layer.v26_2.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.voidmodloader.game.layer.v26_2.entity.VmlMob;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Draws a mod mob with its own box model and texture. */
final class VmlModelRenderer extends MobRenderer<VmlMob, LivingEntityRenderState, VmlEntityModel> {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");

    private final Identifier texture;
    private final String typeName;
    private final AtomicBoolean reported = new AtomicBoolean();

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
    public LivingEntityRenderState createRenderState() {
        return new LivingEntityRenderState();
    }

    @Override
    public Identifier getTextureLocation(LivingEntityRenderState state) {
        return texture;
    }

    @Override
    public void submit(
            LivingEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            CameraRenderState camera) {
        super.submit(state, poseStack, submitNodeCollector, camera);
        if (reported.compareAndSet(false, true)) {
            LOGGER.info(
                    "[VML] Drew mod mob model {} ({} animated part(s))",
                    typeName,
                    getModel().animatedParts());
        }
    }
}
