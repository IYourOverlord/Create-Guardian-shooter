package com.yourname.cbcautotarget.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.cbcautotarget.client.HiddenBlocks;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Не рисует блоки synaxis конструкции, у Machine Soul которой включён «The NPC». */
@Mixin(BlockRenderDispatcher.class)
public abstract class MixinBlockRenderDispatcher {

    /** Ванильная перегрузка. */
    @Inject(method = "renderBatched(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;ZLnet/minecraft/util/RandomSource;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void cbc_autotarget$hide(BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack ps,
                                     VertexConsumer vc, boolean checkSides, RandomSource random, CallbackInfo ci) {
        if (HiddenBlocks.contains(pos)) ci.cancel();
    }

    /** Перегрузка NeoForge (компилятор секций вызывает её). */
    @Inject(method = "renderBatched(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;ZLnet/minecraft/util/RandomSource;"
            + "Lnet/neoforged/neoforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void cbc_autotarget$hideNeo(BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack ps,
                                        VertexConsumer vc, boolean checkSides, RandomSource random,
                                        ModelData data, RenderType type, CallbackInfo ci) {
        if (HiddenBlocks.contains(pos)) ci.cancel();
    }
}
