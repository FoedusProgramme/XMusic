package com.xapps.media.xmusic.activity.manager;
import com.xapps.media.xmusic.ui.widget.*;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;

import androidx.core.graphics.ColorUtils;
import androidx.core.view.*;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.media3.common.Player;
import androidx.transition.TransitionManager;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.transition.MaterialFadeThrough;

import com.xapps.media.xmusic.R;
import com.xapps.media.xmusic.activity.RootActivity;
import com.xapps.media.xmusic.callback.CallbackInterface;
import com.xapps.media.xmusic.callback.PlaybackControlListener;
import com.xapps.media.xmusic.data.DataManager;
import com.xapps.media.xmusic.data.LiveColors;
import com.xapps.media.xmusic.data.RuntimeData;
import com.xapps.media.xmusic.models.Scheme;
import com.xapps.media.xmusic.databinding.ActivityRootBinding;
import com.xapps.media.xmusic.fragment.main.ArtistsFragment;
import com.xapps.media.xmusic.fragment.main.SongsListFragment;
import com.xapps.media.xmusic.lyrics.LyricsExtractor;
import com.xapps.media.xmusic.lyrics.LRCParser;
import com.xapps.media.xmusic.models.Song;
import com.xapps.media.xmusic.utils.CoverArtThemeExtractor;
import com.xapps.media.xmusic.utils.MaterialColorUtils;
import com.xapps.media.xmusic.utils.XUtils;

import kotlin.Unit;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class UIManager implements PlaybackControlListener {

    private final RootActivity activity;
    private final ActivityRootBinding binding;
    public static final int LAYOUT_STATE_FULL = 0;
    public static final int LAYOUT_STATE_EXPOSE_TABS = 1;
    public static final int LAYOUT_STATE_EXPOSE_BNV = 2;
    public static final int LAYOUT_STATE_EXPOSE_PLAYER = 3;
    public static final int LAYOUT_STATE_EXPOSE_PLAYER_ONLY = 4;
    public static final int LAYOUT_STATE_EXPOSE_PLAYER_TABS = 5;
    public static final int LAYOUT_STATE_EXPOSE_TABS_BNV = 6;
    public static final int LAYOUT_STATE_EXPOSE_FULL = 7;

    public static final int ANIMATION_DURATION_INSTANT = 0;
    public static final int ANIMATION_DURATION_SHORT = 300;
    public static final int ANIMATION_DURATION_NORMAL = 500;

    public int bnvNeededMargin, playerNeededMargin, tabsNeededMargin, playerDockedNeededMargin;

    private int layoutState = LAYOUT_STATE_FULL;

    private volatile long metadataRequestId;

    private Handler handler = new Handler(Looper.getMainLooper());

    private final ExecutorService metadataExecutor = Executors.newSingleThreadExecutor();

    public boolean tabsHidden, bnvHidden, playerDocked, playerHidden;

    private boolean isOledTheme, isBlurOn;

    public int peekHeight, sideMargins, bottomMargin, dockedMargin;

    private Interpolator interpolator;

    private ValueAnimator colorAnimator;

    private int bnvHeight;

    private int playerSurface, bottomSheetColor;

    private int repeatMode;

    private boolean shuffleEnabled;

    private Scheme effectiveOldColors;

    private boolean isDataSaved = false;
    private int savedLayoutState = 6;
    private boolean savedBnvHidden = false;
    private int savedLastPosition = 0;
    private int savedBnvPosition = R.id.menuHomeFragment;
    private Runnable liveColorsUpdateListener;
    private Runnable queueOrderChangedListener;

    public void setLiveColorsUpdateListener(@androidx.annotation.Nullable Runnable listener) {
        this.liveColorsUpdateListener = listener;
    }

    public void setQueueOrderChangedListener(@androidx.annotation.Nullable Runnable listener) {
        this.queueOrderChangedListener = listener;
    }

    public void notifyQueueOrderChanged() {
        if (queueOrderChangedListener != null) {
            queueOrderChangedListener.run();
        }
    }

    public UIManager(RootActivity activity, android.os.Bundle savedInstanceState) {
        this.activity = activity;
        this.binding = activity.getBinding();
        restoreInstanceState(savedInstanceState);
    }

    public void saveInstanceState(android.os.Bundle outState) {
        computeState();
        outState.putBoolean("key_data_saved", true);
        outState.putInt("key_layout_state", layoutState);
        outState.putBoolean("key_is_bnv_hidden", bnvHidden);
        if (activity.getController() != null) {
            outState.putInt("key_last_position", activity.getController().getCurrentMediaItemIndex());
        }
        outState.putInt("key_bnv_position", activity.getBinding().bottomNavigation.getSelectedItemId());
    }

    public void restoreInstanceState(android.os.Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            isDataSaved = savedInstanceState.getBoolean("key_data_saved", false);
            savedLayoutState = savedInstanceState.getInt("key_layout_state", 6);
            savedBnvHidden = savedInstanceState.getBoolean("key_is_bnv_hidden", false);
            savedLastPosition = savedInstanceState.getInt("key_last_position", 0);
            savedBnvPosition = savedInstanceState.getInt("key_bnv_position", R.id.menuHomeFragment);
        }
    }

    public boolean isDataSaved() {
        return isDataSaved;
    }

    public void markDataAsSaved(boolean saved) {
        this.isDataSaved = saved;
    }

    public int getSavedLayoutState() {
        return savedLayoutState;
    }

    public void saveLayoutState(int state) {
        this.savedLayoutState = state;
    }

    public boolean wasBnvHidden() {
        return savedBnvHidden;
    }

    public void setBnvHidden(boolean hidden) {
        this.savedBnvHidden = hidden;
    }

    public int getSavedLastPosition() {
        return savedLastPosition;
    }

    public void setSavedLastPosition(int pos) {
        this.savedLastPosition = pos;
    }

    public int getSavedBnvPosition() {
        return savedBnvPosition;
    }

    public void setSavedBnvPosition(int id) {
        this.savedBnvPosition = id;
    }

    public void initUI() {
        setupColors();
        setupShapes();
        setupDimensions();
        setupInitialState();
    }

    private void setupColors() {
        binding.rootCard.setCardBackgroundColor(MaterialColorUtils.colorSurfaceContainer);
        binding.detailsCard.setCardBackgroundColor(MaterialColorUtils.colorSurfaceContainer);
        binding.miniPlayer.setSheetBackgroundColor(MaterialColorUtils.colorSurfaceContainer);

        binding.bottomNavigation.setBackground(new ColorDrawable(MaterialColorUtils.colorSurface));
    }

    private void setupDimensions() {
        sideMargins = XUtils.convertToPx(activity, 8f);

        ViewKt.doOnLayout(
                binding.collapsedPlayer.musicProgress,
                v -> {
                    peekHeight =
                            XUtils.convertToPx(activity, 64f)
                                    + binding.collapsedPlayer.musicProgress.getHeight();
                    binding.miniPlayer.setPeekHeight(peekHeight);

                    return Unit.INSTANCE;
                });

        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavigation, null);

        ViewKt.doOnLayout(
                binding.bottomNavigation,
                v -> {
                    bottomMargin =
                            XUtils.convertToPx(activity, 16f)
                                    + binding.bottomNavigation.getHeight();

                    playerNeededMargin =
                            binding.miniPlayer.getPeekHeight()
                                    + XUtils.convertToPx(activity, 24f)
                                    + binding.bottomNavigation.getHeight()
                                    + XUtils.getNavigationBarHeight(activity);
                    playerDockedNeededMargin =
                            binding.miniPlayer.getPeekHeight()
                                    + XUtils.convertToPx(activity, 40f)
                                    + XUtils.getNavigationBarHeight(activity);
                    bnvNeededMargin =
                            binding.bottomNavigation.getHeight()
                                    + XUtils.getNavigationBarHeight(activity)
                                    + XUtils.convertToPx(activity, 8f);

                    bnvHeight = binding.bottomNavigation.getHeight();

                    binding.bottomNavigation.setPadding(
                            binding.bottomNavigation.getPaddingLeft(),
                            binding.bottomNavigation.getPaddingTop(),
                            binding.bottomNavigation.getPaddingTop(),
                            binding.bottomNavigation.getPaddingBottom()
                                    + XUtils.getNavigationBarHeight(activity));

                    return Unit.INSTANCE;
                });

        ViewKt.doOnLayout(
                binding.tabLayout,
                v -> {
                    XUtils.increaseMargins(
                            binding.tabLayout, 0, XUtils.getStatusBarHeight(activity), 0, 0);

                    tabsNeededMargin =
                            binding.tabLayout.getHeight()
                                    + XUtils.getStatusBarHeight(activity)
                                    + XUtils.convertToPx(activity, 8f);

                    return Unit.INSTANCE;
                });
    }

    private void setupShapes() {
        int cornerRadius = XUtils.convertToPx(activity, 12f);
        binding.miniPlayer.setFloatingCornerRadii(
                cornerRadius, cornerRadius, cornerRadius, cornerRadius);
        binding.collapsedPlayer.cover.setRadius(XUtils.convertToPx(activity, 8f));
    }

    private void setupInitialState() {
        TypedValue tv = new TypedValue();
        activity.getTheme()
                .resolveAttribute(
                        com.google.android.material.R.attr.motionEasingEmphasizedInterpolator,
                        tv,
                        true);
        interpolator = AnimationUtils.loadInterpolator(activity, tv.resourceId);

        binding.tabLayout.addTab("Songs");
        binding.tabLayout.addTab("Artists");
        binding.tabLayout.addTab("Albums");
        binding.tabLayout.addTab("Genres");
        binding.tabLayout.addTab("Playlists");
        binding.tabLayout.addTab("Browse");

        binding.viewpager.setAdapter(new PagerAdapter(activity));
        binding.viewpager.setOffscreenPageLimit(Objects.requireNonNull(binding.viewpager.getAdapter()).getItemCount());

        binding.containerRoot.setClipChildren(false);
        binding.collapsedPlayer.motionRoot.setClipChildren(false);

        binding.expandedPlayer.favoriteButton.setAvdResources(R.drawable.favorite_avd, R.drawable.favorite_avd_out);

        loadSettings();
        updateLyrics();
    }

    // [ -------------- Layout State management methods ----------

    public void setLayoutState(int state, String root) {
        setLayoutState(state, true, root);
    }

    public void setLayoutState(int state, boolean animate, String root) {
        // XUtils.showMessage(activity, "state changed by: " + root);  // DEBUG ONLY

        if (layoutState == state) return;
        if (state > 7 || state < 0) throw new IllegalArgumentException("Invalid state int");

        int duration = animate ? ANIMATION_DURATION_NORMAL : 0;

        layoutState = state;
        switch (state) {
            case LAYOUT_STATE_EXPOSE_PLAYER:
                dockPlayerInternal(false, animate);
                hideBnvInternal(false, animate);
                hideTabsInternal(true, animate);
                hidePlayerInternal(false);
                XUtils.animateMarginsTo(
                        binding.rootCard, 0, 0, 0, playerNeededMargin, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.searchCard, 0, 0, 0, playerNeededMargin, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.settingsCard, 0, 0, 0, playerNeededMargin, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.detailsHost, 0, 0, 0, playerNeededMargin, duration, interpolator);
                break;

            case LAYOUT_STATE_EXPOSE_BNV:
                hideBnvInternal(false, animate);
                hideTabsInternal(true, animate);
                hidePlayerInternal(true);
                XUtils.animateMarginsTo(
                        binding.rootCard, 0, 0, 0, bnvNeededMargin, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.searchCard, 0, 0, 0, bnvNeededMargin, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.settingsCard, 0, 0, 0, bnvNeededMargin, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.detailsHost, 0, 0, 0, bnvNeededMargin, duration, interpolator);
                break;

            case LAYOUT_STATE_FULL:
                hideBnvInternal(true, animate);
                hideTabsInternal(true, animate);
                hidePlayerInternal(true);
                XUtils.animateMarginsTo(binding.rootCard, 0, 0, 0, 0, duration, interpolator);
                XUtils.animateMarginsTo(binding.searchCard, 0, 0, 0, 0, duration, interpolator);
                XUtils.animateMarginsTo(binding.settingsCard, 0, 0, 0, 0, duration, interpolator);
                XUtils.animateMarginsTo(binding.detailsHost, 0, 0, 0, 0, duration, interpolator);
                break;

            case LAYOUT_STATE_EXPOSE_FULL:
                hideBnvInternal(false, animate);
                hideTabsInternal(false, animate);
                hidePlayerInternal(false);
                XUtils.animateMarginsTo(
                        binding.rootCard,
                        0,
                        tabsNeededMargin,
                        0,
                        playerNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.searchCard,
                        0,
                        0,
                        0,
                        playerNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.settingsCard,
                        0,
                        0,
                        0,
                        playerNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.detailsHost,
                        0,
                        0,
                        0,
                        playerNeededMargin,
                        duration,
                        interpolator);
                dockPlayerInternal(false, animate);
                break;

            case LAYOUT_STATE_EXPOSE_TABS_BNV:
                hideBnvInternal(false, animate);
                hideTabsInternal(false, animate);
                hidePlayerInternal(true);
                XUtils.animateMarginsTo(
                        binding.rootCard,
                        0,
                        tabsNeededMargin,
                        0,
                        bnvNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.searchCard,
                        0,
                        0,
                        0,
                        bnvNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.settingsCard,
                        0,
                        0,
                        0,
                        bnvNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.detailsHost,
                        0,
                        0,
                        0,
                        bnvNeededMargin,
                        duration,
                        interpolator);
                break;

            case LAYOUT_STATE_EXPOSE_PLAYER_ONLY:
                hideBnvInternal(true, animate);
                hideTabsInternal(true, animate);
                hidePlayerInternal(false);
                XUtils.animateMarginsTo(
                        binding.rootCard,
                        0,
                        0,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.searchCard,
                        0,
                        0,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.settingsCard,
                        0,
                        0,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.detailsHost,
                        0,
                        0,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                dockPlayerInternal(true, animate);
                break;

            case LAYOUT_STATE_EXPOSE_TABS:
                hideBnvInternal(true, animate);
                hideTabsInternal(false, animate);
                hidePlayerInternal(true);
                XUtils.animateMarginsTo(
                        binding.rootCard, 0, tabsNeededMargin, 0, 0, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.searchCard, 0, 0, 0, 0, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.settingsCard, 0, 0, 0, 0, duration, interpolator);
                XUtils.animateMarginsTo(
                        binding.detailsHost, 0, 0, 0, 0, duration, interpolator);
                break;

            case LAYOUT_STATE_EXPOSE_PLAYER_TABS:
                hideBnvInternal(true, animate);
                hideTabsInternal(false, animate);
                hidePlayerInternal(false);
                XUtils.animateMarginsTo(
                        binding.rootCard,
                        0,
                        tabsNeededMargin,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.searchCard,
                        0,
                        0,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.settingsCard,
                        0,
                        0,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                XUtils.animateMarginsTo(
                        binding.detailsHost,
                        0,
                        0,
                        0,
                        playerDockedNeededMargin,
                        duration,
                        interpolator);
                break;
        }
    }

    public void hideBnv(boolean b) {
        hideBnv(b, true);
    }

    public void hideBnv(boolean b, boolean animate) {
        if (playerHidden) {
            hideBnvInternal(b, animate);
        } else {
            hideBnvInternal(b, animate);
            dockPlayerInternal(b, animate);
        }
        computeState();
    }

    private void computeState() {
        if (!playerHidden) {
            if (!bnvHidden && !tabsHidden) layoutState = LAYOUT_STATE_EXPOSE_FULL;
            else if (!bnvHidden && tabsHidden) layoutState = LAYOUT_STATE_EXPOSE_PLAYER;
            else if (bnvHidden && !tabsHidden) layoutState = LAYOUT_STATE_EXPOSE_PLAYER_TABS;
            else layoutState = LAYOUT_STATE_EXPOSE_PLAYER_ONLY;
        } else {
            if (!bnvHidden && !tabsHidden) layoutState = LAYOUT_STATE_EXPOSE_TABS_BNV;
            else if (!bnvHidden && tabsHidden) layoutState = LAYOUT_STATE_EXPOSE_BNV;
            else if (bnvHidden && !tabsHidden) layoutState = LAYOUT_STATE_EXPOSE_TABS;
            else layoutState = LAYOUT_STATE_FULL;
        }
    }

    private void hideBnvInternal(boolean hide, boolean animate) {
        bnvHidden = hide;
        if (animate) {
            binding.bottomNavigation
                    .animate()
                    .scaleX(hide ? 0.85f : 1f)
                    .scaleY(hide ? 0.85f : 1f)
                    .translationY(hide ? 15 : 0)
                    .alpha(hide ? 0f : 1f)
                    .setDuration(ANIMATION_DURATION_NORMAL)
                    .withStartAction(
                            () -> {
                                if (!hide) binding.bottomNavigation.setEnabled(true);
                            })
                    .withEndAction(
                            () -> {
                                if (hide) binding.bottomNavigation.setEnabled(false);
                            })
                    .setInterpolator(interpolator)
                    .start();
        } else {
            binding.bottomNavigation.setScaleX(hide ? 0.85f : 1f);
            binding.bottomNavigation.setScaleY(hide ? 0.85f : 1f);
            binding.bottomNavigation.setTranslationY(hide ? 15 : 0);
            binding.bottomNavigation.setAlpha(hide ? 0f : 1f);
            binding.bottomNavigation.setEnabled(!hide);
        }
    }

    private void hideTabsInternal(boolean hide, boolean animate) {
        tabsHidden = hide;
        if (animate) {
            binding.tabLayout
                    .animate()
                    .scaleX(hide ? 0.85f : 1f)
                    .scaleY(hide ? 0.85f : 1f)
                    .translationY(hide ? -XUtils.convertToPx(activity, 5f) : 0)
                    .alpha(hide ? 0f : 1f)
                    .setDuration(ANIMATION_DURATION_NORMAL)
                    .withStartAction(
                            () -> {
                                if (!hide) binding.tabLayout.setEnabled(true);
                            })
                    .withEndAction(
                            () -> {
                                if (hide) binding.tabLayout.setEnabled(false);
                            })
                    .setInterpolator(interpolator)
                    .start();
        } else {
            binding.tabLayout.setScaleX(hide ? 0.85f : 1f);
            binding.tabLayout.setScaleY(hide ? 0.85f : 1f);
            binding.tabLayout.setTranslationY(hide ? -15 : 0);
            binding.tabLayout.setAlpha(hide ? 0f : 1f);
            binding.tabLayout.setEnabled(!hide);
        }
    }

    private void hidePlayerInternal(boolean hide) {
        playerHidden = hide;
        binding.miniPlayer.setState(
                hide
                        ? ExpressiveBottomSheet.STATE_HIDDEN
                        : ExpressiveBottomSheet.STATE_COLLAPSED);
    }

    private void dockPlayerInternal(boolean dock, boolean animate) {
        playerDocked = dock;
        int bottomMargin = XUtils.convertToPx(activity, 16f) + bnvHeight - XUtils.getNavigationBarHeight(activity);
        dockedMargin = bottomMargin;

        int targetMargin = dock
                ? XUtils.getNavigationBarHeight(activity)
                : XUtils.convertToPx(activity, 16f) + bnvHeight;

        if (animate) {
            ValueAnimator animator = ValueAnimator.ofInt(binding.miniPlayer.getFloatingMargin("bottom"), targetMargin);
            animator.setInterpolator(interpolator);
            animator.addUpdateListener(animation -> {
                binding.miniPlayer.setFloatingMargins(XUtils.convertToPx(activity, 8f), (int) animation.getAnimatedValue());
            });
            animator.start();
        } else {
            binding.miniPlayer.setFloatingMargins(XUtils.convertToPx(activity, 8f), targetMargin);
        }
    }


    public void onPlayerHidden() {
        dockPlayerInternal(false, false);
        if (bnvHidden && tabsHidden) {
            setLayoutState(LAYOUT_STATE_FULL, "onPlayerHidden");
        } else if (!bnvHidden && tabsHidden) {
            setLayoutState(LAYOUT_STATE_EXPOSE_BNV, "onPlayerHidden");
        } else if (bnvHidden && !tabsHidden) {
            setLayoutState(LAYOUT_STATE_EXPOSE_TABS, "onPlayerHidden");
        } else if (!bnvHidden && !tabsHidden) {
            setLayoutState(LAYOUT_STATE_EXPOSE_TABS_BNV, "onPlayerHidden");
        } else {
            throw new IllegalStateException(
                    "onPlayerHidden was without handling layout state : "
                            + String.valueOf(binding.miniPlayer.getState()));
        }

        activity.getLogicManager().sgfState = activity.getLogicManager().sgfState == LAYOUT_STATE_EXPOSE_BNV? LAYOUT_STATE_FULL : LAYOUT_STATE_EXPOSE_PLAYER_ONLY;
        activity.getLogicManager().srfState = activity.getLogicManager().srfState == LAYOUT_STATE_EXPOSE_BNV? LAYOUT_STATE_FULL : LAYOUT_STATE_EXPOSE_PLAYER_ONLY;

    }

    public void hideComponents(boolean hidePlayer, boolean hideBnv, boolean hideTabs, String fragment) {
        int state;

        if (!hidePlayer) {
            if (!hideBnv && !hideTabs) state = LAYOUT_STATE_EXPOSE_FULL;
            else if (!hideBnv && hideTabs) state = LAYOUT_STATE_EXPOSE_PLAYER;
            else if (hideBnv && !hideTabs) state = LAYOUT_STATE_EXPOSE_PLAYER_TABS;
            else state = LAYOUT_STATE_EXPOSE_PLAYER_ONLY;
        } else {
            if (!hideBnv && !hideTabs) state = LAYOUT_STATE_EXPOSE_TABS_BNV;
            else if (!hideBnv && hideTabs) state = LAYOUT_STATE_EXPOSE_BNV;
            else if (hideBnv && !hideTabs) state = LAYOUT_STATE_EXPOSE_TABS;
            else state = LAYOUT_STATE_FULL;
        }

        if (hidePlayer) {
            activity.getLogicManager().sgfState = activity.getLogicManager().sgfState == LAYOUT_STATE_EXPOSE_PLAYER_ONLY? LAYOUT_STATE_FULL : LAYOUT_STATE_EXPOSE_BNV;
            activity.getLogicManager().srfState = activity.getLogicManager().srfState == LAYOUT_STATE_EXPOSE_PLAYER_ONLY? LAYOUT_STATE_FULL : LAYOUT_STATE_EXPOSE_BNV;
        } else {
            activity.getLogicManager().sgfState = activity.getLogicManager().sgfState == LAYOUT_STATE_EXPOSE_BNV? LAYOUT_STATE_FULL : LAYOUT_STATE_EXPOSE_BNV;
            activity.getLogicManager().srfState = activity.getLogicManager().srfState == LAYOUT_STATE_EXPOSE_PLAYER_ONLY? LAYOUT_STATE_FULL : LAYOUT_STATE_EXPOSE_BNV;
        }

        setLayoutState(state, fragment);
    }

    public void onPlayerReady() {
        updateContent(activity.getController().getCurrentMediaItemIndex(), false);
        
        boolean isPlaying = (activity.getController() != null && activity.getController().isPlaying()) || (CallbackInterface.service() != null && CallbackInterface.service().isPlaying());
        if (isPlaying) {
            binding.expandedPlayer.toggleView.forcePlayState();
        } else {
            binding.expandedPlayer.toggleView.forcePauseState();
        }
        binding.collapsedPlayer.action.setPlaying(isPlaying, false);
        
        if (binding.miniPlayer.getState() == ExpressiveBottomSheet.STATE_HIDDEN) hideComponents(false, bnvHidden, tabsHidden, "null (UIManager)");
    }

    // --------------- Fragments Viewpager Adapter ----------------- ]

    public class PagerAdapter extends FragmentStateAdapter {

        public PagerAdapter(FragmentActivity activity) {
            super(activity);
        }

        @Override
        public Fragment createFragment(int position) {
            if (position == 0) return new SongsListFragment();
            if (position == 1) return new ArtistsFragment();
            return new SongsListFragment();
        }

        @Override
        public int getItemCount() {
            return 2;
        }
    }

    // PLAYER ANIMATION AND UPDATES LOGIC -------------

    public void updateColors() {
        if (!RuntimeData.hasCoverColors) {
            return;
        }

        Scheme colors = XUtils.isDarkMode(activity) ? RuntimeData.darkColors : RuntimeData.lightColors;
        Scheme oldColors = XUtils.isDarkMode(activity) ? RuntimeData.oldDarkColors : RuntimeData.oldLightColors;
        if (colors == null) return;
        if (oldColors == null) oldColors = colors;

        effectiveOldColors = oldColors;

        boolean hasLive = LiveColors.primary != 0;
        int onTertiary = colors.colorOnTertiary;
        int tertiary = colors.colorTertiary;
        int oldOnTertiary = hasLive ? LiveColors.onTertiary : effectiveOldColors.colorOnTertiary;
        int oldTertiary = hasLive ? LiveColors.tertiary : effectiveOldColors.colorTertiary;
        int surface = isOledTheme ? 0xff000000 : colors.colorSurface;
        int oldSurface = isOledTheme ? 0xff000000 : (hasLive ? LiveColors.surface : effectiveOldColors.colorSurface);
        int surfaceContainer = isOledTheme ? 0xff050505 : colors.colorSurfaceContainer;
        int oldSurfaceContainer = isOledTheme ? 0xff050505 : (hasLive ? LiveColors.surfaceContainer : effectiveOldColors.colorSurfaceContainer);
        int outline = colors.colorOutline;
        int oldOutline = hasLive ? LiveColors.outline : effectiveOldColors.colorOutline;
        int primary = colors.colorPrimary;
        int oldPrimary = hasLive ? LiveColors.primary : effectiveOldColors.colorPrimary;
        int onPrimary = colors.colorOnPrimary;
        int oldOnPrimary = hasLive ? LiveColors.onPrimary : effectiveOldColors.colorOnPrimary;
        int onSurfaceContainer = isOledTheme ? colors.colorOnSurface : colors.colorOnSurfaceContainer;
        int oldOnSurfaceContainer = isOledTheme ? (hasLive ? LiveColors.onSurface : effectiveOldColors.colorOnSurface) : (hasLive ? LiveColors.onSurfaceContainer : effectiveOldColors.colorOnSurfaceContainer);
        int onSurface = colors.colorOnSurface;
        int oldOnSurface = hasLive ? LiveColors.onSurface : effectiveOldColors.colorOnSurface;

        int[][] states = new int[][] {
                new int[] { android.R.attr.state_checked },
                new int[] { -android.R.attr.state_checked }
        };

        binding.gradientView.setColors(surface, onPrimary, onTertiary);

        Drawable nextBg = binding.expandedPlayer.nextButton.getBackground();
        Drawable favBg = binding.expandedPlayer.favoriteButton.getBackground();
        Drawable saveBg = binding.expandedPlayer.saveButton.getBackground();
        Drawable prevBg = binding.expandedPlayer.previousButton.getBackground();

        GradientDrawable d3 = (GradientDrawable) binding.expandedPlayer.songInfoText.getBackground();

        MaterialShapeDrawable d = (MaterialShapeDrawable) binding.expandedPlayer.floatingToolbarLayout.getBackground();

        XSeekbar seekbar = binding.expandedPlayer.songSeekbar;

        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(500);
        va.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            int iop = XUtils.interpolateColor(oldOnPrimary, onPrimary, f);
            int ip = XUtils.interpolateColor(oldPrimary, primary, f);
            int iot = XUtils.interpolateColor(oldOnTertiary, onTertiary, f);
            int it = XUtils.interpolateColor(oldTertiary, tertiary, f);
            int is = XUtils.interpolateColor(oldSurface, surface, f);
            int isc = XUtils.interpolateColor(oldSurfaceContainer, surfaceContainer, f);
            int io = XUtils.interpolateColor(oldOutline, outline, f);
            int iosc = XUtils.interpolateColor(oldOnSurfaceContainer, onSurfaceContainer, f);
            int ios = XUtils.interpolateColor(oldOnSurface, onSurface, f);

            LiveColors.primary = ip;
            LiveColors.onPrimary = iop;
            LiveColors.tertiary = it;
            LiveColors.onTertiary = iot;
            LiveColors.surface = is;
            LiveColors.surfaceContainer = isc;
            LiveColors.outline = io;
            LiveColors.onSurface = ios;
            LiveColors.onSurfaceContainer = iosc;

            binding.expandedPlayer.toggleView.setShapeColor(ip);
            binding.expandedPlayer.toggleView.setIconColor(iop);
            binding.lyricsView.setLyricColor(ios);
            binding.placeholderLyricsText.setTextColor(ios);

            binding.expandedPlayer.nextButton.setIconColorFilter(ip);
            binding.expandedPlayer.favoriteButton.setIconColorFilter(ip);
            binding.expandedPlayer.saveButton.setIconColorFilter(ip);
            binding.expandedPlayer.previousButton.setIconColorFilter(ip);

            nextBg.setColorFilter(new PorterDuffColorFilter(iop, PorterDuff.Mode.SRC_IN));
            favBg.setColorFilter(new PorterDuffColorFilter(iop, PorterDuff.Mode.SRC_IN));
            saveBg.setColorFilter(new PorterDuffColorFilter(iop, PorterDuff.Mode.SRC_IN));
            prevBg.setColorFilter(new PorterDuffColorFilter(iop, PorterDuff.Mode.SRC_IN));

            playerSurface = is;

            binding.miniPlayer.setSheetBackgroundColor(is);
            binding.lyricsContainer.setBackgroundColor(playerSurface);

            binding.expandedPlayer.songInfoLayout.setColor(isc);

            binding.collapsedPlayer.musicProgress.setIndicatorColor(ip);
            seekbar.setColor(ip);

            binding.collapsedPlayer.action.setIconTint(ColorStateList.valueOf(iop));
            binding.collapsedPlayer.action.setBackgroundColor(ip);
            binding.collapsedPlayer.action.setRippleColor(ColorStateList.valueOf(ColorUtils.setAlphaComponent(io, 100)));

            d.setFillColor(ColorStateList.valueOf(isc));

            int[] bgColors = new int[] {
                    ip,
                    iop
            };

            int[] iconColors = new int[] {
                    iop,
                    iosc
            };

            binding.expandedPlayer.lyricsButton.setIconTint(isOledTheme? ColorStateList.valueOf(0xffbdbdbd) : new ColorStateList(states, iconColors));
            binding.expandedPlayer.lyricsButton.setRippleColor(ColorStateList.valueOf(io));
            binding.expandedPlayer.lyricsButton.setBackgroundTintList(isOledTheme? ColorStateList.valueOf(iop) : new ColorStateList(states, bgColors));

            binding.expandedPlayer.repeatModeButton.setIconTint(isOledTheme? ColorStateList.valueOf(0xffbdbdbd) : new ColorStateList(states, iconColors));
            binding.expandedPlayer.repeatModeButton.setRippleColor(ColorStateList.valueOf(io));
            binding.expandedPlayer.repeatModeButton.setBackgroundTintList(isOledTheme? ColorStateList.valueOf(iop) : new ColorStateList(states, bgColors));

            binding.expandedPlayer.shuffleModeButton.setIconTint(isOledTheme? ColorStateList.valueOf(0xffbdbdbd) : new ColorStateList(states, iconColors));
            binding.expandedPlayer.shuffleModeButton.setRippleColor(ColorStateList.valueOf(io));
            binding.expandedPlayer.shuffleModeButton.setBackgroundTintList(isOledTheme? ColorStateList.valueOf(iop) : new ColorStateList(states, bgColors));

            binding.expandedPlayer.playQueueButton.setIconTint(isOledTheme? ColorStateList.valueOf(0xffbdbdbd) : new ColorStateList(states, iconColors));
            binding.expandedPlayer.playQueueButton.setRippleColor(ColorStateList.valueOf(io));
            binding.expandedPlayer.playQueueButton.setBackgroundTintList(isOledTheme? ColorStateList.valueOf(iop) : new ColorStateList(states, bgColors));

            binding.expandedPlayer.sleepTimerButton.setIconTint(isOledTheme? ColorStateList.valueOf(0xffbdbdbd) : new ColorStateList(states, iconColors));
            binding.expandedPlayer.sleepTimerButton.setRippleColor(ColorStateList.valueOf(io));
            binding.expandedPlayer.sleepTimerButton.setBackgroundTintList(isOledTheme? ColorStateList.valueOf(iop) : new ColorStateList(states, bgColors));

            binding.expandedPlayer.speedButton.setIconTint(isOledTheme? ColorStateList.valueOf(0xffbdbdbd) : new ColorStateList(states, iconColors));
            binding.expandedPlayer.speedButton.setRippleColor(ColorStateList.valueOf(io));
            binding.expandedPlayer.speedButton.setBackgroundTintList(isOledTheme? ColorStateList.valueOf(iop) : new ColorStateList(states, bgColors));

            binding.expandedPlayer.artistBigTitle.setTextColor(iosc);
            binding.expandedPlayer.songBigTitle.setTextColor(ios);

            binding.collapsedPlayer.title.setTextColor(ios);
            binding.collapsedPlayer.subtitle.setTextColor(io);

            binding.expandedPlayer.currentDurationText.setTextColor(iosc);
            binding.expandedPlayer.totalDurationText.setTextColor(iosc);
            binding.expandedPlayer.songInfoText.setTextColor(iosc);
            if (liveColorsUpdateListener != null) {
                liveColorsUpdateListener.run();
            }
        });
        va.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;

            @Override
            public void onAnimationCancel(Animator animation) {
                        canceled = true;
                    }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!canceled) {
                    effectiveOldColors = colors;
                    if (liveColorsUpdateListener != null) {
                        liveColorsUpdateListener.run();
                    }
                }
            }
        });
        if (colorAnimator != null) {
            colorAnimator.cancel();
        }

        colorAnimator = va;
        va.start();
    }

    private boolean hasActiveMedia() {
        return (activity.getController() != null && activity.getController().getMediaItemCount() > 0)
                || (CallbackInterface.service() != null && CallbackInterface.service().isAnythingPlaying());
    }

    public String resolveActiveSongPath(int pos) {
        Song song = resolveActiveSong(pos);
        if (song != null && song.path != null) return song.path;
        if (activity.getController() != null && activity.getController().getMediaItemCount() > 0) {
            int targetPos = pos;
            if (targetPos == -1) targetPos = activity.getController().getCurrentMediaItemIndex();
            if (targetPos >= 0 && targetPos < activity.getController().getMediaItemCount()) {
                androidx.media3.common.MediaItem item = activity.getController().getMediaItemAt(targetPos);
                if (item.mediaId != null && !item.mediaId.isEmpty()) return item.mediaId;
                if (item.localConfiguration != null && item.localConfiguration.uri != null) {
                    return item.localConfiguration.uri.getPath();
                }
            }
        }
        return null;
    }

    private Song resolveActiveSong(int pos) {
        if (!hasActiveMedia()) return null;
        int targetPos = pos;
        if (targetPos == -1) {
            if (activity.getController() != null && activity.getController().getMediaItemCount() > 0) {
                targetPos = activity.getController().getCurrentMediaItemIndex();
            } else if (CallbackInterface.service() != null && CallbackInterface.service().isAnythingPlaying()) {
                targetPos = CallbackInterface.service().getCurrentPosition();
            }
        }
        if (targetPos < 0) return null;
        if (CallbackInterface.service() != null) {
            Song active = CallbackInterface.service().getSongAt(targetPos);
            if (active != null) return active;
        }
        if (activity.getController() != null && targetPos < activity.getController().getMediaItemCount()) {
            androidx.media3.common.MediaItem item = activity.getController().getMediaItemAt(targetPos);
            String mediaPath = item.mediaId;
            if ((mediaPath == null || mediaPath.isEmpty()) && item.localConfiguration != null && item.localConfiguration.uri != null) {
                mediaPath = item.localConfiguration.uri.getPath();
            }
            if (mediaPath != null && RuntimeData.songs != null) {
                for (Song s : RuntimeData.songs) {
                    if (Objects.equals(s.path, mediaPath)) return s;
                }
            }
        }
        return null;
    }

    public void updateContent(int position, boolean isResuming) {
        restoreRepeatButton();
        restoreShuffleButton();
        if (position == -1 && !hasActiveMedia()) {
            return;
        }
        if (position == -1) {
            if (activity.getController() != null && activity.getController().getMediaItemCount() > 0) {
                position = activity.getController().getCurrentMediaItemIndex();
            } else if (CallbackInterface.service() != null) {
                position = CallbackInterface.service().getCurrentPosition();
            }
        }
        syncPlayerUI(position, isResuming);
        String songPath = resolveActiveSongPath(position);
        if (songPath != null && !songPath.isEmpty()) {
            loadLyrics(songPath);
        }
        if (isResuming) {
            boolean isPlaying = (activity.getController() != null && activity.getController().isPlaying())
                    || (CallbackInterface.service() != null && CallbackInterface.service().isPlaying());
            if (isPlaying)
                binding.expandedPlayer.toggleView.forcePlayState();
            else
                binding.expandedPlayer.toggleView.forcePauseState();
            binding.collapsedPlayer.action.setPlaying(isPlaying, false);
        }
    }

    public void syncPlayerUI(int position, boolean isResuming) {
        updateMaxValue(position, isResuming);
        updateCoverPager(position);
        Song activeSong = resolveActiveSong(position);
        if (activeSong != null) {
            binding.collapsedPlayer.title.setText(activeSong.title);
            binding.collapsedPlayer.subtitle.setText(activeSong.artist);
        } else if (activity.getController() != null && activity.getController().getCurrentMediaItem() != null) {
            androidx.media3.common.MediaMetadata metadata = activity.getController().getCurrentMediaItem().mediaMetadata;
            if (metadata != null) {
                if (metadata.title != null) binding.collapsedPlayer.title.setText(metadata.title);
                if (metadata.artist != null) binding.collapsedPlayer.subtitle.setText(metadata.artist);
            }
        }
        if (!isResuming) {
            binding.expandedPlayer.artistBigTitle.animate().alpha(0f).translationX(-20f).setDuration(100).start();
            binding.expandedPlayer.songBigTitle.animate().alpha(0f).translationX(-20f).setDuration(100).start();
            binding.expandedPlayer.totalDurationText.animate().alpha(0f).translationX(-20f).setDuration(100).start();
            binding.expandedPlayer.currentDurationText.animate().alpha(0f).translationX(-20f).setDuration(100).start();
            binding.expandedPlayer.songInfoText.animate().alpha(0f).setDuration(100).start();
            handler = new Handler(Looper.getMainLooper());
            handler.postDelayed(() -> {
                updateSongInfoLayout(position, true);
                binding.expandedPlayer.totalDurationText.setTranslationX(20f);
                binding.expandedPlayer.currentDurationText.setTranslationX(20f);
                binding.expandedPlayer.songBigTitle.setTranslationX(20f);
                binding.expandedPlayer.artistBigTitle.setTranslationX(20f);
            }, 110);

        } else {
            updateTexts(position, false);
            updateSongInfoLayout(position, !isResuming);
        }
    }

    public void updateMaxValue(int pos, boolean isRestoring) {
        Song activeSong = resolveActiveSong(pos);
        if (activeSong != null && activeSong.duration > 0) {
            int max = (int) activeSong.duration;
            binding.expandedPlayer.songSeekbar.setMax(max);
            binding.collapsedPlayer.musicProgress.setMax(max);
            return;
        }
        if (activity.getController() != null && activity.getController().getDuration() > 0) {
            int max = (int) activity.getController().getDuration();
            binding.expandedPlayer.songSeekbar.setMax(max);
            binding.collapsedPlayer.musicProgress.setMax(max);
        }
    }

    public void updateTexts(int pos, boolean isRestoring) {
        Song activeSong = resolveActiveSong(pos);
        if (activeSong != null) {
            if (activeSong.duration > 0) {
                binding.expandedPlayer.totalDurationText.setText(activeSong.getFormattedDuration());
            } else if (activity.getController() != null && activity.getController().getDuration() > 0) {
                binding.expandedPlayer.totalDurationText.setText(XUtils.millisecondsToDuration(activity.getController().getDuration()));
            }
            binding.expandedPlayer.artistBigTitle.setText(activeSong.artist);
            binding.expandedPlayer.songBigTitle.setText(activeSong.title);
        } else if (activity.getController() != null && activity.getController().getCurrentMediaItem() != null) {
            androidx.media3.common.MediaMetadata metadata = activity.getController().getCurrentMediaItem().mediaMetadata;
            if (metadata != null) {
                if (metadata.title != null) binding.expandedPlayer.songBigTitle.setText(metadata.title);
                if (metadata.artist != null) binding.expandedPlayer.artistBigTitle.setText(metadata.artist);
            }
            long duration = activity.getController().getDuration();
            if (duration > 0) {
                binding.expandedPlayer.totalDurationText.setText(XUtils.millisecondsToDuration(duration));
            }
        }
    }

    private void updateSongInfoLayout(int pos, boolean animate) {
        final String path = resolveActiveSongPath(pos);
        if (path == null || path.isEmpty()) {
            return;
        }
        final long requestId = ++metadataRequestId;
        metadataExecutor.execute(() -> {
            String mime = "Unknown";
            int kbps = -1;
            String sampleRate = "Unknown";
            try {
                mime = XUtils.getAudioCodec(activity, Uri.fromFile(new File(path)));
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                mmr.setDataSource(path);
                String br = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE);
                String sr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE);
                mmr.release();
                if (br != null) {
                    kbps = Math.abs(Integer.parseInt(br) / 1000);
                }
                if (sr != null) {
                    int hz = Integer.parseInt(sr);
                    sampleRate = hz >= 1000 ? (hz / 1000f) + " kHz" : hz + " Hz";
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            final String finalMime = mime;
            final int finalKbps = kbps;
            final String finalSampleRate = sampleRate;
            binding.expandedPlayer.songInfoText.post(() -> {
                if (requestId != metadataRequestId) {
                    return;
                }
                String text = finalKbps > 0 ? finalMime + " • " + finalKbps + " kbps • " + finalSampleRate : finalMime + " • " + finalSampleRate;
                binding.expandedPlayer.songInfoText.setText(text);
                float effectiveWidth = Math.min(binding.expandedPlayer.songInfoText.getPaint().measureText(binding.expandedPlayer.songInfoText.getText().toString())  + binding.expandedPlayer.songInfoText.getPaddingLeft() + binding.expandedPlayer.songInfoText.getPaddingRight(), binding.expandedPlayer.songInfoText.getWidth());
                binding.expandedPlayer.songInfoLayout.update(effectiveWidth);
                updateTexts(pos, !animate);
                binding.expandedPlayer.songInfoText.post(binding.miniPlayer::requestLayout);
                binding.expandedPlayer.artistBigTitle.animate().alpha(1f).translationX(0f).setDuration(120).start();
                binding.expandedPlayer.songBigTitle.animate().alpha(1f).translationX(0f).setDuration(120).start();
                binding.expandedPlayer.currentDurationText.animate().alpha(1f).translationX(0f).setDuration(120).start();
                binding.expandedPlayer.totalDurationText.animate().alpha(1f).translationX(0f).setDuration(120).start();
                if (animate) binding.expandedPlayer.songInfoText.animate().alpha(1f).setDuration(120).start();
            });
        });
    }

    private void updateCoverPager(int index) {
        if (activity.isDestroyed() || activity.isFinishing()) return;
        Song activeSong = resolveActiveSong(index);
        if (activeSong != null) {
            binding.collapsedPlayer.cover.load(activeSong.getArtworkUri());
        } else if (activity.getController() != null && activity.getController().getCurrentMediaItem() != null) {
            androidx.media3.common.MediaMetadata metadata = activity.getController().getCurrentMediaItem().mediaMetadata;
            if (metadata != null && metadata.artworkUri != null) {
                binding.collapsedPlayer.cover.load(metadata.artworkUri);
            }
        }
    }

    public void updateTopProgress(float progress) {
        binding.collapsedPlayer.title.setAlpha(Math.max(0f, 1f - progress * 5));
        binding.collapsedPlayer.subtitle.setAlpha(Math.max(0f, 1f - progress * 5));
        binding.collapsedPlayer.action.setAlpha(Math.max(0f, 1f - progress * 5));
        binding.collapsedPlayer.musicProgress.setAlpha(Math.max(0f, 1f - progress * 100));
        binding.expandedPlayer.getRoot().setAlpha(Math.max(0f, (float) Math.pow(progress, 5)));
    }

    public void restoreCoverExpansion() {
        ViewKt.doOnLayout(binding.collapsedPlayer.cover, v -> {
            binding.collapsedPlayer.cover.setExpansionProgress(binding.miniPlayer.getSlideOffset());

            return Unit.INSTANCE;
        });
    }

    public void maybeRestoreUIState() {
        restoreRepeatButton();
        restoreShuffleButton();
        boolean isAnythingPlaying = (activity.getController() != null && (activity.getController().isPlaying() || activity.getController().getMediaItemCount() > 0))
                || (CallbackInterface.service() != null && CallbackInterface.service().isAnythingPlaying());

        if (isDataSaved()) {
            int savedState = getSavedLayoutState();

            ViewKt.doOnLayout(binding.bottomNavigation, v -> {
                ViewKt.doOnLayout(binding.tabLayout, v2 -> {
                    binding.miniPlayer.setFloatingMargins(sideMargins, savedState >= 4 ? XUtils.getNavigationBarHeight(activity) : bottomMargin);
                    setLayoutState(savedState, "restore state - savedInstance");
                    updateColors();

                    return Unit.INSTANCE;
                });
                return Unit.INSTANCE;
            });

            if (isAnythingPlaying) {
                try {
                    int pos = activity.getController() != null ? activity.getController().getCurrentMediaItemIndex() : (CallbackInterface.service() != null ? CallbackInterface.service().getCurrentPosition() : -1);
                    String activePath = resolveActiveSongPath(pos);
                    if (activePath != null && !activePath.isEmpty()) {
                        loadLyrics(activePath);
                    }
                    syncPlayerUI(pos, true);
                    if (CallbackInterface.mlFrag() != null) CallbackInterface.mlFrag().updateActiveSong(activePath);
                    if (CallbackInterface.srFrag() != null) CallbackInterface.srFrag().updateActiveSong(activePath);

                    boolean playing = activity.getController() != null ? activity.getController().isPlaying() : (CallbackInterface.service() != null && CallbackInterface.service().isPlaying());
                    activity.runOnUiThread(() -> {
                        if (CallbackInterface.mlFrag() != null) CallbackInterface.mlFrag().updateVumeter(playing);
                        if (CallbackInterface.srFrag() != null) CallbackInterface.srFrag().updateVumeter(playing);
                    });
                    if (playing) binding.expandedPlayer.toggleView.forcePlayState();
                    else binding.expandedPlayer.toggleView.forcePauseState();
                    binding.expandedPlayer.songSeekbar.setAnimate(playing);
                    binding.collapsedPlayer.action.setPlaying(playing, false);
                } catch (Exception e) {
                    Log.e("UIManager", "Error syncing player UI during restore with saved data", e);
                }
            }

            markDataAsSaved(false);
        } else if (isAnythingPlaying) {
            ViewKt.doOnLayout(binding.bottomNavigation, v -> {
                ViewKt.doOnLayout(binding.tabLayout, v2 -> {
                    binding.miniPlayer.setFloatingMargins(sideMargins, bottomMargin);
                    setLayoutState(LAYOUT_STATE_EXPOSE_FULL, true, "restore state - service");
                    updateColors();
                    return Unit.INSTANCE;
                });
                return Unit.INSTANCE;
            });

            try {
                int pos = activity.getController() != null ? activity.getController().getCurrentMediaItemIndex() : (CallbackInterface.service() != null ? CallbackInterface.service().getCurrentPosition() : -1);
                String activePath = resolveActiveSongPath(pos);
                if (activePath != null && !activePath.isEmpty()) {
                    loadLyrics(activePath);
                }
                syncPlayerUI(pos, true);
                if (CallbackInterface.mlFrag() != null) CallbackInterface.mlFrag().updateActiveSong(activePath);
                if (CallbackInterface.srFrag() != null) CallbackInterface.srFrag().updateActiveSong(activePath);
                boolean playing = activity.getController() != null ? activity.getController().isPlaying() : (CallbackInterface.service() != null && CallbackInterface.service().isPlaying());
                activity.runOnUiThread(() -> {
                    if (CallbackInterface.mlFrag() != null) CallbackInterface.mlFrag().updateVumeter(playing);
                    if (CallbackInterface.srFrag() != null) CallbackInterface.srFrag().updateVumeter(playing);
                });
                if (playing) binding.expandedPlayer.toggleView.forcePlayState();
                else binding.expandedPlayer.toggleView.forcePauseState();
                binding.expandedPlayer.songSeekbar.setAnimate(playing);
                binding.collapsedPlayer.action.setPlaying(playing, false);
            } catch (Exception e) {
                Log.e("UIManager", "Error syncing player UI during restore from service", e);
            }
        } else {
            ViewKt.doOnLayout(binding.bottomNavigation, v -> {
                ViewKt.doOnLayout(binding.tabLayout, v2 -> {
                    binding.miniPlayer.setFloatingMargins(sideMargins, bottomMargin);
                    setLayoutState(LAYOUT_STATE_EXPOSE_TABS_BNV, true, "restore state - null");

                    return Unit.INSTANCE;
                });
                return Unit.INSTANCE;
            });
        }
    }

    private void restoreShuffleButton() {
        if (activity == null || activity.getController() == null) return;
        boolean shuffled = CallbackInterface.service() != null
                ? CallbackInterface.service().isQueueShuffled()
                : activity.getController().getShuffleModeEnabled();
        binding.expandedPlayer.shuffleModeButton.setIconResource(shuffled ? R.drawable.ic_shuffle : R.drawable.ic_shuffle_off);
        binding.expandedPlayer.shuffleModeButton.setChecked(shuffled);
    }

    private void restoreRepeatButton() {
        if (activity == null || activity.getController() == null) return;
        switch (activity.getController().getRepeatMode()) {
            case Player.REPEAT_MODE_ALL -> {
                binding.expandedPlayer.repeatModeButton.setIconResource(R.drawable.ic_repeat);
                binding.expandedPlayer.repeatModeButton.setChecked(true);
            }
            case Player.REPEAT_MODE_ONE -> {
                binding.expandedPlayer.repeatModeButton.setIconResource(R.drawable.ic_repeat_one);
                binding.expandedPlayer.repeatModeButton.setChecked(true);
            }
            case Player.REPEAT_MODE_OFF -> {
                binding.expandedPlayer.repeatModeButton.setIconResource(R.drawable.ic_repeat_off);
                binding.expandedPlayer.repeatModeButton.setChecked(false);
            }
            default -> {
                throw new IllegalStateException("Player repeat mode:" + String.valueOf(activity.getController().getRepeatMode()) + " not handled");
            }
        }
    }

    public void saveState() {
        if (activity.getController() != null) {
            setSavedLastPosition(activity.getController().getCurrentMediaItemIndex());
        }
        computeState();
        saveLayoutState(layoutState);
        setBnvHidden(bnvHidden);
        setSavedBnvPosition(activity.getBinding().bottomNavigation.getSelectedItemId());
    }

    public void loadLyrics(String path) {
        if (path == null || path.isEmpty()) {
            binding.lyricsView.post(() -> {
                binding.lyricsView.setLyrics(null, 0);
                MaterialFadeThrough mft = new MaterialFadeThrough();
                mft.setDuration(300);
                TransitionManager.beginDelayedTransition(binding.containerRoot);
                binding.lyricsView.setVisibility(View.GONE);
                binding.lyricsPlaceholder.setVisibility(View.VISIBLE);
            });
            return;
        }
        LyricsExtractor.extract(path, lyrics -> {
            if (lyrics != null && !lyrics.isEmpty()) {
                LRCParser.parse(lyrics, result -> {
                    binding.lyricsView.post(() -> {
                        binding.lyricsView.setLyrics(result.lines(), lyrics.hashCode());
                        binding.lyricsView.setListener(UIManager.this);

                        MaterialFadeThrough mft = new MaterialFadeThrough();
                        mft.setDuration(300);
                        TransitionManager.beginDelayedTransition(binding.containerRoot);
                        binding.lyricsPlaceholder.setVisibility(View.GONE);
                        binding.lyricsView.setVisibility(View.VISIBLE);
                    });
                });
            } else {
                binding.lyricsView.post(() -> {
                    binding.lyricsView.setLyrics(null, 0);
                    MaterialFadeThrough mft = new MaterialFadeThrough();
                    mft.setDuration(300);
                    TransitionManager.beginDelayedTransition(binding.containerRoot);
                    binding.lyricsView.setVisibility(View.GONE);
                    binding.lyricsPlaceholder.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    @Override
    public void onSeekRequested(long ms) {
        if (activity.getController() != null) {
            activity.getController().seekTo(ms);
        }
    }

    public void loadSettings() {
        isOledTheme = XUtils.isDarkMode(activity) && DataManager.isOledThemeEnabled();
        if (isOledTheme) binding.gradientView.setVisibility(View.GONE);
        isBlurOn = DataManager.isBlurOn();
        if (XUtils.areBlursOrDynamicColorsSupported() && !isBlurOn) binding.Coordinator.setRenderEffect(null);
        binding.expandedPlayer.songSeekbar.setStyle(DataManager.isExpressiveSeekbarEnabled()? XSeekbar.STYLE_EXPRESSIVE : XSeekbar.STYLE_MATERIAL);
        updateFontConfig();
    }

    public void updateLyrics() {
        binding.lyricsView.setStaticScroll(DataManager.getStaticScrollState());
        binding.lyricsView.setEnableSparkles(DataManager.getUseSparklesState());
        binding.lyricsView.setLyricAnticipation(DataManager.getLyricsAnticipationState());
        binding.gradientView.setVisibility((DataManager.sp.getBoolean("enable_lyrics_gradient", false) && !isOledTheme )? View.VISIBLE : View.GONE);
        binding.lyricsView.setEnableBlurs(DataManager.getLyricsBlurState());
        binding.lyricsView.setUseSystemFont(DataManager.getUseLyricsSystemFont());
        binding.lyricsView.setTextSize((float) DataManager.getLyricsSize());
        binding.lyricsView.setLyricsOffset(DataManager.getLyricsOffset());
        updateFontConfig();
    }

    public void updateFontConfig() {
        String fontConfig = "'wdth' " + 100 + ", " + "'wght' " + DataManager.getLyricsWeight() + ", " + "'opsz' " + 18 + ", " + "'GRAD' " + 0 + ", " + "'ROND' " + (DataManager.getRoundedLyricsState() ? 100 : 0) + ", " + "'slnt' " + 0;
        binding.lyricsView.setFontConfig(fontConfig);
    }

    public void updateRepeatButton(int repeatMode) {
        if (activity == null) return;
        this.repeatMode = repeatMode;
        switch (repeatMode) {
            case Player.REPEAT_MODE_ALL -> {
                binding.expandedPlayer.repeatModeButton.setIconResource(R.drawable.ic_repeat);
                binding.expandedPlayer.repeatModeButton.setChecked(true);
            }
            case Player.REPEAT_MODE_ONE -> {
                binding.expandedPlayer.repeatModeButton.setIconResource(R.drawable.ic_repeat_one);
                binding.expandedPlayer.repeatModeButton.setChecked(true);
            }
            case Player.REPEAT_MODE_OFF -> {
                binding.expandedPlayer.repeatModeButton.setIconResource(R.drawable.ic_repeat_off);
                binding.expandedPlayer.repeatModeButton.setChecked(false);
            }
            default -> {
                throw new IllegalStateException("Player repeat mode:" + String.valueOf(activity.getController().getRepeatMode()) + " not handled");
            }
        }
    }

    public void updateShuffleButton(boolean shuffleEnabled) {
        if (activity == null) return;
        this.shuffleEnabled = shuffleEnabled;
        activity.runOnUiThread(() -> {
            binding.expandedPlayer.shuffleModeButton.setIconResource(shuffleEnabled ? R.drawable.ic_shuffle : R.drawable.ic_shuffle_off);
            binding.expandedPlayer.shuffleModeButton.setChecked(shuffleEnabled);
            notifyQueueOrderChanged();
        });
    }
}
