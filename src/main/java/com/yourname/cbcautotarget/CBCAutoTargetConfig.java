package com.yourname.cbcautotarget;

import net.neoforged.neoforge.common.ModConfigSpec;

public class CBCAutoTargetConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.IntValue SCAN_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue MAX_SIM_TICKS;
    public static final ModConfigSpec.DoubleValue MUZZLE_SPEED_BLOCKS_PER_TICK;
    public static final ModConfigSpec.DoubleValue DEFAULT_GRAVITY;
    public static final ModConfigSpec.DoubleValue DEFAULT_DRAG;
    public static final ModConfigSpec.DoubleValue BARREL_LENGTH;
    public static final ModConfigSpec.IntValue MAX_RAYCAST_CANDIDATES;
    public static final ModConfigSpec.DoubleValue MAX_PITCH_DEPRESSION;
    public static final ModConfigSpec.DoubleValue MAX_PITCH_ELEVATION;
    public static final ModConfigSpec.DoubleValue MAX_YAW_FROM_MOUNT_FACING;
    public static final ModConfigSpec.BooleanValue AIM_DEBUG;
    public static final ModConfigSpec.BooleanValue WALKER_ENABLED;
    public static final ModConfigSpec.BooleanValue WALKER_DEBUG;
    public static final ModConfigSpec.DoubleValue WALKER_SPEED;
    public static final ModConfigSpec.DoubleValue WALKER_MAX_STEP;
    public static final ModConfigSpec.BooleanValue WALKER_FORCE_LOAD;
    public static final ModConfigSpec.IntValue WALKER_MAX_BODIES;
    public static final ModConfigSpec.DoubleValue WALKER_MAX_MASS;

    static {
        BUILDER.comment("Targeting and ballistics.").push("targeting");
        SCAN_INTERVAL_TICKS     = BUILDER.comment("How often (in ticks, 20 ticks = 1 second) the controller scans for targets.", "Lower values react faster but increase server load.").defineInRange("scan_interval_ticks", 20, 1, 200);
        MAX_SIM_TICKS           = BUILDER.comment("Maximum simulation steps of projectile flight when computing a hit.", "Higher values allow longer-range aiming but make the calculation more expensive.").defineInRange("max_sim_ticks", 400, 50, 2000);
        MUZZLE_SPEED_BLOCKS_PER_TICK = BUILDER.comment("Default projectile muzzle speed (blocks per tick).").defineInRange("muzzle_speed_blocks_per_tick", 10.0, 0.5, 100.0);
        DEFAULT_GRAVITY         = BUILDER.comment("Default projectile gravity (blocks per tick squared; negative pulls down).").defineInRange("default_gravity", -0.05, -1.0, 0.0);
        DEFAULT_DRAG            = BUILDER.comment("Default air drag for projectiles. 0 means no drag.").defineInRange("default_drag", 0.0, 0.0, 1.0);
        BARREL_LENGTH           = BUILDER.comment("Barrel length in blocks: offset of the muzzle from the rotation axis.").defineInRange("barrel_length", 0.0, 0.0, 32.0);
        MAX_RAYCAST_CANDIDATES  = BUILDER.comment("How many targets are checked for line of sight per scan.").defineInRange("max_raycast_candidates", 9, 1, 50);
        MAX_PITCH_DEPRESSION    = BUILDER.comment("Maximum downward aiming angle, in degrees.").defineInRange("max_pitch_depression", 45.0, 0.0, 90.0);
        MAX_PITCH_ELEVATION     = BUILDER.comment("Maximum upward aiming angle, in degrees.").defineInRange("max_pitch_elevation", 80.0, 0.0, 90.0);
        MAX_YAW_FROM_MOUNT_FACING = BUILDER.comment("How many degrees the turret may turn sideways from its mounting direction.").defineInRange("max_yaw_from_mount_facing", 90.0, 0.0, 180.0);
        AIM_DEBUG               = BUILDER.comment("Log target position, cannon direction and every spawned cannon projectile.").define("aim_debug_log", true);
        BUILDER.pop();
        BUILDER.comment("Walking structures.").push("walker");
        WALKER_ENABLED  = BUILDER.comment("Master switch for the walking system. false disables walking entirely.").define("enabled", true);
        WALKER_DEBUG    = BUILDER.comment("Verbose log: scan reports, route and movement state. Enable only for debugging.").define("debug", false);
        WALKER_SPEED    = BUILDER.comment("Gait speed multiplier. 1.0 is normal speed, 2.0 is twice as fast.").defineInRange("speed", 1.0, 0.2, 2.0);
        WALKER_MAX_STEP = BUILDER.comment("Maximum height difference in blocks a leg can step up or down.", "0 disables terrain.").defineInRange("max_step", 2.0, 0.0, 3.0);
        WALKER_FORCE_LOAD = BUILDER.comment("Kinematic walking: keep the structure and the chunks around it loaded while it travels.").define("carry_force_load", false);
        WALKER_MAX_BODIES = BUILDER.comment("Kinematic walking: largest number of bodies one block may carry.").defineInRange("carry_max_bodies", 64, 1, 1024);
        WALKER_MAX_MASS = BUILDER.comment("Kinematic walking: largest total mass one block may carry. 0 means no limit.").defineInRange("carry_max_mass", 0.0, 0.0, 1.0E9);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}