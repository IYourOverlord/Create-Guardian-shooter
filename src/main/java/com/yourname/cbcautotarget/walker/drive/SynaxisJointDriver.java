package com.yourname.cbcautotarget.walker.drive;

import com.verr1.synaxis.api.controlchair.ControlChairAxis;
import com.verr1.synaxis.api.controlchair.ControlChairInputManager;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class SynaxisJointDriver implements JointDriver {
    private final AbstractDynamicMotorBlockEntity motor;

    private SynaxisJointDriver(AbstractDynamicMotorBlockEntity motor) {
        this.motor = motor;
    }

    public static boolean available() {
        return ModList.get().isLoaded("synaxis");
    }

    public static JointDriver of(BlockEntity be) {
        return available() && be instanceof AbstractDynamicMotorBlockEntity m ? new SynaxisJointDriver(m) : null;
    }

    public static double[] chairInput(ServerLevel level, Predicate<BlockPos> onBody) {
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            var s = ControlChairInputManager.snapshot(p.getUUID()).orElse(null);
            if (s == null || !s.chairPos().dimension().equals(level.dimension()) || !onBody.test(s.chairPos().pos())) continue;
            return s.acceptingInput() ? new double[]{axis(s.axis(ControlChairAxis.THRUST)), 0, axis(s.axis(ControlChairAxis.YAW) + s.axis(ControlChairAxis.ROLL))} : new double[3];
        }
        return null;
    }

    private static double axis(double v) {
        return Math.abs(v) < 0.05 ? 0 : Math.max(-1, Math.min(1, v));
    }

    public String deviceName() {
        return motor.deviceName();
    }

    public double angle() {
        return motor.currentAngle();
    }

    public double speed() {
        return motor.currentSpeed();
    }

    public double torque() {
        return motor.appliedTorque();
    }

    public void write(double target) {
        motor.writePhysicsTarget(target, 0L);
    }

    public boolean connected() {
        return !motor.isRemoved() && motor.connected();
    }
}
