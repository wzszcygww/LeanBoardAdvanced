package com.lean.board;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.OverScroller;
import android.widget.ScrollView;

/**
 * 页面滚动容器：完全自己接管竖直拖动与惯性滑动。
 * <p>
 * 系统 ScrollView 在部分机型上会被可点击卡片抢先消费手势（滑不动），
 * 其自带 fling 又允许越界回弹（滑到底部继续甩会出现反弹）。
 * 这里在超过触摸阈值后取消子视图触摸并自行滚动，惯性用严格限界的 OverScroller
 * （overX/overY = 0），到顶到底直接停住，不会出现任何越界回弹。
 */
public class PageScrollView extends ScrollView {

    private final int slop;
    private final int minFling;
    private final OverScroller scroller;
    private float downX, downY, lastY;
    private boolean dragging;
    private VelocityTracker vt;

    public PageScrollView(Context c) {
        super(c);
        slop = Math.max(4, ViewConfiguration.get(c).getScaledTouchSlop());
        minFling = Math.max(50, ViewConfiguration.get(c).getScaledMinimumFlingVelocity());
        scroller = new OverScroller(c);
        setFillViewport(true);
        setClipToPadding(false);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(View.OVER_SCROLL_NEVER);
    }

    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
        // 忽略子视图的禁止拦截请求：卡片不会把页面滚动锁死
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        // 系统 ScrollView 不再自行拦截，全部由本类统一处理
        return false;
    }

    private int maxScroll() {
        if (getChildCount() == 0) return 0;
        View child = getChildAt(0);
        int content = child.getHeight() + getPaddingTop() + getPaddingBottom();
        return Math.max(0, content - getHeight());
    }

    private void scrollClamped(int dy) {
        int max = maxScroll();
        int cur = getScrollY();
        int next = cur + dy;
        if (next < 0) next = 0;
        if (next > max) next = max;
        if (next != cur) super.scrollTo(getScrollX(), next);
    }

    private void cancelChild(MotionEvent src) {
        try {
            MotionEvent cancel = MotionEvent.obtain(src);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        } catch (Throwable ignored) {
        }
    }

    private void recycleVt() {
        if (vt != null) {
            try {
                vt.recycle();
            } catch (Throwable ignored) {
            }
            vt = null;
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        final int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                lastY = downY;
                dragging = false;
                if (!scroller.isFinished()) scroller.abortAnimation();
                try {
                    if (vt != null) vt.recycle();
                    vt = VelocityTracker.obtain();
                    vt.addMovement(ev);
                } catch (Throwable ignored) {
                    vt = null;
                }
                super.dispatchTouchEvent(ev);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) {
                    float dy = ev.getY() - downY;
                    float dx = ev.getX() - downX;
                    if (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) {
                        dragging = true;
                        lastY = ev.getY();
                        cancelChild(ev);
                        if (vt != null) {
                            try {
                                vt.addMovement(ev);
                            } catch (Throwable ignored) {
                            }
                        }
                        return true;
                    }
                    if (vt != null) {
                        try {
                            vt.addMovement(ev);
                        } catch (Throwable ignored) {
                        }
                    }
                    super.dispatchTouchEvent(ev);
                    return true;
                }
                float y = ev.getY();
                int delta = Math.round(lastY - y);
                lastY = y;
                scrollClamped(delta);
                if (vt != null) {
                    try {
                        vt.addMovement(ev);
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (dragging) {
                    dragging = false;
                    if (action == MotionEvent.ACTION_UP && vt != null) {
                        try {
                            vt.computeCurrentVelocity(1000);
                            float vy = vt.getYVelocity();
                            if (Math.abs(vy) > minFling) {
                                int max = maxScroll();
                                int y = getScrollY();
                                int vel = Math.round(-vy);
                                // 已经贴边且继续朝边外甩：不启动惯性，不产生回弹
                                boolean pastTop = y <= 0 && vel < 0;
                                boolean pastBottom = y >= max && vel > 0;
                                if (!pastTop && !pastBottom) {
                                    scroller.fling(getScrollX(), y, 0, vel, 0, 0, 0, max, 0, 0);
                                    postInvalidateOnAnimation();
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    recycleVt();
                    return true;
                }
                recycleVt();
                super.dispatchTouchEvent(ev);
                return true;
            }
            default:
                super.dispatchTouchEvent(ev);
                return true;
        }
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            int max = maxScroll();
            int y = scroller.getCurrY();
            if (y <= 0) {
                y = 0;
                scroller.abortAnimation();
            } else if (y >= max) {
                y = max;
                scroller.abortAnimation();
            }
            if (getScrollY() != y) super.scrollTo(getScrollX(), y);
            if (!scroller.isFinished()) postInvalidateOnAnimation();
        }
    }
}