package com.xapps.media.xmusic.ui.scroll;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.google.android.material.appbar.AppBarLayout;

public class SpringOffloadAppBarBehavior extends AppBarLayout.Behavior {

    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downY;
    private float lastY;
    private int touchSlop = -1;
    private boolean trackingOnChild = false;
    private boolean isOffloading = false;
    private boolean superReceivedDown = false;
    private VelocityTracker velocityTracker;
    private SpringOverScrollLayout cachedOverScrollLayout;

    public SpringOffloadAppBarBehavior() {
        super();
    }

    public SpringOffloadAppBarBehavior(Context context, AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    private int resolveTouchSlop(Context context) {
        if (touchSlop < 0) {
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }
        return touchSlop;
    }

    @Nullable
    private SpringOverScrollLayout findOverScrollLayout(@NonNull CoordinatorLayout parent) {
        if (cachedOverScrollLayout != null && cachedOverScrollLayout.getParent() == parent) {
            return cachedOverScrollLayout;
        }
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof SpringOverScrollLayout) {
                cachedOverScrollLayout = (SpringOverScrollLayout) child;
                return cachedOverScrollLayout;
            }
        }
        return null;
    }

    private void ensureVelocityTracker() {
        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain();
        }
    }

    private void recycleVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void dispatchSyntheticToSuper(
            @NonNull CoordinatorLayout parent,
            @NonNull AppBarLayout child,
            @NonNull MotionEvent source,
            int action) {
        MotionEvent synthetic = MotionEvent.obtain(source);
        synthetic.setAction(action);
        super.onTouchEvent(parent, child, synthetic);
        synthetic.recycle();
    }

    @Override
    public boolean onInterceptTouchEvent(
            @NonNull CoordinatorLayout parent,
            @NonNull AppBarLayout child,
            @NonNull MotionEvent ev) {
        SpringOverScrollLayout overScroll = findOverScrollLayout(parent);
        if (overScroll == null) {
            return super.onInterceptTouchEvent(parent, child, ev);
        }

        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN -> {
                isOffloading = false;
                activePointerId = ev.getPointerId(0);
                downY = ev.getY();
                lastY = downY;
                trackingOnChild = parent.isPointInChildBounds(child, (int) ev.getX(), (int) ev.getY());
                if (trackingOnChild && overScroll.getVerticalOffset() != 0f) {
                    overScroll.startExternalOverScroll();
                }
                recycleVelocityTracker();
                ensureVelocityTracker();
                velocityTracker.addMovement(ev);
                superReceivedDown = false;
                boolean intercepted = super.onInterceptTouchEvent(parent, child, ev);
                if (intercepted) {
                    superReceivedDown = true;
                }
                return intercepted;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!trackingOnChild) {
                    return super.onInterceptTouchEvent(parent, child, ev);
                }
                ensureVelocityTracker();
                velocityTracker.addMovement(ev);
                int idx = ev.findPointerIndex(activePointerId);
                if (idx == -1) {
                    return super.onInterceptTouchEvent(parent, child, ev);
                }
                float y = ev.getY(idx);
                float dyFromDown = y - downY;
                lastY = y;

                boolean superIntercepted = super.onInterceptTouchEvent(parent, child, ev);
                if (superIntercepted) {
                    superReceivedDown = true;
                    return true;
                }

                int slop = resolveTouchSlop(parent.getContext());
                if (dyFromDown > slop && getTopAndBottomOffset() >= 0 && overScroll.isTargetAtTop()) {
                    isOffloading = true;
                    overScroll.startExternalOverScroll();
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                trackingOnChild = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleVelocityTracker();
            }
        }
        return super.onInterceptTouchEvent(parent, child, ev);
    }

    @Override
    public boolean onTouchEvent(
            @NonNull CoordinatorLayout parent,
            @NonNull AppBarLayout child,
            @NonNull MotionEvent ev) {
        SpringOverScrollLayout overScroll = findOverScrollLayout(parent);
        if (overScroll == null) {
            return super.onTouchEvent(parent, child, ev);
        }

        ensureVelocityTracker();
        velocityTracker.addMovement(ev);

        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN -> {
                isOffloading = false;
                activePointerId = ev.getPointerId(0);
                lastY = ev.getY();
                superReceivedDown = true;
                return super.onTouchEvent(parent, child, ev);
            }
            case MotionEvent.ACTION_POINTER_DOWN -> {
                int index = ev.getActionIndex();
                activePointerId = ev.getPointerId(index);
                lastY = ev.getY(index);
                return !isOffloading && super.onTouchEvent(parent, child, ev);
            }
            case MotionEvent.ACTION_POINTER_UP -> {
                int index = ev.getActionIndex();
                if (ev.getPointerId(index) == activePointerId) {
                    int newIndex = index == 0 ? 1 : 0;
                    if (newIndex < ev.getPointerCount()) {
                        activePointerId = ev.getPointerId(newIndex);
                        lastY = ev.getY(newIndex);
                    }
                }
                return !isOffloading && super.onTouchEvent(parent, child, ev);
            }
            case MotionEvent.ACTION_MOVE -> {
                int idx = ev.findPointerIndex(activePointerId);
                if (idx == -1) {
                    if (ev.getPointerCount() == 0) return true;
                    idx = 0;
                    activePointerId = ev.getPointerId(0);
                    lastY = ev.getY(0);
                }
                float y = ev.getY(idx);
                int dy = Math.round(lastY - y);
                lastY = y;

                if (isOffloading) {
                    int consumed = overScroll.applyExternalDrag(dy);
                    int unconsumed = dy - consumed;
                    if (unconsumed > 0 && overScroll.getVerticalOffset() <= 0f) {
                        isOffloading = false;
                        dispatchSyntheticToSuper(parent, child, ev, MotionEvent.ACTION_DOWN);
                        superReceivedDown = true;
                        return super.onTouchEvent(parent, child, ev);
                    }
                    return true;
                }

                if (getTopAndBottomOffset() >= 0 && overScroll.isTargetAtTop() && (dy < 0 || overScroll.getVerticalOffset() > 0f)) {
                    isOffloading = true;
                    if (superReceivedDown) {
                        dispatchSyntheticToSuper(parent, child, ev, MotionEvent.ACTION_CANCEL);
                        superReceivedDown = false;
                    }
                    overScroll.startExternalOverScroll();
                    overScroll.applyExternalDrag(dy);
                    return true;
                }

                if (!superReceivedDown) {
                    dispatchSyntheticToSuper(parent, child, ev, MotionEvent.ACTION_DOWN);
                    superReceivedDown = true;
                }

                int prevOffset = getTopAndBottomOffset();
                boolean handled = super.onTouchEvent(parent, child, ev);
                int appBarDelta = getTopAndBottomOffset() - prevOffset;

                if (dy < 0 && getTopAndBottomOffset() >= 0 && overScroll.isTargetAtTop()) {
                    int leftoverDy = dy + appBarDelta;
                    if (leftoverDy < 0) {
                        isOffloading = true;
                        dispatchSyntheticToSuper(parent, child, ev, MotionEvent.ACTION_CANCEL);
                        superReceivedDown = false;
                        overScroll.startExternalOverScroll();
                        overScroll.applyExternalDrag(leftoverDy);
                    }
                }
                return handled;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                trackingOnChild = false;
                if (isOffloading) {
                    float velocityY = 0f;
                    if (action == MotionEvent.ACTION_UP && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                        velocityTracker.computeCurrentVelocity(1000);
                        velocityY = Math.max(0f, velocityTracker.getYVelocity(activePointerId));
                    }
                    overScroll.releaseExternalOverScroll(velocityY);
                    isOffloading = false;
                    superReceivedDown = false;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    recycleVelocityTracker();
                    return true;
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleVelocityTracker();
                boolean handled = superReceivedDown && super.onTouchEvent(parent, child, ev);
                superReceivedDown = false;
                return handled;
            }
        }
        return super.onTouchEvent(parent, child, ev);
    }
}
