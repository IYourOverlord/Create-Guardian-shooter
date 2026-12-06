package com.yourname.cbcautotarget.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public final class CbcAutotargetAPI {

    private CbcAutotargetAPI() {}

    @Nullable
    public static IMachineSoul getMachineSoul(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        var be = level.getBlockEntity(pos);
        if (be instanceof com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity soul) {
            return new MachineSoulAdapter(soul);
        }
        return null;
    }

    @Nullable
    public static ICommander getCommander(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        var be = level.getBlockEntity(pos);
        if (be instanceof com.yourname.cbcautotarget.blockentity.CommanderBlockEntity commander) {
            return new CommanderAdapter(commander);
        }
        return null;
    }
}
