package com.yourname.cbcautotarget.walker.terrain;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.Anchor;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.EnumSet;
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
    private final Anchor anchor;
    private final boolean rigid;
    private boolean failed;

    public PlantManager(int legs, boolean rigid) {
        this.rigid = rigid;
        plants = new Plant[legs];
        touching = new boolean[legs];
        anchor = new Anchor(legs, rigid);
    }

    // ponytail: overload is detected as anchor slip of a force-capped spring instead of reading joint impulses; a rigid plant is released only on lost contact or when the foot stays beyond leg reach, never by slip
    public void update(ServerLevel level, int i, boolean stance, boolean contact, boolean safe, double over, FootProbe.Sole sole, double maxForce) {
        touching[i] = contact;
        boolean held = anchor.hold(i, contact, over);
        Plant p = plants[i];
        if (p != null) {
            boolean alive = p.handle().isValid() && !p.sole().body().isRemoved()
                    && p.sole().body().getMassTracker() != null && p.sole().body().getMassTracker().getMass() > 0;
            if (alive && stance && held && (rigid ? safe : SableCompat.toWorldPos(p.sole().body(), p.sole().plot()).distanceTo(p.sole().world()) <= SLIP)) return;
            release(i);
            return;
        }
        if (failed || !held || !stance || !contact || sole == null || (rigid && !safe)) return;
        try {
            Vec3 w = sole.world(), l = sole.plot();
            Quaterniond q = new Quaterniond();
            GenericConstraintHandle h = SubLevelPhysicsSystem.get(level).getPipeline().addConstraint(null, sole.body(),
                    new GenericConstraintConfiguration(new Vector3d(w.x, w.y, w.z), new Vector3d(l.x, l.y, l.z), q, q,
                            rigid ? EnumSet.of(ConstraintJointAxis.LINEAR_X, ConstraintJointAxis.LINEAR_Y, ConstraintJointAxis.LINEAR_Z) : EnumSet.noneOf(ConstraintJointAxis.class)));
            if (h == null) {
                failed = true;
                return;
            }
            if (!rigid) for (ConstraintJointAxis a : ConstraintJointAxis.LINEAR) h.setMotor(a, 0, STIFFNESS, DAMPING, true, maxForce);
            plants[i] = new Plant(h, sole);
        } catch (RuntimeException e) {
            failed = true;
            LogUtils.getLogger().error("[walker] foot constraint failed", e);
        }
    }

    public boolean held(int i) {
        return plants[i] != null;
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
