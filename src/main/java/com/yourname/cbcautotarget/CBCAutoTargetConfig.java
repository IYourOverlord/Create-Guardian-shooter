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
    public static final ModConfigSpec.BooleanValue WALKER_CARRY;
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
        BUILDER.pop();
        BUILDER.comment("Walking structures.").push("walker");
        WALKER_ENABLED  = BUILDER.comment("Master switch for the walking system. false disables walking entirely.").define("enabled", true);
        WALKER_DEBUG    = BUILDER.comment("Verbose log: once per second writes walking state (commands, foot offsets, support),", "and structure parameters on start. Enable only for debugging.").define("debug", false);
        WALKER_MAX_LEGS = BUILDER.comment("Reserved: currently unused and has no effect.").defineInRange("max_legs", 8, 2, 8);
        WALKER_PRESET   = BUILDER.comment("Gait preset. Empty means auto-pick by leg count:", "  2 legs - biped_walk, 4 - quad_trot, 6 - hex_tripod, 8 - octo_tetrapod.", "Available presets (leg count must match the structure, otherwise auto-pick is used):", "  biped_walk    - 2 legs, alternating steps, no terrain or foot sticking;", "  quad_trot     - 4 legs, fast trot in diagonal pairs;", "  quad_crawl    - 4 legs, one leg at a time, slow and most stable;", "  hex_tripod    - 6 legs, two alternating groups of three;", "  octo_tetrapod - 8 legs, two alternating groups of four;", "  free          - 4+ legs, free gait: the stepping leg is chosen by the situation.", "Custom presets: data/cbc_autotarget/walker/presets/<name>.json in a datapack or resource pack.").define("preset", "");
        WALKER_SPEED    = BUILDER.comment("Gait speed multiplier. 1.0 is the preset speed, 2.0 is twice as fast.").defineInRange("speed", 1.0, 0.2, 2.0);
        WALKER_TERRAIN  = BUILDER.comment("Terrain adaptation: ground probes, foothold selection, lifting legs over obstacles,", "and raising the body above ground. false walks on flat ground only.").define("terrain", true);
        WALKER_STICK    = BUILDER.comment("Sticks planted feet to the ground so the structure does not slide on slopes.", "Only works if the preset supports it (disabled for biped_walk).").define("stick", true);
        WALKER_MAX_STEP = BUILDER.comment("Maximum height difference in blocks a leg can step up or down.", "0 disables terrain.").defineInRange("max_step", 2.0, 0.0, 3.0);
        WALKER_STICK_FORCE = BUILDER.comment("Foot sticking force limit, as a fraction of the structure weight.", "Higher holds the foot tighter; lower lets it slip sooner.").defineInRange("stick_force", 0.5, 0.05, 4.0);
        WALKER_STICK_RIGID = BUILDER.comment("false - spring-like sticking with a force limit (feet may slip and release).", "true - rigid lock: a foot releases only when it loses ground contact", "or when it ends up beyond the leg reach.").define("stick_rigid", false);
        WALKER_ASSIST = BUILDER.comment("Angular acceleration limit used to level the body on slopes while legs are briefly", "off the ground. Higher means stronger assistance; 0 disables it.").defineInRange("assist", 4.0, 0.0, 20.0);
        WALKER_SPOT = BUILDER.comment("Radius in blocks around the landing point in which a flat foothold is searched for.", "Also used to detect obstacles in the leg path. 0 disables it.").defineInRange("spot_radius", 1.0, 0.0, 1.5);
        WALKER_MAX_TILT = BUILDER.comment("Maximum surface tilt in degrees that the body will follow.").defineInRange("max_tilt", 20.0, 0.0, 35.0);
        WALKER_LAG = BUILDER.comment("Allowed lag of the real foot position behind the target, in blocks.", "If exceeded, the gait slows down until the joints catch up. 0 disables slowdown.").defineInRange("lag", 1.0, 0.0, 8.0);
        WALKER_BELLY = BUILDER.comment("Desired clearance under the body in blocks: if the body is lower, the structure is raised.", "0 disables it.").defineInRange("belly_clearance", 1.0, 0.0, 3.0);
        WALKER_SHIFT = BUILDER.comment("Maximum body shift over the support before a leg lifts off.", "If the value is too small for the structure, it is raised automatically from the pose at scan,", "so 0 does not disable the shift.").defineInRange("weight_shift", 2.0, 0.0, 2.5);
        WALKER_SUPPORT = BUILDER.comment("Center-of-mass margin inside the support polygon.", "Lower allows steps more freely; negative values allow the center to leave the support.").defineInRange("support_margin", 0.1, -2.0, 1.0);
        WALKER_HOLD = BUILDER.comment("Seconds to wait for the body to shift over the support before lifting a leg, then step", "regardless. 0 means do not wait.").defineInRange("hold_timeout", 1.5, 0.0, 3.0);
        WALKER_CONTACT = BUILDER.comment("Seconds to wait for a lowered foot to touch the ground before the next step.", "Not more than hold_timeout. 0 means do not wait.").defineInRange("contact_timeout", 0.5, 0.0, 3.0);
        WALKER_TWIST = BUILDER.comment("Strength of tilting the body to pull feet that do not reach the ground. 0 disables it.").defineInRange("twist", 1.0, 0.0, 4.0);
        WALKER_TRACE = BUILDER.comment("Per-tick walking trace: one line per tick with the state of each leg.", "Greatly inflates the log; enable only for debugging.").define("trace", false);
        WALKER_CARRY = BUILDER.comment("Kinematic walking: move smoothly into the stand pose, then the block places all bodies itself and walks on the floor", "by chair or target commands. Turning walking off releases the structure.").define("carry_test", false);
        WALKER_FORCE_LOAD = BUILDER.comment("Kinematic walking: keep the structure and the chunks around it loaded while it travels.").define("carry_force_load", false);
        WALKER_MAX_BODIES = BUILDER.comment("Kinematic walking: largest number of bodies one block may carry.").defineInRange("carry_max_bodies", 64, 1, 1024);
        WALKER_MAX_MASS = BUILDER.comment("Kinematic walking: largest total mass one block may carry. 0 means no limit.").defineInRange("carry_max_mass", 0.0, 0.0, 1.0E9);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}