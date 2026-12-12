package com.yourname.cbcautotarget.block;

import com.yourname.cbcautotarget.ModBlockEntities;
import com.yourname.cbcautotarget.blockentity.LegFootBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class LegFootBlock extends Block implements EntityBlock {
    public LegFootBlock(Properties props) {
        super(props);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LegFootBlockEntity(ModBlockEntities.LEG_FOOT.get(), pos, state);
    }
}
