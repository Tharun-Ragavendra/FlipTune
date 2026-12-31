package com.fliptune.player;

/** Per-wake state; no Android dependencies so playback transitions are unit-testable. */
final class AutoCoverPolicy {
    enum Action { NONE, SHOW, HIDE }
    private boolean attempted, previousPlaying, dismissed;
    Action evaluate(boolean displayOn, boolean hasSession, boolean playing) {
        boolean resumed = playing && !previousPlaying;
        previousPlaying = playing;
        if (!displayOn || !hasSession) {
            boolean hide = attempted || dismissed;
            attempted = dismissed = false;
            return hide ? Action.HIDE : Action.NONE;
        }
        if (resumed && dismissed) {
            attempted = dismissed = false;
        }
        if (playing && !attempted && !dismissed) {
            attempted = true;
            return Action.SHOW;
        }
        return Action.NONE;
    }
    void dismiss() { dismissed = true; attempted = true; }
}
