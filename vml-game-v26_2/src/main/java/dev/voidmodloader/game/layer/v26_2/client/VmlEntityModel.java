package dev.voidmodloader.game.layer.v26_2.client;

import dev.voidmodloader.api.content.entity.model.EntityModelDefinition;
import dev.voidmodloader.api.content.entity.model.ModelBox;
import dev.voidmodloader.api.content.entity.model.ModelPartDefinition;
import dev.voidmodloader.api.content.entity.model.PartAnimation;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/** A box model built from a mod's {@link EntityModelDefinition}, animated by part. */
final class VmlEntityModel extends EntityModel<LivingEntityRenderState> {

    private static final float DEGREES = Mth.DEG_TO_RAD;

    private final Map<ModelPart, PartAnimation> animations;

    private VmlEntityModel(ModelPart root, Map<ModelPart, PartAnimation> animations) {
        super(root);
        this.animations = animations;
    }

    static VmlEntityModel create(EntityModelDefinition definition) {
        MeshDefinition mesh = new MeshDefinition();
        Map<String, PartDefinition> meshParts = new HashMap<>();
        for (ModelPartDefinition part : definition.parts()) {
            PartDefinition parent = part.parent().map(meshParts::get).orElse(mesh.getRoot());
            CubeListBuilder cubes = CubeListBuilder.create();
            for (ModelBox box : part.boxes()) {
                cubes.texOffs(box.u(), box.v())
                        .mirror(box.mirror())
                        .addBox(box.x(), box.y(), box.z(), box.width(), box.height(), box.depth());
            }
            meshParts.put(
                    part.name(),
                    parent.addOrReplaceChild(
                            part.name(),
                            cubes,
                            PartPose.offsetAndRotation(
                                    part.pivotX(),
                                    part.pivotY(),
                                    part.pivotZ(),
                                    part.rotationX() * DEGREES,
                                    part.rotationY() * DEGREES,
                                    part.rotationZ() * DEGREES)));
        }
        ModelPart root = LayerDefinition.create(mesh, definition.textureWidth(), definition.textureHeight())
                .bakeRoot();
        Map<String, ModelPart> baked = new HashMap<>();
        Map<ModelPart, PartAnimation> animations = new LinkedHashMap<>();
        for (ModelPartDefinition part : definition.parts()) {
            ModelPart parent = part.parent().map(baked::get).orElse(root);
            ModelPart modelPart = parent.getChild(part.name());
            baked.put(part.name(), modelPart);
            if (part.animation() != PartAnimation.NONE) {
                animations.put(modelPart, part.animation());
            }
        }
        return new VmlEntityModel(root, animations);
    }

    @Override
    public void setupAnim(LivingEntityRenderState state) {
        super.setupAnim(state);
        float swing = Mth.cos(state.walkAnimationPos * 0.6662f) * 1.4f * state.walkAnimationSpeed;
        animations.forEach((part, animation) -> {
            switch (animation) {
                case HEAD -> {
                    part.xRot += state.xRot * DEGREES;
                    part.yRot += state.yRot * DEGREES;
                }
                case WALK_SWING -> part.xRot += swing;
                case WALK_SWING_OPPOSITE -> part.xRot -= swing;
                case BOB -> part.y += Mth.sin(state.ageInTicks * 0.1f) * 1.0f;
                case SPIN -> part.yRot += state.ageInTicks * 0.1f;
                case NONE -> {}
            }
        });
    }

    int animatedParts() {
        return animations.size();
    }
}
