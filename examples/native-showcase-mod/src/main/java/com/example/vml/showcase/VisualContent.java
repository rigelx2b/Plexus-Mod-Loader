package com.example.vml.showcase;

import dev.voidmodloader.api.content.ContentRegistrar;
import dev.voidmodloader.api.content.CreativeTab;
import dev.voidmodloader.api.content.entity.EntityDefinition;
import dev.voidmodloader.api.content.entity.model.EntityModelDefinition;
import dev.voidmodloader.api.content.entity.model.PartAnimation;
import dev.voidmodloader.api.content.particle.ParticleDefinition;
import dev.voidmodloader.api.resource.ResourceId;

/** Visual content: a mob with its own box model and a particle type. */
final class VisualContent {

    static final ResourceId WISP = ResourceId.of(NativeShowcaseMod.MOD_ID, "wisp");
    static final ResourceId SPARKLE = ResourceId.of(NativeShowcaseMod.MOD_ID, "sparkle");

    private VisualContent() {}

    static void declare(ContentRegistrar content) {
        content.entity(
                "wisp",
                EntityDefinition.builder(ResourceId.of(NativeShowcaseMod.MOD_ID, "textures/entity/wisp.png"))
                        .size(0.6f, 0.8f)
                        .maxHealth(6)
                        .noGravity()
                        .spawnEgg(CreativeTab.SPAWN_EGGS)
                        .model(EntityModelDefinition.builder(32, 32)
                                .part(
                                        "body",
                                        part -> part.pivot(0, 16, 0)
                                                .box(0, 0, -3, -3, -3, 6, 6, 6)
                                                .animation(PartAnimation.BOB))
                                .part(
                                        "ring",
                                        part -> part.parent("body")
                                                .pivot(0, 0, 0)
                                                .box(0, 12, -4, 0, -4, 8, 1, 8)
                                                .animation(PartAnimation.SPIN))
                                .build())
                        .build());
        content.particle("sparkle", ParticleDefinition.of(16).asGlowing().withTint(0xFFD54F));
    }
}
