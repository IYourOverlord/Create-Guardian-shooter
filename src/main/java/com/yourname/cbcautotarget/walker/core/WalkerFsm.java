package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.WalkerStatus;
import com.yourname.cbcautotarget.walker.model.WalkerStatus.State;

public final class WalkerFsm {
    private WalkerStatus status = new WalkerStatus(State.OFF, "");

    public WalkerStatus status() {
        return status;
    }

    public State state() {
        return status.state();
    }

    public void enable(boolean on) {
        if (!on) set(State.OFF, "");
        else if (state() == State.OFF) set(State.SCANNING, "сканирование");
    }

    public void ready() {
        if (state() == State.SCANNING) set(State.READY, "");
    }

    public void moving(boolean moving) {
        if (moving && state() == State.READY) set(State.WALKING, "");
        else if (!moving && state() == State.WALKING) set(State.READY, "");
    }

    public void fail(String reason) {
        if (state() != State.OFF && state() != State.FAILED) set(State.FAILED, reason);
    }

    public void note(String reason) {
        if (state() == State.SCANNING && !status.reason().equals(reason)) set(State.SCANNING, reason);
    }

    public void rescan() {
        if (state() != State.OFF) set(State.SCANNING, "повторное сканирование");
    }

    private void set(State s, String reason) {
        status = new WalkerStatus(s, reason);
    }
}
