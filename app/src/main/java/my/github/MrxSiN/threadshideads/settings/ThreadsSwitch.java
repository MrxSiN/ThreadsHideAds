package my.github.MrxSiN.threadshideads.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Threads' toggle: a 52 by 32 dp pill with a round knob in the page colour,
 * grey track when off and a primary-colour track when on.
 */
final class ThreadsSwitch extends View {

    interface Listener {
        void onChanged(boolean checked);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final int on;
    private final int off;
    private final int knob;
    private boolean checked;
    private float position;
    private Listener listener;

    ThreadsSwitch(Context context, int on, int off, int knob) {
        super(context);
        this.on = on;
        this.off = off;
        this.knob = knob;
        setClickable(true);
        setOnClickListener(v -> setChecked(!checked, true));
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    boolean isChecked() {
        return checked;
    }

    void setChecked(boolean value, boolean animate) {
        boolean changed = value != checked;
        checked = value;
        float target = value ? 1f : 0f;
        if (animate) {
            ValueAnimator animator = ValueAnimator.ofFloat(position, target).setDuration(150);
            animator.addUpdateListener(a -> {
                position = (Float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        } else {
            position = target;
            invalidate();
        }
        if (changed && listener != null && animate) {
            listener.onChanged(value);
        }
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float density = getResources().getDisplayMetrics().density;
        setMeasuredDimension(Math.round(52 * density), Math.round(32 * density));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float radius = h / 2f;
        track.set(0, 0, w, h);
        paint.setColor(position >= 0.5f ? on : off);
        canvas.drawRoundRect(track, radius, radius, paint);
        float inset = 3 * getResources().getDisplayMetrics().density;
        float knobRadius = radius - inset;
        float cx = radius + position * (w - 2 * radius);
        paint.setColor(knob);
        canvas.drawCircle(cx, radius, knobRadius, paint);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Switch");
        info.setCheckable(true);
        info.setChecked(checked);
    }
}
