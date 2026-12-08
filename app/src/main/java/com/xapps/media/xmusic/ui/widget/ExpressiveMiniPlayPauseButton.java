package com.xapps.media.xmusic.ui.widget;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;

public class ExpressiveMiniPlayPauseButton extends MaterialButton {

    private static final long MINI_MORPH_DURATION_MS = 300L;

    private PlayPauseMorphDrawable morphDrawable;

    public ExpressiveMiniPlayPauseButton(@NonNull Context context) {
        super(context);
        init(context);
    }

    public ExpressiveMiniPlayPauseButton(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ExpressiveMiniPlayPauseButton(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        morphDrawable = new PlayPauseMorphDrawable(context);
        morphDrawable.setAnimationDuration(MINI_MORPH_DURATION_MS);
        morphDrawable.setPlaying(true, false);
        setIcon(morphDrawable);
    }

    public void setPlaying(boolean playing, boolean animate) {
        if (morphDrawable == null) return;
        morphDrawable.setPlaying(playing, animate && isAttachedToWindow());
    }

    public boolean isPlaying() {
        return morphDrawable != null && morphDrawable.isPlaying();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (morphDrawable != null) {
            morphDrawable.cancelAnimation();
        }
    }
}
