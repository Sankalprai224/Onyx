package app.padlink;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** The small geometric icons on the controller, drawn from paths on a 24 x 24 grid. */
final class Icons {
    private Icons() { }

    static final int NONE = 0, BOLT = 1, PARK = 2, PAUSE = 3, CAM = 4, GAS = 5, BRAKE = 6, UP = 7, DOWN = 8;

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF R = new RectF();

    /** Draws icon {@code id} centred at (cx, cy), {@code size} px across. */
    static void draw(Canvas c, int id, float cx, float cy, float size, int color, float unit) {
        float s = size / 24f;
        c.save();
        c.translate(cx - 12 * s, cy - 12 * s);
        c.scale(s, s);
        P.setColor(color);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setStrokeJoin(Paint.Join.ROUND);
        float sw = Math.max(1.6f, 2.4f * 1f);
        switch (id) {
            case BOLT:
                P.setStyle(Paint.Style.FILL_AND_STROKE);
                P.setStrokeWidth(1.4f);
                PATH.reset();
                PATH.moveTo(13.5f, 2f); PATH.lineTo(5f, 13.5f); PATH.lineTo(11f, 13.5f);
                PATH.lineTo(9.5f, 22f); PATH.lineTo(19f, 9.5f); PATH.lineTo(12.5f, 9.5f); PATH.close();
                c.drawPath(PATH, P);
                break;
            case PARK: // a circled P, the handbrake symbol
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(sw);
                c.drawCircle(12, 12, 9, P);
                PATH.reset();
                PATH.moveTo(10, 17); PATH.lineTo(10, 7.5f); PATH.lineTo(13, 7.5f);
                R.set(10, 7.5f, 15, 13f);
                PATH.arcTo(R, -90, 180, false);
                PATH.lineTo(10, 13f);
                c.drawPath(PATH, P);
                break;
            case PAUSE: // two bars drawn as strokes, an outline icon
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(sw + 0.4f);
                c.drawLine(8.5f, 5.5f, 8.5f, 18.5f, P);
                c.drawLine(15.5f, 5.5f, 15.5f, 18.5f, P);
                break;
            case UP:
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(sw + 0.8f);
                PATH.reset();
                PATH.moveTo(5, 15); PATH.lineTo(12, 8); PATH.lineTo(19, 15);
                c.drawPath(PATH, P);
                break;
            case DOWN:
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(sw + 0.8f);
                PATH.reset();
                PATH.moveTo(5, 9); PATH.lineTo(12, 16); PATH.lineTo(19, 9);
                c.drawPath(PATH, P);
                break;
            case CAM:
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(sw);
                R.set(3, 7, 21, 19); c.drawRoundRect(R, 3.5f, 3.5f, P);
                c.drawCircle(12, 13, 3.4f, P);
                PATH.reset();
                PATH.moveTo(8.5f, 7); PATH.lineTo(9.8f, 4.5f); PATH.lineTo(14.2f, 4.5f); PATH.lineTo(15.5f, 7);
                c.drawPath(PATH, P);
                break;
            case GAS: // two stacked chevrons pointing up
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(sw + 0.6f);
                PATH.reset();
                PATH.moveTo(5.5f, 12.5f); PATH.lineTo(12, 6); PATH.lineTo(18.5f, 12.5f);
                PATH.moveTo(5.5f, 19); PATH.lineTo(12, 12.5f); PATH.lineTo(18.5f, 19);
                c.drawPath(PATH, P);
                break;
            case BRAKE: // two stacked chevrons pointing down, the mirror of the gas
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(sw + 0.6f);
                PATH.reset();
                PATH.moveTo(5.5f, 11.5f); PATH.lineTo(12, 18); PATH.lineTo(18.5f, 11.5f);
                PATH.moveTo(5.5f, 5); PATH.lineTo(12, 11.5f); PATH.lineTo(18.5f, 5);
                c.drawPath(PATH, P);
                break;
            default:
                break;
        }
        c.restore();
    }
}
