package com.xapps.media.xmusic.fragment.main;
import com.xapps.media.xmusic.fastscroll.FastScroller;
import com.xapps.media.xmusic.fastscroll.FastScrollerBuilder;
import com.xapps.media.xmusic.fragment.base.*;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.annotation.*;
import androidx.annotation.NonNull;
import androidx.core.content.*;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewKt;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.transition.TransitionManager;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.signature.ObjectKey;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialSplitButton;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.transition.MaterialSharedAxis;
import com.xapps.media.xmusic.R;
import com.xapps.media.xmusic.activity.RootActivity;
import com.xapps.media.xmusic.callback.CallbackInterface;
import com.xapps.media.xmusic.callback.FragmentCallback;
import com.xapps.media.xmusic.callback.SongLoadListener;
import com.xapps.media.xmusic.data.DataManager;
import com.xapps.media.xmusic.data.RuntimeData;
import com.xapps.media.xmusic.databinding.*;
import com.xapps.media.xmusic.helper.SongMetadataHelper;
import com.xapps.media.xmusic.helper.SongSorter;
import com.xapps.media.xmusic.models.Song;
import com.xapps.media.xmusic.utils.*;
import com.xapps.media.xmusic.ui.scroll.ExpressiveItemAnimator;
import com.xapps.media.xmusic.ui.widget.ExpressiveBottomSheet;
import com.xapps.media.xmusic.ui.widget.PlayingIndicatorView;
import java.util.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kotlin.Unit;

public class SongsListFragment extends BaseFragment implements FragmentCallback {

    public FragmentSongsListBinding binding;
    private int currentSongID = -1, oldSongID = -1;
    private int oldPos = -1;
    private int currentPos= -1;
    public final Fragment f = this;
    private String title = "";
    private String artist = "";
    private Uri coverUri;
    public int imageSize, size, statusBarHeight;
    private String path = "";
    private ActivityRootBinding activity;
    private RootActivity a;
    private SongsListAdapter songsAdapter;
    private HeaderAdapter headerAdapter;
    private boolean isPlaying = false;
    private ExecutorService executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
    private Handler mainHandler;
    private Drawable placeholder;
    private long lastClickTime = 0;
    private final long DEBOUNCE_MS = 300;
    private ConcatAdapter concatAdapter;

    private boolean forceUpdate = false;
    private boolean isUserRefreshing = false;
    private boolean isSortingInProgress = false;
    private boolean isSortSheetShowing = false;
    private boolean pendingOrderedReveal = false;
    private long refreshStartTime = 0L;
    private int sortGeneration = 0;

    private FastScroller scroller;

    public static ExtendedFloatingActionButton fab;

    private int lastSpacing;
    private int defaultFabMargin;

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater _inflater, @Nullable ViewGroup _container, @Nullable Bundle _savedInstanceState) {
        a = (RootActivity) getActivity();
        binding = FragmentSongsListBinding.inflate(_inflater, _container, false);
        mainHandler = new Handler(Looper.getMainLooper());{}
        initializeLogic();
        setUpListeners();
        return binding.getRoot();
    }

    private void initializeLogic() {
        CallbackInterface.setMlFragCallback(this);
        loadSongs();
        statusBarHeight = XUtils.getStatusBarHeight(getActivity());
        activity = a.getBinding();
        placeholder = ContextCompat.getDrawable(getActivity(), R.drawable.placeholder_small);
        imageSize = XUtils.convertToPx(getActivity(), 45f);
        ViewKt.doOnLayout(activity.bottomNavigation, v -> {
            if (getActivity() == null || binding == null) return Unit.INSTANCE;
            lastSpacing = activity.bottomNavigation.getHeight()*2;
            binding.songsList.addItemDecoration(new BottomSpacingDecoration(lastSpacing));
            return Unit.INSTANCE;
        });

        binding.songsList.setLayoutManager(new LinearLayoutManager(getContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        isUserRefreshing = false;
        isSortingInProgress = false;
        isSortSheetShowing = false;
        pendingOrderedReveal = false;
        concatAdapter = null;
        songsAdapter = null;
        headerAdapter = null;
        scroller = null;
        binding = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdown();
        fab = null;
        activity = null;
        a = null;
    }

    public void setupSongsList(ArrayList<HashMap<String, Object>> list) {

    }

    private boolean isSortOrRefreshBlocked() {
        if (binding == null) return true;
        if (isSortingInProgress || isUserRefreshing || binding.swipeRefreshLayout.isRefreshing()) {
            return true;
        }
        RecyclerView.ItemAnimator animator = binding.songsList.getItemAnimator();
        return animator != null && animator.isRunning();
    }

    public void setUpListeners() {
        binding.swipeRefreshLayout.setOnRefreshListener(() -> {
            if (scroller != null) {
                scroller.setForceHidden(true);
            }
            isUserRefreshing = true;
            refreshStartTime = SystemClock.uptimeMillis();
            binding.songsList.animate()
                    .alpha(0.55f)
                    .setDuration(200L)
                    .setInterpolator(new PathInterpolator(0.3f, 0f, 0.8f, 0.15f))
                    .start();
            forceUpdate = true;
            SongMetadataHelper.clearCachedList();
            loadSongs();
        });
    }

    public class SongsListAdapter extends RecyclerView.Adapter<SongsListAdapter.ViewHolder> {

        int c1 = MaterialColorUtils.colorPrimary;
        int c2 = MaterialColorUtils.colorSecondary;
        int c3 = MaterialColorUtils.colorOnSurface;
        int c4 = MaterialColorUtils.colorOutline;

        private ArrayList<Song> data;

        private static final int TYPE_SINGLE = -1;
        private static final int TYPE_TOP = 0;
        private static final int TYPE_MIDDLE = 1;
        private static final int TYPE_BOTTOM = 2;

        public SongsListAdapter(Context c, ArrayList<Song> arraylist) {
            int resId = R.drawable.placeholder_small;
            Uri uri = Uri.parse("android.resource://" + c.getPackageName() + "/" + resId);
            data = new ArrayList<>(arraylist);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            int layout;
            if (viewType == TYPE_TOP) layout = R.layout.song_item_top;
            else if (viewType == TYPE_BOTTOM) layout = R.layout.song_item_bottom;
            else if (viewType == TYPE_SINGLE) layout = R.layout.song_item_single;
            else layout = R.layout.song_item_middle;

            return new ViewHolder(inflater.inflate(layout, parent, false));
        }


        @Override
        public void onBindViewHolder(ViewHolder holder, int position) {
            View view = holder.itemView;
            view.animate().cancel();
            if (pendingOrderedReveal) {
                view.setAlpha(0f);
                view.setScaleX(0.94f);
                view.setScaleY(0.94f);
                view.setTranslationY(XUtils.convertToPx(view.getContext(), 14f));
            } else {
                view.setAlpha(1f);
                view.setScaleX(1f);
                view.setScaleY(1f);
                view.setTranslationY(0f);
            }
            SongItemMiddleBinding binding = SongItemMiddleBinding.bind(view);
            if (a.getController() != null && !a.getController().isPlaying()) binding.vumeterView.pause(); else binding.vumeterView.resume();
            if (getItemId(position) == currentSongID) {
                binding.item.setChecked(true);
                binding.vumeterFrame.setVisibility(View.VISIBLE);
                binding.SongTitle.setTextColor(c1);
                binding.SongArtist.setTextColor(c2);
                if (a.getController() != null && a.getController().isPlaying()) binding.vumeterView.resume(); else binding.vumeterView.stop();
            } else {
                binding.item.setChecked(false);
                binding.vumeterFrame.setVisibility(View.INVISIBLE);
                binding.SongTitle.setTextColor(c3);
                binding.SongArtist.setTextColor(c4);
            }
            coverUri = data.get(position).getArtworkUri();
            title = data.get(position).title;
            artist = data.get(position).artist;
            Glide.with(f)
                    .load(coverUri)
                    .centerCrop()
                    .fallback(placeholder)
                    .error(placeholder)
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                    .signature(new ObjectKey(data.get(position).dateModified))
                    .transition(DrawableTransitionOptions.withCrossFade())
                    .placeholder(placeholder)
                    .override(imageSize, imageSize)
                    .into(binding.songCover);
            if (title == null || title.isEmpty()) {
                binding.SongTitle.setText(getString(R.string.unknown));
            } else {
                binding.SongTitle.setText(title);
                binding.SongArtist.setText(artist);
            }

            binding.item.setOnClickListener(v -> {
                if (a.getController() == null ) return;
                if (activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_SETTLING || activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_DRAGGING) return;
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastClickTime < DEBOUNCE_MS) {
                    return;
                }
                lastClickTime = currentTime;
                a.setSong(position);
                updateActiveItem(position);
            });
            binding.optionsIcon.setOnClickListener(v -> {
                //freeze(true);
            });

        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        @Override
        public long getItemId(int position) {
            String path = data.get(position).path;
            return path.hashCode();
        }

        @Override
        public void onViewRecycled(@NonNull ViewHolder holder) {
            super.onViewRecycled(holder);
            View v = holder.itemView.findViewById(R.id.songCover);
            Glide.with(holder.itemView.getContext()).clear(v);
        }

        @Override
        public int getItemViewType(int position) {
            int size = getItemCount();

            if (size == 1) {
                return TYPE_SINGLE;
            }

            if (size == 2) {
                return position == 0 ? TYPE_TOP : TYPE_BOTTOM;
            }

            if (position == 0) return TYPE_TOP;
            if (position == size - 1) return TYPE_BOTTOM;
            return TYPE_MIDDLE;
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            public ViewHolder(View v) {
                super(v);
            }
        }

        public int indexOfPath(@Nullable String path) {
            if (path == null) return -1;
            for (int i = 0; i < data.size(); i++) {
                if (Objects.equals(data.get(i).path, path)) {
                    return i;
                }
            }
            return -1;
        }

        public void updateData(@NonNull ArrayList<Song> newList) {
            final int gen = ++sortGeneration;
            final ArrayList<Song> newSnapshot = new ArrayList<>(newList);
            if (binding == null || !isAdded()) return;
            ArrayList<SongsListAdapter.ViewHolder> visibleOut = collectSortedSongHolders();
            if (this.data.isEmpty() || visibleOut.isEmpty()) {
                data.clear();
                data.addAll(newSnapshot);
                recomputeCurrentPos();
                pendingOrderedReveal = true;
                notifyDataSetChanged();
                binding.songsList.post(() -> {
                    if (gen != sortGeneration || binding == null || !isAdded()) return;
                    playRefreshRevealAnimation();
                    isSortingInProgress = false;
                });
                return;
            }

            float dipPx = XUtils.convertToPx(requireContext(), 10f);
            PathInterpolator accel = new PathInterpolator(0.3f, 0f, 1f, 1f);
            for (int i = 0; i < visibleOut.size(); i++) {
                View view = visibleOut.get(i).itemView;
                view.animate().cancel();
                view.animate()
                        .alpha(0f)
                        .translationY(dipPx)
                        .scaleX(0.96f)
                        .scaleY(0.96f)
                        .setStartDelay(Math.min(i, 6) * 8L)
                        .setDuration(105L)
                        .setInterpolator(accel)
                        .start();
            }

            mainHandler.postDelayed(() -> {
                if (gen != sortGeneration || binding == null || !isAdded()) return;
                data.clear();
                data.addAll(newSnapshot);
                recomputeCurrentPos();
                pendingOrderedReveal = true;
                if (binding.songsList.getItemAnimator() != null) {
                    binding.songsList.getItemAnimator().endAnimations();
                }
                notifyDataSetChanged();
                binding.songsList.post(() -> {
                    if (gen != sortGeneration || binding == null || !isAdded()) return;
                    playRefreshRevealAnimation();
                    isSortingInProgress = false;
                });
            }, 160L);
        }

        private void recomputeCurrentPos() {
            if (currentSongID != -1) {
                currentPos = -1;
                for (int idx = 0; idx < data.size(); idx++) {
                    if ((int) getItemId(idx) == currentSongID) {
                        currentPos = idx;
                        break;
                    }
                }
            }
        }
    }

    private static class SongDiffCallback extends DiffUtil.Callback {
        private final ArrayList<Song> oldList;
        private final ArrayList<Song> newList;

        SongDiffCallback(@NonNull ArrayList<Song> oldList, @NonNull ArrayList<Song> newList) {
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
            return Objects.equals(oldList.get(oldItemPosition).path, newList.get(newItemPosition).path);
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            if (getGroupType(oldItemPosition, oldList.size()) != getGroupType(newItemPosition, newList.size())) {
                return false;
            }
            Song o = oldList.get(oldItemPosition);
            Song n = newList.get(newItemPosition);
            return o.dateModified == n.dateModified
                    && Objects.equals(o.title, n.title)
                    && Objects.equals(o.artist, n.artist);
        }

        private static int getGroupType(int pos, int size) {
            if (size == 1) return -1;
            if (size == 2) return pos == 0 ? 0 : 2;
            if (pos == 0) return 0;
            if (pos == size - 1) return 2;
            return 1;
        }
    }

    public class HeaderAdapter extends RecyclerView.Adapter<HeaderAdapter.HeaderViewHolder>{
        @NonNull
        @Override
        public HeaderViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View headerView = LayoutInflater.from(parent.getContext()).inflate(R.layout.header_view, parent, false);
            return new HeaderViewHolder(headerView);
        }

        @Override
        public void onBindViewHolder(@NonNull HeaderViewHolder holder, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty()) {
                MaterialButton filterButton = holder.itemView.findViewById(R.id.sort_filter_button);
                filterButton.setText(getSortLabel(DataManager.getSongFilterType()));
                return;
            }
            super.onBindViewHolder(holder, position, payloads);
        }

        private String getSortLabel(SongSorter.SortBy sortBy) {
            switch (sortBy) {
                case TITLE: return getString(R.string.sort_name);
                case ARTIST: return getString(R.string.sort_artist);
                case ALBUM: return getString(R.string.sort_album);
                case ALBUM_ARTIST: return getString(R.string.sort_album_artist);
                case YEAR: return getString(R.string.sort_year);
                case TRACK: return getString(R.string.sort_track);
                case DURATION: return "Duration";
                case DATE_ADDED: return getString(R.string.sort_date_added);
                case DATE_MODIFIED: return getString(R.string.sort_date_modified);
                case SIZE: return getString(R.string.sort_size);
                default: return getString(R.string.sort_by);
            }
        }

        @Override
        public void onBindViewHolder(HeaderViewHolder holder, int position) {
            activity.bottomNavigation.post(() -> {
                Drawable thumbDrawable = Objects.requireNonNull(ContextCompat.getDrawable(requireContext(), com.xapps.media.xmusic.fastscroll.R.drawable.afs_md2_thumb));
                DrawableCompat.setTint(thumbDrawable, MaterialColorUtils.colorPrimary);
                if (scroller == null) scroller = new FastScrollerBuilder(binding.songsList).useMd2Style().setPopupStyle(t -> {
                    t.setTextColor(MaterialColorUtils.colorOnPrimaryContainer);
                    t.setTextSize(XUtils.convertSpToPx(requireContext(), 18f));
                    t.setGravity(Gravity.CENTER);
                    t.setBackground(ContextCompat.getDrawable(requireContext(), R.drawable.shape_clover));
                }).setPopupTextProvider((view, position2) -> {
                    if (position2 <= 0 || position2 - 1 >= RuntimeData.songs.size()) {
                        return "—";
                    }

                    Song song = RuntimeData.songs.get(position2 - 1);
                    String title = song.title;

                    if (title == null || title.isEmpty()) {
                        return "#";
                    }

                    return String.valueOf(Character.toUpperCase(title.charAt(0)));
                }).setPadding(0, XUtils.convertToPx(requireContext(), 8f) + holder.itemView.getHeight(), 0, XUtils.convertToPx(requireContext(), 8f))
                .setThumbDrawable(thumbDrawable).build();
            });
            View view = holder.itemView;
            MaterialButton orderButton = view.findViewById(R.id.order_type_button);
            orderButton.setChecked(!DataManager.isDescendingOrder());
            MaterialButton filterButton = view.findViewById(R.id.sort_filter_button);
            filterButton.setText(getSortLabel(DataManager.getSongFilterType()));
            MaterialButton playAllButton = view.findViewById(R.id.play_all_button);
            MaterialButton shuffleAllButton = view.findViewById(R.id.shuffle_all_button);

            playAllButton.setOnClickListener(v -> {
                if (a == null || a.getController() == null || RuntimeData.songs.isEmpty()) return;
                if (activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_SETTLING
                        || activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_DRAGGING) return;
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastClickTime < DEBOUNCE_MS) return;
                lastClickTime = currentTime;
                a.setSong(0);
                updateActiveItem(0);
            });

            shuffleAllButton.setOnClickListener(v -> shuffle());
            orderButton.setOnClickListener(v -> {
                boolean b = orderButton.isChecked();
                if (isSortOrRefreshBlocked() || isSortSheetShowing) {
                    orderButton.setChecked(!b);
                    return;
                }
                isSortingInProgress = true;
                DataManager.setDescendingOrder(!b);
                SongSorter.sort(RuntimeData.songs, DataManager.getSongFilterType(), !b, sorted -> {
                    if (binding == null || songsAdapter == null || a == null) {
                        isSortingInProgress = false;
                        return;
                    }
                    RuntimeData.songs = sorted;
                    songsAdapter.updateData(sorted);
                    a.updateSongsQueue(RuntimeData.songs);
                });
            });
            filterButton.setOnClickListener(v -> {
                if (isSortOrRefreshBlocked() || isSortSheetShowing) return;
                isSortSheetShowing = true;
                LayoutFiltersContainerBinding b = LayoutFiltersContainerBinding.inflate(getLayoutInflater());
                BottomSheetDialog bs = new BottomSheetDialog(requireContext());
                bs.getBehavior().setFitToContents(true);
                bs.getBehavior().setSkipCollapsed(true);
                bs.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
                bs.setContentView(b.getRoot());
                bs.setOnShowListener(dialog -> {
                    BottomSheetDialog d = (BottomSheetDialog) dialog;
                    FrameLayout bottomSheet = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);
                    if (bottomSheet != null) {
                        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottomSheet);
                        behavior.setFitToContents(true);
                        behavior.setSkipCollapsed(true);
                        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                    }
                });
                switch (DataManager.getSongFilterType()) {
                    case TITLE :
                        b.firstItem.setChecked(true);
                        b.firstRadio.setChecked(true);
                        b.firstText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.firstText.setTypeface(b.firstText.getTypeface(), Typeface.BOLD);
                        break;
                    case ARTIST :
                        b.secondItem.setChecked(true);
                        b.secondRadio.setChecked(true);
                        b.secondText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.secondText.setTypeface(b.secondText.getTypeface(), Typeface.BOLD);
                        break;
                    case ALBUM :
                        b.thirdItem.setChecked(true);
                        b.thirdRadio.setChecked(true);
                        b.thirdText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.thirdText.setTypeface(b.thirdText.getTypeface(), Typeface.BOLD);
                        break;
                    case ALBUM_ARTIST :
                        b.fourthItem.setChecked(true);
                        b.fourthRadio.setChecked(true);
                        b.fourthText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.fourthText.setTypeface(b.fourthText.getTypeface(), Typeface.BOLD);
                        break;
                    case YEAR :
                        b.fifthItem.setChecked(true);
                        b.fifthRadio.setChecked(true);
                        b.fifthText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.fifthText.setTypeface(b.fifthText.getTypeface(), Typeface.BOLD);
                        break;
                    case TRACK :
                        b.sixthItem.setChecked(true);
                        b.sixthRadio.setChecked(true);
                        b.sixthText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.sixthText.setTypeface(b.sixthText.getTypeface(), Typeface.BOLD);
                        break;
                    case DURATION :
                        b.seventhItem.setChecked(true);
                        b.seventhRadio.setChecked(true);
                        b.seventhText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.seventhText.setTypeface(b.seventhText.getTypeface(), Typeface.BOLD);
                        break;
                    case DATE_ADDED :
                        b.eighthItem.setChecked(true);
                        b.eighthRadio.setChecked(true);
                        b.eighthText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.eighthText.setTypeface(b.eighthText.getTypeface(), Typeface.BOLD);
                        break;
                    case DATE_MODIFIED :
                        b.ninthItem.setChecked(true);
                        b.ninthRadio.setChecked(true);
                        b.ninthText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.ninthText.setTypeface(b.ninthText.getTypeface(), Typeface.BOLD);
                        break;
                    case SIZE :
                        b.tenthItem.setChecked(true);
                        b.tenthRadio.setChecked(true);
                        b.tenthText.setTextColor(MaterialColorUtils.colorPrimary);
                        b.tenthText.setTypeface(b.tenthText.getTypeface(), Typeface.BOLD);
                        break;
                }
                View.OnClickListener applyFilter = viewClicked -> {
                    if (isSortOrRefreshBlocked()) return;
                    SongSorter.SortBy sortBy;
                    int id = viewClicked.getId();
                    if (id == R.id.first_item) sortBy = SongSorter.SortBy.TITLE;
                    else if (id == R.id.second_item) sortBy = SongSorter.SortBy.ARTIST;
                    else if (id == R.id.third_item) sortBy = SongSorter.SortBy.ALBUM;
                    else if (id == R.id.fourth_item) sortBy = SongSorter.SortBy.ALBUM_ARTIST;
                    else if (id == R.id.fifth_item) sortBy = SongSorter.SortBy.YEAR;
                    else if (id == R.id.sixth_item) sortBy = SongSorter.SortBy.TRACK;
                    else if (id == R.id.seventh_item) sortBy = SongSorter.SortBy.DURATION;
                    else if (id == R.id.eighth_item) sortBy = SongSorter.SortBy.DATE_ADDED;
                    else if (id == R.id.ninth_item) sortBy = SongSorter.SortBy.DATE_MODIFIED;
                    else sortBy = SongSorter.SortBy.SIZE;

                    isSortingInProgress = true;
                    DataManager.setSongFilterType(sortBy);
                    filterButton.setText(getSortLabel(sortBy));
                    SongSorter.sort(RuntimeData.songs, sortBy, DataManager.isDescendingOrder(), sortedMap -> {
                        if (binding == null || songsAdapter == null || a == null) {
                            isSortingInProgress = false;
                            return;
                        }
                        RuntimeData.songs = sortedMap;
                        songsAdapter.updateData(sortedMap);
                        a.updateSongsQueue(RuntimeData.songs);
                    });
                    bs.dismiss();
                };
                b.firstItem.setOnClickListener(applyFilter);
                b.secondItem.setOnClickListener(applyFilter);
                b.thirdItem.setOnClickListener(applyFilter);
                b.fourthItem.setOnClickListener(applyFilter);
                b.fifthItem.setOnClickListener(applyFilter);
                b.sixthItem.setOnClickListener(applyFilter);
                b.seventhItem.setOnClickListener(applyFilter);
                b.eighthItem.setOnClickListener(applyFilter);
                b.ninthItem.setOnClickListener(applyFilter);
                b.tenthItem.setOnClickListener(applyFilter);
                bs.setTitle(getString(R.string.sort_by));
                bs.show();
                if (DataManager.isBlurOn() && XUtils.areBlursOrDynamicColorsSupported()) XUtils.animateBlur(activity.Coordinator, true, 300);
                bs.setOnDismissListener(dialog -> {
                    isSortSheetShowing = false;
                    if (DataManager.isBlurOn() && XUtils.areBlursOrDynamicColorsSupported()) XUtils.animateBlur(activity.Coordinator, false, 50);
                });
            });

        }

        @Override
        public int getItemCount() {
            return 1;
        }
        public static class HeaderViewHolder extends RecyclerView.ViewHolder {
            public HeaderViewHolder(View itemView) {
                super(itemView);
            }
        }
    }

    public void adjustUI() {
        if (songsAdapter != null && a != null && a.getUIManager() != null) {
            updateActiveSong(a.getUIManager().resolveActiveSongPath(-1));
        } else if (songsAdapter != null && CallbackInterface.service() != null) {
            Song current = CallbackInterface.service().getCurrentSong();
            updateActiveSong(current != null ? current.path : null);
        }
    }

    public class BottomSpacingDecoration extends RecyclerView.ItemDecoration {
        private final int bottomSpacing;
        private int spacing;
        private int sideSpacing;
        public BottomSpacingDecoration(int bottomSpacing) {
            sideSpacing = XUtils.convertToPx(getActivity(), 12f);
            this.bottomSpacing = bottomSpacing;
            spacing = XUtils.convertToPx(getActivity(), 2f);
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int position = parent.getChildAdapterPosition(view);
            if (position == RecyclerView.NO_POSITION) return;
            if (position == state.getItemCount() -1 ) {
                outRect.set(sideSpacing, 0, sideSpacing, bottomSpacing);
            } else {
                outRect.set(sideSpacing, 0, sideSpacing, spacing);
            }
        }
    }

    public void shuffle() {
        if (a == null || a.getController() == null || RuntimeData.songs.isEmpty()) return;
        if (activity != null && (activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_SETTLING
                || activity.miniPlayer.getState() == ExpressiveBottomSheet.STATE_DRAGGING)) return;
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastClickTime < DEBOUNCE_MS) {
            return;
        }
        lastClickTime = currentTime;
        int r = new Random().nextInt(RuntimeData.songs.size());
        a.setSong(r);
        if (forceUpdate) forceUpdate = false;
        updateActiveItem(r);
    }

    @Override
    public void updateActiveSong(@Nullable String songPath) {
        if (songsAdapter == null) return;
        updateActiveItem(songsAdapter.indexOfPath(songPath));
    }

    @Override
    public void updateActiveItem(int i) {
        if (a == null || songsAdapter == null) return;
        oldPos = currentPos;
        oldSongID = currentSongID;
        if (i >= 0 && i < songsAdapter.getItemCount()) currentSongID = (int) songsAdapter.getItemId(i); else currentSongID = -1;
        currentPos = (i >= 0 && i < songsAdapter.getItemCount()) ? i : -1;
        if (currentPos == oldPos || a.getController() == null || oldSongID == currentSongID) return;
        if (oldSongID != -1 && oldPos != -1) songsAdapter.notifyItemChanged(oldPos, "color");
        if (currentSongID != -1 && currentPos != -1) songsAdapter.notifyItemChanged(currentPos, "color");
    }

    public void updateVumeter(boolean b) {
        if (binding == null) return;
        if (binding.songsList.findViewHolderForAdapterPosition(currentPos+1) instanceof HeaderAdapter.HeaderViewHolder) return;
        SongsListAdapter.ViewHolder v = (SongsListAdapter.ViewHolder) binding.songsList.findViewHolderForAdapterPosition(currentPos+1);
        if (v != null) {
            if (b) {
                PlayingIndicatorView view = (PlayingIndicatorView) v.itemView.findViewById(R.id.vumeter_view);
                if (view != null) view.resume();
            } else {
                PlayingIndicatorView view = (PlayingIndicatorView) v.itemView.findViewById(R.id.vumeter_view);
                if (view != null) view.stop();
            }
        }
    }

    private ArrayList<SongsListAdapter.ViewHolder> collectSortedSongHolders() {
        ArrayList<SongsListAdapter.ViewHolder> holders = new ArrayList<>();
        if (binding == null) return holders;
        int childCount = binding.songsList.getChildCount();
        for (int i = 0; i < childCount; i++) {
            RecyclerView.ViewHolder vh = binding.songsList.getChildViewHolder(binding.songsList.getChildAt(i));
            if (vh instanceof SongsListAdapter.ViewHolder) {
                holders.add((SongsListAdapter.ViewHolder) vh);
            }
        }
        holders.sort((v1, v2) -> Integer.compare(v1.getBindingAdapterPosition(), v2.getBindingAdapterPosition()));
        return holders;
    }

    private void playRefreshRevealAnimation() {
        if (binding == null) return;
        pendingOrderedReveal = false;
        PathInterpolator decel = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
        binding.songsList.animate().cancel();
        binding.songsList.animate()
                .alpha(1f)
                .setDuration(320L)
                .setInterpolator(decel)
                .start();

        ArrayList<SongsListAdapter.ViewHolder> holders = collectSortedSongHolders();
        float risePx = XUtils.convertToPx(requireContext(), 14f);
        for (int i = 0; i < holders.size(); i++) {
            View child = holders.get(i).itemView;
            child.animate().cancel();
            child.setScaleX(0.94f);
            child.setScaleY(0.94f);
            child.setTranslationY(risePx);
            child.setAlpha(0f);
            child.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .alpha(1f)
                    .setStartDelay(Math.min(i, 10) * 18L)
                    .setDuration(280L)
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
            if (scroller != null) scroller.setForceHidden(true);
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
                loadSongs();
            });
        } else {
            if (scroller != null) scroller.setForceHidden(false);
            binding.emptyLayout.setVisibility(View.GONE);
            binding.swipeRefreshLayout.setVisibility(View.VISIBLE);
        }
    }

    private void loadSongs() {
        executor.execute(() -> {
            SongMetadataHelper.getAllSongs(getActivity(), SongLoadListener.on(list -> {
                if (getActivity() == null) return;
                SongSorter.sort(list, DataManager.getSongFilterType(), DataManager.isDescendingOrder(), sortedList -> {
                    if (getActivity() == null || binding == null) return;
                    RuntimeData.songs = sortedList;
                    if (a != null) a.updateSongsQueue(sortedList);
                    size = RuntimeData.songs.size();
                    mainHandler.post(() -> {
                        if (binding == null || getActivity() == null) return;
                        if (concatAdapter == null) {
                            songsAdapter = new SongsListAdapter(getActivity(), RuntimeData.songs);
                            headerAdapter = new HeaderAdapter();
                            concatAdapter = new ConcatAdapter(headerAdapter, songsAdapter);
                            binding.songsList.setItemAnimator(new ExpressiveItemAnimator(requireContext()));
                            binding.songsList.setAdapter(concatAdapter);
                            binding.swipeRefreshLayout.setRefreshing(false);
                            isUserRefreshing = false;
                            updateEmptyState(RuntimeData.songs.isEmpty());
                            if (a != null) {
                                a.dismissSplashScreen();
                                if (a.getUIManager() != null) {
                                    a.getUIManager().updateContent(-1, true);
                                }
                                adjustUI();
                            }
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
                                if (songsAdapter != null) {
                                    songsAdapter.updateData(RuntimeData.songs);
                                }
                                updateEmptyState(RuntimeData.songs.isEmpty());
                                if (!RuntimeData.songs.isEmpty()) {
                                    playRefreshRevealAnimation();
                                }
                            }, remaining);
                        }
                    });
                });
            }, e -> {
                Log.e("SongsListFragment", "Failed to load songs", e);
                mainHandler.post(() -> {
                    if (binding != null) {
                        isUserRefreshing = false;
                        binding.swipeRefreshLayout.setRefreshing(false);
                        if (RuntimeData.songs.isEmpty()) {
                            updateEmptyState(true);
                        } else {
                            binding.songsList.animate().alpha(1f).setDuration(200L).start();
                        }
                    }
                    if (a != null) a.dismissSplashScreen();
                });
            }));
        });
    }

    @Override
    public void freeze(boolean b) {
        if (binding == null) return;
        binding.blockingOverlay.setClickable(b);
    }
}
