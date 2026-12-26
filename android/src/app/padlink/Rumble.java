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
