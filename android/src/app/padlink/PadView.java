package app.padlink;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.ArrayList;

/**
 * Draws the controller and turns touches into controller state. A touch is handled and sent in
 * the same call: no thread hop, no allocation, and unbuffered touch delivery so moves are not
 * held back to the next frame.
 */
final class PadView extends View {
    interface Host {
        void openMenu();
    }

    private final Link link;
    private final Prefs prefs;
    private Host host;

    private Layout layout;
    private El[] els = new El[0];
    private Btn[] btns = new Btn[0];
    private Stick[] sticks = new Stick[0];
    private DPad[] dpads = new DPad[0];
    private Steer[] steers = new Steer[0];

    private final Metrics m = new Metrics();
    private final RectF menuRect = new RectF();
    private int menuPtr = -1;
    private boolean menuDown;
    private float menuP;

    private int pingMs = -1;
    private long lastFrame;
    private long introAt;     // when the current layout started to appear
    private static final long STAGGER = 34, RISE_MS = 360;
    private LinearGradient bg;
    private int bg0, bg1, bgH;
    private final Paint bgPaint = new Paint();
    private final Runnable themeTick = this::invalidate;

    PadView(Context c, Link link, Prefs prefs) {
        super(c);
        this.link = link;
        this.prefs = prefs;
        setKeepScreenOn(true);
        setFocusable(false);
        setContentDescription("Game controller");
        setLayout(Layout.byId(prefs.layoutId));
        reloadBackground();
        setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            m.left = i.left;
            m.right = i.right;
            m.top = i.top;
            m.bottom = i.bottom;
            relayout();
            return ins;
        });
    }

    private Rumble rumble;

    void setRumble(Rumble r) { rumble = r; }
    // ---------------- your own background ----------------

    private android.graphics.Bitmap bgImage;
    private final Paint imgPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect imgSrc = new Rect(), imgDst = new Rect();

    /** Loads the saved picture, if there is one, off the UI thread. */
    void reloadBackground() {
        final java.io.File f = new java.io.File(getContext().getFilesDir(), "bg.jpg");
        if (!f.exists()) { bgImage = null; invalidate(); return; }
        new Thread(() -> {
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath());
            post(() -> { bgImage = b; invalidate(); });
        }, "padlink-bg").start();
    }

    void setHost(Host h) { host = h; }
    void setPing(int ms) { pingMs = ms; invalidate(); }
    Layout layout() { return layout; }

    void setLayout(Layout l) {
        layout = l;
        builtTilt = prefs.tilt && l.id.equals("racing");
        builtWheel = prefs.wheel && !prefs.tilt && l.id.equals("racing");
        Layout.tilt = builtTilt;
        Layout.wheel = builtWheel;
        els = l.build();
        Layout.tilt = false;
        Layout.wheel = false;
        sel = null;
        loadEdits();
        ArrayList<Btn> b = new ArrayList<>();
        ArrayList<Stick> s = new ArrayList<>();
        ArrayList<DPad> d = new ArrayList<>();
        ArrayList<Steer> sl = new ArrayList<>();
        for (El e : els) {
            e.p = 0;
            if (e instanceof Btn) b.add((Btn) e);
            else if (e instanceof Stick) s.add((Stick) e);
            else if (e instanceof DPad) d.add((DPad) e);
            else if (e instanceof Steer) sl.add((Steer) e);
        }
        btns = b.toArray(new Btn[0]);
        sticks = s.toArray(new Stick[0]);
        dpads = d.toArray(new DPad[0]);
        steers = sl.toArray(new Steer[0]);
        releaseAll();
        relayout();
        updateTilt();
        introAt = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Re-reads size, opacity and handedness from the settings. */
    void relayout() {
        m.w = getWidth();
        m.h = getHeight();
        m.d = getResources().getDisplayMetrics().density;
        m.scale = prefs.scale;
        m.opacity = prefs.opacity;
        m.trans = prefs.keyTrans / 100f;
        m.mirror = prefs.mirror;
        m.margin = 10 * m.d;
        if (layout.id.equals("racing") && (builtTilt != prefs.tilt || builtWheel != (prefs.wheel && !prefs.tilt))) { setLayout(layout); return; }
        if (m.w == 0) return;
        for (El e : els) e.place(m);
        float pw = 104 * m.d, ph = 38 * m.d;
        menuRect.set(m.w / 2 - pw / 2, m.top + 8 * m.d, m.w / 2 + pw / 2, m.top + 8 * m.d + ph);
        // keep the system back gesture away from the edges where thumbs rest
        int ex = (int) (28 * m.d), eh = (int) (200 * m.d);
        setSystemGestureExclusionRects(java.util.Arrays.asList(
                new Rect(0, (int) m.h - eh, ex, (int) m.h), new Rect((int) m.w - ex, (int) m.h - eh, (int) m.w, (int) m.h)));
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        relayout();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateTilt();
        ThemeState.add(themeTick);
        requestApplyInsets();
    }

    @Override protected void onDetachedFromWindow() {
        stopTilt();
        ThemeState.remove(themeTick);
        super.onDetachedFromWindow();
    }


    // ---------------- tilt steering ----------------

    private boolean builtTilt, builtWheel, tiltOn;
    private volatile float tiltX;   // -1..1, what the phone's angle asks for
    private float tiltAngle; private volatile float tiltZero; // smoothed screen-plane angle and the angle chosen as straight ahead, degrees
    private android.hardware.SensorManager sensors;
    private android.os.HandlerThread sensorThread;
    private final Object sendLock = new Object();
    private final android.hardware.SensorEventListener tiltListener = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent ev) { onTilt(ev.values, ev.sensor.getType()); }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    /** Listens to the gravity sensor only while the racing layout is on screen with tilt switched on. */
    void updateTilt() {
        boolean want = builtTilt && isAttachedToWindow();
        if (want == tiltOn) return;
        if (!want) { stopTilt(); return; }
        if (sensors == null) sensors = (android.hardware.SensorManager) getContext().getSystemService(Context.SENSOR_SERVICE);
        // The gyro-fused rotation sensor answers immediately; the plain gravity sensor is filtered and lags.
        android.hardware.Sensor s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (s == null) s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY);
        if (s == null) s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
        if (s == null) {
            android.widget.Toast.makeText(getContext(), "This phone has no tilt sensor", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        tiltOn = true;
        tiltFirst = true;
        tiltZero = 0; // level is straight ahead until CENTRE says otherwise
        lastTiltNs = 0;
        tiltVel = 0;
        // Its own thread at display priority: steering never waits behind drawing or touch handling on the UI thread.
        sensorThread = new android.os.HandlerThread("padlink-tilt", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
        sensorThread.start();
        sensors.registerListener(tiltListener, s, android.hardware.SensorManager.SENSOR_DELAY_FASTEST, 0, new android.os.Handler(sensorThread.getLooper()));
    }

    private boolean tiltFirst;
    private long lastTiltNs;
    private float lastAngle, tiltVel;

    void stopTilt() {
        if (!tiltOn) return;
        tiltOn = false;
        sensors.unregisterListener(tiltListener);
        if (sensorThread != null) { sensorThread.quitSafely(); sensorThread = null; }
        tiltX = 0;
        link.update(0, 0, 0, 0, 0, 0, 0);
    }

    /** Takes the current angle as straight ahead. */
    void recenterTilt() { tiltZero = tiltAngle; }

    private final float[] rot = new float[9], grav = new float[3];

    private void onTilt(float[] raw3, int type) {
        float[] v = raw3;
        boolean fused = type == android.hardware.Sensor.TYPE_GAME_ROTATION_VECTOR;
        if (fused) { // "up" in the phone's own axes is the bottom row of the rotation matrix
            android.hardware.SensorManager.getRotationMatrixFromVector(rot, raw3);
            grav[0] = 9.81f * rot[6];
            grav[1] = 9.81f * rot[7];
            grav[2] = 9.81f * rot[8];
            v = grav;
        }
        // Angle of "down" in the screen plane, so it works whichever way the phone is held in landscape.
        float sx, sy;
        switch (getDisplay() == null ? 0 : getDisplay().getRotation()) {
            case android.view.Surface.ROTATION_90: sx = -v[1]; sy = v[0]; break;
            case android.view.Surface.ROTATION_270: sx = v[1]; sy = -v[0]; break;
            case android.view.Surface.ROTATION_180: sx = v[0]; sy = -v[1]; break;
            default: sx = v[0]; sy = v[1]; break;
        }
        // Lying flat there is no "down" in the screen plane: the angle would be noise, so hold the last one.
        if (sx * sx + sy * sy < 4f) return;
        float raw = (float) -Math.toDegrees(Math.atan2(sx, sy));
        if (tiltFirst) { tiltAngle = raw; tiltFirst = false; }
        else {
            float diff = raw - tiltAngle;
            while (diff > 180) diff -= 360;
            while (diff < -180) diff += 360;
            tiltAngle += diff * (fused ? 1.0f : 0.5f); // none: the fused sensor is already clean
        }
        // look a few milliseconds ahead, which cancels the delay between the sensor, the network and the game
        long nowNs = android.os.SystemClock.elapsedRealtimeNanos();
        if (lastTiltNs != 0 && nowNs > lastTiltNs) {
            float dt = (nowNs - lastTiltNs) / 1e9f;
            float vel = (tiltAngle - lastAngle) / dt; // degrees per second
            tiltVel += (vel - tiltVel) * 0.35f;
        }
        lastTiltNs = nowNs;
        lastAngle = tiltAngle;
        float lead = Math.max(-9f, Math.min(9f, tiltVel * 0.014f));
        float a = tiltAngle + lead - tiltZero;
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        float lock = 50f - 0.4f * prefs.tiltSens;     // degrees of turn for full lock: more sensitive = less turn
        float x = Math.max(-1f, Math.min(1f, a / lock));
        float dead = 1.5f / lock;
        float n = Math.abs(x) <= dead ? 0 : (Math.abs(x) - dead) / (1 - dead);
        n = 0.9f * n + 0.1f * n * n;                 // gentle near the middle, full at the end
        float out = Math.signum(x) * n;
        if (out != tiltX) { tiltX = out; send(); }
    }


    // ---------------- layout editing ----------------

    private boolean editing;
    private El sel;
    private int editPtr = -1;
    private float lastX, lastY;
    private final RectF tbMinus = new RectF(), tbInfo = new RectF(), tbPlus = new RectF(), tbReset = new RectF(), tbDone = new RectF();

    boolean isEditing() { return editing; }

    void startEdit() {
        releaseAll();
        editing = true;
        sel = null;
        layoutToolbar();
        invalidate();
    }

    void endEdit() {
        if (!editing) return;
        editing = false;
        sel = null;
        editPtr = -1;
        saveEdits();
        releaseAll();
    }

    private String editKey() { return layout.id + (builtTilt ? "-tilt" : builtWheel ? "-wheel" : ""); }

    private void saveEdits() {
        StringBuilder sb = new StringBuilder();
        boolean any = false;
        for (El e : els) {
            if (e.ex != 0 || e.ey != 0 || e.es != 1f) any = true;
            sb.append(e.ex).append(',').append(e.ey).append(',').append(e.es).append(';');
        }
        prefs.putEdit(editKey(), any ? sb.toString() : "");
    }

    private void loadEdits() {
        String s = prefs.getEdit(editKey());
        if (s.isEmpty()) return;
        String[] p = s.split(";");
        if (p.length != els.length) return; // the layout changed since it was saved: start fresh
        try {
            for (int i = 0; i < p.length; i++) {
                String[] f = p[i].split(",");
                els[i].ex = Float.parseFloat(f[0]);
                els[i].ey = Float.parseFloat(f[1]);
                els[i].es = Math.max(0.5f, Math.min(2f, Float.parseFloat(f[2])));
            }
        } catch (RuntimeException ex) {
            for (El e : els) { e.ex = 0; e.ey = 0; e.es = 1f; }
        }
    }

    private void resetEdits() {
        for (El e : els) { e.ex = 0; e.ey = 0; e.es = 1f; e.place(m); }
        saveEdits();
        invalidate();
    }

    private void layoutToolbar() {
        float d = m.d, h = 42 * d, g = 8 * d, top = m.top + 8 * d;
        float total = (60 + 150 + 60 + 84 + 84) * d + 4 * g;
        float x = (m.w - total) / 2;
        RectF[] r = {tbMinus, tbInfo, tbPlus, tbReset, tbDone};
        float[] wd = {60, 150, 60, 84, 84};
        for (int i = 0; i < r.length; i++) {
            r[i].set(x, top, x + wd[i] * d, top + h);
            x += wd[i] * d + g;
        }
    }

    private static boolean editable(El e) { return !(e instanceof Btn && ((Btn) e).zone); }

    private El pick(float x, float y) {
        El best = null;
        float bestArea = Float.MAX_VALUE, pad = 6 * m.d;
        for (El e : els) {
            if (!editable(e)) continue;
            if (Math.abs(x - e.cx) <= e.hw + pad && Math.abs(y - e.cy) <= e.hh + pad) {
                float a = e.hw * e.hh;
                if (a < bestArea) { best = e; bestArea = a; }
            }
        }
        return best;
    }

    private static String nameOf(El e) {
        if (e instanceof Btn) return ((Btn) e).label;
        if (e instanceof Stick) return "Stick";
        if (e instanceof DPad) return "D-pad";
        return "Steering";
    }

    private boolean editTouch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (tbDone.contains(x, y)) { endEdit(); return true; }
                if (tbReset.contains(x, y)) { resetEdits(); return true; }
                if (sel != null && (tbMinus.contains(x, y) || tbPlus.contains(x, y))) {
                    sel.es = Math.max(0.6f, Math.min(1.8f, sel.es + (tbPlus.contains(x, y) ? 0.1f : -0.1f)));
                    sel.place(m);
                    saveEdits();
                    invalidate();
                    return true;
                }
                if (tbInfo.contains(x, y) || tbMinus.contains(x, y) || tbPlus.contains(x, y)) return true;
                El hit = pick(x, y);
                if (hit != null) sel = hit;
                editPtr = hit == null ? -1 : e.getPointerId(0);
                lastX = x;
                lastY = y;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                int i = editPtr < 0 ? -1 : e.findPointerIndex(editPtr);
                if (sel != null && i >= 0) {
                    float nx = e.getX(i), ny = e.getY(i);
                    sel.ex += (nx - lastX) / m.d;
                    sel.ey += (ny - lastY) / m.d;
                    lastX = nx;
                    lastY = ny;
                    sel.place(m);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (editPtr >= 0) saveEdits();
                editPtr = -1;
                return true;
            default:
                return true;
        }
    }

    private void drawEditing(Canvas c) {
        int[] k = ThemeState.c;
        float d = m.d;
        for (El e : els) {
            if (!editable(e)) continue;
            boolean on = e == sel;
            El.LINE.setStrokeWidth((on ? 2.5f : 1.2f) * d);
            El.LINE.setColor(Theme.alpha(k[Theme.ACCENT], on ? 1f : 0.45f));
            El.R.set(e.cx - e.hw - 4 * d, e.cy - e.hh - 4 * d, e.cx + e.hw + 4 * d, e.cy + e.hh + 4 * d);
            c.drawRoundRect(El.R, 16 * d, 16 * d, El.LINE);
        }
        layoutToolbar();
        int surf = Theme.withAlpha(k[Theme.SURFACE], 0xF0);
        RectF[] r = {tbMinus, tbInfo, tbPlus, tbReset, tbDone};
        for (RectF b : r) {
            boolean done = b == tbDone;
            El.shape(c, m, b.left, b.top, b.right, b.bottom, b.height() / 2,
                    done ? k[Theme.ACCENT] : surf, Theme.alpha(k[Theme.PAD_STROKE], 0.8f));
        }
        float cy = tbInfo.centerY();
        El.label(c, "\u2212", tbMinus.centerX(), tbMinus.centerY(), 22 * d, k[Theme.PAD_GLYPH], sel == null ? 0.4f : 1f);
        El.label(c, "+", tbPlus.centerX(), tbPlus.centerY(), 22 * d, k[Theme.PAD_GLYPH], sel == null ? 0.4f : 1f);
        El.label(c, sel == null ? "Drag to move" : nameOf(sel) + "  " + Math.round(sel.es * 100) + "%",
                tbInfo.centerX(), cy, 13 * d, k[Theme.TEXT], 1f);
        El.label(c, "Reset", tbReset.centerX(), tbReset.centerY(), 13 * d, k[Theme.TEXT], 1f);
        El.label(c, "Done", tbDone.centerX(), tbDone.centerY(), 14 * d, k[Theme.ON_ACCENT], 1f);
    }

    // ---------------- touch ----------------

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (editing) return editTouch(e);
        int act = e.getActionMasked();
        int idx = e.getActionIndex();
        int skip = -1;
        switch (act) {
            case MotionEvent.ACTION_DOWN:
                requestUnbufferedDispatch(e); // deliver every move as it happens, not once per frame
                getParent().requestDisallowInterceptTouchEvent(true);
                down(e.getPointerId(0), e.getX(0), e.getY(0));
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                down(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                break;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) move(e.getPointerId(i), e.getX(i), e.getY(i));
                break;
            case MotionEvent.ACTION_POINTER_UP:
                up(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                skip = idx;
                break;
            case MotionEvent.ACTION_UP:
                up(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                skip = idx;
                break;
            case MotionEvent.ACTION_CANCEL:
                releaseAll();
                invalidate();
                return true;
            default:
                return true;
        }
        updateButtons(e, skip);
        send();
        invalidate();
        return true;
    }

    private void down(int id, float x, float y) {
        if (menuPtr < 0 && menuRect.contains(x, y)) {
            menuPtr = id;
            menuDown = true;
            return;
        }
        for (DPad d : dpads) if (d.wants(x, y)) { d.ptr = id; d.dirs = d.dirsAt(x, y); return; }
        for (Steer s : steers) if (!s.wheel && s.wants(x, y)) { s.ptr = id; s.touch(x, y); return; }
        // A button under the finger wins over a floating zone (wheel, brake, stick); the zone takes empty space.
        if (buttonAt(x, y) != null) return;
        for (Steer s : steers) if (s.wheel && s.wants(x, y)) { s.ptr = id; s.touch(x, y); return; }
        for (Stick s : sticks) if (s.wants(x, y)) { s.down(id, x, y, m); return; }
    }

    private void move(int id, float x, float y) {
        if (id == menuPtr) {
            menuDown = menuRect.contains(x, y);
            return;
        }
        for (DPad d : dpads) if (d.ptr == id) d.dirs = d.dirsAt(x, y);
        for (Steer s : steers) if (s.ptr == id) s.touch(x, y);
        for (Stick s : sticks) if (s.ptr == id) s.move(x, y);
    }

    private void up(int id, float x, float y) {
        if (id == menuPtr) {
            boolean fire = menuDown && menuRect.contains(x, y);
            menuPtr = -1;
            menuDown = false;
            if (fire && host != null) {
                releaseAll();
                host.openMenu();
            }
            return;
        }
        for (DPad d : dpads) if (d.ptr == id) { d.ptr = -1; d.dirs = 0; }
        for (Steer s : steers) if (s.ptr == id) s.up();
        for (Stick s : sticks) if (s.ptr == id) s.up();
    }

    private boolean captured(int id) {
        if (id == menuPtr) return true;
        for (DPad d : dpads) if (d.ptr == id) return true;
        for (Steer s : steers) if (s.ptr == id) return true;
        for (Stick s : sticks) if (s.ptr == id) return true;
        return false;
    }

    private Btn buttonAt(float x, float y) {
        Btn best = null;
        float bestScore = Float.MAX_VALUE;
        for (Btn b : btns) {
            float sc = b.hit(x, y, m.d);
            if (sc >= 0 && sc < bestScore) { best = b; bestScore = sc; }
        }
        return best;
    }

    /** Buttons are recomputed from every finger on each event, so sliding between buttons just works. */
    private void updateButtons(MotionEvent e, int skip) {
        for (Btn b : btns) { b.down = false; b.level = 0f; }
        for (int i = 0; i < e.getPointerCount(); i++) {
            if (i == skip || captured(e.getPointerId(i))) continue;
            Btn b = buttonAt(e.getX(i), e.getY(i));
            if (b != null) {
                b.down = true;
                // a pedal reads the thumb's height: low is gentle, high is full
                float t = b.analog && prefs.analogPedals ? Math.max(0f, Math.min(1f, 0.2f + 1.2f * ((b.cy + b.hh - e.getY(i)) / (2 * b.hh)))) : 1f;
                b.level = Math.max(b.level, t);
            }
        }
    }

    private boolean[] wasDown = new boolean[0];

    private void send() {
        synchronized (sendLock) { sendLocked(); }
    }

    private void sendLocked() {
        int bits = 0, lt = 0, rt = 0, lx = 0, ly = 0, rx = 0, ry = 0;
        boolean fresh = false;
        if (wasDown.length != btns.length) wasDown = new boolean[btns.length];
        for (int i = 0; i < btns.length; i++) {
            Btn b = btns[i];
            if (b.down) {
                bits |= b.bit;
                int amount = Math.max(1, Math.round(255 * (b.analog && prefs.analogPedals ? b.level : 1f)));
                if (b.trigger == Btn.LT) lt = Math.max(lt, amount);
                if (b.trigger == Btn.RT) rt = Math.max(rt, amount);
                if (!wasDown[i]) { fresh = true; if (b.recenter) recenterTilt(); }
            }
            wasDown[i] = b.down;
        }
        for (DPad d : dpads) bits |= d.dirs;
        for (Stick s : sticks) {
            int x = Math.round(s.outX * 32767), y = Math.round(s.outY * 32767);
            if (s.right) { rx = x; ry = y; } else { lx = x; ly = y; }
        }
        for (Steer s : steers) lx = Math.round(s.value * 32767);
        if (tiltOn) lx = Math.round(tiltX * 32767);
        link.update(bits, lt, rt, lx, ly, rx, ry);
        if (fresh && rumble != null) rumble.tick();
    }

    void releaseAll() {
        for (Btn b : btns) b.down = false;
        for (DPad d : dpads) { d.ptr = -1; d.dirs = 0; }
        for (Steer s : steers) s.reset();
        for (Stick s : sticks) s.up();
        menuPtr = -1;
        menuDown = false;
        link.release();
        invalidate();
    }

    // ---------------- drawing ----------------

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;

        int[] k = ThemeState.c;
        if (bg == null || bg0 != k[Theme.BG0] || bg1 != k[Theme.BG1] || bgH != getHeight()) {
            bg0 = k[Theme.BG0];
            bg1 = k[Theme.BG1];
            bgH = getHeight();
            bg = new LinearGradient(0, 0, 0, bgH, bg0, bg1, Shader.TileMode.CLAMP);
            bgPaint.setShader(bg);
        }
        if (racingStrict()) c.drawColor(0xFF0A0B0D);
        else c.drawRect(0, 0, getWidth(), getHeight(), bgPaint);
        if (bgImage != null) { // cover the whole screen, cropping the long side, then darken so buttons stay readable
            float vw = getWidth(), vh = getHeight(), bw = bgImage.getWidth(), bh = bgImage.getHeight();
            float scale = Math.max(vw / bw, vh / bh);
            int sw = Math.round(vw / scale), sh = Math.round(vh / scale);
            int sx = (int) ((bw - sw) / 2), sy = (int) ((bh - sh) / 2);
            imgSrc.set(sx, sy, sx + sw, sy + sh);
            imgDst.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(bgImage, imgSrc, imgDst, imgPaint);
            if (prefs.bgDim > 0) c.drawColor(android.graphics.Color.argb(prefs.bgDim * 255 / 100, 0, 0, 0));
        }

        boolean animating = false;
        // on a picture, put a plate behind each control: dark under light glyphs, light under dark ones
        int scrimColor = 0; // no plates behind controls: the keys themselves are denser over a picture
        m.onPicture = bgImage != null;
        for (int i = 0; i < els.length; i++) {
            El e = els[i];
            // a new layout builds itself: each control fades and grows into place, one after another
            float a = Math.min(1f, Math.max(0f, (now - introAt - i * STAGGER) / (float) RISE_MS));
            if (a < 1f) {
                animating = true;
                float eased = 1f - (1f - a) * (1f - a) * (1f - a);
                float sc = 0.82f + 0.18f * eased;
                int save = c.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (255 * eased));
                c.scale(sc, sc, e.cx, e.cy);
                if (scrimColor != 0) e.scrim(c, m, scrimColor);
                e.draw(c, m, dt);
                c.restoreToCount(save);
            } else {
                if (scrimColor != 0) e.scrim(c, m, scrimColor);
                e.draw(c, m, dt);
            }
            animating |= e.animating;
        }
        for (Steer st : steers) if (st.changed) { send(); break; }
        float target = menuDown ? 1 : 0;
        if (menuP != target) {
            menuP += (target - menuP) * (1f - (float) Math.exp(-dt / 0.05f));
            if (Math.abs(menuP - target) < 0.01f) menuP = target;
            animating |= menuP != target;
        }
        if (editing) drawEditing(c);
        else drawMenuPill(c);
        if (animating) postInvalidateOnAnimation();
    }

    /** The menu button doubles as the connection indicator: a coloured dot and the round trip time. */
    private boolean racingStrict() { return layout != null && layout.id.equals("racing") && ThemeState.theme != null && ThemeState.theme.strict; }

    private void drawMenuPill(Canvas c) {
        int[] k = ThemeState.c;
        float d = m.d, s = 1f - (racingStrict() ? 0.04f : 0.06f) * menuP;
        float cx = menuRect.centerX(), cy = menuRect.centerY(), hw = menuRect.width() / 2 * s, hh = menuRect.height() / 2 * s;
        float rad = hh * Math.min(1f, 0.55f + ThemeState.corner);
        boolean quiet = racingStrict();
        if (quiet) {
            // minimal: a dark translucent pill with the connection dot and the latency, nothing else
            float qw = 46 * d * s;
            El.R.set(cx - qw, cy - hh, cx + qw, cy + hh);
            El.FILL.setColor(0x14FFFFFF);
            c.drawRoundRect(El.R, hh, hh, El.FILL);
            int dotq = pingMs < 0 ? 0xFF8A8F98 : pingMs <= 25 ? 0xFF22C55E : pingMs <= 60 ? 0xFFF59E0B : 0xFFEF4444;
            El.FILL.setColor(dotq);
            c.drawCircle(cx - qw + 17 * d, cy, 4.5f * d, El.FILL);
            El.label(c, pingMs < 0 ? "--" : pingMs + " ms", cx + 8 * d, cy, 12.5f * d, 0xFFFFFFFF, 0.9f);
            if (pingMs < 0) El.label(c, "Reconnecting…", cx, menuRect.bottom + 14 * d, 11.5f * d, 0xFFF5B942, 1f);
            return;
        }
        if (false) {
            rad = 12 * d;
            El.slab(c, m, cx - hw, cy - hh, cx + hw, cy + hh, rad, menuP, 0);
        } else {
            float depth = 2.1f * d * ThemeState.keys, off = depth * (menuP - 0.5f);
            El.lip(c, m, cx - hw, cy - hh, cx + hw, cy + hh, rad, Theme.withAlpha(k[Theme.LIP], 0x99), depth);
            El.shape(c, m, cx - hw, cy - hh + off, cx + hw, cy + hh + off, rad,
                    Theme.lerp(ThemeState.keys > 0.5f ? k[Theme.PAD_FILL] : Theme.alpha(k[Theme.SURFACE], 0.55f / Math.max(0.01f, m.opacity)),
                            k[Theme.PAD_FILL_DOWN], menuP * 0.6f),
                    Theme.alpha(k[Theme.PAD_STROKE], 0.7f));
            cy += off;
        }
        // three lines
        El.LINE.setStrokeCap(Paint.Cap.ROUND);
        El.LINE.setStrokeWidth(2f * d);
        El.LINE.setColor(Theme.alpha(k[Theme.PAD_GLYPH], m.opacity));
        float ix = cx - hw + 20 * d;
        for (int i = -1; i <= 1; i++) c.drawLine(ix - 7 * d, cy + i * 5 * d, ix + 7 * d, cy + i * 5 * d, El.LINE);
        El.LINE.setStrokeCap(Paint.Cap.BUTT);
        // status dot and ms
        int dot = pingMs < 0 ? 0xFF8A8F98 : pingMs <= 25 ? 0xFF5BD16B : pingMs <= 60 ? 0xFFF5B942 : 0xFFFF5C5C;
        El.FILL.setColor(dot);
        c.drawCircle(cx - hw + 42 * d, cy, 4.5f * d, El.FILL);
        if (prefs.showPing) {
            String t = pingMs < 0 ? "--" : pingMs + " ms";
            El.label(c, t, cx + hw - 28 * d, cy, 12.5f * d, k[Theme.PAD_GLYPH], Math.max(m.opacity, 0.85f));
        }
        if (pingMs < 0) {
            El.label(c, "Reconnecting…", cx, menuRect.bottom + 14 * d, 11.5f * d, 0xFFF5B942, 1f);
        }
    }

    @Override public boolean performClick() { return super.performClick(); }
}
