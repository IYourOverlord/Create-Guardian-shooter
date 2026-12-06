package com.yourname.cbcautotarget.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public interface ICommander {

    void activate();

    void deactivate();

    void broadcastFilterUpdate();

    @Nullable UUID getOwnerUUID();

    void setOwnerUUID(@Nullable UUID uuid);

    String getAllianceKey();

    void setAllianceKey(@Nullable String key);

    int getFilterMask();

    void setFilterMask(int mask);

    BlockPos getBlockPos();

    Level getLevel();
}
