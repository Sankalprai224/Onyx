package app.padlink;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.os.SystemClock;

/**
 * Vibration for the phone: the game's rumble forwarded from the PC, and a light tick on button
 * presses. Like Moonlight, the phone's single motor follows the stronger of the game's two.
 */
final class Rumble {
    private static final int PULSE_MS = 300; // each packet buys this much; the PC repeats ten times a second

    private final Vibrator vib;
    private final Prefs prefs;
    private static final int QUIET = 70; // game rumble below this (of 255) is ignored
    private int lastAmp = -1;
    private long lastAt;
    private volatile long gameRumbleAt; // when the game last asked for vibration
    private long kerbAt, slipAt, limitAt;

    Rumble(Context c, Prefs prefs) {
        this.prefs = prefs;
        VibratorManager vm = c.getSystemService(VibratorManager.class);
        vib = vm != null ? vm.getDefaultVibrator() : c.getSystemService(Vibrator.class);
    }

    boolean available() { return vib != null && vib.hasVibrator(); }

    /** From the network thread. {@code large} and {@code small} are the game's motor strengths, 0..255. */
    void onRumble(int large, int small) {
        if (!prefs.rumble || !available()) return;
        int mag = Math.max(large, small);
        // Racing games hold a constant low engine rumble while driving; a motor with no strength control
        // would buzz flat out for it. Only real hits get through.
        if (mag < QUIET) mag = 0;
        if (mag == 0) {
            if (lastAmp != 0) { vib.cancel(); lastAmp = 0; }
            return;
        }
        gameRumbleAt = SystemClock.uptimeMillis();
        int amp = Math.max(1, Math.min(255, mag * prefs.rumbleStrength / 100));
        long now = SystemClock.uptimeMillis();
        // The same strength needs no new command until the last pulse is about to run out.
        if (amp == lastAmp && now - lastAt < PULSE_MS / 2) return;
        lastAmp = amp;
        lastAt = now;
        VibrationEffect e;
        if (vib.hasAmplitudeControl()) {
            e = VibrationEffect.createOneShot(PULSE_MS, amp);
        } else {
            // On/off motor: fake strength by how much of each 100 ms it is on.
            int on = Math.max(25, Math.min(100, amp * 100 / 255));
            long[] t = on >= 100 ? new long[] {0, PULSE_MS}
                    : new long[] {0, on, 100 - on, on, 100 - on, on, 100 - on};
            e = VibrationEffect.createWaveform(t, -1);
        }
        play(e);
    }

    /**
     * Racing telemetry as touch: a rough buzz over kerbs, a deeper one while a tyre slides, and a tick at the rev limiter.
     * Skipped while the game itself is rumbling, so the two never fight over the motor.
     */
    void onTelemetry(int kerb, int slip, int shift) {
        if (!prefs.telemHaptics || !prefs.rumble || !available()) return;
        long now = SystemClock.uptimeMillis();
        if (now - gameRumbleAt < 300) return;
        float k = prefs.rumbleStrength / 100f;
        if (kerb > 40 && now - kerbAt > 70) {
            kerbAt = now;
            play(pulses(new long[]{0, 18, 22, 18, 22, 18}, (int) (Math.min(255, 90 + kerb / 2) * k)));
        } else if (slip > 150 && now - slipAt > 110) {
            slipAt = now;
            play(pulses(new long[]{0, 70}, (int) (Math.min(255, slip) * 0.7f * k)));
        } else if (shift >= 250 && now - limitAt > 120) {
            limitAt = now;
            play(pulses(new long[]{0, 25}, (int) (200 * k)));
        }
    }

    /** A pattern of on and off times; the strength is real where the motor allows it. */
    private VibrationEffect pulses(long[] t, int amp) {
        amp = Math.max(1, Math.min(255, amp));
        if (vib.hasAmplitudeControl()) {
            int[] a = new int[t.length];
            for (int i = 1; i < a.length; i += 2) a[i] = amp;
            return VibrationEffect.createWaveform(t, a, -1);
        }
        return VibrationEffect.createWaveform(t, -1);
    }

    /** A short tick when a button goes down. */
    void tick() {
        if (!prefs.haptics || !available()) return;
        play(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
    }

    void stop() {
        lastAmp = -1;
        if (vib != null) vib.cancel();
    }

    /** Media usage, as Moonlight does for game rumble: not switched off by the "touch feedback" setting. */
    private void play(VibrationEffect e) {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                vib.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA));
            } else {
                vib.vibrate(e, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build());
            }
        } catch (RuntimeException ignored) {
        }
    }
}
