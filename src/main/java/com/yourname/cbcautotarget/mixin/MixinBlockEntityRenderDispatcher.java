package com.yourname.cbcautotarget.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.cbcautotarget.client.HiddenBlocks;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** То же для блок-сущностей с собственным рендером. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class MixinBlockEntityRenderDispatcher {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void cbc_autotarget$hide(BlockEntity be, float partialTick, PoseStack ps, MultiBufferSource buffer,
                                     CallbackInfo ci) {
        if (HiddenBlocks.contains(be.getBlockPos())) ci.cancel();
    }
}
