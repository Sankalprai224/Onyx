package app.padlink;

import android.os.SystemClock;

/** The latest racing telemetry frame from the PC (speed, gear, rpm, kerb and slip), shared by the dashboard and the haptics. */
final class Telemetry {
    private Telemetry() { }

    static volatile float speed, rpm, maxRpm;
    static volatile int gear, kerb, slip, shift;
    private static volatile long at;

    static void set(int speedKph, int gear, int rpm, int maxRpm, int kerb, int slip, int shift) {
        Telemetry.speed = speedKph;
        Telemetry.gear = gear;
        Telemetry.rpm = rpm;
        Telemetry.maxRpm = maxRpm;
        Telemetry.kerb = kerb;
        Telemetry.slip = slip;
        Telemetry.shift = shift;
        at = SystemClock.elapsedRealtime();
    }

    /** True while a game is sending: frames stop when the game is paused or closed. */
    static boolean fresh() { return at != 0 && SystemClock.elapsedRealtime() - at < 1500; }
}
