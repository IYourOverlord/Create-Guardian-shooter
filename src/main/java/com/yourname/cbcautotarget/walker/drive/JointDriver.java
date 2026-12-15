package com.yourname.cbcautotarget.walker.drive;

public interface JointDriver {
    String deviceName();

    double angle();

    double speed();

    double torque();

    void write(double target);

    boolean connected();
}
