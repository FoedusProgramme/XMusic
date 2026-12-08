package com.xapps.media.xmusic.helper;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.activity.BackEventCompat;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.xapps.media.xmusic.utils.XUtils;

public class DetailsMorphController {

    private static final float DEFAULT_DIM_MAX_ALPHA = 0.62f;
    private static final long OPEN_DURATION_MS = 360L;
    private static final long CLOSE_DURATION_MS = 300L;
    private static final long FALLBACK_CLOSE_DURATION_MS = 220L;
    private static final long BACK_CANCEL_DURATION_MS = 150L;

    private final FrameLayout detailsHost;
    private final View detailsDimScrim;
    private final FrameLayout detailsMorphBounds;
    private final View detailsCard;
    private final Interpolator emphasizedInterpolator;
    private final float baseCardRadiusPx;
    private final float maxBackShiftPx;
    private final float backMaxRadiusPx;

    @Nullable
    private View clipBoundaryView;
    @Nullable
    private ValueAnimator activeAnimator;
    @Nullable
    private ValueAnimator backCancelAnimator;
    @Nullable
    private View activeSourceView;
    @Nullable
    private ImageView ghostView;
    @Nullable
    private Bitmap ghostBitmap;
    @Nullable
    private ViewTreeObserver.OnPreDrawListener pendingOpenPreDrawListener;

    private boolean isOpen = false;
    private boolean isAnimatingOpen = false;
    private boolean isAnimatingClose = false;
    private float currentCornerRadiusPx = 0f;
    private float currentOutlineClipHeight = -1f;
    private float activeOpenCardCornerRadiusPx = 0f;
    private float ghostCornerRadiusPx = 0f;
    private float ghostOutlineClipHeight = -1f;
    private float morphClipTopPx = 0f;
    private float morphClipCornerRadiusPx = 0f;

    public DetailsMorphController(
            @NonNull FrameLayout detailsHost,
            @NonNull View detailsDimScrim,
            @NonNull FrameLayout detailsMorphBounds,
            @NonNull View detailsCard) {
        this.detailsHost = detailsHost;
        this.detailsDimScrim = detailsDimScrim;
        this.detailsMorphBounds = detailsMorphBounds;
        this.detailsCard = detailsCard;

        Context context = detailsHost.getContext();
        this.emphasizedInterpolator = resolveInterpolator(context);
        this.baseCardRadiusPx = XUtils.convertToPx(context, 24f);
        this.maxBackShiftPx = XUtils.convertToPx(context, 12f);
        this.backMaxRadiusPx = XUtils.convertToPx(context, 28f);
    }

    public void setClipBoundaryView(@Nullable View clipBoundaryView) {
        this.clipBoundaryView = clipBoundaryView;
    }

    private static Interpolator resolveInterpolator(@NonNull Context context) {
        TypedValue tv = new TypedValue();
        if (context.getTheme().resolveAttribute(
                com.google.android.material.R.attr.motionEasingEmphasizedInterpolator,
                tv,
                true) && tv.resourceId != 0) {
            return AnimationUtils.loadInterpolator(context, tv.resourceId);
        }
        return new PathInterpolator(0.2f, 0f, 0f, 1f);
    }

    public boolean isOpen() {
        return isOpen;
    }

    public boolean isClosing() {
        return isAnimatingClose;
    }

    @Nullable
    public View getExpandedSourceView() {
        return activeSourceView;
    }

    public void open(
            @NonNull View sourceView,
            float sourceCornerRadiusDp,
            @NonNull Runnable prepareContentAction,
            @Nullable Runnable onOpenEnd) {
        if (isAnimatingClose || isOpen || activeSourceView != null) {
            return;
        }
        cancelAnimators();
        clearPendingPreDraw();
        removeAndRecycleGhost();

        this.activeSourceView = sourceView;
        this.isAnimatingOpen = true;
        this.isOpen = true;
        this.activeOpenCardCornerRadiusPx = XUtils.convertToPx(detailsHost.getContext(), sourceCornerRadiusDp);

        Bitmap snapshot = captureBitmapSafely(sourceView);

        detailsCard.setClickable(true);
        detailsCard.setFocusable(true);
        detailsCard.setAlpha(1f);
        detailsHost.setVisibility(View.VISIBLE);
        detailsCard.setVisibility(View.INVISIBLE);

        prepareContentAction.run();

        if (detailsHost.getWidth() > 0 && detailsHost.getHeight() > 0
                && detailsCard.getWidth() > 0 && detailsCard.getHeight() > 0) {
            beginOpenMorph(sourceView, snapshot, onOpenEnd);
            return;
        }

        final ViewTreeObserver vto = detailsHost.getViewTreeObserver();
        pendingOpenPreDrawListener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (pendingOpenPreDrawListener != this) {
                    return true;
                }
                pendingOpenPreDrawListener = null;
                if (vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
                if (detailsHost.getWidth() <= 0 || detailsHost.getHeight() <= 0
                        || detailsCard.getWidth() <= 0 || detailsCard.getHeight() <= 0) {
                    if (snapshot != null && !snapshot.isRecycled()) {
                        snapshot.recycle();
                    }
                    isAnimatingOpen = false;
                    detailsCard.setVisibility(View.VISIBLE);
                    detailsDimScrim.setAlpha(DEFAULT_DIM_MAX_ALPHA);
                    detailsDimScrim.setVisibility(View.VISIBLE);
                    sourceView.setVisibility(View.INVISIBLE);
                    if (onOpenEnd != null) {
                        onOpenEnd.run();
                    }
                    return true;
                }
                beginOpenMorph(sourceView, snapshot, onOpenEnd);
                return false;
            }
        };
        if (vto.isAlive()) {
            vto.addOnPreDrawListener(pendingOpenPreDrawListener);
        }
        detailsHost.requestLayout();
    }

    private void beginOpenMorph(
            @NonNull View sourceView,
            @Nullable Bitmap snapshot,
            @Nullable Runnable onOpenEnd) {
        final float fullWidth = detailsHost.getWidth();
        final float fullHeight = detailsHost.getHeight();
        final RectF startRect = computeRectInHost(sourceView);
        final RectF endRect = new RectF(0f, 0f, fullWidth, fullHeight);
        final float startRadius = activeOpenCardCornerRadiusPx;
        final float endRadius = 0f;

        final float startWidth = Math.max(1f, startRect.width());
        final float startHeight = Math.max(1f, startRect.height());

        final float rootClipTop = resolveClipTopInHost();
        final boolean clipOnOpen = rootClipTop > 0f && startRect.top < rootClipTop;
        if (clipOnOpen) {
            morphClipTopPx = rootClipTop;
            morphClipCornerRadiusPx = baseCardRadiusPx;
            configureMorphBoundsClip(true);
        } else {
            configureMorphBoundsClip(false);
        }

        attachDynamicCardOutlineProvider();
        detailsCard.setPivotX(0f);
        detailsCard.setPivotY(0f);
        applyCardFrame(startRect, startRadius, fullWidth, fullHeight);
        detailsCard.setVisibility(View.VISIBLE);

        if (snapshot != null && !snapshot.isRecycled()) {
            attachGhost(snapshot, startWidth, startHeight);
            applyGhostFrame(startRect, startRadius, startWidth, startHeight, 1f);
        }

        sourceView.setVisibility(View.INVISIBLE);
        detailsDimScrim.setAlpha(0f);
        detailsDimScrim.setVisibility(View.VISIBLE);

        final RectF curRect = new RectF();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        activeAnimator = animator;
        animator.setDuration(OPEN_DURATION_MS);
        animator.setInterpolator(emphasizedInterpolator);
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            interpolateRect(startRect, endRect, t, curRect);
            float curRadius = lerp(startRadius, endRadius, t);

            applyCardFrame(curRect, curRadius, fullWidth, fullHeight);
            detailsDimScrim.setAlpha(DEFAULT_DIM_MAX_ALPHA * t);

            if (clipOnOpen) {
                float clipFraction = Math.min(1f, t / 0.70f);
                applyMorphBoundsClip(
                        lerp(rootClipTop, 0f, clipFraction),
                        lerp(baseCardRadiusPx, 0f, clipFraction)
                );
            }

            if (ghostView != null) {
                if (t >= 0.35f) {
                    removeAndRecycleGhost();
                } else {
                    float fadeProgress = Math.max(0f, Math.min(1f, (t - 0.05f) / 0.30f));
                    applyGhostFrame(curRect, curRadius, startWidth, startHeight, 1f - fadeProgress);
                }
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean settled = false;

            @Override
            public void onAnimationEnd(Animator animation) {
                finish();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                finish();
            }

            private void finish() {
                if (settled) return;
                settled = true;
                if (activeAnimator == animator) {
                    activeAnimator = null;
                }
                isAnimatingOpen = false;
                removeAndRecycleGhost();
                if (isOpen && !isAnimatingClose) {
                    restoreCardToRestingOpen();
                    detailsDimScrim.setAlpha(DEFAULT_DIM_MAX_ALPHA);
                    if (onOpenEnd != null) {
                        onOpenEnd.run();
                    }
                }
            }
        });
        animator.start();
    }

    public void onBackStarted() {
        if (!isOpen || isAnimatingOpen || isAnimatingClose) return;
        cancelBackCancelAnimator();
        currentCornerRadiusPx = 0f;
        currentOutlineClipHeight = detailsCard.getHeight();
        detailsCard.setPivotX(detailsCard.getWidth() * 0.5f);
        detailsCard.setPivotY(detailsCard.getHeight() * 0.5f);
        attachDynamicCardOutlineProvider();
        detailsCard.invalidateOutline();
    }

    public void onBackProgressed(float progress, int swipeEdge) {
        if (!isOpen || isAnimatingOpen || isAnimatingClose) return;
        float clamped = Math.max(0f, Math.min(1f, progress));
        float scale = 1f - (clamped * 0.15f);
        currentCornerRadiusPx = clamped * backMaxRadiusPx;
        currentOutlineClipHeight = detailsCard.getHeight();

        float shiftX = swipeEdge == BackEventCompat.EDGE_LEFT
                ? clamped * maxBackShiftPx
                : -clamped * maxBackShiftPx;

        detailsCard.setScaleX(scale);
        detailsCard.setScaleY(scale);
        detailsCard.setTranslationX(shiftX);
        detailsCard.invalidateOutline();
        detailsDimScrim.setAlpha(DEFAULT_DIM_MAX_ALPHA * (1f - clamped * 0.45f));
    }

    public void onBackCancelled() {
        if (!isOpen || isAnimatingOpen || isAnimatingClose) return;
        cancelBackCancelAnimator();

        final float startScale = detailsCard.getScaleX();
        final float startShiftX = detailsCard.getTranslationX();
        final float startShiftY = detailsCard.getTranslationY();
        final float startRadius = currentCornerRadiusPx;
        final float startScrimAlpha = detailsDimScrim.getAlpha();

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        backCancelAnimator = animator;
        animator.setDuration(BACK_CANCEL_DURATION_MS);
        animator.setInterpolator(emphasizedInterpolator);
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            detailsCard.setScaleX(lerp(startScale, 1f, t));
            detailsCard.setScaleY(lerp(startScale, 1f, t));
            detailsCard.setTranslationX(lerp(startShiftX, 0f, t));
            detailsCard.setTranslationY(lerp(startShiftY, 0f, t));
            currentCornerRadiusPx = lerp(startRadius, 0f, t);
            currentOutlineClipHeight = detailsCard.getHeight();
            detailsCard.invalidateOutline();
            detailsDimScrim.setAlpha(lerp(startScrimAlpha, DEFAULT_DIM_MAX_ALPHA, t));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean settled = false;

            @Override
            public void onAnimationEnd(Animator animation) {
                finish();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                finish();
            }

            private void finish() {
                if (settled) return;
                settled = true;
                if (backCancelAnimator == animator) {
                    backCancelAnimator = null;
                }
                if (isOpen && !isAnimatingClose) {
                    restoreCardToRestingOpen();
                    detailsDimScrim.setAlpha(DEFAULT_DIM_MAX_ALPHA);
                }
            }
        });
        animator.start();
    }

    public void close(@Nullable Runnable onCloseEnd) {
        if (isAnimatingClose || !isOpen) return;
        isAnimatingClose = true;
        isOpen = false;
        isAnimatingOpen = false;

        clearPendingPreDraw();
        cancelAnimators();
        removeAndRecycleGhost();

        final View targetView = activeSourceView;
        final float fullWidth = detailsCard.getWidth();
        final float fullHeight = detailsCard.getHeight();
        final RectF startRect = getVisualBoundsInHost(detailsCard);
        final float startRadius = currentCornerRadiusPx;
        final float startScrimAlpha = detailsDimScrim.getAlpha();

        if (fullWidth <= 0f || fullHeight <= 0f || startRect.width() <= 0f
                || targetView == null || !targetView.isAttachedToWindow()
                || targetView.getWidth() <= 0 || targetView.getHeight() <= 0) {
            runFallbackClose(targetView, startRect, startRadius, startScrimAlpha, fullWidth, fullHeight, onCloseEnd);
            return;
        }

        final RectF endRect = computeRectInHost(targetView);
        final float endRadius = activeOpenCardCornerRadiusPx > 0f ? activeOpenCardCornerRadiusPx : baseCardRadiusPx;
        final float endWidth = Math.max(1f, endRect.width());
        final float endHeight = Math.max(1f, endRect.height());
        final Bitmap snapshot = captureBitmapSafely(targetView);

        final float rootClipTop = resolveClipTopInHost();
        final boolean clipOnClose = rootClipTop > 0f && endRect.top < rootClipTop;
        configureMorphBoundsClip(false);

        attachDynamicCardOutlineProvider();
        detailsCard.setPivotX(0f);
        detailsCard.setPivotY(0f);
        applyCardFrame(startRect, startRadius, fullWidth, fullHeight);

        if (snapshot != null && !snapshot.isRecycled()) {
            attachGhost(snapshot, endWidth, endHeight);
            if (ghostView != null) {
                ghostView.setVisibility(View.INVISIBLE);
            }
        }

        final View contentView = getCardContentView();
        final RectF curRect = new RectF();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        activeAnimator = animator;
        animator.setDuration(CLOSE_DURATION_MS);
        animator.setInterpolator(emphasizedInterpolator);
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            interpolateRect(startRect, endRect, t, curRect);
            float curRadius = lerp(startRadius, endRadius, t);

            applyCardFrame(curRect, curRadius, fullWidth, fullHeight);
            detailsDimScrim.setAlpha(startScrimAlpha * (1f - t));

            if (clipOnClose) {
                float clipFraction = t <= 0.15f ? 0f : Math.min(1f, (t - 0.15f) / 0.70f);
                applyMorphBoundsClip(
                        lerp(0f, rootClipTop, clipFraction),
                        lerp(0f, baseCardRadiusPx, clipFraction)
                );
            }

            if (contentView != null) {
                float contentAlpha = t <= 0.12f ? 1f : Math.max(0f, 1f - (t - 0.12f) / 0.33f);
                contentView.setAlpha(contentAlpha);
            }

            if (ghostView != null) {
                if (t <= 0.35f) {
                    if (ghostView.getVisibility() != View.INVISIBLE) {
                        ghostView.setVisibility(View.INVISIBLE);
                    }
                } else {
                    if (ghostView.getVisibility() != View.VISIBLE) {
                        ghostView.setVisibility(View.VISIBLE);
                    }
                    float fadeIn = Math.min(1f, (t - 0.35f) / 0.33f);
                    applyGhostFrame(curRect, curRadius, endWidth, endHeight, fadeIn);
                }
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean settled = false;

            @Override
            public void onAnimationEnd(Animator animation) {
                finish();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                finish();
            }

            private void finish() {
                if (settled) return;
                settled = true;
                if (activeAnimator == animator) {
                    activeAnimator = null;
                }
                if (isAnimatingClose) {
                    finishCloseCleanup(targetView, onCloseEnd);
                }
            }
        });
        animator.start();
    }

    private void runFallbackClose(
            @Nullable View targetView,
            @NonNull RectF startRect,
            float startRadius,
            float startScrimAlpha,
            float fullWidth,
            float fullHeight,
            @Nullable Runnable onCloseEnd) {
        if (fullWidth <= 0f || fullHeight <= 0f) {
            finishCloseCleanup(targetView, onCloseEnd);
            return;
        }

        attachDynamicCardOutlineProvider();
        detailsCard.setPivotX(0f);
        detailsCard.setPivotY(0f);
        applyCardFrame(startRect, startRadius, fullWidth, fullHeight);

        final RectF endRect = new RectF(
                startRect.centerX() - startRect.width() * 0.42f,
                startRect.centerY() - startRect.height() * 0.42f,
                startRect.centerX() + startRect.width() * 0.42f,
                startRect.centerY() + startRect.height() * 0.42f
        );
        final RectF curRect = new RectF();

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        activeAnimator = animator;
        animator.setDuration(FALLBACK_CLOSE_DURATION_MS);
        animator.setInterpolator(emphasizedInterpolator);
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            interpolateRect(startRect, endRect, t, curRect);
            applyCardFrame(curRect, startRadius, fullWidth, fullHeight);
            detailsCard.setAlpha(1f - t);
            detailsDimScrim.setAlpha(startScrimAlpha * (1f - t));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean settled = false;

            @Override
            public void onAnimationEnd(Animator animation) {
                finish();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                finish();
            }

            private void finish() {
                if (settled) return;
                settled = true;
                if (activeAnimator == animator) {
                    activeAnimator = null;
                }
                if (isAnimatingClose) {
                    finishCloseCleanup(targetView, onCloseEnd);
                }
            }
        });
        animator.start();
    }

    public void dismissImmediately(@Nullable Runnable onCloseEnd) {
        clearPendingPreDraw();
        isAnimatingOpen = false;
        isAnimatingClose = false;
        isOpen = false;
        cancelAnimators();
        View targetView = activeSourceView;
        finishCloseCleanup(targetView, onCloseEnd);
    }

    private void finishCloseCleanup(@Nullable View targetView, @Nullable Runnable onCloseEnd) {
        removeAndRecycleGhost();
        detailsDimScrim.animate().cancel();
        detailsDimScrim.setAlpha(0f);
        detailsDimScrim.setVisibility(View.GONE);
        resetCardToClosedState();
        detailsCard.setClickable(false);
        detailsCard.setFocusable(false);
        detailsCard.setVisibility(View.INVISIBLE);
        detailsHost.setVisibility(View.INVISIBLE);
        if (targetView != null) {
            targetView.setVisibility(View.VISIBLE);
        }
        activeSourceView = null;
        isAnimatingOpen = false;
        isAnimatingClose = false;
        isOpen = false;
        if (onCloseEnd != null) {
            onCloseEnd.run();
        }
    }

    private void attachDynamicCardOutlineProvider() {
        detailsCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w <= 0 || h <= 0) return;
                float scale = Math.max(0.01f, view.getScaleX());
                int clipH = currentOutlineClipHeight > 0f
                        ? Math.min(h, Math.max(1, Math.round(currentOutlineClipHeight)))
                        : h;
                float radius = currentCornerRadiusPx / scale;
                outline.setRoundRect(0, 0, w, clipH, radius);
            }
        });
        detailsCard.setClipToOutline(true);
    }

    @Nullable
    private View getCardContentView() {
        if (detailsCard instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) detailsCard;
            if (vg.getChildCount() > 0) {
                return vg.getChildAt(0);
            }
        }
        return null;
    }

    private void restoreCardToRestingOpen() {
        configureMorphBoundsClip(false);
        currentCornerRadiusPx = 0f;
        currentOutlineClipHeight = -1f;
        detailsCard.setScaleX(1f);
        detailsCard.setScaleY(1f);
        detailsCard.setTranslationX(0f);
        detailsCard.setTranslationY(0f);
        detailsCard.setAlpha(1f);
        detailsCard.setPivotX(detailsCard.getWidth() * 0.5f);
        detailsCard.setPivotY(detailsCard.getHeight() * 0.5f);
        detailsCard.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        detailsCard.invalidateOutline();
        View contentView = getCardContentView();
        if (contentView != null) {
            contentView.setAlpha(1f);
        }
    }

    private float resolveClipTopInHost() {
        if (clipBoundaryView == null || !clipBoundaryView.isAttachedToWindow()) {
            return 0f;
        }
        RectF clipRect = computeRectInHost(clipBoundaryView);
        return Math.max(0f, clipRect.top);
    }

    private void configureMorphBoundsClip(boolean active) {
        if (!active) {
            morphClipTopPx = 0f;
            morphClipCornerRadiusPx = 0f;
            detailsMorphBounds.setClipToOutline(false);
            detailsMorphBounds.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            detailsMorphBounds.invalidateOutline();
            return;
        }
        detailsMorphBounds.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w <= 0 || h <= 0) return;
                int top = Math.min(h - 1, Math.max(0, Math.round(morphClipTopPx)));
                outline.setRoundRect(0, top, w, h, morphClipCornerRadiusPx);
            }
        });
        detailsMorphBounds.setClipToOutline(true);
        detailsMorphBounds.invalidateOutline();
    }

    private void applyMorphBoundsClip(float clipTop, float clipCornerRadius) {
        if (clipTop <= 0.5f) {
            if (detailsMorphBounds.getClipToOutline()) {
                configureMorphBoundsClip(false);
            }
            return;
        }
        if (!detailsMorphBounds.getClipToOutline()) {
            configureMorphBoundsClip(true);
        }
        morphClipTopPx = clipTop;
        morphClipCornerRadiusPx = clipCornerRadius;
        detailsMorphBounds.invalidateOutline();
    }

    private void resetCardToClosedState() {
        restoreCardToRestingOpen();
        detailsCard.setPivotX(0f);
        detailsCard.setPivotY(0f);
    }

    private void applyCardFrame(
            @NonNull RectF curRect,
            float curRadiusPx,
            float fullWidth,
            float fullHeight) {
        float scale = Math.max(0.01f, curRect.width() / Math.max(1f, fullWidth));
        detailsCard.setScaleX(scale);
        detailsCard.setScaleY(scale);
        detailsCard.setTranslationX(curRect.left);
        detailsCard.setTranslationY(curRect.top);
        currentCornerRadiusPx = curRadiusPx;
        currentOutlineClipHeight = Math.min(fullHeight, Math.max(1f, curRect.height() / scale));
        detailsCard.invalidateOutline();
    }

    private void attachGhost(@NonNull Bitmap bitmap, float baseWidth, float baseHeight) {
        removeAndRecycleGhost();
        ghostBitmap = bitmap;
        ghostCornerRadiusPx = 0f;
        ghostOutlineClipHeight = baseHeight;
        ImageView iv = new ImageView(detailsHost.getContext());
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        iv.setImageBitmap(bitmap);
        iv.setPivotX(0f);
        iv.setPivotY(0f);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w <= 0 || h <= 0) return;
                float scale = Math.max(0.01f, view.getScaleX());
                int clipH = ghostOutlineClipHeight > 0f
                        ? Math.min(h, Math.max(1, Math.round(ghostOutlineClipHeight)))
                        : h;
                float localRadius = ghostCornerRadiusPx / scale;
                outline.setRoundRect(0, 0, w, clipH, localRadius);
            }
        });
        iv.setClipToOutline(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.max(1, Math.round(baseWidth)),
                Math.max(1, Math.round(baseHeight))
        );
        ghostView = iv;
        detailsMorphBounds.addView(iv, lp);
    }

    private void applyGhostFrame(
            @NonNull RectF curRect,
            float curRadiusPx,
            float baseWidth,
            float baseHeight,
            float alpha) {
        if (ghostView == null) return;
        float scale = Math.max(0.01f, curRect.width() / Math.max(1f, baseWidth));
        ghostOutlineClipHeight = Math.min(baseHeight, Math.max(1f, curRect.height() / scale));
        ghostCornerRadiusPx = curRadiusPx;
        ghostView.setScaleX(scale);
        ghostView.setScaleY(scale);
        ghostView.setTranslationX(curRect.left);
        ghostView.setTranslationY(curRect.top);
        ghostView.setAlpha(alpha);
        ghostView.invalidateOutline();
    }

    private void removeAndRecycleGhost() {
        if (ghostView != null) {
            ghostView.setImageDrawable(null);
            ViewGroup parent = (ViewGroup) ghostView.getParent();
            if (parent != null) {
                parent.removeView(ghostView);
            }
            ghostView = null;
        }
        if (ghostBitmap != null) {
            if (!ghostBitmap.isRecycled()) {
                ghostBitmap.recycle();
            }
            ghostBitmap = null;
        }
    }

    private RectF computeRectInHost(@NonNull View target) {
        int[] hostLoc = new int[2];
        int[] targetLoc = new int[2];
        detailsHost.getLocationInWindow(hostLoc);
        target.getLocationInWindow(targetLoc);
        float left = targetLoc[0] - hostLoc[0];
        float top = targetLoc[1] - hostLoc[1];
        return new RectF(left, top, left + target.getWidth(), top + target.getHeight());
    }

    private RectF getVisualBoundsInHost(@NonNull View view) {
        float pivotX = view.getPivotX();
        float pivotY = view.getPivotY();
        float left = view.getLeft() + view.getTranslationX() + pivotX - (pivotX * view.getScaleX());
        float top = view.getTop() + view.getTranslationY() + pivotY - (pivotY * view.getScaleY());
        float right = left + view.getWidth() * view.getScaleX();
        float visibleH = currentOutlineClipHeight > 0f
                ? Math.min(view.getHeight(), currentOutlineClipHeight)
                : view.getHeight();
        float bottom = top + visibleH * view.getScaleY();
        return new RectF(left, top, right, bottom);
    }

    @Nullable
    private Bitmap captureBitmapSafely(@NonNull View sourceView) {
        int w = sourceView.getWidth();
        int h = sourceView.getHeight();
        if (w <= 0 || h <= 0) return null;
        try {
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            sourceView.draw(canvas);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void clearPendingPreDraw() {
        if (pendingOpenPreDrawListener != null) {
            ViewTreeObserver vto = detailsHost.getViewTreeObserver();
            if (vto.isAlive()) {
                vto.removeOnPreDrawListener(pendingOpenPreDrawListener);
            }
            pendingOpenPreDrawListener = null;
        }
    }

    private void cancelBackCancelAnimator() {
        if (backCancelAnimator != null) {
            backCancelAnimator.cancel();
            backCancelAnimator = null;
        }
    }

    private void cancelAnimators() {
        cancelBackCancelAnimator();
        if (activeAnimator != null) {
            activeAnimator.cancel();
            activeAnimator = null;
        }
    }

    private static void interpolateRect(
            @NonNull RectF start,
            @NonNull RectF end,
            float t,
            @NonNull RectF out) {
        out.set(
                lerp(start.left, end.left, t),
                lerp(start.top, end.top, t),
                lerp(start.right, end.right, t),
                lerp(start.bottom, end.bottom, t)
        );
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
