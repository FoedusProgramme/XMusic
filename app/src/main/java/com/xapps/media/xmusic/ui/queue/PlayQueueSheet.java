package com.xapps.media.xmusic.ui.queue;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RoundRectShape;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.listitem.ListItemCardView;
import com.google.android.material.listitem.ListItemLayout;
import com.google.android.material.listitem.SwipeableListItem;
import com.google.android.material.snackbar.Snackbar;
import com.xapps.media.xmusic.R;
import com.xapps.media.xmusic.activity.RootActivity;
import com.xapps.media.xmusic.callback.CallbackInterface;
import com.xapps.media.xmusic.data.DataManager;
import com.xapps.media.xmusic.data.LiveColors;
import com.xapps.media.xmusic.databinding.ItemPlayQueueBinding;
import com.xapps.media.xmusic.databinding.LayoutPlayQueueSheetBinding;
import com.xapps.media.xmusic.databinding.LayoutQueueItemPopupBinding;
import com.xapps.media.xmusic.fastscroll.FastScrollerBuilder;
import com.xapps.media.xmusic.models.Song;
import com.xapps.media.xmusic.utils.MaterialColorUtils;
import com.xapps.media.xmusic.utils.XUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PlayQueueSheet {

    private final RootActivity activity;
    private final LayoutPlayQueueSheetBinding binding;
    private final BottomSheetDialog dialog;
    private final LinearLayoutManager layoutManager;
    private final QueueAdapter adapter;
    private final ItemTouchHelper itemTouchHelper;
    private final ArrayList<Song> songs = new ArrayList<>();
    private final QueueColors colors = new QueueColors();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FrameLayout bottomSheetView;
    private Drawable thumbDrawable;
    private Drawable cloverDrawable;
    private GradientDrawable topScrimDrawable;
    private GradientDrawable bottomScrimDrawable;
    private int currentIndex = -1;
    private boolean isPlaying = false;
    private int dragStartPos = RecyclerView.NO_POSITION;
    private int dragCurrentPos = RecyclerView.NO_POSITION;
    private int shuffleAnimGeneration = 0;
    private boolean internalShuffleChange = false;
    private PopupWindow activePopup;
    private Snackbar activeSnackbar;
    private boolean dismissStarted = false;

    private static final class QueueColors {
        int primary;
        int onPrimary;
        int surfaceContainer;
        int cardSurface;
        int activeCardSurface;
        int popupSurface;
        int snackbarSurface;
        int buttonContainer;
        int onButtonContainer;
        int onSurface;
        int outline;
        int error;
        int onError;

        void refresh(RootActivity context) {
            boolean useLive = LiveColors.primary != 0;
            primary = useLive ? LiveColors.primary : MaterialColorUtils.colorPrimary;
            onPrimary = useLive ? LiveColors.onPrimary : MaterialColorUtils.colorOnPrimary;
            int baseSurface = useLive ? LiveColors.surface : MaterialColorUtils.colorSurface;
            surfaceContainer = useLive ? LiveColors.surfaceContainer : MaterialColorUtils.colorSurfaceContainer;
            onSurface = useLive ? LiveColors.onSurface : MaterialColorUtils.colorOnSurface;
            outline = useLive ? LiveColors.outline : MaterialColorUtils.colorOutline;
            cardSurface = useLive
                    ? baseSurface
                    : MaterialColorUtils.colorSurfaceContainerLow;
            activeCardSurface = useLive
                    ? ColorUtils.blendARGB(LiveColors.surfaceContainer, primary, 0.18f)
                    : MaterialColorUtils.colorPrimaryContainer;
            popupSurface = useLive
                    ? ColorUtils.blendARGB(LiveColors.surfaceContainer, onSurface, 0.08f)
                    : MaterialColorUtils.colorSurfaceContainerHigh;
            snackbarSurface = useLive
                    ? ColorUtils.blendARGB(LiveColors.surfaceContainer, onSurface, 0.14f)
                    : MaterialColorUtils.colorSurfaceContainerHighest;
            buttonContainer = useLive
                    ? ColorUtils.blendARGB(LiveColors.surfaceContainer, primary, 0.22f)
                    : MaterialColorUtils.colorSecondaryContainer;
            onButtonContainer = useLive ? onSurface : MaterialColorUtils.colorOnSecondaryContainer;
            error = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0xFFB3261E);
            onError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnError, Color.WHITE);
        }
    }

    public static void show(@Nullable RootActivity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        new PlayQueueSheet(activity).present();
    }

    private PlayQueueSheet(@NonNull RootActivity activity) {
        this.activity = activity;
        this.colors.refresh(activity);
        this.binding = LayoutPlayQueueSheetBinding.inflate(activity.getLayoutInflater());
        this.dialog = new BottomSheetDialog(activity, R.style.ThemeOverlay_XMusic_BottomSheetDialog);
        this.layoutManager = new LinearLayoutManager(activity);
        this.adapter = new QueueAdapter();
        this.itemTouchHelper = new ItemTouchHelper(new DragCallback());

        loadInitialQueue();
        setupSheetLayout();
        setupRecyclerAndFastScroller();
        setupHeaderActions();
        applyPalette();
    }

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
            refreshActiveStateFromPlayer();
        }

        @Override
        public void onIsPlayingChanged(boolean playing) {
            isPlaying = playing;
            updateVisibleActiveRows();
        }
    };

    private final Runnable liveColorsObserver = this::onLiveColorsUpdated;

    private final Runnable queueOrderObserver = this::onQueueOrderUpdated;

    private void onQueueOrderUpdated() {
        if (dismissStarted || !dialog.isShowing() || internalShuffleChange) return;
        animateQueueOrderTransition(null);
    }

    private void onLiveColorsUpdated() {
        if (dismissStarted || !dialog.isShowing()) return;
        colors.refresh(activity);
        applyPalette();
        updateVisibleRowColors();
    }

    private void loadInitialQueue() {
        songs.clear();
        if (CallbackInterface.service() != null) {
            songs.addAll(CallbackInterface.service().getActiveQueue());
            currentIndex = CallbackInterface.service().resolveCurrentQueueIndex();
            isPlaying = CallbackInterface.service().isPlaying();
        }
        MediaController controller = activity.getController();
        if (controller != null && controller.getMediaItemCount() > 0) {
            int ctrlIdx = controller.getCurrentMediaItemIndex();
            if (ctrlIdx >= 0 && ctrlIdx < songs.size()) {
                currentIndex = ctrlIdx;
            }
            isPlaying = controller.isPlaying();
        }
    }

    private void setupSheetLayout() {
        dialog.setContentView(binding.getRoot());
        binding.springLayout.setAllowTopTouchOverScroll(false);

        int topPad = XUtils.convertToPx(activity, 14f);
        int baseBottomPad = XUtils.convertToPx(activity, 36f);
        int baseScrimHeight = XUtils.convertToPx(activity, 44f);

        ViewCompat.setOnApplyWindowInsetsListener(binding.bsContainer, (v, insets) -> {
            Insets sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.queueRecycler.setPadding(
                    0,
                    topPad,
                    0,
                    sysBars.bottom + baseBottomPad
            );
            ViewGroup.LayoutParams scrimLp = binding.bottomScrim.getLayoutParams();
            if (scrimLp != null && scrimLp.height != sysBars.bottom + baseScrimHeight) {
                scrimLp.height = sysBars.bottom + baseScrimHeight;
                binding.bottomScrim.setLayoutParams(scrimLp);
            }
            return insets;
        });

        BottomSheetBehavior<FrameLayout> rootBehavior = dialog.getBehavior();
        rootBehavior.setFitToContents(false);
        rootBehavior.setExpandedOffset(0);
        rootBehavior.setGestureInsetBottomIgnored(true);
        rootBehavior.setPeekHeight(0);
        rootBehavior.setSkipCollapsed(true);
        rootBehavior.setHideable(true);
        rootBehavior.setDraggable(true);
        rootBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);

        dialog.setOnShowListener(d -> {
            BottomSheetDialog sheetDialog = (BottomSheetDialog) d;
            bottomSheetView = sheetDialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheetView != null) {
                ViewGroup.LayoutParams lp = bottomSheetView.getLayoutParams();
                if (lp != null) {
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                    bottomSheetView.setLayoutParams(lp);
                }
                bottomSheetView.setBackgroundTintList(ColorStateList.valueOf(colors.surfaceContainer));
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottomSheetView);
                behavior.setFitToContents(false);
                behavior.setExpandedOffset(0);
                behavior.setGestureInsetBottomIgnored(true);
                behavior.setPeekHeight(0);
                behavior.setSkipCollapsed(true);
                behavior.setHideable(true);
                behavior.setDraggable(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);

                behavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
                    @Override
                    public void onStateChanged(@NonNull View sheet, int newState) {
                        if (newState == BottomSheetBehavior.STATE_HIDDEN || newState == BottomSheetBehavior.STATE_COLLAPSED) {
                            dialog.dismiss();
                        }
                    }

                    @Override
                    public void onSlide(@NonNull View sheet, float slideOffset) {
                    }
                });
            }
            ViewCompat.requestApplyInsets(binding.bsContainer);
            if (currentIndex > 0 && currentIndex < songs.size()) {
                binding.queueRecycler.post(() -> {
                    int centerOffset = Math.max(0, binding.queueRecycler.getHeight() / 3);
                    layoutManager.scrollToPositionWithOffset(currentIndex, centerOffset);
                });
            }
        });

        dialog.setOnDismissListener(d -> {
            if (dismissStarted) return;
            dismissStarted = true;
            dismissActivePopup(true);
            activity.getUIManager().setLiveColorsUpdateListener(null);
            activity.getUIManager().setQueueOrderChangedListener(null);
            MediaController controller = activity.getController();
            if (controller != null) {
                controller.removeListener(playerListener);
            }
            if (DataManager.isBlurOn() && XUtils.areBlursOrDynamicColorsSupported()) {
                XUtils.animateBlur(activity.getBinding().Coordinator, false, 50);
            }
        });
    }

    private void setupRecyclerAndFastScroller() {
        binding.queueRecycler.setLayoutManager(layoutManager);
        binding.queueRecycler.setAdapter(adapter);
        binding.queueRecycler.setHasFixedSize(false);
        itemTouchHelper.attachToRecyclerView(binding.queueRecycler);

        Drawable rawThumb = ContextCompat.getDrawable(activity, com.xapps.media.xmusic.fastscroll.R.drawable.afs_md2_thumb);
        thumbDrawable = rawThumb != null ? rawThumb.mutate() : null;

        Drawable rawClover = ContextCompat.getDrawable(activity, R.drawable.shape_clover);
        cloverDrawable = rawClover != null ? rawClover.mutate() : null;

        FastScrollerBuilder builder = new FastScrollerBuilder(binding.queueRecycler)
                .useMd2Style()
                .setPopupStyle(t -> {
                    t.setTextColor(colors.onButtonContainer);
                    t.setTextSize(XUtils.convertSpToPx(activity, 18f));
                    t.setGravity(Gravity.CENTER);
                    if (cloverDrawable != null) {
                        t.setBackground(cloverDrawable);
                    }
                })
                .setPopupTextProvider((view, position) -> {
                    if (position < 0 || position >= songs.size()) return "";
                    String title = songs.get(position).title;
                    if (title == null || title.isEmpty()) return "#";
                    return title.substring(0, 1).toUpperCase(Locale.getDefault());
                });
        if (thumbDrawable != null) {
            builder.setThumbDrawable(thumbDrawable);
        }
        builder.build();
    }

    private void setupHeaderActions() {
        updateSubtitleCount();

        binding.btnScrollToCurrent.setOnClickListener(v -> scrollToCurrentSmoothly());

        binding.btnShuffleQueue.setOnClickListener(v -> {
            if (songs.size() <= 1 || CallbackInterface.service() == null) return;
            dismissActivePopup(true);
            closeAllReveals();
            animateQueueOrderTransition(() -> {
                internalShuffleChange = true;
                try {
                    CallbackInterface.service().shuffleQueueKeepingCurrent();
                } finally {
                    internalShuffleChange = false;
                }
            });
        });
    }

    private void applyPalette() {
        if (bottomSheetView != null) {
            bottomSheetView.setBackgroundTintList(ColorStateList.valueOf(colors.surfaceContainer));
        }
        binding.dragHandle.setImageTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(colors.outline, 140)));
        binding.sheetTitle.setTextColor(colors.primary);
        binding.queueSubtitle.setTextColor(colors.outline);

        binding.btnScrollToCurrent.setBackgroundTintList(ColorStateList.valueOf(colors.buttonContainer));
        binding.btnScrollToCurrent.setIconTint(ColorStateList.valueOf(colors.onButtonContainer));

        binding.btnShuffleQueue.setBackgroundTintList(ColorStateList.valueOf(colors.primary));
        binding.btnShuffleQueue.setTextColor(colors.onPrimary);
        binding.btnShuffleQueue.setIconTint(ColorStateList.valueOf(colors.onPrimary));
        binding.btnShuffleQueue.setIconResource(R.drawable.ic_shuffle);

        if (thumbDrawable != null) {
            DrawableCompat.setTint(thumbDrawable, colors.primary);
        }
        if (cloverDrawable != null) {
            DrawableCompat.setTint(cloverDrawable, colors.buttonContainer);
        }

        int transparentBg = ColorUtils.setAlphaComponent(colors.surfaceContainer, 0);
        int[] topColors = new int[]{colors.surfaceContainer, transparentBg};
        int[] bottomColors = new int[]{colors.surfaceContainer, transparentBg};

        if (topScrimDrawable == null) {
            topScrimDrawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, topColors);
            binding.topScrim.setBackground(topScrimDrawable);
        } else {
            topScrimDrawable.setColors(topColors);
        }
        if (bottomScrimDrawable == null) {
            bottomScrimDrawable = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, bottomColors);
            binding.bottomScrim.setBackground(bottomScrimDrawable);
        } else {
            bottomScrimDrawable.setColors(bottomColors);
        }

        if (activeSnackbar != null && activeSnackbar.isShown()) {
            activeSnackbar.setBackgroundTint(colors.snackbarSurface);
            activeSnackbar.setTextColor(colors.onSurface);
            activeSnackbar.setActionTextColor(colors.primary);
        }
    }

    private void updateVisibleRowColors() {
        int count = binding.queueRecycler.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = binding.queueRecycler.getChildAt(i);
            RecyclerView.ViewHolder vh = binding.queueRecycler.getChildViewHolder(child);
            if (vh instanceof QueueViewHolder) {
                QueueViewHolder holder = (QueueViewHolder) vh;
                int pos = holder.getBindingAdapterPosition();
                holder.applyRowPalette();
                if (pos != RecyclerView.NO_POSITION) {
                    holder.bindActiveState(pos == currentIndex);
                }
            }
        }
    }

    private void present() {
        activity.getUIManager().setLiveColorsUpdateListener(liveColorsObserver);
        activity.getUIManager().setQueueOrderChangedListener(queueOrderObserver);
        MediaController controller = activity.getController();
        if (controller != null) {
            controller.addListener(playerListener);
        }
        if (DataManager.isBlurOn() && XUtils.areBlursOrDynamicColorsSupported()) {
            XUtils.animateBlur(activity.getBinding().Coordinator, true, 300);
        }
        dialog.show();
    }

    private void updateSubtitleCount() {
        int count = songs.size();
        String text = count == 1
                ? activity.getString(R.string.queue_song_count_one, count)
                : activity.getString(R.string.queue_song_count_many, count);
        binding.queueSubtitle.setText(text);
    }

    private int resolveCurrentIndex() {
        if (CallbackInterface.service() != null) {
            int svcIdx = CallbackInterface.service().resolveCurrentQueueIndex();
            if (svcIdx >= 0 && svcIdx < songs.size()) {
                return svcIdx;
            }
        }
        MediaController controller = activity.getController();
        if (controller != null && controller.getMediaItemCount() > 0) {
            int idx = controller.getCurrentMediaItemIndex();
            if (idx >= 0 && idx < songs.size()) {
                return idx;
            }
        }
        return currentIndex;
    }

    private void refreshActiveStateFromPlayer() {
        int newIdx = resolveCurrentIndex();
        MediaController controller = activity.getController();
        isPlaying = controller != null ? controller.isPlaying()
                : (CallbackInterface.service() != null && CallbackInterface.service().isPlaying());
        int oldIdx = currentIndex;
        currentIndex = newIdx;
        if (oldIdx != newIdx) {
            if (oldIdx >= 0 && oldIdx < songs.size()) {
                adapter.notifyItemChanged(oldIdx, Boolean.TRUE);
            }
            if (newIdx >= 0 && newIdx < songs.size()) {
                adapter.notifyItemChanged(newIdx, Boolean.TRUE);
            }
        } else {
            updateVisibleActiveRows();
        }
    }

    private void updateVisibleActiveRows() {
        int count = binding.queueRecycler.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = binding.queueRecycler.getChildAt(i);
            RecyclerView.ViewHolder vh = binding.queueRecycler.getChildViewHolder(child);
            if (vh instanceof QueueViewHolder) {
                QueueViewHolder holder = (QueueViewHolder) vh;
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    holder.bindActiveState(pos == currentIndex);
                }
            }
        }
    }

    private void scrollToCurrentSmoothly() {
        int target = resolveCurrentIndex();
        if (target < 0 || target >= songs.size()) return;
        currentIndex = target;

        LinearSmoothScroller scroller = new LinearSmoothScroller(activity) {
            @Override
            public int calculateDtToFit(int viewStart, int viewEnd, int boxStart, int boxEnd, int snapPreference) {
                return (boxStart + (boxEnd - boxStart) / 2) - (viewStart + (viewEnd - viewStart) / 2);
            }

            @Override
            protected int calculateTimeForScrolling(int dx) {
                return Math.min(280, Math.max(110, super.calculateTimeForScrolling(dx)));
            }
        };
        scroller.setTargetPosition(target);
        layoutManager.startSmoothScroll(scroller);

        binding.queueRecycler.postDelayed(() -> {
            RecyclerView.ViewHolder vh = binding.queueRecycler.findViewHolderForAdapterPosition(target);
            if (vh != null) {
                vh.itemView.animate().cancel();
                vh.itemView.animate()
                        .scaleX(0.985f)
                        .scaleY(0.985f)
                        .setDuration(110L)
                        .withEndAction(() -> vh.itemView.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(180L)
                                .start())
                        .start();
            }
        }, 160L);
    }

    private void animateQueueOrderTransition(@Nullable Runnable queueMutation) {
        if (CallbackInterface.service() == null) return;
        final int gen = ++shuffleAnimGeneration;
        ArrayList<QueueViewHolder> visibleOut = collectSortedVisibleHolders();
        float dipOutPx = XUtils.convertToPx(activity, 10f);
        PathInterpolator accel = new PathInterpolator(0.3f, 0f, 1f, 1f);
        for (int i = 0; i < visibleOut.size(); i++) {
            View itemView = visibleOut.get(i).itemView;
            itemView.animate().cancel();
            itemView.animate()
                    .alpha(0f)
                    .translationY(dipOutPx)
                    .scaleX(0.96f)
                    .scaleY(0.96f)
                    .setStartDelay(Math.min(i, 6) * 8L)
                    .setDuration(110L)
                    .setInterpolator(accel)
                    .start();
        }
        long delayMs = visibleOut.isEmpty() ? 0L : 145L;
        mainHandler.postDelayed(() -> {
            if (dismissStarted || !dialog.isShowing() || gen != shuffleAnimGeneration) return;
            if (queueMutation != null) {
                queueMutation.run();
            }
            if (CallbackInterface.service() == null) return;
            ArrayList<Song> updated = CallbackInterface.service().getActiveQueue();
            if (updated.isEmpty()) return;

            songs.clear();
            songs.addAll(updated);
            currentIndex = Math.max(0, resolveCurrentIndex());
            binding.queueRecycler.setAlpha(0f);
            adapter.notifyDataSetChanged();
            updateSubtitleCount();

            boolean isShuffledNow = CallbackInterface.service().isQueueShuffled();
            int scrollOffset = isShuffledNow ? 0 : Math.max(0, binding.queueRecycler.getHeight() / 3);
            binding.queueRecycler.post(() -> {
                if (dismissStarted || !dialog.isShowing() || gen != shuffleAnimGeneration) return;
                layoutManager.scrollToPositionWithOffset(currentIndex, scrollOffset);
                binding.queueRecycler.post(() -> {
                    if (dismissStarted || !dialog.isShowing() || gen != shuffleAnimGeneration) return;
                    updateVisibleSegmentedAppearances(null);
                    updateVisibleActiveRows();
                    ArrayList<QueueViewHolder> visibleIn = collectSortedVisibleHolders();
                    float riseInPx = XUtils.convertToPx(activity, 14f);
                    PathInterpolator decel = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
                    for (QueueViewHolder holder : visibleIn) {
                        View v = holder.itemView;
                        v.animate().cancel();
                        v.setAlpha(0f);
                        v.setTranslationY(riseInPx);
                        v.setScaleX(0.94f);
                        v.setScaleY(0.94f);
                    }
                    binding.queueRecycler.setAlpha(1f);
                    for (int i = 0; i < visibleIn.size(); i++) {
                        View v = visibleIn.get(i).itemView;
                        v.animate()
                                .alpha(1f)
                                .translationY(0f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .setStartDelay(Math.min(i, 10) * 18L)
                                .setDuration(260L)
                                .setInterpolator(decel)
                                .start();
                    }
                });
            });
        }, delayMs);
    }

    private ArrayList<QueueViewHolder> collectSortedVisibleHolders() {
        ArrayList<QueueViewHolder> holders = new ArrayList<>();
        int count = binding.queueRecycler.getChildCount();
        for (int i = 0; i < count; i++) {
            RecyclerView.ViewHolder vh = binding.queueRecycler.getChildViewHolder(binding.queueRecycler.getChildAt(i));
            if (vh instanceof QueueViewHolder) {
                holders.add((QueueViewHolder) vh);
            }
        }
        holders.sort((a, b) -> Integer.compare(a.getBindingAdapterPosition(), b.getBindingAdapterPosition()));
        return holders;
    }

    private void updateVisibleSegmentedAppearances(@Nullable RecyclerView.ViewHolder draggedHolder) {
        int total = songs.size();
        int count = binding.queueRecycler.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = binding.queueRecycler.getChildAt(i);
            RecyclerView.ViewHolder vh = binding.queueRecycler.getChildViewHolder(child);
            if (vh == draggedHolder) continue;
            if (vh instanceof QueueViewHolder) {
                QueueViewHolder holder = (QueueViewHolder) vh;
                int pos = holder.getBindingAdapterPosition();
                if (pos >= 0 && pos < total) {
                    holder.binding.listItemLayout.updateAppearance(pos, total);
                }
            }
        }
    }

    private void closeAllReveals() {
        int count = binding.queueRecycler.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = binding.queueRecycler.getChildAt(i);
            RecyclerView.ViewHolder vh = binding.queueRecycler.getChildViewHolder(child);
            if (vh instanceof QueueViewHolder) {
                QueueViewHolder holder = (QueueViewHolder) vh;
                if (holder.binding.listItemLayout.getSwipeState() != SwipeableListItem.STATE_CLOSED) {
                    holder.binding.listItemLayout.setSwipeState(
                            SwipeableListItem.STATE_CLOSED,
                            holder.binding.revealLayout,
                            true
                    );
                }
            }
        }
    }

    private void playIndexNow(int pos) {
        if (pos < 0 || pos >= songs.size()) return;
        MediaController controller = activity.getController();
        if (controller == null) return;
        Song song = songs.get(pos);
        activity.getUIManager().loadLyrics(song.path);
        controller.seekTo(pos, 0);
        controller.play();
        activity.getBinding().expandedPlayer.toggleView.forcePlayState();
        activity.getBinding().collapsedPlayer.action.setPlaying(true, true);
        int oldIdx = currentIndex;
        currentIndex = pos;
        isPlaying = true;
        if (oldIdx >= 0 && oldIdx < songs.size()) adapter.notifyItemChanged(oldIdx, Boolean.TRUE);
        adapter.notifyItemChanged(pos, Boolean.TRUE);
    }

    private void moveItemToPlayNext(int pos) {
        if (pos < 0 || pos >= songs.size() || CallbackInterface.service() == null) return;
        int cur = resolveCurrentIndex();
        if (cur < 0) cur = 0;

        if (pos == cur + 1) return;

        if (pos == cur) {
            Song copy = songs.get(pos);
            int insertAt = cur + 1;
            if (CallbackInterface.service().insertQueueItem(insertAt, copy)) {
                songs.add(insertAt, copy);
                adapter.notifyItemInserted(insertAt);
                updateSubtitleCount();
                binding.queueRecycler.post(() -> updateVisibleSegmentedAppearances(null));
            }
            return;
        }

        int target = pos > cur ? (cur + 1) : cur;
        if (CallbackInterface.service().moveQueueItem(pos, target)) {
            Song moved = songs.remove(pos);
            songs.add(target, moved);
            if (pos < currentIndex && target >= currentIndex) {
                currentIndex--;
            } else if (pos > currentIndex && target <= currentIndex) {
                currentIndex++;
            }
            adapter.notifyItemMoved(pos, target);
            binding.queueRecycler.post(() -> updateVisibleSegmentedAppearances(null));
        }
    }

    private void removeSongAt(int pos, @Nullable ItemPlayQueueBinding rowBinding, boolean fromSwipe) {
        if (pos < 0 || pos >= songs.size()) return;
        if (songs.size() <= 1) {
            if (rowBinding != null) {
                rowBinding.itemCard.setVisibility(View.VISIBLE);
                rowBinding.listItemLayout.setSwipeState(SwipeableListItem.STATE_CLOSED, rowBinding.revealLayout, true);
            }
            showSnackbar(activity.getString(R.string.queue_last_song_guard), null, null);
            return;
        }
        if (CallbackInterface.service() == null) return;
        Song removed = CallbackInterface.service().removeQueueItem(pos);
        if (removed == null) return;

        if (rowBinding != null && fromSwipe) {
            rowBinding.itemCard.setVisibility(View.INVISIBLE);
        }

        songs.remove(pos);
        if (pos < currentIndex) {
            currentIndex--;
        } else if (pos == currentIndex && currentIndex >= songs.size()) {
            currentIndex = songs.size() - 1;
        }

        adapter.notifyItemRemoved(pos);
        updateSubtitleCount();
        binding.queueRecycler.post(() -> {
            updateVisibleSegmentedAppearances(null);
            updateVisibleActiveRows();
        });

        String label = (removed.title != null && !removed.title.trim().isEmpty())
                ? removed.title
                : activity.getString(R.string.app_name);
        String msg = activity.getString(R.string.queue_removed_snackbar, label);
        showSnackbar(msg, activity.getString(R.string.queue_undo), () -> undoRemoval(pos, removed));
    }

    private void undoRemoval(int originalPos, @NonNull Song song) {
        if (CallbackInterface.service() == null) return;
        int insertAt = Math.max(0, Math.min(originalPos, songs.size()));
        if (!CallbackInterface.service().insertQueueItem(insertAt, song)) return;

        songs.add(insertAt, song);
        if (insertAt <= currentIndex) {
            currentIndex++;
        }
        adapter.notifyItemInserted(insertAt);
        updateSubtitleCount();
        binding.queueRecycler.post(() -> {
            updateVisibleSegmentedAppearances(null);
            updateVisibleActiveRows();
        });
    }

    private void showSnackbar(@NonNull String message, @Nullable String actionLabel, @Nullable Runnable action) {
        if (activeSnackbar != null) {
            activeSnackbar.dismiss();
        }
        View snackAnchor = dialog.findViewById(com.google.android.material.R.id.coordinator);
        if (snackAnchor == null) {
            snackAnchor = binding.bsContainer;
        }
        Snackbar snackbar = Snackbar.make(snackAnchor, message, Snackbar.LENGTH_SHORT);
        snackbar.setBackgroundTint(colors.snackbarSurface);
        snackbar.setTextColor(colors.onSurface);
        snackbar.setActionTextColor(colors.primary);
        if (actionLabel != null && action != null) {
            snackbar.setAction(actionLabel, v -> action.run());
        }
        activeSnackbar = snackbar;
        snackbar.show();
    }

    private void dismissActivePopup(boolean immediate) {
        if (activePopup == null) return;
        PopupWindow popup = activePopup;
        activePopup = null;
        if (immediate) {
            View root = popup.getContentView();
            View card = root != null ? root.findViewById(R.id.popup_card) : null;
            if (card != null) card.animate().cancel();
        }
        popup.dismiss();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showRowPopup(@NonNull View anchor, int adapterPosition) {
        if (adapterPosition < 0 || adapterPosition >= songs.size()) return;
        Song song = songs.get(adapterPosition);
        dismissActivePopup(true);

        LayoutQueueItemPopupBinding popupBinding = LayoutQueueItemPopupBinding.inflate(LayoutInflater.from(activity));
        popupBinding.popupCard.setCardBackgroundColor(colors.popupSurface);
        popupBinding.iconPlayNow.setImageTintList(ColorStateList.valueOf(colors.onSurface));
        popupBinding.textPlayNow.setTextColor(colors.onSurface);
        popupBinding.iconPlayNext.setImageTintList(ColorStateList.valueOf(colors.onSurface));
        popupBinding.textPlayNext.setTextColor(colors.onSurface);
        popupBinding.iconGoToArtist.setImageTintList(ColorStateList.valueOf(colors.onSurface));
        popupBinding.textGoToArtist.setTextColor(colors.onSurface);
        popupBinding.popupDivider.setBackgroundColor(ColorUtils.setAlphaComponent(colors.outline, 55));
        popupBinding.iconRemoveQueue.setImageTintList(ColorStateList.valueOf(colors.error));
        popupBinding.textRemoveQueue.setTextColor(colors.error);

        float itemRadius = XUtils.convertToPx(activity, 16f);
        float[] radii = new float[]{itemRadius, itemRadius, itemRadius, itemRadius, itemRadius, itemRadius, itemRadius, itemRadius};
        ShapeDrawable rippleMask = new ShapeDrawable(new RoundRectShape(radii, null, null));
        rippleMask.getPaint().setColor(Color.WHITE);
        RippleDrawable errorRipple = new RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(colors.error, 46)),
                null,
                rippleMask
        );
        popupBinding.actionRemoveQueue.setBackground(errorRipple);

        boolean hasArtist = song.artist != null && !song.artist.trim().isEmpty();
        popupBinding.actionGoToArtist.setVisibility(hasArtist ? View.VISIBLE : View.GONE);

        int cardWidth = XUtils.convertToPx(activity, 224f);
        popupBinding.popupCard.measure(
                View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int cardHeight = popupBinding.popupCard.getMeasuredHeight();

        int[] anchorLoc = new int[2];
        anchor.getLocationInWindow(anchorLoc);
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int screenMargin = XUtils.convertToPx(activity, 12f);
        int gap = XUtils.convertToPx(activity, 6f);

        int targetX = Math.max(screenMargin, Math.min(anchorLoc[0] + anchor.getWidth() - cardWidth, dm.widthPixels - cardWidth - screenMargin));
        int yBelow = anchorLoc[1] + anchor.getHeight() + gap;
        boolean showAbove = (yBelow + cardHeight + screenMargin) > dm.heightPixels;
        int targetY = showAbove ? Math.max(screenMargin, anchorLoc[1] - cardHeight - gap) : yBelow;

        final boolean[] isDismissing = new boolean[]{false};
        final float dismissDeltaY = XUtils.convertToPx(activity, 4f) * (showAbove ? 1f : -1f);
        final PopupWindow[] popupHolder = new PopupWindow[1];
        final OnBackAnimationCallback[] windowBackCallback = new OnBackAnimationCallback[1];

        Runnable onBackStartLogic = () -> {
            if (isDismissing[0]) return;
            popupBinding.popupCard.animate().cancel();
        };

        java.util.function.Consumer<Float> onBackProgressLogic = progress -> {
            if (isDismissing[0]) return;
            popupBinding.popupCard.animate().cancel();
            float scale = Math.max(0.75f, 1f - (0.25f * progress));
            float alpha = Math.max(0f, 1f - progress);
            popupBinding.popupCard.setPivotX(cardWidth);
            popupBinding.popupCard.setPivotY(showAbove ? cardHeight : 0f);
            popupBinding.popupCard.setScaleX(scale);
            popupBinding.popupCard.setScaleY(scale);
            popupBinding.popupCard.setAlpha(alpha);
        };

        Runnable onBackCancelLogic = () -> {
            if (isDismissing[0]) return;
            popupBinding.popupCard.setPivotX(cardWidth);
            popupBinding.popupCard.setPivotY(showAbove ? cardHeight : 0f);
            popupBinding.popupCard.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .setInterpolator(new PathInterpolator(0.05f, 0.7f, 0.1f, 1f))
                    .start();
        };

        Runnable onBackInvokeLogic = () -> {
            if (isDismissing[0]) return;
            if (popupHolder[0] != null) popupHolder[0].dismiss();
        };

        final OnBackPressedCallback popupBackCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackStarted(@NonNull BackEventCompat backEvent) {
                onBackStartLogic.run();
            }

            @Override
            public void handleOnBackProgressed(@NonNull BackEventCompat backEvent) {
                onBackProgressLogic.accept(backEvent.getProgress());
            }

            @Override
            public void handleOnBackPressed() {
                onBackInvokeLogic.run();
            }

            @Override
            public void handleOnBackCancelled() {
                onBackCancelLogic.run();
            }
        };

        PopupWindow popup = new PopupWindow(
                popupBinding.getRoot(),
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                true
        ) {
            @Override
            public void dismiss() {
                if (!isDismissing[0]) {
                    isDismissing[0] = true;
                    popupBackCallback.setEnabled(false);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && windowBackCallback[0] != null) {
                        OnBackInvokedDispatcher dispatcher = popupBinding.getRoot().findOnBackInvokedDispatcher();
                        if (dispatcher != null) {
                            dispatcher.unregisterOnBackInvokedCallback(windowBackCallback[0]);
                        }
                        windowBackCallback[0] = null;
                    }
                    popupBinding.popupCard.animate().cancel();
                    popupBinding.popupCard.setPivotX(cardWidth);
                    popupBinding.popupCard.setPivotY(showAbove ? cardHeight : 0f);
                    popupBinding.popupCard.animate()
                            .alpha(0f)
                            .scaleX(0.88f)
                            .scaleY(0.78f)
                            .translationY(dismissDeltaY)
                            .setDuration(150L)
                            .setInterpolator(new PathInterpolator(0.3f, 0f, 0.8f, 0.15f))
                            .setListener(new AnimatorListenerAdapter() {
                                private boolean finished = false;

                                @Override
                                public void onAnimationEnd(Animator animation) {
                                    finishDismiss();
                                }

                                @Override
                                public void onAnimationCancel(Animator animation) {
                                    finishDismiss();
                                }

                                private void finishDismiss() {
                                    if (!finished) {
                                        finished = true;
                                        try {
                                            superDismiss();
                                        } catch (Exception ignored) {
                                        }
                                    }
                                }
                            })
                            .start();
                } else {
                    super.dismiss();
                }
            }

            private void superDismiss() {
                super.dismiss();
            }
        };
        popupHolder[0] = popup;
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setClippingEnabled(false);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);

        final boolean[] downOutside = new boolean[1];
        popupBinding.getRoot().setOnTouchListener((v2, event) -> {
            if (isDismissing[0]) return true;
            Rect cardRect = new Rect();
            popupBinding.popupCard.getHitRect(cardRect);
            float curX = event.getX();
            float curY = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downOutside[0] = !cardRect.contains((int) curX, (int) curY);
                    return downOutside[0];
                case MotionEvent.ACTION_MOVE:
                    return downOutside[0];
                case MotionEvent.ACTION_UP:
                    if (downOutside[0]) {
                        if (!cardRect.contains((int) curX, (int) curY)) {
                            popup.dismiss();
                        }
                        downOutside[0] = false;
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    downOutside[0] = false;
                    break;
            }
            return false;
        });

        popupBinding.actionPlayNow.setOnClickListener(v -> {
            if (isDismissing[0]) return;
            dismissActivePopup(false);
            int targetPos = findSongAdapterIndex(song, adapterPosition);
            if (targetPos >= 0) playIndexNow(targetPos);
        });

        popupBinding.actionPlayNext.setOnClickListener(v -> {
            if (isDismissing[0]) return;
            dismissActivePopup(false);
            int targetPos = findSongAdapterIndex(song, adapterPosition);
            if (targetPos >= 0) moveItemToPlayNext(targetPos);
        });

        popupBinding.actionGoToArtist.setOnClickListener(v -> {
            if (isDismissing[0]) return;
            isDismissing[0] = true;
            activePopup = null;
            popup.dismiss();
            dialog.dismiss();
            mainHandler.postDelayed(() -> activity.openArtistFromQueue(song.artist), 120L);
        });

        popupBinding.actionRemoveQueue.setOnClickListener(v -> {
            if (isDismissing[0]) return;
            dismissActivePopup(false);
            int targetPos = findSongAdapterIndex(song, adapterPosition);
            if (targetPos >= 0) {
                RecyclerView.ViewHolder vh = binding.queueRecycler.findViewHolderForAdapterPosition(targetPos);
                ItemPlayQueueBinding rowBinding = vh instanceof QueueViewHolder ? ((QueueViewHolder) vh).binding : null;
                removeSongAt(targetPos, rowBinding, false);
            }
        });

        popup.setOnDismissListener(() -> {
            popupBackCallback.setEnabled(false);
            popupBackCallback.remove();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && windowBackCallback[0] != null) {
                OnBackInvokedDispatcher dispatcher = popupBinding.getRoot().findOnBackInvokedDispatcher();
                if (dispatcher != null) {
                    dispatcher.unregisterOnBackInvokedCallback(windowBackCallback[0]);
                }
                windowBackCallback[0] = null;
            }
            if (activePopup == popup) activePopup = null;
        });

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) popupBinding.popupCard.getLayoutParams();
        if (lp == null) {
            lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = targetX;
        lp.topMargin = targetY;
        popupBinding.popupCard.setLayoutParams(lp);

        popupBinding.popupCard.setPivotX(cardWidth);
        popupBinding.popupCard.setPivotY(showAbove ? cardHeight : 0f);
        popupBinding.popupCard.setScaleX(0.86f);
        popupBinding.popupCard.setScaleY(0.72f);
        popupBinding.popupCard.setTranslationY(XUtils.convertToPx(activity, 6f) * (showAbove ? 1f : -1f));
        popupBinding.popupCard.setAlpha(0f);

        activePopup = popup;
        activity.getOnBackPressedDispatcher().addCallback(popupBackCallback);
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, 0, 0);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            popupBinding.getRoot().post(() -> {
                if (isDismissing[0]) return;
                OnBackInvokedDispatcher dispatcher = popupBinding.getRoot().findOnBackInvokedDispatcher();
                if (dispatcher != null) {
                    windowBackCallback[0] = new OnBackAnimationCallback() {
                        @Override
                        public void onBackStarted(@NonNull BackEvent backEvent) {
                            onBackStartLogic.run();
                        }

                        @Override
                        public void onBackProgressed(@NonNull BackEvent backEvent) {
                            onBackProgressLogic.accept(backEvent.getProgress());
                        }

                        @Override
                        public void onBackInvoked() {
                            onBackInvokeLogic.run();
                        }

                        @Override
                        public void onBackCancelled() {
                            onBackCancelLogic.run();
                        }
                    };
                    dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, windowBackCallback[0]);
                }
            });
        }
        popupBinding.popupCard.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(220L)
                .setInterpolator(new PathInterpolator(0.05f, 0.7f, 0.1f, 1f))
                .start();
    }

    private int findSongAdapterIndex(@NonNull Song song, int hintPos) {
        if (hintPos >= 0 && hintPos < songs.size() && songs.get(hintPos) == song) {
            return hintPos;
        }
        return songs.indexOf(song);
    }

    private final class DragCallback extends ItemTouchHelper.Callback {

        @Override
        public boolean isLongPressDragEnabled() {
            return false;
        }

        @Override
        public boolean isItemViewSwipeEnabled() {
            return false;
        }

        @Override
        public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public void onSelectedChanged(@Nullable RecyclerView.ViewHolder viewHolder, int actionState) {
            super.onSelectedChanged(viewHolder, actionState);
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder instanceof QueueViewHolder) {
                closeAllReveals();
                dismissActivePopup(true);
                QueueViewHolder holder = (QueueViewHolder) viewHolder;
                dragStartPos = holder.getBindingAdapterPosition();
                dragCurrentPos = dragStartPos;
                holder.binding.itemCard.setSwipeEnabled(false);
                holder.binding.listItemLayout.updateAppearance(ListItemLayout.POSITION_SINGLE);
                holder.itemView.animate().cancel();
                holder.itemView.animate()
                        .translationZ(XUtils.convertToPx(activity, 8f))
                        .scaleX(1.015f)
                        .scaleY(1.015f)
                        .setDuration(130L)
                        .start();
            }
        }

        @Override
        public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
            int from = viewHolder.getBindingAdapterPosition();
            int to = target.getBindingAdapterPosition();
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) {
                return false;
            }
            if (from < to) {
                for (int i = from; i < to; i++) {
                    swapLocal(i, i + 1);
                }
            } else {
                for (int i = from; i > to; i--) {
                    swapLocal(i, i - 1);
                }
            }
            dragCurrentPos = to;
            adapter.notifyItemMoved(from, to);
            updateVisibleSegmentedAppearances(viewHolder);
            return true;
        }

        private void swapLocal(int a, int b) {
            Song temp = songs.get(a);
            songs.set(a, songs.get(b));
            songs.set(b, temp);
            if (currentIndex == a) {
                currentIndex = b;
            } else if (currentIndex == b) {
                currentIndex = a;
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            super.clearView(recyclerView, viewHolder);
            viewHolder.itemView.animate().cancel();
            viewHolder.itemView.animate()
                    .translationZ(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(150L)
                    .start();
            if (viewHolder instanceof QueueViewHolder) {
                ((QueueViewHolder) viewHolder).binding.itemCard.setSwipeEnabled(true);
            }
            if (dragStartPos != RecyclerView.NO_POSITION
                    && dragCurrentPos != RecyclerView.NO_POSITION
                    && dragStartPos != dragCurrentPos
                    && CallbackInterface.service() != null) {
                CallbackInterface.service().moveQueueItem(dragStartPos, dragCurrentPos);
            }
            dragStartPos = RecyclerView.NO_POSITION;
            dragCurrentPos = RecyclerView.NO_POSITION;
            updateVisibleSegmentedAppearances(null);
            updateVisibleActiveRows();
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
        }
    }

    private final class QueueAdapter extends RecyclerView.Adapter<QueueViewHolder> {

        @NonNull
        @Override
        public QueueViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ItemPlayQueueBinding rowBinding = ItemPlayQueueBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
            return new QueueViewHolder(rowBinding);
        }

        @Override
        public void onBindViewHolder(@NonNull QueueViewHolder holder, int position) {
            holder.bind(songs.get(position), position, songs.size());
        }

        @Override
        public void onBindViewHolder(@NonNull QueueViewHolder holder, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty()) {
                holder.applyRowPalette();
                holder.bindActiveState(position == currentIndex);
                holder.binding.listItemLayout.updateAppearance(position, songs.size());
            } else {
                onBindViewHolder(holder, position);
            }
        }

        @Override
        public void onViewRecycled(@NonNull QueueViewHolder holder) {
            holder.resetRevealVisuals();
            Glide.with(holder.itemView.getContext()).clear(holder.binding.songCover);
            super.onViewRecycled(holder);
        }

        @Override
        public int getItemCount() {
            return songs.size();
        }
    }

    private final class QueueViewHolder extends RecyclerView.ViewHolder {
        final ItemPlayQueueBinding binding;
        private boolean swipeTriggered = false;

        @SuppressLint("ClickableViewAccessibility")
        QueueViewHolder(@NonNull ItemPlayQueueBinding rowBinding) {
            super(rowBinding.getRoot());
            this.binding = rowBinding;
            applyRowPalette();

            binding.dragHandle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    itemTouchHelper.startDrag(this);
                }
                return false;
            });

            binding.itemCard.setOnClickListener(v -> {
                if (binding.listItemLayout.getSwipeState() != SwipeableListItem.STATE_CLOSED) {
                    binding.listItemLayout.setSwipeState(SwipeableListItem.STATE_CLOSED, binding.revealLayout, true);
                    return;
                }
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    playIndexNow(pos);
                }
            });

            binding.optionsButton.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    showRowPopup(v, pos);
                }
            });

            binding.btnRevealRemove.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    removeSongAt(pos, binding, true);
                }
            });

            binding.itemCard.addSwipeCallback(new ListItemCardView.SwipeCallback() {
                @Override
                public void onSwipe(int swipeOffset) {
                }

                @Override
                public <T extends View & com.google.android.material.listitem.RevealableListItem> void onSwipeStateChanged(int newState, T revealableListItem, int swipeOffset) {
                    if (newState == SwipeableListItem.STATE_SWIPE_PRIMARY_ACTION && !swipeTriggered) {
                        swipeTriggered = true;
                        int pos = getBindingAdapterPosition();
                        if (pos != RecyclerView.NO_POSITION) {
                            if (songs.size() > 1) {
                                binding.itemCard.setVisibility(View.INVISIBLE);
                            }
                            binding.getRoot().post(() -> removeSongAt(pos, binding, true));
                        }
                    } else if (newState == SwipeableListItem.STATE_CLOSED) {
                        swipeTriggered = false;
                        binding.itemCard.setVisibility(View.VISIBLE);
                    }
                }
            });
        }

        void applyRowPalette() {
            binding.btnRevealRemove.setCardBackgroundColor(colors.error);
            binding.revealRemoveIcon.setImageTintList(ColorStateList.valueOf(colors.onError));
            binding.vumeterView.setColor(colors.primary);
        }

        void resetRevealVisuals() {
            swipeTriggered = false;
            binding.itemCard.setVisibility(View.VISIBLE);
            binding.listItemLayout.setSwipeState(SwipeableListItem.STATE_CLOSED, binding.revealLayout, false);
        }

        void bind(@NonNull Song song, int position, int totalCount) {
            swipeTriggered = false;
            resetRevealVisuals();
            applyRowPalette();
            binding.listItemLayout.updateAppearance(position, totalCount);
            binding.itemCard.setSwipeEnabled(true);

            String titleText = (song.title != null && !song.title.trim().isEmpty())
                    ? song.title
                    : activity.getString(R.string.app_name);
            String artistText = (song.artist != null && !song.artist.trim().isEmpty())
                    ? song.artist
                    : "Unknown Artist";
            String durationText = song.duration > 0 ? XUtils.millisecondsToDuration(song.duration) : "";
            String subtitleText = durationText.isEmpty() ? artistText : (artistText + " • " + durationText);

            binding.songTitle.setText(titleText);
            binding.songSubtitle.setText(subtitleText);

            Uri artUri = song.getArtworkUri();
            Glide.with(activity)
                    .load(artUri != null ? artUri : R.drawable.placeholder_small)
                    .placeholder(R.drawable.placeholder_small)
                    .error(R.drawable.placeholder_small)
                    .centerCrop()
                    .into(binding.songCover);

            bindActiveState(position == currentIndex);
        }

        void bindActiveState(boolean active) {
            binding.itemCard.setCardBackgroundColor(active ? colors.activeCardSurface : colors.cardSurface);
            binding.songTitle.setTextColor(active ? colors.primary : colors.onSurface);
            binding.songSubtitle.setTextColor(active ? colors.primary : colors.outline);
            binding.dragHandle.setImageTintList(ColorStateList.valueOf(active ? colors.primary : colors.outline));
            binding.optionsButton.setImageTintList(ColorStateList.valueOf(active ? colors.primary : colors.outline));
            binding.vumeterView.setColor(colors.primary);

            if (active) {
                binding.vumeterFrame.setVisibility(View.VISIBLE);
                if (isPlaying) {
                    binding.vumeterView.resume();
                } else {
                    binding.vumeterView.pause();
                }
            } else {
                binding.vumeterFrame.setVisibility(View.INVISIBLE);
                binding.vumeterView.stop();
            }
        }
    }
}
