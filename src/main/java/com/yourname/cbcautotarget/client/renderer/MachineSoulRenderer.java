package com.yourname.cbcautotarget.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity;
import com.yourname.cbcautotarget.client.HiddenBlocks;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public class MachineSoulRenderer implements BlockEntityRenderer<MachineSoulBlockEntity> {

    private static final ResourceLocation GUARDIAN_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/guardian_elder.png");
    private static final ResourceLocation CHAIN_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/chain.png");
    private static final float SCALE = 6.0f / 16.0f;
    private static final float TAIL_LENGTH = 0.6f;
    private static final int GUARDIAN_COLOR = 0xA0FFFFFF;
    private static final int CHAIN_COLOR = 0xB4FFFFFF;
    private static final float CHAIN_START = 2.0f / 16.0f;
    private static final float CHAIN_END = 8.0f / 16.0f;
    private static final float CHAIN_HALF_WIDTH = 1.5f / 16.0f;

    private final ModelPart model;

    public MachineSoulRenderer(BlockEntityRendererProvider.Context context) {
        model = context.bakeLayer(ModelLayers.ELDER_GUARDIAN);
        model.getChild("head").getChild("tail0").zScale = TAIL_LENGTH;
    }

    @Override
    public int getViewDistance() {
        return 3;
    }

    @Override
    public void render(MachineSoulBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);

        VertexConsumer chains = buffers.getBuffer(RenderType.entityTranslucent(CHAIN_TEXTURE));
        for (Direction side : Direction.values()) {
            BlockPos neighbor = be.getBlockPos().relative(side);
            if (HiddenBlocks.contains(neighbor)
                    || level.getBlockState(neighbor).getCollisionShape(level, neighbor).isEmpty()) continue;
            pose.pushPose();
            pose.mulPose(side.getRotation());
            pose.mulPose(Axis.YP.rotationDegrees(45.0f));
            chainPlane(pose.last(), chains, CHAIN_HALF_WIDTH, 0.0f, 0.0f, light);
            chainPlane(pose.last(), chains, 0.0f, CHAIN_HALF_WIDTH, 3.0f / 16.0f, light);
            pose.popPose();
        }

        pose.mulPose(Axis.YP.rotationDegrees(180.0f - AquariumRenderer.yawToCamera(pose)));
        pose.scale(-SCALE, -SCALE, SCALE);
        pose.translate(0.0, -1.0, 0.0);
        model.render(pose, buffers.getBuffer(RenderType.entityTranslucent(GUARDIAN_TEXTURE)),
                light, OverlayTexture.NO_OVERLAY, GUARDIAN_COLOR);
        pose.popPose();
    }

    private static void chainPlane(PoseStack.Pose pose, VertexConsumer out, float x, float z, float u, int light) {
        float uEnd = u + 3.0f / 16.0f;
        float vEnd = CHAIN_END - CHAIN_START;
        vertex(pose, out, -x, CHAIN_START, -z, u, 0.0f, light);
        vertex(pose, out, x, CHAIN_START, z, uEnd, 0.0f, light);
        vertex(pose, out, x, CHAIN_END, z, uEnd, vEnd, light);
        vertex(pose, out, -x, CHAIN_END, -z, u, vEnd, light);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z,
                               float u, float v, int light) {
        out.addVertex(pose, x, y, z)
                .setColor(CHAIN_COLOR)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0.0f, 1.0f, 0.0f);
    }
}
