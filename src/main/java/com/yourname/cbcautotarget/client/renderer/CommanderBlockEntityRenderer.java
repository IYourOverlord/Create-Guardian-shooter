package com.yourname.cbcautotarget.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.cbcautotarget.blockentity.CommanderBlockEntity;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class CommanderBlockEntityRenderer implements BlockEntityRenderer<CommanderBlockEntity> {

    private static final ResourceLocation TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/guardian_elder.png");
    private static final float SCALE = 6.0f / 16.0f;
    private static final float CENTER_Y = 8.05f / 16.0f;
    private static final float PITCH_UP = 30.0f;
    private static final float TAIL_LENGTH = 0.6f;

    private final ModelPart model;

    public CommanderBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
        model = ctx.bakeLayer(ModelLayers.ELDER_GUARDIAN);
        model.getChild("head").getChild("tail0").zScale = TAIL_LENGTH;
    }

    @Override
    public void render(CommanderBlockEntity be, float partialTick,
                       PoseStack ps, MultiBufferSource buffers,
                       int light, int overlay) {
        ps.pushPose();
        ps.translate(0.5f, CENTER_Y, 0.5f);
        ps.mulPose(Axis.YP.rotationDegrees(180.0f - AquariumRenderer.yawToCamera(ps)));
        ps.mulPose(Axis.XP.rotationDegrees(PITCH_UP));
        ps.scale(-SCALE, -SCALE, SCALE);
        ps.translate(0.0f, -1.0f, 0.0f);
        model.render(ps, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, overlay);
        ps.popPose();
    }

    @Override
    public int getViewDistance() {
        return 3;
    }
}
