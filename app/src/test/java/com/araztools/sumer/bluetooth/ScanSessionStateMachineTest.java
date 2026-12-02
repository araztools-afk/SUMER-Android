package com.araztools.sumer.bluetooth;

import org.junit.Test;

import static org.junit.Assert.*;

public class ScanSessionStateMachineTest {

    @Test
    public void manualModeConsumesMarkerPairsAndStartsTheNextPair() {
        ScanSessionStateMachine machine = new ScanSessionStateMachine();
        machine.selectMode(ScanSessionStateMachine.Mode.MANUAL);

        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());
        assertTrue(machine.isRecording());

        assertEquals(ScanSessionStateMachine.MarkerAction.COMPLETED, machine.onMarker());
        assertFalse(machine.isRecording());

        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());
        assertTrue(machine.isRecording());
    }

    @Test
    public void automaticMarkersAreIgnoredUntilSessionIsArmed() {
        ScanSessionStateMachine machine = new ScanSessionStateMachine();
        machine.selectMode(ScanSessionStateMachine.Mode.AUTOMATIC);

        assertEquals(ScanSessionStateMachine.MarkerAction.IGNORED, machine.onMarker());
        assertFalse(machine.isRecording());

        assertTrue(machine.armAutomatic());
        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());
        assertEquals(ScanSessionStateMachine.MarkerAction.COMPLETED, machine.onMarker());

        assertTrue(machine.isAutomaticArmed());
        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());
    }

    @Test
    public void markersAreIgnoredOutsideManualOrArmedAutomaticMode() {
        ScanSessionStateMachine machine = new ScanSessionStateMachine();

        assertEquals(ScanSessionStateMachine.MarkerAction.IGNORED, machine.onMarker());

        machine.selectMode(ScanSessionStateMachine.Mode.AUTOMATIC);
        assertEquals(ScanSessionStateMachine.MarkerAction.IGNORED, machine.onMarker());

        machine.selectMode(ScanSessionStateMachine.Mode.NONE);
        assertEquals(ScanSessionStateMachine.MarkerAction.IGNORED, machine.onMarker());
    }

    @Test
    public void leavingTheActiveModeAbortsTheScan() {
        ScanSessionStateMachine machine = new ScanSessionStateMachine();
        machine.selectMode(ScanSessionStateMachine.Mode.MANUAL);
        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());

        assertEquals(
            ScanSessionStateMachine.ModeChangeResult.ABORTED_ACTIVE_SCAN,
            machine.selectMode(ScanSessionStateMachine.Mode.NONE)
        );
        assertFalse(machine.isRecording());
        assertEquals(ScanSessionStateMachine.MarkerAction.IGNORED, machine.onMarker());
    }

    @Test
    public void localTestScanDoesNotConsumeHardwareMarkers() {
        ScanSessionStateMachine machine = new ScanSessionStateMachine();
        machine.selectMode(ScanSessionStateMachine.Mode.MANUAL);

        assertTrue(machine.beginTestScan());
        assertTrue(machine.isTestScan());
        assertEquals(ScanSessionStateMachine.MarkerAction.IGNORED, machine.onMarker());

        assertTrue(machine.finishTestScan());
        assertFalse(machine.isRecording());
        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());
    }

    @Test
    public void stoppingAutomaticSessionDisarmsFutureMarkers() {
        ScanSessionStateMachine machine = new ScanSessionStateMachine();
        machine.selectMode(ScanSessionStateMachine.Mode.AUTOMATIC);
        assertTrue(machine.armAutomatic());
        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());

        machine.completeScan();
        machine.disarmAutomatic();

        assertFalse(machine.isAutomaticArmed());
        assertEquals(ScanSessionStateMachine.MarkerAction.IGNORED, machine.onMarker());
    }

    @Test
    public void selectingTheSameModeDoesNotAbortAnActiveScan() {
        ScanSessionStateMachine machine = new ScanSessionStateMachine();
        machine.selectMode(ScanSessionStateMachine.Mode.MANUAL);
        assertEquals(ScanSessionStateMachine.MarkerAction.STARTED, machine.onMarker());

        assertEquals(
            ScanSessionStateMachine.ModeChangeResult.UNCHANGED,
            machine.selectMode(ScanSessionStateMachine.Mode.MANUAL)
        );
        assertTrue(machine.isRecording());
    }
}
