package com.xapps.media.xmusic.ui.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.xapps.media.xmusic.utils.XUtils;

public class PlayPauseMorphDrawable extends Drawable {

    private static final float VIEWPORT_SIZE = 24f;
    private static final long DEFAULT_DURATION_MS = 380L;

    private static final float PLAY_LEFT_X = -4.9f;
    private static final float PLAY_RIGHT_X = 7.7f;
    private static final float PLAY_HALF_H = 7.7f;
    private static final float PLAY_BASE_RADIUS = 1.45f;
    private static final float PLAY_NOSE_RADIUS = 1.35f;

    private static final float PAUSE_HALF_LEN = 6.6f;
    private static final float PAUSE_INNER_Y = 1.4f;
    private static final float PAUSE_OUTER_Y = 5.8f;
    private static final float PAUSE_RADIUS = 2.0f;

    private static final class BezierCorner {
        final float sx;
        final float sy;
        final float c1x;
        final float c1y;
        final float c2x;
        final float c2y;
        final float ex;
        final float ey;

        BezierCorner(float sx, float sy, float c1x, float c1y, float c2x, float c2y, float ex, float ey) {
            this.sx = sx;
            this.sy = sy;
            this.c1x = c1x;
            this.c1y = c1y;
            this.c2x = c2x;
            this.c2y = c2y;
            this.ex = ex;
            this.ey = ey;
        }
    }

    private final BezierCorner[] playTop = new BezierCorner[4];
    private final BezierCorner[] pauseTop = new BezierCorner[4];
    private final BezierCorner playNoseFull;
    private final BezierCorner playBotCorner;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Interpolator emphasizedInterpolator;
    private final int intrinsicSizePx;

    @Nullable
    private ColorStateList tintList;
    @Nullable
    private PorterDuff.Mode tintMode = PorterDuff.Mode.SRC_IN;
    @Nullable
    private ColorFilter externalColorFilter;
    @Nullable
    private PorterDuffColorFilter tintFilter;

    private int drawableAlpha = 255;
    @ColorInt
    private int baseColor = Color.WHITE;

    private float progress = 1f;
    private float kineticScale = 1f;
    private boolean targetPlaying = true;
    private long animationDurationMs = DEFAULT_DURATION_MS;

    @Nullable
    private ValueAnimator morphAnimator;

    public PlayPauseMorphDrawable(@NonNull Context context) {
        this(context, PAUSE_INNER_Y, PAUSE_OUTER_Y, PAUSE_RADIUS);
    }

    public PlayPauseMorphDrawable(
            @NonNull Context context,
            float pauseInnerY,
            float pauseOuterY,
            float pauseCornerRadius) {
        this.emphasizedInterpolator = resolveInterpolator(context);
        this.intrinsicSizePx = Math.max(1, Math.round(XUtils.convertToPx(context, 24f)));

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(baseColor);

        BezierCorner topCorner = buildCorner(
                PLAY_LEFT_X, 0f,
                PLAY_LEFT_X, -PLAY_HALF_H,
                PLAY_RIGHT_X, 0f,
                PLAY_BASE_RADIUS);
        BezierCorner fullNose = buildCorner(
                PLAY_LEFT_X, -PLAY_HALF_H,
                PLAY_RIGHT_X, 0f,
                PLAY_LEFT_X, PLAY_HALF_H,
                PLAY_NOSE_RADIUS);
        BezierCorner botCorner = buildCorner(
                PLAY_RIGHT_X, 0f,
                PLAY_LEFT_X, PLAY_HALF_H,
                PLAY_LEFT_X, 0f,
                PLAY_BASE_RADIUS);

        float m01x = 0.5f * (fullNose.sx + fullNose.c1x);
        float m01y = 0.5f * (fullNose.sy + fullNose.c1y);
        float m12x = 0.5f * (fullNose.c1x + fullNose.c2x);
        float m12y = 0.5f * (fullNose.c1y + fullNose.c2y);
        float m23x = 0.5f * (fullNose.c2x + fullNose.ex);
        float m23y = 0.5f * (fullNose.c2y + fullNose.ey);
        float q2x = 0.5f * (m01x + m12x);
        float q2y = 0.5f * (m01y + m12y);
        float r1x = 0.5f * (m12x + m23x);
        float r1y = 0.5f * (m12y + m23y);
        float mx = 0.5f * (q2x + r1x);
        float my = 0f;

        BezierCorner topNoseHalf = new BezierCorner(fullNose.sx, fullNose.sy, m01x, m01y, q2x, q2y, mx, my);

        playTop[0] = pointCorner(PLAY_LEFT_X, 0f);
        playTop[1] = topCorner;
        playTop[2] = topNoseHalf;
        playTop[3] = pointCorner(mx, 0f);

        playNoseFull = fullNose;
        playBotCorner = botCorner;

        pauseTop[0] = buildCorner(
                PAUSE_HALF_LEN, -pauseInnerY,
                -PAUSE_HALF_LEN, -pauseInnerY,
                -PAUSE_HALF_LEN, -pauseOuterY,
                pauseCornerRadius);
        pauseTop[1] = buildCorner(
                -PAUSE_HALF_LEN, -pauseInnerY,
                -PAUSE_HALF_LEN, -pauseOuterY,
                PAUSE_HALF_LEN, -pauseOuterY,
                pauseCornerRadius);
        pauseTop[2] = buildCorner(
                -PAUSE_HALF_LEN, -pauseOuterY,
                PAUSE_HALF_LEN, -pauseOuterY,
                PAUSE_HALF_LEN, -pauseInnerY,
                pauseCornerRadius);
        pauseTop[3] = buildCorner(
                PAUSE_HALF_LEN, -pauseOuterY,
                PAUSE_HALF_LEN, -pauseInnerY,
                -PAUSE_HALF_LEN, -pauseInnerY,
                pauseCornerRadius);
    }

    public void setAnimationDuration(long durationMs) {
        this.animationDurationMs = Math.max(0L, durationMs);
    }

    public boolean isPlaying() {
        return targetPlaying;
    }

    public void setPlaying(boolean playing, boolean animate) {
        float target = playing ? 1f : 0f;
        if (targetPlaying == playing && !animate) {
            cancelAnimator();
            progress = target;
            kineticScale = 1f;
            invalidateSelf();
            return;
        }
        if (targetPlaying == playing && animate && (morphAnimator != null && morphAnimator.isRunning() || Math.abs(progress - target) < 0.001f)) {
            return;
        }
        targetPlaying = playing;
        cancelAnimator();
        if (!animate || animationDurationMs == 0L) {
            progress = target;
            kineticScale = 1f;
            invalidateSelf();
            return;
        }

        float startProgress = progress;
        if (Math.abs(target - startProgress) < 0.001f) {
            progress = target;
            kineticScale = 1f;
            invalidateSelf();
            return;
        }

        long scaledDuration = Math.max(120L, Math.round(animationDurationMs * Math.abs(target - startProgress)));
        morphAnimator = ValueAnimator.ofFloat(0f, 1f);
        morphAnimator.setDuration(scaledDuration);
        morphAnimator.addUpdateListener(anim -> {
            float raw = (float) anim.getAnimatedValue();
            float eased = clamp01(emphasizedInterpolator.getInterpolation(raw));
            progress = clamp01(startProgress + (target - startProgress) * eased);
            kineticScale = 1f - 0.07f * (float) Math.sin(Math.PI * eased);
            invalidateSelf();
        });
        morphAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!canceled) {
                    progress = target;
                }
                kineticScale = 1f;
                if (morphAnimator == animation) {
                    morphAnimator = null;
                }
                invalidateSelf();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
                kineticScale = 1f;
                if (morphAnimator == animation) {
                    morphAnimator = null;
                }
            }
        });
        morphAnimator.start();
    }

    public void cancelAnimation() {
        cancelAnimator();
        progress = targetPlaying ? 1f : 0f;
        kineticScale = 1f;
        invalidateSelf();
    }

    private void cancelAnimator() {
        if (morphAnimator != null) {
            morphAnimator.cancel();
            morphAnimator = null;
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;

        float scale = (Math.min(bounds.width(), bounds.height()) / VIEWPORT_SIZE) * kineticScale;
        if (scale <= 0f) return;

        int saved = canvas.save();
        canvas.translate(bounds.exactCenterX(), bounds.exactCenterY());
        canvas.scale(scale, scale);
        canvas.rotate(90f * progress);

        if (progress <= 0.002f) {
            buildUnifiedPlayPath(path);
            canvas.drawPath(path, paint);
        } else {
            buildInterpolatedHalfPath(path, progress, 1f);
            canvas.drawPath(path, paint);
            buildInterpolatedHalfPath(path, progress, -1f);
            canvas.drawPath(path, paint);
        }

        canvas.restoreToCount(saved);
    }

    private void buildUnifiedPlayPath(@NonNull Path out) {
        BezierCorner top = playTop[1];
        BezierCorner nose = playNoseFull;
        BezierCorner bot = playBotCorner;

        out.rewind();
        out.moveTo(top.sx, top.sy);
        out.cubicTo(top.c1x, top.c1y, top.c2x, top.c2y, top.ex, top.ey);
        out.lineTo(nose.sx, nose.sy);
        out.cubicTo(nose.c1x, nose.c1y, nose.c2x, nose.c2y, nose.ex, nose.ey);
        out.lineTo(bot.sx, bot.sy);
        out.cubicTo(bot.c1x, bot.c1y, bot.c2x, bot.c2y, bot.ex, bot.ey);
        out.close();
    }

    private void buildInterpolatedHalfPath(@NonNull Path out, float t, float ySign) {
        out.rewind();
        for (int i = 0; i < 4; i++) {
            BezierCorner a = playTop[i];
            BezierCorner b = pauseTop[i];
            float sx = lerp(a.sx, b.sx, t);
            float sy = ySign * lerp(a.sy, b.sy, t);
            float c1x = lerp(a.c1x, b.c1x, t);
            float c1y = ySign * lerp(a.c1y, b.c1y, t);
            float c2x = lerp(a.c2x, b.c2x, t);
            float c2y = ySign * lerp(a.c2y, b.c2y, t);
            float ex = lerp(a.ex, b.ex, t);
            float ey = ySign * lerp(a.ey, b.ey, t);

            if (i == 0) {
                out.moveTo(sx, sy);
            } else {
                out.lineTo(sx, sy);
            }
            out.cubicTo(c1x, c1y, c2x, c2y, ex, ey);
        }
        out.close();
    }

    @Override
    public int getIntrinsicWidth() {
        return intrinsicSizePx;
    }

    @Override
    public int getIntrinsicHeight() {
        return intrinsicSizePx;
    }

    @Override
    public void setAlpha(int alpha) {
        if (drawableAlpha != alpha) {
            drawableAlpha = alpha;
            updatePaintColor();
            invalidateSelf();
        }
    }

    @Override
    public int getAlpha() {
        return drawableAlpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        this.externalColorFilter = colorFilter;
        paint.setColorFilter(colorFilter != null ? colorFilter : tintFilter);
        invalidateSelf();
    }

    @Override
    public void setTint(@ColorInt int tintColor) {
        setTintList(ColorStateList.valueOf(tintColor));
    }

    @Override
    public void setTintList(@Nullable ColorStateList tint) {
        this.tintList = tint;
        updateTint(getState());
    }

    @Override
    public void setTintMode(@Nullable PorterDuff.Mode tintMode) {
        this.tintMode = tintMode != null ? tintMode : PorterDuff.Mode.SRC_IN;
        updateTint(getState());
    }

    @Override
    public boolean isStateful() {
        return tintList != null && tintList.isStateful();
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        return updateTint(state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    private boolean updateTint(@NonNull int[] state) {
        if (tintList != null) {
            int color = tintList.getColorForState(state, baseColor);
            if (externalColorFilter == null && tintMode != PorterDuff.Mode.SRC_IN) {
                tintFilter = new PorterDuffColorFilter(color, tintMode);
                paint.setColorFilter(tintFilter);
                baseColor = Color.WHITE;
            } else {
                tintFilter = null;
                paint.setColorFilter(externalColorFilter);
                baseColor = color;
            }
            updatePaintColor();
            invalidateSelf();
            return true;
        }
        if (tintFilter != null) {
            tintFilter = null;
            paint.setColorFilter(externalColorFilter);
            updatePaintColor();
            invalidateSelf();
            return true;
        }
        return false;
    }

    private void updatePaintColor() {
        int combinedAlpha = (Color.alpha(baseColor) * drawableAlpha) / 255;
        paint.setColor((baseColor & 0x00FFFFFF) | (combinedAlpha << 24));
    }

    private static BezierCorner pointCorner(float x, float y) {
        return new BezierCorner(x, y, x, y, x, y, x, y);
    }

    private static BezierCorner buildCorner(
            float px, float py,
            float vx, float vy,
            float nx, float ny,
            float radius) {
        float inDx = vx - px;
        float inDy = vy - py;
        float inLen = (float) Math.hypot(inDx, inDy);
        float outDx = nx - vx;
        float outDy = ny - vy;
        float outLen = (float) Math.hypot(outDx, outDy);
        if (inLen <= 1e-4f || outLen <= 1e-4f || radius <= 0f) {
            return pointCorner(vx, vy);
        }

        float uxIn = inDx / inLen;
        float uyIn = inDy / inLen;
        float uxOut = outDx / outLen;
        float uyOut = outDy / outLen;

        float dot = Math.max(-0.9999f, Math.min(0.9999f, (-uxIn) * uxOut + (-uyIn) * uyOut));
        double theta = Math.acos(dot);
        double tanHalf = Math.tan(theta * 0.5);
        if (tanHalf <= 1e-4) {
            return pointCorner(vx, vy);
        }

        float d = (float) (radius / tanHalf);
        float maxD = 0.49f * Math.min(inLen, outLen);
        if (d > maxD) {
            radius = (float) (maxD * tanHalf);
            d = maxD;
        }

        float sx = vx - d * uxIn;
        float sy = vy - d * uyIn;
        float ex = vx + d * uxOut;
        float ey = vy + d * uyOut;

        double sweep = Math.PI - theta;
        float h = (float) (radius * (4.0 / 3.0) * Math.tan(sweep * 0.25));

        float c1x = sx + h * uxIn;
        float c1y = sy + h * uyIn;
        float c2x = ex - h * uxOut;
        float c2y = ey - h * uyOut;

        return new BezierCorner(sx, sy, c1x, c1y, c2x, c2y, ex, ey);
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

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
