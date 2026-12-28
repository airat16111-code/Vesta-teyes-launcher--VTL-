package ru.airat.vestahome;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Экран, по которому можно нажимать не целясь. Касание мимо кнопки достаётся ближайшей,
 * а дрожание пальца на ходу не превращает нажатие в прокрутку.
 */
final class TapLayout extends FrameLayout {
    /** Насколько далеко от кнопки можно попасть и насколько может съехать палец. */
    int reach, wobble;
    private float downX, downY, dx, dy;
    private boolean still;

    TapLayout(Context c) { super(c); }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getPointerCount() > 1) still = false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            still = true;
            aim();
        } else if (still && Math.hypot(e.getX() - downX, e.getY() - downY) > wobble) {
            still = false;
        }
        MotionEvent m = MotionEvent.obtain(e);
        if (still) m.setLocation(downX + dx, downY + dy); else m.offsetLocation(dx, dy);
        boolean r = super.dispatchTouchEvent(m);
        m.recycle();
        return r;
    }

    private void aim() {
        dx = dy = 0;
        int x = (int) downX, y = (int) downY;
        // Открытый поверх список закрывает собой главный экран.
        View top = getChildAt(getChildCount() - 1);
        Rect best = new Rect();
        double d = nearest(top, x, y, reach + 1, best);
        if (d == 0 || d > reach) return;
        dx = Math.max(best.left, Math.min(best.right - 1, x)) - downX;
        dy = Math.max(best.top, Math.min(best.bottom - 1, y)) - downY;
    }

    private double nearest(View v, int x, int y, double limit, Rect best) {
        if (v == null || v.getVisibility() != VISIBLE) return limit;
        // Подложка под списком глотает касания, но кнопкой не считается.
        if (v.isClickable() && v.getParent() != this) {
            Rect r = new Rect(0, 0, v.getWidth(), v.getHeight());
            offsetDescendantRectToMyCoords(v, r);
            double d = Math.hypot(Math.max(0, Math.max(r.left - x, x - r.right + 1)), Math.max(0, Math.max(r.top - y, y - r.bottom + 1)));
            if (d < limit) {
                limit = d;
                best.set(r);
            }
        }
        if (v instanceof ViewGroup && !(v instanceof android.widget.AdapterView))
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) limit = nearest(((ViewGroup) v).getChildAt(i), x, y, limit, best);
        return limit;
    }
}
