package com.klownicle.framechooser;

/** A Family Frame departure permits one new choice window when the chooser returns. */
final class LaunchReturnState {
    private static final int NONE = 0;
    private static final int FAMILY_PENDING = 1;
    private static final int FAMILY_AWAY = 2;
    private int state;

    void launchStarted(boolean family) {
        state = family ? FAMILY_PENDING : NONE;
    }

    void backgrounded() {
        if (state == FAMILY_PENDING) state = FAMILY_AWAY;
    }

    boolean restartOnResume() {
        if (state != FAMILY_AWAY) return false;
        state = NONE;
        return true;
    }

    void clear() { state = NONE; }

    int save() { return state; }

    void restore(int saved) {
        // A recreated chooser has necessarily left its old Activity instance.
        state = saved == FAMILY_PENDING || saved == FAMILY_AWAY ? FAMILY_AWAY : NONE;
    }
}
