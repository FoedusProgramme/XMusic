package com.xapps.media.xmusic.ui.scroll;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.NestedScrollingChild3;
import androidx.core.view.NestedScrollingChildHelper;
import androidx.core.view.NestedScrollingParent3;
import androidx.core.view.NestedScrollingParentHelper;
import androidx.core.view.ViewCompat;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.google.android.material.appbar.AppBarLayout;

public class SpringOverScrollLayout extends RelativeLayout implements NestedScrollingParent3, NestedScrollingChild3, AppBarLayout.OnOffsetChangedListener {

    private static final float MAX_DRAG = 800f;
    private static final float FRICTION_BASE = 0.45f;
    private static final float FLING_MULTIPLIER = 600f;
    private static final float MAX_FLING_VELOCITY = 6000f;

    private final NestedScrollingParentHelper parentHelper;
    private final NestedScrollingChildHelper childHelper;
    private final int[] tempConsumed = new int[2];

    private SpringAnimation springAnim;
    private float verticalOffset = 0f;
    private View scrollTarget;

    private AppBarLayout observedAppBar;
    private int appBarOffset = 0;
    private int totalAppBarRange = 0;
    private boolean allowTopTouchOverScroll = true;

    public void setAllowTopTouchOverScroll(boolean allow) {
        this.allowTopTouchOverScroll = allow;
    }

    public SpringOverScrollLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        parentHelper = new NestedScrollingParentHelper(this);
        childHelper = new NestedScrollingChildHelper(this);
        childHelper.setNestedScrollingEnabled(true);
        initSprings();
    }

    private void initSprings() {
        springAnim = new SpringAnimation(this, new FloatPropertyCompat<SpringOverScrollLayout>("offset") {
            @Override
            public float getValue(SpringOverScrollLayout o) {
                return verticalOffset;
            }

            @Override
            public void setValue(SpringOverScrollLayout o, float v) {
                verticalOffset = v;
                if (scrollTarget != null) {
                    scrollTarget.setTranslationY(verticalOffset);
                }
            }
        }, 0f);

        springAnim.setMinimumVisibleChange(0.5f);
        springAnim.setSpring(new SpringForce(0f)
                .setStiffness(340f)
                .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY));
    }

    @Override
    public void onOffsetChanged(AppBarLayout appBarLayout, int offset) {
        this.appBarOffset = offset;
        this.totalAppBarRange = appBarLayout.getTotalScrollRange();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getParent() instanceof View) {
            AppBarLayout appBar = ((View) getParent()).findViewById(com.xapps.media.xmusic.R.id.appbar);
            if (appBar != null) {
                observedAppBar = appBar;
                observedAppBar.addOnOffsetChangedListener(this);
                totalAppBarRange = observedAppBar.getTotalScrollRange();
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (observedAppBar != null) {
            observedAppBar.removeOnOffsetChangedListener(this);
            observedAppBar = null;
        }
        if (springAnim != null && springAnim.isRunning()) {
            springAnim.cancel();
        }
    }

    public float getVerticalOffset() {
        return verticalOffset;
    }

    public boolean isTargetAtTop() {
        boolean appBarAtTop = observedAppBar == null || appBarOffset >= 0;
        boolean childAtTop = scrollTarget == null || !scrollTarget.canScrollVertically(-1);
        return appBarAtTop && childAtTop;
    }

    public void startExternalOverScroll() {
        if (springAnim.isRunning()) {
            springAnim.cancel();
        }
    }

    public int applyExternalDrag(int dy) {
        if (dy == 0) return 0;
        if (verticalOffset > 0f && dy > 0) {
            if (springAnim.isRunning()) springAnim.cancel();
            float oldOffset = verticalOffset;
            verticalOffset = Math.max(0f, verticalOffset - dy);
            if (scrollTarget != null) {
                scrollTarget.setTranslationY(verticalOffset);
            }
            return Math.round(oldOffset - verticalOffset);
        }
        if (dy < 0 && isTargetAtTop()) {
            applyOverScroll(-dy);
            return dy;
        }
        return 0;
    }

    public void releaseExternalOverScroll(float velocityY) {
        if (verticalOffset == 0f) return;
        if (Math.abs(velocityY) > 1f) {
            triggerFlingSpring(velocityY);
        } else {
            if (springAnim.isRunning()) springAnim.cancel();
            springAnim.setStartVelocity(0f);
            springAnim.setStartValue(verticalOffset);
            springAnim.animateToFinalPosition(0f);
        }
    }

    private void applyOverScroll(float delta) {
        if (springAnim.isRunning()) springAnim.cancel();

        float ratio = Math.min(1f, Math.abs(verticalOffset / MAX_DRAG));
        float friction = FRICTION_BASE * (1.0f - ratio);

        verticalOffset += (delta * friction);

        if (scrollTarget != null) {
            scrollTarget.setTranslationY(verticalOffset);
        }
    }

    private void triggerFlingSpring(float rawVelocity) {
        float velocity = Math.max(-MAX_FLING_VELOCITY, Math.min(MAX_FLING_VELOCITY, rawVelocity));
        if (springAnim.isRunning()) springAnim.cancel();
        springAnim.setStartVelocity(velocity);
        springAnim.setStartValue(verticalOffset);
        springAnim.animateToFinalPosition(0f);
    }

    @Override
    public void onNestedPreScroll(@NonNull View target, int dx, int dy, @NonNull int[] consumed, int type) {
        if (scrollTarget == null || scrollTarget != target) {
            scrollTarget = target;
            scrollTarget.setOverScrollMode(OVER_SCROLL_NEVER);
        }
        if (verticalOffset != 0) {
            if ((verticalOffset > 0 && dy > 0) || (verticalOffset < 0 && dy < 0)) {
                if (springAnim.isRunning()) springAnim.cancel();
                float oldOffset = verticalOffset;
                if (verticalOffset > 0) {
                    verticalOffset = Math.max(0, verticalOffset - dy);
                } else {
                    verticalOffset = Math.min(0, verticalOffset - dy);
                }
                consumed[1] = (int) (oldOffset - verticalOffset);
                if (scrollTarget != null) scrollTarget.setTranslationY(verticalOffset);
            } else if ((verticalOffset > 0 && dy < 0) || (verticalOffset < 0 && dy > 0)) {
                if (type == ViewCompat.TYPE_TOUCH) {
                    applyOverScroll(-dy);
                } else {
                    ViewCompat.stopNestedScroll(target, ViewCompat.TYPE_NON_TOUCH);
                    triggerFlingSpring(-dy * FLING_MULTIPLIER);
                }
                consumed[1] = dy;
            }
        }

        if (dy != consumed[1]) {
            tempConsumed[0] = 0;
            tempConsumed[1] = 0;
            childHelper.dispatchNestedPreScroll(dx, dy - consumed[1], tempConsumed, null, type);
            consumed[1] += tempConsumed[1];
        }
    }

    @Override
    public void onNestedScroll(@NonNull View target, int dxC, int dyC, int dxU, int dyU, int type, @NonNull int[] consumed) {
        if (scrollTarget == null || scrollTarget != target) {
            scrollTarget = target;
            scrollTarget.setOverScrollMode(OVER_SCROLL_NEVER);
        }
        tempConsumed[0] = 0;
        tempConsumed[1] = 0;
        childHelper.dispatchNestedScroll(dxC, dyC, dxU, dyU, null, type, tempConsumed);
        consumed[1] += tempConsumed[1];

        int rem = dyU - tempConsumed[1];

        if (rem != 0) {
            int range = observedAppBar != null ? observedAppBar.getTotalScrollRange() : totalAppBarRange;
            boolean isAtTop = (observedAppBar == null || appBarOffset >= 0) && !target.canScrollVertically(-1);
            boolean isAtBottom = Math.abs(appBarOffset) >= range && !target.canScrollVertically(1);

            if ((rem < 0 && isAtTop && (allowTopTouchOverScroll || type != ViewCompat.TYPE_TOUCH))
                    || (rem > 0 && isAtBottom)) {
                if (type == ViewCompat.TYPE_TOUCH) {
                    applyOverScroll(-rem);
                } else {
                    ViewCompat.stopNestedScroll(target, ViewCompat.TYPE_NON_TOUCH);
                    triggerFlingSpring(-rem * FLING_MULTIPLIER);
                }
                consumed[1] += rem;
            }
        }
    }

    @Override
    public boolean onStartNestedScroll(@NonNull View child, @NonNull View target, int axes, int type) {
        if (type == ViewCompat.TYPE_TOUCH && springAnim.isRunning()) {
            springAnim.cancel();
        }
        return (axes & ViewCompat.SCROLL_AXIS_VERTICAL) != 0;
    }

    @Override
    public void onNestedScrollAccepted(@NonNull View child, @NonNull View target, int axes, int type) {
        parentHelper.onNestedScrollAccepted(child, target, axes, type);
        startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, type);
    }

    @Override
    public void onStopNestedScroll(@NonNull View target, int type) {
        parentHelper.onStopNestedScroll(target, type);
        stopNestedScroll(type);
        if (verticalOffset != 0 && !springAnim.isRunning()) {
            springAnim.setStartVelocity(0);
            springAnim.setStartValue(verticalOffset);
            springAnim.animateToFinalPosition(0f);
        }
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        if (getChildCount() > 0) {
            scrollTarget = getChildAt(0);
            scrollTarget.setOverScrollMode(OVER_SCROLL_NEVER);
        }
    }

    @Override
    public boolean canScrollVertically(int direction) {
        return scrollTarget != null && scrollTarget.canScrollVertically(direction);
    }

    @Override
    public boolean onNestedPreFling(@NonNull View target, float velocityX, float velocityY) {
        if (verticalOffset != 0f) {
            return true;
        }
        return dispatchNestedPreFling(velocityX, velocityY);
    }

    @Override
    public boolean onNestedFling(@NonNull View target, float velocityX, float velocityY, boolean consumed) {
        if (verticalOffset != 0f) {
            return true;
        }
        return dispatchNestedFling(velocityX, velocityY, consumed);
    }

    @Override
    public void onNestedScroll(@NonNull View target, int dxC, int dyC, int dxU, int dyU, int type) {
        tempConsumed[0] = 0;
        tempConsumed[1] = 0;
        onNestedScroll(target, dxC, dyC, dxU, dyU, type, tempConsumed);
    }
    @Override public void setNestedScrollingEnabled(boolean e) { childHelper.setNestedScrollingEnabled(e); }
    @Override public boolean isNestedScrollingEnabled() { return childHelper.isNestedScrollingEnabled(); }
    @Override public boolean startNestedScroll(int a, int t) { return childHelper.startNestedScroll(a, t); }
    @Override public void stopNestedScroll(int t) { childHelper.stopNestedScroll(t); }
    @Override public boolean hasNestedScrollingParent(int t) { return childHelper.hasNestedScrollingParent(t); }
    @Override public boolean dispatchNestedScroll(int dxC, int dyC, int dxU, int dyU, int[] o, int t) { return childHelper.dispatchNestedScroll(dxC, dyC, dxU, dyU, o, t); }
    @Override public void dispatchNestedScroll(int dxC, int dyC, int dxU, int dyU, int[] o, int t, int[] c) { childHelper.dispatchNestedScroll(dxC, dyC, dxU, dyU, o, t, c); }
    @Override public boolean dispatchNestedPreScroll(int dx, int dy, int[] c, int[] o, int t) { return childHelper.dispatchNestedPreScroll(dx, dy, c, o, t); }
    @Override public boolean dispatchNestedFling(float velocityX, float velocityY, boolean consumed) { return childHelper.dispatchNestedFling(velocityX, velocityY, consumed); }
    @Override public boolean dispatchNestedPreFling(float velocityX, float velocityY) { return childHelper.dispatchNestedPreFling(velocityX, velocityY); }
}