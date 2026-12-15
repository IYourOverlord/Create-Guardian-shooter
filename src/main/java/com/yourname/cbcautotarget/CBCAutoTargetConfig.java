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
    public static final ModConfigSpec.BooleanValue WALKER_ENABLED;
    public static final ModConfigSpec.BooleanValue WALKER_DEBUG;
    public static final ModConfigSpec.IntValue WALKER_MAX_LEGS;
    public static final ModConfigSpec.ConfigValue<String> WALKER_PRESET;
    public static final ModConfigSpec.DoubleValue WALKER_SPEED;
    public static final ModConfigSpec.BooleanValue WALKER_TERRAIN;
    public static final ModConfigSpec.BooleanValue WALKER_STICK;
    public static final ModConfigSpec.DoubleValue WALKER_MAX_STEP;
    public static final ModConfigSpec.DoubleValue WALKER_STICK_FORCE;
    public static final ModConfigSpec.BooleanValue WALKER_STICK_RIGID;
    public static final ModConfigSpec.DoubleValue WALKER_ASSIST;
    public static final ModConfigSpec.DoubleValue WALKER_SPOT;
    public static final ModConfigSpec.DoubleValue WALKER_MAX_TILT;
    public static final ModConfigSpec.DoubleValue WALKER_LAG;
    public static final ModConfigSpec.DoubleValue WALKER_BELLY;
    public static final ModConfigSpec.DoubleValue WALKER_SHIFT;
    public static final ModConfigSpec.DoubleValue WALKER_SUPPORT;
    public static final ModConfigSpec.DoubleValue WALKER_HOLD;
    public static final ModConfigSpec.DoubleValue WALKER_CONTACT;
    public static final ModConfigSpec.DoubleValue WALKER_TWIST;
    public static final ModConfigSpec.BooleanValue WALKER_TRACE;

    static {
        BUILDER.push("targeting");
        SCAN_INTERVAL_TICKS     = BUILDER.defineInRange("scan_interval_ticks", 20, 1, 200);
        MAX_SIM_TICKS           = BUILDER.defineInRange("max_sim_ticks", 400, 50, 2000);
        MUZZLE_SPEED_BLOCKS_PER_TICK = BUILDER.defineInRange("muzzle_speed_blocks_per_tick", 10.0, 0.5, 100.0);
        DEFAULT_GRAVITY         = BUILDER.defineInRange("default_gravity", -0.05, -1.0, 0.0);
        DEFAULT_DRAG            = BUILDER.defineInRange("default_drag", 0.0, 0.0, 1.0);
        BARREL_LENGTH           = BUILDER.defineInRange("barrel_length", 0.0, 0.0, 32.0);
        MAX_RAYCAST_CANDIDATES  = BUILDER.defineInRange("max_raycast_candidates", 9, 1, 50);
        MAX_PITCH_DEPRESSION    = BUILDER.defineInRange("max_pitch_depression", 45.0, 0.0, 90.0);
        MAX_PITCH_ELEVATION     = BUILDER.defineInRange("max_pitch_elevation", 80.0, 0.0, 90.0);
        MAX_YAW_FROM_MOUNT_FACING = BUILDER.defineInRange("max_yaw_from_mount_facing", 90.0, 0.0, 180.0);
        BUILDER.pop();
        BUILDER.push("walker");
        WALKER_ENABLED  = BUILDER.define("enabled", true);
        WALKER_DEBUG    = BUILDER.define("debug", false);
        WALKER_MAX_LEGS = BUILDER.defineInRange("max_legs", 8, 2, 8);
        WALKER_PRESET   = BUILDER.define("preset", "");
        WALKER_SPEED    = BUILDER.defineInRange("speed", 1.0, 0.2, 2.0);
        WALKER_TERRAIN  = BUILDER.define("terrain", true);
        WALKER_STICK    = BUILDER.define("stick", true);
        WALKER_MAX_STEP = BUILDER.defineInRange("max_step", 2.0, 0.0, 3.0);
        WALKER_STICK_FORCE = BUILDER.defineInRange("stick_force", 0.5, 0.05, 4.0);
        WALKER_STICK_RIGID = BUILDER.define("stick_rigid", false);
        WALKER_ASSIST = BUILDER.defineInRange("assist", 4.0, 0.0, 20.0);
        WALKER_SPOT = BUILDER.defineInRange("spot_radius", 0.5, 0.0, 1.5);
        WALKER_MAX_TILT = BUILDER.defineInRange("max_tilt", 20.0, 0.0, 35.0);
        WALKER_LAG = BUILDER.defineInRange("lag", 1.0, 0.0, 8.0);
        WALKER_BELLY = BUILDER.defineInRange("belly_clearance", 1.0, 0.0, 3.0);
        WALKER_SHIFT = BUILDER.defineInRange("weight_shift", 2.0, 0.0, 2.5);
        WALKER_SUPPORT = BUILDER.defineInRange("support_margin", 0.1, -2.0, 1.0);
        WALKER_HOLD = BUILDER.defineInRange("hold_timeout", 1.5, 0.0, 3.0);
        WALKER_CONTACT = BUILDER.defineInRange("contact_timeout", 0.5, 0.0, 3.0);
        WALKER_TWIST = BUILDER.defineInRange("twist", 1.0, 0.0, 4.0);
        WALKER_TRACE = BUILDER.define("trace", false);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}