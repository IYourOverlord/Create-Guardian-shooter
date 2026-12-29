package com.yourname.cbcautotarget.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.cbcautotarget.blockentity.ControllerBlockEntity;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public class AquariumRenderer implements BlockEntityRenderer<ControllerBlockEntity> {

    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/guardian.png");
    private static final float SCALE = 0.1875f;

    private final ModelPart guardian;

    public AquariumRenderer(BlockEntityRendererProvider.Context context) {
        guardian = context.bakeLayer(ModelLayers.GUARDIAN);
        guardian.getChild("head").getChild("tail0").zScale = 0.45f;
    }

    @Override
    public int getViewDistance() {
        return 3;
    }

    static float yawToCamera(PoseStack pose) {
        Vector3f camera = pose.last().pose().invert(new Matrix4f()).transformPosition(new Vector3f());
        return (float) Math.toDegrees(Math.atan2(-camera.x, camera.z));
    }

    @Override
    public void render(ControllerBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        if (!be.isFilled() || be.getLevel() == null) return;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180.0f - yawToCamera(pose)));
        pose.scale(-SCALE, -SCALE, SCALE);
        pose.translate(0.0, -1.0, 0.0);
        guardian.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
