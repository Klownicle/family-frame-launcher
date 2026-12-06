package com.klownicle.framechooser;

/** Lifecycle regression sequences; no Android runtime or device required. */
public final class LaunchReturnStateTest {
    private static int checks;
    public static void main(String[] args) {
        LaunchReturnState state = new LaunchReturnState();
        require(!state.restartOnResume(), "Initial resume does not replace initial countdown");
        state.backgrounded();
        require(!state.restartOnResume(), "Ordinary background return preserves remaining time");

        state.launchStarted(true);
        require(!state.restartOnResume(), "Launch dispatch alone does not rearm the chooser");
        state.backgrounded();
        require(state.restartOnResume(), "Installer Done returning from Family rearms once");
        require(!state.restartOnResume(), "Repeated resume/focus does not reset countdown");
        state.backgrounded();
        require(!state.restartOnResume(), "Later background does not repeat the old launch");

        state.launchStarted(false);
        state.backgrounded();
        require(!state.restartOnResume(), "Frameo return remains manual for maintenance");

        state.launchStarted(true);
        state.clear();
        state.backgrounded();
        require(!state.restartOnResume(), "Failed launch or Stay here cancels pending return");
        state.launchStarted(true);
        state.backgrounded();
        state.clear();
        require(!state.restartOnResume(), "Explicit Back/Stay here clears completed departure");

        state.launchStarted(true);
        state.backgrounded();
        state.launchStarted(false);
        state.backgrounded();
        require(!state.restartOnResume(), "Choosing Frameo supersedes Family return");

        state.launchStarted(true);
        LaunchReturnState recreated = new LaunchReturnState();
        recreated.restore(state.save());
        require(recreated.restartOnResume(), "Recreation after accepted Family launch rearms");
        require(!recreated.restartOnResume(), "Recreated return is consumed once");
        state.backgrounded();
        recreated.restore(state.save());
        require(recreated.restartOnResume(), "Recreation while Family is away rearms");
        recreated.restore(0);
        require(!recreated.restartOnResume(), "Saved paused/idle state does not rearm");
        recreated.restore(-1);
        require(!recreated.restartOnResume(), "Invalid saved state does not rearm");
        recreated.restore(3);
        require(!recreated.restartOnResume(), "Unknown future state does not rearm");
        System.out.println("Launcher return lifecycle passed: " + checks + " checks.");
    }
    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
