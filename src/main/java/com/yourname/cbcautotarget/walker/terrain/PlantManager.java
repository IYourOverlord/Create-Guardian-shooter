package com.yourname.cbcautotarget.walker.terrain;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.compat.SableCompat;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class PlantManager {
    private static final double STIFFNESS = 1600;
    private static final double DAMPING = 80;
    private static final double SLIP = 0.4;

    private record Plant(GenericConstraintHandle handle, FootProbe.Sole sole) {}

    private final Plant[] plants;
    private final boolean[] touching;
    private boolean failed;

    public PlantManager(int legs) {
        plants = new Plant[legs];
        touching = new boolean[legs];
    }

    // ponytail: overload is detected as anchor slip of a force-capped spring instead of reading joint impulses
    public void update(ServerLevel level, int i, boolean stance, boolean contact, FootProbe.Sole sole, double maxForce) {
        touching[i] = contact;
        Plant p = plants[i];
        if (p != null) {
            boolean alive = p.handle().isValid() && !p.sole().body().isRemoved()
                    && p.sole().body().getMassTracker() != null && p.sole().body().getMassTracker().getMass() > 0;
            if (alive && stance && SableCompat.toWorldPos(p.sole().body(), p.sole().plot()).distanceTo(p.sole().world()) <= SLIP) return;
            release(i);
            return;
        }
        if (failed || !stance || !contact || sole == null) return;
        try {
            Vec3 w = sole.world(), l = sole.plot();
            Quaterniond q = new Quaterniond();
            GenericConstraintHandle h = SubLevelPhysicsSystem.get(level).getPipeline().addConstraint(null, sole.body(),
                    new GenericConstraintConfiguration(new Vector3d(w.x, w.y, w.z), new Vector3d(l.x, l.y, l.z), q, q));
            if (h == null) {
                failed = true;
                return;
            }
            for (ConstraintJointAxis a : ConstraintJointAxis.LINEAR) h.setMotor(a, 0, STIFFNESS, DAMPING, true, maxForce);
            plants[i] = new Plant(h, sole);
        } catch (RuntimeException e) {
            failed = true;
            LogUtils.getLogger().error("[walker] foot constraint failed", e);
        }
    }

    public boolean failed() {
        return failed;
    }

    public char state(int i) {
        return plants[i] != null ? '1' : touching[i] ? 'c' : '0';
    }

    public void releaseAll() {
        for (int i = 0; i < plants.length; i++) release(i);
    }

    private void release(int i) {
        if (plants[i] != null && plants[i].handle().isValid()) plants[i].handle().remove();
        plants[i] = null;
    }
}
