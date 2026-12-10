package com.yourname.cbcautotarget.walker.drive;

import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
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

    public String deviceName() {
        return motor.deviceName();
    }

    public double angle() {
        return motor.currentAngle();
    }

    public double speed() {
        return motor.currentSpeed();
    }

    public void write(double target) {
        motor.writePhysicsTarget(target, 0L);
    }

    public boolean connected() {
        return !motor.isRemoved() && motor.connected();
    }
}
