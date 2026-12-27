package com.yourname.cbcautotarget.walker;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import com.yourname.cbcautotarget.block.MachineSoulBlock;
import com.yourname.cbcautotarget.walker.scan.LegScanner;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

public final class WalkerDebug {
    private static final Logger LOG = LogUtils.getLogger();

    private static final Map<BlockPos, String> SEEN = new HashMap<>();

    private WalkerDebug() {}

    public static void tick(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getGameTime() % 200 != 0 || !CBCAutoTargetConfig.WALKER_DEBUG.get() || !ModList.get().isLoaded("synaxis")) return;
        LegScanner.scan(level, pos, state.getValue(MachineSoulBlock.FACING)).ifPresentOrElse(
                r -> {
                    String report = "complete=" + r.complete() + "\n" + r.output().report().text() + "\nrenames: " + r.output().renames();
                    if (!report.equals(SEEN.put(pos, report))) LOG.info("[walker] scan {} {}", pos, report);
                },
                () -> LOG.info("[walker] scan {}: body not available yet", pos));
    }
}
