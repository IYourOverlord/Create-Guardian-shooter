package com.yourname.cbcautotarget.util;

public final class CannonAngles {

    private CannonAngles() {}

    public static float swapPitch(float pitch, int vertical, float sign) {
        return vertical == 0 ? pitch * sign : 90f * vertical - pitch;
    }
}
