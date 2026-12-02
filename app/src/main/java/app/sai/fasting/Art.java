package app.sai.fasting;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

final class Art extends View {
    enum Shape { MARK, TIMER, JOURNAL, CHART, BELL, PLAY, STOP, MOON, SUN, DIAL, CONTOURS }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shape shape;
    private final int color;
    private double progress;
    private boolean eating;

    Art(Context context, Shape shape, int color) {
        super(context);
        this.shape = shape;
        this.color = color;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void setDial(double value, boolean meal) {
        if (progress != value || eating != meal) {
            progress = value;
            eating = meal;
            invalidate();
        }
    }
    private void line(Canvas c, float x, float y, float right, float bottom) {
        c.drawLine(x, y, right, bottom, p);
    }
    private void arc(Canvas c, float l, float t, float r, float b, float start, float sweep) {
        c.drawArc(new RectF(l,t,r,b),start,sweep,false,p);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(color);
        if (shape == Shape.CONTOURS) {
            float unit = getResources().getDisplayMetrics().density;
            p.setStrokeWidth(unit);
            for (int i = 0; i < 9; i++) {
                float radius = (46 + 12*i)*unit;
                c.drawCircle(w+12*unit, -14*unit, radius, p);
                c.drawCircle(-50*unit, h*.86f, radius, p);
            }
            return;
        }
        if (shape == Shape.DIAL) {
            float size = Math.min(w, h);
            c.translate(w/2,h/2);
            c.scale(size/224f,size/224f);
            p.setStrokeWidth(1.7f);
            int accent = eating ? 0xFFFFD69C : 0xFFCFF69D;
            for (int i=0; i<72; i++) {
                p.setColor(i/72.0 < progress ? accent : 0xFF63927E);
                line(c,0,-107,0, i%6==0 ? -94 : -99);
                c.rotate(5);
            }
            p.setColor(0xFF497662);
            p.setStrokeWidth(.8f);
            c.drawCircle(0,0,89,p);
            c.rotate((float)(360*progress));
            p.setColor(accent);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(0,-103,3.6f,p);
            return;
        }
        float dim = Math.min(w,h);
        c.translate((w-dim)/2,(h-dim)/2);
        c.scale(dim/24,dim/24);
        p.setStrokeWidth(1.7f);
        switch (shape) {
            case MARK:
                p.setStrokeWidth(2.1f);
                arc(c,2,5,22,25,180,180); arc(c,6,9,18,21,180,180); arc(c,10,13,14,17,180,180);
                line(c,3,19,21,19); break;
            case TIMER:
                c.drawCircle(12,13.3f,7.7f,p); line(c,10,2.6f,14,2.6f); line(c,12,3,12,5.6f);
                line(c,12,13.3f,14.8f,10); break;
            case JOURNAL:
                c.drawRoundRect(4.3f,3.4f,19.7f,20.5f,2.4f,2.4f,p); line(c,8,8,16,8);
                line(c,8,12,16,12); line(c,8,16,13,16); break;
            case CHART:
                line(c,4,20,21,20); line(c,7,15,7,9); line(c,12,15,12,4); line(c,17,15,17,7); break;
            case BELL:
                Path bell = new Path();
                bell.moveTo(5,16.7f); bell.quadTo(7,14.5f,7,10);
                bell.cubicTo(7,2.8f,17,2.8f,17,10); bell.quadTo(17,14.5f,19,16.7f);
                bell.close(); c.drawPath(bell,p); arc(c,9.5f,16,14.5f,21,20,140); break;
            case PLAY:
                p.setStyle(Paint.Style.FILL); Path play = new Path();
                play.moveTo(7,4); play.lineTo(19,12); play.lineTo(7,20); play.close();
                c.drawPath(play,p); break;
            case STOP:
                p.setStyle(Paint.Style.FILL); c.drawRoundRect(6,6,18,18,2,2,p); break;
            case MOON:
                Path moon = new Path(); moon.moveTo(14.5f,3.8f);
                moon.cubicTo(10,5,9,11,12.5f,14.6f); moon.quadTo(15.3f,18,20,16.6f);
                moon.cubicTo(17,23,6,21,4.8f,13.5f); moon.cubicTo(3.7f,7.4f,8.6f,3,14.5f,3.8f);
                moon.close(); c.drawPath(moon,p); break;
            case SUN:
                c.drawCircle(12,12,4.2f,p);
                for (int i=0;i<8;i++) { line(c,12,2.5f,12,5); c.rotate(45,12,12); } break;
            default: break;
        }
    }
}
