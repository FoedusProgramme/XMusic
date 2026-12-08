package com.xapps.media.xmusic.fragment.main;

import com.xapps.media.xmusic.callback.CallbackInterface;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.TransitionDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.ViewKt;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;
import androidx.transition.ChangeBounds;
import androidx.transition.Fade;
import androidx.transition.TransitionManager;
import androidx.transition.TransitionSet;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.transition.DrawableCrossFadeFactory;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.transition.MaterialSharedAxis;
import com.xapps.media.xmusic.R;
import com.xapps.media.xmusic.activity.RootActivity;
import com.xapps.media.xmusic.callback.ArtistLoadListener;
import com.xapps.media.xmusic.callback.FragmentCallback;
import com.xapps.media.xmusic.data.DataManager;
import com.xapps.media.xmusic.data.RuntimeData;
import com.xapps.media.xmusic.databinding.ActivityRootBinding;
import com.xapps.media.xmusic.databinding.ArtistCardItemBinding;
import com.xapps.media.xmusic.databinding.FragmentArtistsBinding;
import com.xapps.media.xmusic.databinding.LayoutArtistSortPopupBinding;
import com.xapps.media.xmusic.fragment.base.BaseFragment;
import com.xapps.media.xmusic.helper.ArtistSorter;
import com.xapps.media.xmusic.helper.DetailsMorphController;
import com.xapps.media.xmusic.helper.SongMetadataHelper;
import com.xapps.media.xmusic.models.Artist;
import com.xapps.media.xmusic.models.Song;
import com.xapps.media.xmusic.ui.scroll.ExpressiveItemAnimator;
import com.xapps.media.xmusic.ui.widget.ExpressiveBottomSheet;
import com.xapps.media.xmusic.utils.MaterialColorUtils;
import com.xapps.media.xmusic.utils.XUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import kotlin.Unit;

public class ArtistsFragment extends BaseFragment implements FragmentCallback {

    private static final int[] STAGGERED_HEIGHTS_DP = {196, 248, 278, 214, 260};

    public FragmentArtistsBinding binding;
    public final Fragment f = this;
    public int size, statusBarHeight;
    private final DrawableCrossFadeFactory crossFadeFactory =
            new DrawableCrossFadeFactory.Builder().setCrossFadeEnabled(true).build();
    private ActivityRootBinding activity;
    private RootActivity a;
    private ArtistsListAdapter artistsAdapter;
    private HeaderAdapter headerAdapter;
    private final ExecutorService executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
    private Handler mainHandler;
    private ConcatAdapter concatAdapter;
    private volatile Map<String, Uri> artistCoverMap = new HashMap<>();
    private volatile Map<String, ArrayList<Song>> artistSongsMap = new HashMap<>();
    private boolean decorationAdded = false;
    private boolean isUserRefreshing = false;
    private boolean isSortingInProgress = false;
    private boolean isSortPopupShowing = false;
    private long refreshStartTime = 0L;
    private long lastPlaybackClickTime = 0L;
    private int sortGeneration = 0;

    @Nullable
    private DetailsMorphController morphController;

    private final OnBackPressedCallback backCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackStarted(@NonNull BackEventCompat backEvent) {
            if (morphController != null) {
                morphController.onBackStarted();
            }
        }

        @Override
        public void handleOnBackProgressed(@NonNull BackEventCompat backEvent) {
            if (morphController != null) {
                morphController.onBackProgressed(backEvent.getProgress(), backEvent.getSwipeEdge());
            }
        }

        @Override
        public void handleOnBackPressed() {
            closeFragment();
        }

        @Override
        public void handleOnBackCancelled() {
            if (morphController != null) {
                morphController.onBackCancelled();
            }
        }
    };

    private final ExpressiveBottomSheet.SliderCallback miniPlayerCallback = new ExpressiveBottomSheet.SliderCallback() {
        @Override
        public void onStateChanged(int state) {
            if (morphController != null && morphController.isOpen() && !morphController.isClosing()) {
                backCallback.setEnabled(state != ExpressiveBottomSheet.STATE_EXPANDED
                        && state != ExpressiveBottomSheet.STATE_DRAGGING);
            }
        }

        @Override
        public void onSlide(float slideOffset) {
        }

        @Override
        public void onSwipe(boolean toRight) {
        }
    };

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater _inflater, @Nullable ViewGroup _container, @Nullable Bundle _savedInstanceState) {
        a = (RootActivity) getActivity();
        binding = FragmentArtistsBinding.inflate(_inflater, _container, false);
        mainHandler = new Handler(Looper.getMainLooper());
        initializeLogic();
        setUpListeners();
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        CallbackInterface.setArtistsFragCallback(this);
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backCallback);
        if (activity != null) {
            activity.miniPlayer.addSliderCallback(miniPlayerCallback);
        }
        String pending = a != null ? a.consumePendingOpenArtistName() : null;
        if (pending != null && binding != null) {
            binding.getRoot().post(() -> openArtistByName(pending));
        }
    }

    private void initializeLogic() {
        loadArtists();
        assert getActivity() != null;
        statusBarHeight = XUtils.getStatusBarHeight(getActivity());
        activity = a.getBinding();
        morphController = new DetailsMorphController(
                activity.detailsHost,
                activity.detailsDimScrim,
                activity.detailsMorphBounds,
                activity.detailsCard
        );
        morphController.setClipBoundaryView(activity.rootCard);

        StaggeredGridLayoutManager layoutManager = new StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL);
        layoutManager.setGapStrategy(StaggeredGridLayoutManager.GAP_HANDLING_NONE);
        binding.artistsList.setLayoutManager(layoutManager);

        ViewKt.doOnLayout(activity.bottomNavigation, v -> {
            if (getActivity() == null || binding == null || activity == null) return Unit.INSTANCE;
            int lastSpacing = activity.bottomNavigation.getHeight() * 2;
            binding.artistsList.setPadding(0, 0, 0, lastSpacing);
            if (!decorationAdded) {
                binding.artistsList.addItemDecoration(new StaggeredSpacingDecoration());
                decorationAdded = true;
            }
            return Unit.INSTANCE;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (artistCoverMap.isEmpty() && !RuntimeData.songs.isEmpty()) {
            rebuildArtistCoverMap();
            if (artistsAdapter != null) artistsAdapter.notifyItemRangeChanged(0, artistsAdapter.getItemCount());
        }
        String pending = a != null ? a.consumePendingOpenArtistName() : null;
        if (pending != null && binding != null) {
            binding.getRoot().post(() -> openArtistByName(pending));
        }
    }

    @Override
    public void onDestroyView() {
        CallbackInterface.clearArtistsFragCallback(this);
        super.onDestroyView();
        dismissDetailsImmediately();
        if (activity != null) {
            activity.miniPlayer.removeSliderCallback(miniPlayerCallback);
            activity.viewpager.setUserInputEnabled(true);
        }
        morphController = null;
        decorationAdded = false;
        isUserRefreshing = false;
        isSortingInProgress = false;
        isSortPopupShowing = false;
        concatAdapter = null;
        artistsAdapter = null;
        headerAdapter = null;
        binding = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdown();
        activity = null;
        a = null;
    }

    private boolean isSortOrRefreshBlocked() {
        if (binding == null) return true;
        if (isSortingInProgress || isUserRefreshing || binding.swipeRefreshLayout.isRefreshing()) {
            return true;
        }
        RecyclerView.ItemAnimator animator = binding.artistsList.getItemAnimator();
        return animator != null && animator.isRunning();
    }

    public void setUpListeners() {
        binding.swipeRefreshLayout.setOnRefreshListener(() -> {
            isUserRefreshing = true;
            refreshStartTime = SystemClock.uptimeMillis();
            binding.artistsList.animate()
                    .alpha(0.55f)
                    .setDuration(200L)
                    .setInterpolator(new PathInterpolator(0.3f, 0f, 0.8f, 0.15f))
                    .start();
            SongMetadataHelper.clearCachedList();
            loadArtists();
        });
    }

    private void rebuildArtistCoverMap() {
        HashMap<String, Uri> newCoverMap = new HashMap<>();
        HashMap<String, ArrayList<Song>> newSongsMap = new HashMap<>();
        for (Song s : RuntimeData.songs) {
            if (s.artist != null) {
                ArrayList<Song> list = newSongsMap.get(s.artist);
                if (list == null) {
                    list = new ArrayList<>();
                    newSongsMap.put(s.artist, list);
                }
                list.add(s);
                if (!newCoverMap.containsKey(s.artist)) {
                    Uri art = s.getArtworkUri();
                    if (art != null) {
                        newCoverMap.put(s.artist, art);
                    }
                }
            }
        }
        artistCoverMap = newCoverMap;
        artistSongsMap = newSongsMap;
    }

    @Nullable
    private Uri getArtistCoverUri(@Nullable Artist artist) {
        if (artist == null || artist.name == null) return null;
        if (artistCoverMap.isEmpty() && !RuntimeData.songs.isEmpty()) {
            rebuildArtistCoverMap();
        }
        return artistCoverMap.get(artist.name);
    }

    private String formatArtistSubtitle(@NonNull Artist artist) {
        String trackStr = artist.numberOfTracks + " " + (artist.numberOfTracks == 1 ? "Track" : "Tracks");
        String albumStr = artist.numberOfAlbums + " " + (artist.numberOfAlbums == 1 ? "Album" : "Albums");
        return trackStr + " • " + albumStr;
    }

    @Nullable
    private Drawable cloneDrawableSafely(@Nullable Drawable source) {
        if (source == null) return null;
        if (source instanceof TransitionDrawable) {
            TransitionDrawable td = (TransitionDrawable) source;
            if (td.getNumberOfLayers() > 0) {
                source = td.getDrawable(td.getNumberOfLayers() - 1);
            }
        }
        if (source instanceof BitmapDrawable) {
            Bitmap bmp = ((BitmapDrawable) source).getBitmap();
            if (bmp != null && !bmp.isRecycled()) {
                return new BitmapDrawable(getResources(), bmp);
            }
        }
        Drawable.ConstantState state = source.getConstantState();
        return state != null ? state.newDrawable(getResources()).mutate() : null;
    }

    @Override
    public void openArtistByName(@Nullable String artistName) {
        if (artistName == null || artistName.trim().isEmpty() || binding == null || activity == null || a == null || !isAdded()) {
            return;
        }
        String query = artistName.trim();
        Artist targetArtist = null;
        int listIndex = -1;
        for (int i = 0; i < RuntimeData.artists.size(); i++) {
            Artist candidate = RuntimeData.artists.get(i);
            if (candidate != null && candidate.name != null && candidate.name.equalsIgnoreCase(query)) {
                targetArtist = candidate;
                listIndex = i;
                break;
            }
        }

        Uri coverUri = artistCoverMap.get(targetArtist != null ? targetArtist.name : query);
        if (targetArtist == null) {
            ArrayList<Song> fallbackSongs = new ArrayList<>();
            long syntheticId = Math.abs((long) query.hashCode());
            for (Song song : RuntimeData.songs) {
                if (song != null && song.artist != null && song.artist.equalsIgnoreCase(query)) {
                    fallbackSongs.add(song);
                    if (coverUri == null) coverUri = song.getArtworkUri();
                }
            }
            if (fallbackSongs.isEmpty()) return;
            targetArtist = new Artist(syntheticId, fallbackSongs.get(0).artist, 1, fallbackSongs.size());
            artistSongsMap.put(targetArtist.name, fallbackSongs);
        } else if (coverUri == null) {
            ArrayList<Song> songsForArtist = artistSongsMap.get(targetArtist.name);
            if (songsForArtist != null) {
                for (Song song : songsForArtist) {
                    if (song != null && song.getArtworkUri() != null) {
                        coverUri = song.getArtworkUri();
                        break;
                    }
                }
            }
        }

        View anchorView = activity.rootCard;
        ImageView coverView = new ImageView(requireContext());
        if (listIndex >= 0 && headerAdapter != null) {
            int adapterPos = listIndex + headerAdapter.getItemCount();
            RecyclerView.ViewHolder vh = binding.artistsList.findViewHolderForAdapterPosition(adapterPos);
            if (vh instanceof ArtistsListAdapter.ViewHolder) {
                ArtistsListAdapter.ViewHolder holder = (ArtistsListAdapter.ViewHolder) vh;
                anchorView = holder.cardBinding.item;
                coverView = holder.cardBinding.artistCover;
            }
        }
        openArtistDetails(anchorView, coverView, targetArtist, coverUri);
    }

    private void openArtistDetails(
            @NonNull View itemView,
            @NonNull ImageView coverView,
            @NonNull Artist artist,
            @Nullable Uri coverUri) {
        if (binding == null || activity == null || a == null || !isAdded()) {
            return;
        }
        if (morphController == null) {
            morphController = new DetailsMorphController(
                    activity.detailsHost,
                    activity.detailsDimScrim,
                    activity.detailsMorphBounds,
                    activity.detailsCard
            );
            morphController.setClipBoundaryView(activity.rootCard);
        }
        if (morphController.isOpen() || morphController.isClosing()) {
            return;
        }
        activity.viewpager.setUserInputEnabled(false);

        ViewGroup.MarginLayoutParams rootLp =
                (ViewGroup.MarginLayoutParams) activity.rootCard.getLayoutParams();
        ViewGroup.MarginLayoutParams hostLp =
                (ViewGroup.MarginLayoutParams) activity.detailsHost.getLayoutParams();
        if (hostLp.bottomMargin != rootLp.bottomMargin || hostLp.topMargin != 0) {
            hostLp.setMargins(0, 0, 0, rootLp.bottomMargin);
            activity.detailsHost.setLayoutParams(hostLp);
        }

        final Drawable heroPlaceholder = cloneDrawableSafely(coverView.getDrawable());
        final ArrayList<Song> cachedSongs = artist.name != null ? artistSongsMap.get(artist.name) : null;
        final ArtistDetailsFragment fragment = ArtistDetailsFragment.newInstance(artist, coverUri);

        morphController.open(
                itemView,
                24f,
                () -> {
                    ArtistDetailsFragment.setPendingOpenData(heroPlaceholder, cachedSongs);
                    try {
                        a.getSupportFragmentManager().beginTransaction()
                                .replace(R.id.artist_details_container, fragment)
                                .commitNow();
                    } finally {
                        ArtistDetailsFragment.clearPendingOpenData();
                    }
                    a.setActiveDetailsCloseHandler(this::dismissDetailsImmediately);
                    boolean playerExpanded = activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_EXPANDED;
                    backCallback.setEnabled(!playerExpanded);
                },
                null
        );
    }

    private void closeFragment() {
        if (morphController == null || !morphController.isOpen() || morphController.isClosing()) {
            return;
        }
        backCallback.setEnabled(false);
        if (a != null) {
            a.setActiveDetailsCloseHandler(null);
        }
        morphController.close(() -> {
            removeDetailsFragment();
            if (activity != null) {
                activity.viewpager.setUserInputEnabled(true);
            }
        });
    }

    private void dismissDetailsImmediately() {
        backCallback.setEnabled(false);
        if (a != null) {
            a.setActiveDetailsCloseHandler(null);
        }
        if (morphController != null) {
            morphController.dismissImmediately(() -> {
                removeDetailsFragment();
                if (activity != null) {
                    activity.viewpager.setUserInputEnabled(true);
                }
            });
        } else {
            removeDetailsFragment();
            if (activity != null) {
                activity.viewpager.setUserInputEnabled(true);
            }
        }
    }

    private void removeDetailsFragment() {
        if (a == null || a.isDestroyed()) return;
        FragmentManager fm = a.getSupportFragmentManager();
        Fragment detail = fm.findFragmentById(R.id.artist_details_container);
        if (detail != null && !fm.isStateSaved()) {
            fm.beginTransaction().remove(detail).commitAllowingStateLoss();
        }
    }

    public class ArtistsListAdapter extends RecyclerView.Adapter<ArtistsListAdapter.ViewHolder> {

        private final ArrayList<Artist> data;

        public ArtistsListAdapter(Context c, ArrayList<Artist> arraylist) {
            data = new ArrayList<>(arraylist);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ArtistCardItemBinding cardBinding = ArtistCardItemBinding.inflate(
                    LayoutInflater.from(parent.getContext()),
                    parent,
                    false
            );
            return new ViewHolder(cardBinding);
        }

        @SuppressLint("SetTextI18n")
        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Artist artist = data.get(position);
            ArtistCardItemBinding itemBinding = holder.cardBinding;

            ViewCompat.setTransitionName(
                    itemBinding.item,
                    "artist_card_" + artist.id + "_" + position
            );

            int hash = artist.name != null ? artist.name.hashCode() : Long.hashCode(artist.id);
            int heightIndex = Math.abs(hash) % STAGGERED_HEIGHTS_DP.length;
            int cardHeightPx = XUtils.convertToPx(holder.itemView.getContext(), STAGGERED_HEIGHTS_DP[heightIndex]);
            ViewGroup.LayoutParams contentLp = itemBinding.cardContent.getLayoutParams();
            if (contentLp.height != cardHeightPx) {
                contentLp.height = cardHeightPx;
                itemBinding.cardContent.setLayoutParams(contentLp);
            }

            itemBinding.vumeterFrame.setVisibility(View.INVISIBLE);

            Uri coverUri = getArtistCoverUri(artist);
            itemBinding.artistCover.setImageDrawable(null);
            Glide.with(f)
                    .load(coverUri)
                    .centerCrop()
                    .disallowHardwareConfig()
                    .fallback(R.drawable.artist_placeholder)
                    .error(R.drawable.artist_placeholder)
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                    .transition(DrawableTransitionOptions.withCrossFade(crossFadeFactory))
                    .into(itemBinding.artistCover);

            if (artist.name == null || artist.name.isEmpty()) {
                itemBinding.artistName.setText(getString(R.string.unknown));
                itemBinding.artistInfo.setText(formatArtistSubtitle(artist));
            } else {
                itemBinding.artistName.setText(artist.name);
                itemBinding.artistInfo.setText(formatArtistSubtitle(artist));
            }

            itemBinding.item.setOnClickListener(v ->
                    openArtistDetails(itemBinding.item, itemBinding.artistCover, artist, coverUri)
            );
            itemBinding.optionsIcon.setOnClickListener(v -> {
                // you saw nothing here
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        @Override
        public long getItemId(int position) {
            return data.get(position).id;
        }

        @Override
        public void onViewRecycled(@NonNull ViewHolder holder) {
            super.onViewRecycled(holder);
            Glide.with(holder.itemView.getContext()).clear(holder.cardBinding.artistCover);
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            final ArtistCardItemBinding cardBinding;

            public ViewHolder(@NonNull ArtistCardItemBinding cardBinding) {
                super(cardBinding.getRoot());
                this.cardBinding = cardBinding;
            }
        }

        public void updateData(@NonNull ArrayList<Artist> newList) {
            final int gen = ++sortGeneration;
            final ArrayList<Artist> oldSnapshot = new ArrayList<>(this.data);
            final ArrayList<Artist> newSnapshot = new ArrayList<>(newList);
            executor.execute(() -> {
                DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new ArtistDiffCallback(oldSnapshot, newSnapshot));
                mainHandler.post(() -> {
                    if (gen != sortGeneration || binding == null || !isAdded()) return;
                    data.clear();
                    data.addAll(newSnapshot);
                    diffResult.dispatchUpdatesTo(this);
                    RecyclerView.ItemAnimator animator = binding.artistsList.getItemAnimator();
                    if (animator != null) {
                        animator.isRunning(() -> {
                            isSortingInProgress = false;
                            if (binding != null) {
                                binding.artistsList.invalidateItemDecorations();
                            }
                        });
                    } else {
                        isSortingInProgress = false;
                        binding.artistsList.invalidateItemDecorations();
                    }
                });
            });
        }
    }

    private static class ArtistDiffCallback extends DiffUtil.Callback {
        private final ArrayList<Artist> oldList;
        private final ArrayList<Artist> newList;

        ArtistDiffCallback(@NonNull ArrayList<Artist> oldList, @NonNull ArrayList<Artist> newList) {
            this.oldList = oldList;
            this.newList = newList;
        }

        @Override
        public int getOldListSize() {
            return oldList.size();
        }

        @Override
        public int getNewListSize() {
            return newList.size();
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            return oldList.get(oldItemPosition).id == newList.get(newItemPosition).id;
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            Artist o = oldList.get(oldItemPosition);
            Artist n = newList.get(newItemPosition);
            return o.numberOfTracks == n.numberOfTracks
                    && o.numberOfAlbums == n.numberOfAlbums
                    && Objects.equals(o.name, n.name);
        }
    }

    public class HeaderAdapter extends RecyclerView.Adapter<HeaderAdapter.HeaderViewHolder> {
        @NonNull
        @Override
        public HeaderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View headerView = LayoutInflater.from(parent.getContext()).inflate(R.layout.header_view, parent, false);
            return new HeaderViewHolder(headerView);
        }

        @Override
        public void onBindViewHolder(@NonNull HeaderViewHolder holder, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty()) {
                MaterialButton filterButton = holder.itemView.findViewById(R.id.sort_filter_button);
                filterButton.setText(getSortLabel(DataManager.getArtistFilterType()));
                return;
            }
            super.onBindViewHolder(holder, position, payloads);
        }

        private String getSortLabel(ArtistSorter.SortBy sortBy) {
            return sortBy == ArtistSorter.SortBy.ALPHABETIC
                    ? getString(R.string.sort_artist_alpha)
                    : "Tracks";
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public void onBindViewHolder(@NonNull HeaderViewHolder holder, int position) {
            View view = holder.itemView;
            MaterialButton orderButton = view.findViewById(R.id.order_type_button);
            orderButton.setChecked(!DataManager.isArtistDescendingOrder());
            MaterialButton filterButton = view.findViewById(R.id.sort_filter_button);
            filterButton.setText(getSortLabel(DataManager.getArtistFilterType()));
            MaterialButton playAllButton = view.findViewById(R.id.play_all_button);
            MaterialButton shuffleAllButton = view.findViewById(R.id.shuffle_all_button);

            playAllButton.setOnClickListener(v -> {
                if (a == null || a.getController() == null || RuntimeData.songs.isEmpty()) return;
                if (activity != null && (activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_SETTLING
                        || activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_DRAGGING)) return;
                long now = System.currentTimeMillis();
                if (now - lastPlaybackClickTime < 300L) return;
                lastPlaybackClickTime = now;

                int targetIndex = 0;
                if (!RuntimeData.artists.isEmpty() && RuntimeData.artists.get(0).name != null) {
                    String firstArtist = RuntimeData.artists.get(0).name;
                    for (int i = 0; i < RuntimeData.songs.size(); i++) {
                        if (Objects.equals(firstArtist, RuntimeData.songs.get(i).artist)) {
                            targetIndex = i;
                            break;
                        }
                    }
                }
                a.setSong(targetIndex);
            });

            shuffleAllButton.setOnClickListener(v -> {
                if (a == null || a.getController() == null || RuntimeData.songs.isEmpty()) return;
                if (activity != null && (activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_SETTLING
                        || activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_DRAGGING)) return;
                long now = System.currentTimeMillis();
                if (now - lastPlaybackClickTime < 300L) return;
                lastPlaybackClickTime = now;

                int randomIndex = new Random().nextInt(RuntimeData.songs.size());
                a.setSong(randomIndex);
            });
            orderButton.setOnClickListener(v -> {
                boolean b = orderButton.isChecked();
                if (isSortOrRefreshBlocked() || isSortPopupShowing) {
                    orderButton.setChecked(!b);
                    return;
                }
                isSortingInProgress = true;
                DataManager.setArtistDescendingOrder(!b);
                ArtistSorter.sort(RuntimeData.artists, DataManager.getArtistFilterType(), !b, sorted -> {
                    if (binding == null || artistsAdapter == null) {
                        isSortingInProgress = false;
                        return;
                    }
                    RuntimeData.artists = sorted;
                    artistsAdapter.updateData(sorted);
                });
            });
            filterButton.setOnClickListener(v -> {
                if (isSortOrRefreshBlocked() || isSortPopupShowing) return;
                isSortPopupShowing = true;

                LayoutArtistSortPopupBinding b = LayoutArtistSortPopupBinding.inflate(getLayoutInflater());

                final boolean[] isDismissing = new boolean[]{false};

                int cardWidth = XUtils.convertToPx(requireContext(), 216f);
                b.popupCard.measure(
                        View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                );

                final PopupWindow[] popupHolder = new PopupWindow[1];
                final OnBackAnimationCallback[] windowBackCallback = new OnBackAnimationCallback[1];

                Runnable onBackStartLogic = () -> {
                    if (isDismissing[0]) return;
                    b.popupCard.animate().cancel();
                };

                java.util.function.Consumer<Float> onBackProgressLogic = progress -> {
                    if (isDismissing[0]) return;
                    b.popupCard.animate().cancel();

                    float scale = Math.max(0.75f, 1f - (0.25f * progress));
                    float alpha = Math.max(0f, 1f - progress);

                    b.popupCard.setPivotX(cardWidth);
                    b.popupCard.setPivotY(0f);
                    b.popupCard.setScaleX(scale);
                    b.popupCard.setScaleY(scale);
                    b.popupCard.setAlpha(alpha);
                };

                Runnable onBackCancelLogic = () -> {
                    if (isDismissing[0]) return;
                    b.popupCard.setPivotX(cardWidth);
                    b.popupCard.setPivotY(0f);
                    b.popupCard.animate()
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

                android.widget.PopupWindow popup = new android.widget.PopupWindow(
                        b.getRoot(),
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
                                OnBackInvokedDispatcher dispatcher = b.getRoot().findOnBackInvokedDispatcher();
                                if (dispatcher != null) {
                                    dispatcher.unregisterOnBackInvokedCallback(windowBackCallback[0]);
                                }
                                windowBackCallback[0] = null;
                            }
                            b.popupCard.animate().cancel();

                            if (DataManager.isBlurOn() && XUtils.areBlursOrDynamicColorsSupported()) {
                                XUtils.animateBlur(activity.Coordinator, false, 150);
                            }

                            b.popupCard.setPivotX(cardWidth);
                            b.popupCard.setPivotY(0f);
                            b.popupCard.animate()
                                    .alpha(0f)
                                    .scaleX(0.88f)
                                    .scaleY(0.78f)
                                    .translationY(-XUtils.convertToPx(requireContext(), 4f))
                                    .setDuration(150L)
                                    .setInterpolator(new PathInterpolator(0.3f, 0f, 0.8f, 0.15f))
                                    .setListener(new android.animation.AnimatorListenerAdapter() {
                                        private boolean finished = false;
                                        @Override
                                        public void onAnimationEnd(android.animation.Animator animation) {
                                            finishDismiss();
                                        }
                                        @Override
                                        public void onAnimationCancel(android.animation.Animator animation) {
                                            finishDismiss();
                                        }
                                        private void finishDismiss() {
                                            if (!finished) {
                                                finished = true;
                                                try {
                                                    superDismiss();
                                                } catch (Exception ignored) {}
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

                popup.setOnDismissListener(() -> {
                    isSortPopupShowing = false;
                    popupBackCallback.setEnabled(false);
                    popupBackCallback.remove();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && windowBackCallback[0] != null) {
                        OnBackInvokedDispatcher dispatcher = b.getRoot().findOnBackInvokedDispatcher();
                        if (dispatcher != null) {
                            dispatcher.unregisterOnBackInvokedCallback(windowBackCallback[0]);
                        }
                        windowBackCallback[0] = null;
                    }
                });

                popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                popup.setElevation(0f);
                popup.setFocusable(true);
                popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
                popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                popup.setOutsideTouchable(false);
                popup.setClippingEnabled(false);
                popup.setAnimationStyle(0);

                boolean isAlpha = DataManager.getArtistFilterType() == ArtistSorter.SortBy.ALPHABETIC;
                b.cardSortAlpha.setChecked(isAlpha);
                b.checkSortAlpha.setVisibility(isAlpha ? View.VISIBLE : View.GONE);
                b.textSortAlpha.setTextColor(isAlpha ? MaterialColorUtils.colorOnPrimaryContainer : MaterialColorUtils.colorOnSurface);
                b.textSortAlpha.setTypeface(null, isAlpha ? Typeface.BOLD : Typeface.NORMAL);

                b.cardSortCount.setChecked(!isAlpha);
                b.checkSortCount.setVisibility(!isAlpha ? View.VISIBLE : View.GONE);
                b.textSortCount.setTextColor(!isAlpha ? MaterialColorUtils.colorOnPrimaryContainer : MaterialColorUtils.colorOnSurface);
                b.textSortCount.setTypeface(null, !isAlpha ? Typeface.BOLD : Typeface.NORMAL);

                final boolean[] isSelectionAnimating = new boolean[1];
                View.OnClickListener sortOptionClickListener = v2 -> {
                    if (isDismissing[0] || isSelectionAnimating[0] || isSortOrRefreshBlocked()) return;
                    ArtistSorter.SortBy targetSort = v2.getId() == b.cardSortAlpha.getId()
                            ? ArtistSorter.SortBy.ALPHABETIC
                            : ArtistSorter.SortBy.SONG_COUNT;
                    if (DataManager.getArtistFilterType() == targetSort) {
                        popup.dismiss();
                        return;
                    }

                    isSelectionAnimating[0] = true;
                    isSortingInProgress = true;

                    boolean selectAlpha = targetSort == ArtistSorter.SortBy.ALPHABETIC;
                    ImageView incomingCheck = selectAlpha ? b.checkSortAlpha : b.checkSortCount;
                    ImageView outgoingCheck = selectAlpha ? b.checkSortCount : b.checkSortAlpha;

                    TransitionSet checkTransition = new TransitionSet()
                            .setOrdering(TransitionSet.ORDERING_TOGETHER)
                            .addTransition(new ChangeBounds()
                                    .addTarget(b.textSortAlpha)
                                    .addTarget(b.textSortCount))
                            .addTransition(new Fade(Fade.OUT).addTarget(outgoingCheck))
                            .setDuration(200L)
                            .setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
                    TransitionManager.beginDelayedTransition(b.popupCard, checkTransition);

                    b.cardSortAlpha.setChecked(selectAlpha);
                    b.textSortAlpha.setTextColor(selectAlpha ? MaterialColorUtils.colorOnPrimaryContainer : MaterialColorUtils.colorOnSurface);
                    b.textSortAlpha.setTypeface(null, selectAlpha ? Typeface.BOLD : Typeface.NORMAL);

                    b.cardSortCount.setChecked(!selectAlpha);
                    b.textSortCount.setTextColor(!selectAlpha ? MaterialColorUtils.colorOnPrimaryContainer : MaterialColorUtils.colorOnSurface);
                    b.textSortCount.setTypeface(null, !selectAlpha ? Typeface.BOLD : Typeface.NORMAL);

                    outgoingCheck.animate().cancel();
                    outgoingCheck.setVisibility(View.GONE);

                    incomingCheck.animate().cancel();
                    incomingCheck.setVisibility(View.VISIBLE);
                    incomingCheck.setScaleX(0.35f);
                    incomingCheck.setScaleY(0.35f);
                    incomingCheck.setAlpha(0f);
                    incomingCheck.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .alpha(1f)
                            .setDuration(200L)
                            .setInterpolator(new OvershootInterpolator(1.6f))
                            .start();

                    DataManager.setArtistFilterType(targetSort);
                    filterButton.setText(getSortLabel(targetSort));
                    ArtistSorter.sort(RuntimeData.artists, targetSort, DataManager.isArtistDescendingOrder(), sortedMap -> {
                        if (binding == null || artistsAdapter == null) {
                            isSortingInProgress = false;
                            return;
                        }
                        RuntimeData.artists = sortedMap;
                        artistsAdapter.updateData(sortedMap);
                    });

                    mainHandler.postDelayed(() -> {
                        if (!isDismissing[0] && popup.isShowing()) {
                            popup.dismiss();
                        }
                    }, 210L);
                };

                b.cardSortAlpha.setOnClickListener(sortOptionClickListener);
                b.cardSortCount.setOnClickListener(sortOptionClickListener);

                final boolean[] downOutside = new boolean[1];

                b.getRoot().setOnTouchListener((v2, event) -> {
                    if (isDismissing[0]) return true;

                    Rect cardRect = new Rect();
                    b.popupCard.getHitRect(cardRect);
                    float curX = event.getX();
                    float curY = event.getY();

                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downOutside[0] = !cardRect.contains((int) curX, (int) curY);
                            return downOutside[0];

                        case MotionEvent.ACTION_MOVE:
                            if (downOutside[0]) {
                                return true;
                            }
                            break;

                        case MotionEvent.ACTION_UP:
                            if (downOutside[0]) {
                                boolean upOutside = !cardRect.contains((int) curX, (int) curY);
                                if (upOutside) {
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

                if (DataManager.isBlurOn() && XUtils.areBlursOrDynamicColorsSupported()) XUtils.animateBlur(activity.Coordinator, true, 240);

                View anchorView = filterButton;
                int[] location = new int[2];
                anchorView.getLocationInWindow(location);
                int anchorRight = location[0] + anchorView.getWidth();
                int anchorBottom = location[1] + anchorView.getHeight();

                int gap = XUtils.convertToPx(requireContext(), 6f);
                int targetX = anchorRight - cardWidth;
                int targetY = anchorBottom + gap;

                int screenMargin = XUtils.convertToPx(requireContext(), 8f);
                if (targetX < screenMargin) {
                    targetX = screenMargin;
                }

                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) b.popupCard.getLayoutParams();
                if (lp == null) {
                    lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                }
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.leftMargin = targetX;
                lp.topMargin = targetY;
                b.popupCard.setLayoutParams(lp);

                b.popupCard.setPivotX(cardWidth);
                b.popupCard.setPivotY(0f);
                b.popupCard.setScaleX(0.86f);
                b.popupCard.setScaleY(0.72f);
                b.popupCard.setTranslationY(-XUtils.convertToPx(requireContext(), 6f));
                b.popupCard.setAlpha(0f);

                a.getOnBackPressedDispatcher().addCallback(popupBackCallback);
                popup.showAtLocation(anchorView, Gravity.NO_GRAVITY, 0, 0);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    b.getRoot().post(() -> {
                        if (isDismissing[0]) return;
                        OnBackInvokedDispatcher dispatcher = b.getRoot().findOnBackInvokedDispatcher();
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
                            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, windowBackCallback[0]);
                        }
                    });
                }

                b.popupCard.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setDuration(220L)
                        .setInterpolator(new PathInterpolator(0.05f, 0.7f, 0.1f, 1f))
                        .start();
            });
        }

        @Override
        public int getItemCount() {
            return 1;
        }

        @Override
        public void onViewAttachedToWindow(@NonNull HeaderViewHolder holder) {
            super.onViewAttachedToWindow(holder);
            ViewGroup.LayoutParams lp = holder.itemView.getLayoutParams();
            if (lp instanceof StaggeredGridLayoutManager.LayoutParams) {
                ((StaggeredGridLayoutManager.LayoutParams) lp).setFullSpan(true);
            }
        }

        class HeaderViewHolder extends RecyclerView.ViewHolder {
            public HeaderViewHolder(View itemView) {
                super(itemView);
            }
        }
    }

    public class StaggeredSpacingDecoration extends RecyclerView.ItemDecoration {
        private final int outerMargin;
        private final int halfGap;
        private final int verticalGap;
        private final int headerTopGap;

        public StaggeredSpacingDecoration() {
            outerMargin = XUtils.convertToPx(requireContext(), 12f);
            halfGap = XUtils.convertToPx(requireContext(), 5f);
            verticalGap = XUtils.convertToPx(requireContext(), 10f);
            headerTopGap = XUtils.convertToPx(requireContext(), 8f);
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            RecyclerView.ViewHolder vh = parent.getChildViewHolder(view);
            if (vh instanceof HeaderAdapter.HeaderViewHolder) {
                outRect.set(outerMargin, headerTopGap, outerMargin, verticalGap);
                return;
            }
            ViewGroup.LayoutParams rawLp = view.getLayoutParams();
            if (rawLp instanceof StaggeredGridLayoutManager.LayoutParams) {
                StaggeredGridLayoutManager.LayoutParams lp = (StaggeredGridLayoutManager.LayoutParams) rawLp;
                if (lp.isFullSpan()) {
                    outRect.set(outerMargin, 0, outerMargin, verticalGap);
                    return;
                }
                int spanIndex = lp.getSpanIndex();
                if (spanIndex == 0) {
                    outRect.set(outerMargin, 0, halfGap, verticalGap);
                } else if (spanIndex == 1) {
                    outRect.set(halfGap, 0, outerMargin, verticalGap);
                } else {
                    outRect.set(halfGap, 0, halfGap, verticalGap);
                }
            }
        }
    }

    private void playRefreshRevealAnimation() {
        if (binding == null) return;
        PathInterpolator decel = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
        binding.artistsList.animate().cancel();
        binding.artistsList.animate()
                .alpha(1f)
                .setDuration(320L)
                .setInterpolator(decel)
                .start();

        ArrayList<ArtistsListAdapter.ViewHolder> holders = new ArrayList<>();
        int childCount = binding.artistsList.getChildCount();
        for (int i = 0; i < childCount; i++) {
            RecyclerView.ViewHolder vh = binding.artistsList.getChildViewHolder(binding.artistsList.getChildAt(i));
            if (vh instanceof ArtistsListAdapter.ViewHolder) {
                holders.add((ArtistsListAdapter.ViewHolder) vh);
            }
        }
        holders.sort((v1, v2) -> Integer.compare(v1.getBindingAdapterPosition(), v2.getBindingAdapterPosition()));
        for (int i = 0; i < holders.size(); i++) {
            View child = holders.get(i).itemView;
            child.animate().cancel();
            child.setScaleX(0.95f);
            child.setScaleY(0.95f);
            child.setAlpha(0.7f);
            child.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setStartDelay(Math.min(i, 8) * 22L)
                    .setDuration(340L)
                    .setInterpolator(decel)
                    .start();
        }
    }

    private void updateEmptyState(boolean isEmpty) {
        if (binding == null) return;
        MaterialSharedAxis msa = new MaterialSharedAxis(MaterialSharedAxis.Y, !isEmpty);
        msa.setDuration(400);
        TransitionManager.beginDelayedTransition(binding.coordinator, msa);
        if (isEmpty) {
            binding.swipeRefreshLayout.setVisibility(View.GONE);
            binding.emptyLayout.setVisibility(View.VISIBLE);
            binding.loadingIndicator.setVisibility(View.GONE);
            binding.emptyPicture.setVisibility(View.VISIBLE);
            binding.emptyTitle.setVisibility(View.VISIBLE);
            binding.emptySubtitle.setVisibility(View.VISIBLE);
            binding.emptyRefreshButton.setVisibility(View.VISIBLE);
            binding.emptyRefreshButton.setOnClickListener(v -> {
                binding.loadingIndicator.setVisibility(View.VISIBLE);
                binding.emptyPicture.setVisibility(View.GONE);
                binding.emptyTitle.setVisibility(View.GONE);
                binding.emptySubtitle.setVisibility(View.GONE);
                binding.emptyRefreshButton.setVisibility(View.GONE);
                loadArtists();
            });
        } else {
            binding.emptyLayout.setVisibility(View.GONE);
            binding.swipeRefreshLayout.setVisibility(View.VISIBLE);
        }
    }

    private void loadArtists() {
        executor.execute(() -> {
            SongMetadataHelper.getAllArtists(getActivity(), ArtistLoadListener.on(list -> {
                if (getActivity() == null) return;
                rebuildArtistCoverMap();
                ArtistSorter.sort(list, DataManager.getArtistFilterType(), DataManager.isArtistDescendingOrder(), sortedList -> {
                    if (getActivity() == null || binding == null) return;
                    RuntimeData.artists = sortedList;
                    size = RuntimeData.artists.size();
                    mainHandler.post(() -> {
                        if (binding == null || getActivity() == null) return;
                        if (concatAdapter == null) {
                            artistsAdapter = new ArtistsListAdapter(getActivity(), RuntimeData.artists);
                            headerAdapter = new HeaderAdapter();
                            concatAdapter = new ConcatAdapter(headerAdapter, artistsAdapter);
                            binding.artistsList.setItemAnimator(new ExpressiveItemAnimator(requireContext()));
                            binding.artistsList.setAdapter(concatAdapter);
                            binding.swipeRefreshLayout.setRefreshing(false);
                            isUserRefreshing = false;
                            updateEmptyState(RuntimeData.artists.isEmpty());
                        } else {
                            long elapsed = SystemClock.uptimeMillis() - refreshStartTime;
                            long remaining = isUserRefreshing ? Math.max(0L, 600L - elapsed) : 0L;
                            mainHandler.postDelayed(() -> {
                                if (binding == null || !isAdded()) return;
                                isUserRefreshing = false;
                                binding.swipeRefreshLayout.setRefreshing(false);
                                if (headerAdapter != null) {
                                    headerAdapter.notifyItemChanged(0, "count");
                                }
                                if (artistsAdapter != null) {
                                    artistsAdapter.updateData(RuntimeData.artists);
                                }
                                updateEmptyState(RuntimeData.artists.isEmpty());
                                if (!RuntimeData.artists.isEmpty()) {
                                    playRefreshRevealAnimation();
                                }
                            }, remaining);
                        }
                    });
                });
            }, e -> {
                Log.e("ArtistsFragment", "Failed to load artists", e);
                mainHandler.post(() -> {
                    if (binding != null) {
                        isUserRefreshing = false;
                        binding.swipeRefreshLayout.setRefreshing(false);
                        if (RuntimeData.artists.isEmpty()) {
                            updateEmptyState(true);
                        } else {
                            binding.artistsList.animate().alpha(1f).setDuration(200L).start();
                        }
                    }
                });
            }));
        });
    }

    @Override
    public void freeze(boolean b) {
        if (binding != null) {
            binding.blockingOverlay.setClickable(b);
        }
    }

    @Override
    public void updateActiveItem(int i) {
    }
}
