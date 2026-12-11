package com.yourname.cbcautotarget.walker.model;

public record WalkerStatus(State state, String reason) {
    public enum State { OFF, SCANNING, READY, WALKING, FAILED }
}
