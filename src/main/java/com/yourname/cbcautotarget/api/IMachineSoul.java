package com.yourname.cbcautotarget.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public interface IMachineSoul {

    boolean isActive();

    void setActive(boolean active);

    int getDetectionRadius();

    void setDetectionRadius(int radius);

    int getKeepDistance();

    void setKeepDistance(int distance);

    boolean isTargetPlayers();

    void setTargetPlayers(boolean enabled);

    boolean isRequireSubLevel();

    void setRequireSubLevel(boolean require);

    BlockPos getBlockPos();

    Level getLevel();
}
