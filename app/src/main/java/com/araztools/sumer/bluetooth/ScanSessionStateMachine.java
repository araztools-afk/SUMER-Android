package com.araztools.sumer.bluetooth;

/**
 * UI-independent state machine for the standalone lowercase matrix marker.
 *
 * The app's current screen determines whether matrix markers are eligible:
 * MANUAL accepts marker pairs while that screen is selected; AUTOMATIC
 * accepts them only while an automatic session is armed. All other screens
 * map to NONE and ignore markers.
 *
 * A completed automatic scan leaves the automatic session armed so the next
 * marker pair can start the next matrix without requiring another button tap.
 */
public final class ScanSessionStateMachine {

    public enum Mode {
        NONE,
        MANUAL,
        AUTOMATIC
    }

    public enum MarkerAction {
        STARTED,
        COMPLETED,
        IGNORED
    }

    public enum ModeChangeResult {
        UNCHANGED,
        CHANGED,
        ABORTED_ACTIVE_SCAN
    }

    private Mode selectedMode = Mode.NONE;
    private Mode recordingMode = Mode.NONE;
    private boolean automaticArmed;
    private boolean recording;
    private boolean testScan;

    public synchronized ModeChangeResult selectMode(Mode mode) {
        if (mode == null) {
            mode = Mode.NONE;
        }

        boolean changed = selectedMode != mode;
        selectedMode = mode;

        if (mode != Mode.AUTOMATIC) {
            automaticArmed = false;
        }

        if (recording && recordingMode != mode) {
            resetRecording();
            return ModeChangeResult.ABORTED_ACTIVE_SCAN;
        }

        return changed ? ModeChangeResult.CHANGED : ModeChangeResult.UNCHANGED;
    }

    public synchronized boolean armAutomatic() {
        if (selectedMode != Mode.AUTOMATIC || recording) {
            return false;
        }
        automaticArmed = true;
        return true;
    }

    public synchronized void disarmAutomatic() {
        automaticArmed = false;
    }

    public synchronized MarkerAction onMarker() {
        if (testScan) {
            return MarkerAction.IGNORED;
        }

        if (recording) {
            if (selectedMode != recordingMode) {
                return MarkerAction.IGNORED;
            }
            resetRecording();
            return MarkerAction.COMPLETED;
        }

        if (selectedMode == Mode.MANUAL) {
            beginRecording(Mode.MANUAL, false);
            return MarkerAction.STARTED;
        }

        if (selectedMode == Mode.AUTOMATIC && automaticArmed) {
            beginRecording(Mode.AUTOMATIC, false);
            return MarkerAction.STARTED;
        }

        return MarkerAction.IGNORED;
    }

    /** Starts a local UI test scan; test scans never consume hardware markers. */
    public synchronized boolean beginTestScan() {
        if (recording || (selectedMode != Mode.MANUAL && selectedMode != Mode.AUTOMATIC)) {
            return false;
        }
        beginRecording(selectedMode, true);
        return true;
    }

    public synchronized boolean finishTestScan() {
        if (!recording || !testScan) {
            return false;
        }
        resetRecording();
        return true;
    }

    /** Completes a scan after its second hardware marker or an explicit stop. */
    public synchronized void completeScan() {
        resetRecording();
    }

    /** Aborts the current scan and disarms automatic acquisition. */
    public synchronized boolean abortScan() {
        boolean wasRecording = recording;
        resetRecording();
        automaticArmed = false;
        return wasRecording;
    }

    public synchronized boolean isRecording() {
        return recording;
    }

    public synchronized boolean isTestScan() {
        return recording && testScan;
    }

    public synchronized boolean isAutomaticArmed() {
        return automaticArmed;
    }

    public synchronized Mode getSelectedMode() {
        return selectedMode;
    }

    public synchronized Mode getRecordingMode() {
        return recordingMode;
    }

    private void beginRecording(Mode mode, boolean isTest) {
        recording = true;
        recordingMode = mode;
        testScan = isTest;
    }

    private void resetRecording() {
        recording = false;
        recordingMode = Mode.NONE;
        testScan = false;
    }
}
