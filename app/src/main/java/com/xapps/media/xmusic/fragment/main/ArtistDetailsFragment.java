package com.xapps.media.xmusic.fragment.main;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.transition.DrawableCrossFadeFactory;
import com.bumptech.glide.signature.ObjectKey;
import com.google.android.material.color.MaterialColors;
import com.xapps.media.xmusic.R;
import com.xapps.media.xmusic.activity.RootActivity;
import com.xapps.media.xmusic.data.RuntimeData;
import com.xapps.media.xmusic.databinding.FragmentArtistDetailsBinding;
import com.xapps.media.xmusic.databinding.LayoutArtistDetailsHeaderBinding;
import com.xapps.media.xmusic.databinding.SongItemMiddleBinding;
import com.xapps.media.xmusic.models.Artist;
import com.xapps.media.xmusic.models.Song;
import com.xapps.media.xmusic.ui.widget.ExpressiveBottomSheet;
import com.xapps.media.xmusic.ui.widget.PlayingIndicatorView;
import com.xapps.media.xmusic.utils.MaterialColorUtils;
import com.xapps.media.xmusic.utils.XUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Objects;

public class ArtistDetailsFragment extends Fragment {

    private static final String ARG_ARTIST_ID = "arg_artist_id";
    private static final String ARG_ARTIST_NAME = "arg_artist_name";
    private static final String ARG_NUM_ALBUMS = "arg_num_albums";
    private static final String ARG_NUM_TRACKS = "arg_num_tracks";
    private static final String ARG_COVER_URI = "arg_cover_uri";

    @Nullable
    private static Drawable pendingHeroPlaceholder;
    @Nullable
    private static ArrayList<Song> pendingSongs;

    public static void setPendingOpenData(@Nullable Drawable heroPlaceholder, @Nullable ArrayList<Song> songs) {
        pendingHeroPlaceholder = heroPlaceholder;
        pendingSongs = songs;
    }

    public static void clearPendingOpenData() {
        pendingHeroPlaceholder = null;
        pendingSongs = null;
    }

    private FragmentArtistDetailsBinding binding;
    private RootActivity rootActivity;
    private ArtistSongsAdapter songsAdapter;
    private final ArrayList<Song> artistSongs = new ArrayList<>();
    private Drawable songPlaceholder;
    private int songImageSize;
    private long lastClickTime = 0L;
    private static final long DEBOUNCE_MS = 300L;
    private String activeSongPath = "";
    private String artistQueueKey = "artist:";

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
            if (!isAdded() || binding == null) return;
            syncActiveSongFromController();
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            if (!isAdded() || binding == null) return;
            updateActiveVumeter(isPlaying);
        }
    };

    public static ArtistDetailsFragment newInstance(@NonNull Artist artist, @Nullable Uri coverUri) {
        Bundle args = new Bundle();
        args.putLong(ARG_ARTIST_ID, artist.id);
        args.putString(ARG_ARTIST_NAME, artist.name);
        args.putInt(ARG_NUM_ALBUMS, artist.numberOfAlbums);
        args.putInt(ARG_NUM_TRACKS, artist.numberOfTracks);
        args.putString(ARG_COVER_URI, coverUri != null ? coverUri.toString() : null);

        ArtistDetailsFragment fragment = new ArtistDetailsFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentArtistDetailsBinding.inflate(inflater, container, false);
        rootActivity = (RootActivity) getActivity();
        init();
        return binding.getRoot();
    }

    private void init() {
        Bundle args = getArguments();
        if (args == null) return;

        String rawName = args.getString(ARG_ARTIST_NAME);
        artistQueueKey = "artist:" + (rawName != null ? rawName : "");
        String displayName = (rawName == null || rawName.trim().isEmpty())
                ? getString(R.string.unknown)
                : rawName;
        int numAlbums = args.getInt(ARG_NUM_ALBUMS, 0);
        int numTracks = args.getInt(ARG_NUM_TRACKS, 0);
        String coverStr = args.getString(ARG_COVER_URI);
        Uri coverUri = coverStr != null ? Uri.parse(coverStr) : null;

        songPlaceholder = ContextCompat.getDrawable(requireContext(), R.drawable.placeholder_small);
        songImageSize = XUtils.convertToPx(requireContext(), 45f);

        int statusBarHeight = XUtils.getStatusBarHeight(requireContext());
        if (statusBarHeight > 0) {
            ViewGroup.LayoutParams heroLp = binding.collapsingToolbar.getLayoutParams();
            heroLp.height += statusBarHeight;
            binding.collapsingToolbar.setLayoutParams(heroLp);

            ViewGroup.MarginLayoutParams toolbarLp =
                    (ViewGroup.MarginLayoutParams) binding.toolbar.getLayoutParams();
            toolbarLp.topMargin += statusBarHeight;
            binding.toolbar.setLayoutParams(toolbarLp);

            ViewGroup.LayoutParams topScrimLp = binding.heroTopScrim.getLayoutParams();
            topScrimLp.height += statusBarHeight;
            binding.heroTopScrim.setLayoutParams(topScrimLp);
        }

        setupHeroScrim();

        Drawable heroPlaceholder = pendingHeroPlaceholder;
        ArrayList<Song> prefilteredSongs = pendingSongs;
        clearPendingOpenData();

        RequestBuilder<Drawable> heroRequest = Glide.with(this)
                .load(coverUri)
                .centerCrop()
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE);
        if (heroPlaceholder != null) {
            binding.artistHeroImage.setImageDrawable(heroPlaceholder);
            heroRequest.placeholder(heroPlaceholder)
                    .error(heroPlaceholder)
                    .fallback(heroPlaceholder)
                    .dontAnimate();
        } else {
            DrawableCrossFadeFactory crossFadeFactory =
                    new DrawableCrossFadeFactory.Builder().setCrossFadeEnabled(true).build();
            binding.artistHeroImage.setImageDrawable(null);
            heroRequest.fallback(R.drawable.artist_placeholder)
                    .error(R.drawable.artist_placeholder)
                    .transition(DrawableTransitionOptions.withCrossFade(crossFadeFactory));
        }
        heroRequest.into(binding.artistHeroImage);

        binding.heroArtistName.setText(displayName);
        binding.collapsedTitle.setText(displayName);

        artistSongs.clear();
        if (prefilteredSongs != null) {
            artistSongs.addAll(prefilteredSongs);
        } else {
            collectArtistSongs(rawName);
        }

        int trackCount = !artistSongs.isEmpty() ? artistSongs.size() : numTracks;
        String trackStr = trackCount + " " + (trackCount == 1 ? "Track" : "Tracks");
        String albumStr = numAlbums + " " + (numAlbums == 1 ? "Album" : "Albums");
        binding.heroArtistSubtitle.setText(trackStr + " • " + albumStr);

        binding.toolbar.setNavigationOnClickListener(v ->
                requireActivity().getOnBackPressedDispatcher().onBackPressed()
        );

        final int shiftRange = XUtils.convertToPx(requireContext(), 20f);
        binding.appbar.addOnOffsetChangedListener((appBarLayout, verticalOffset) -> {
            if (binding == null) return;
            int totalRange = appBarLayout.getTotalScrollRange();
            if (totalRange <= 0) return;

            float fraction = Math.min(1f, Math.max(0f, Math.abs(verticalOffset) / (float) totalRange));
            float heroAlpha = Math.max(0f, 1f - fraction * 1.45f);
            binding.heroTitleContainer.setAlpha(heroAlpha);
            binding.heroTitleContainer.setTranslationY(-fraction * shiftRange);

            float scrimAlpha = Math.max(0f, Math.min(1f, (fraction - 0.50f) / 0.32f));
            binding.collapsedScrim.setAlpha(scrimAlpha);

            float collapsedAlpha = Math.max(0f, Math.min(1f, (fraction - 0.68f) / 0.25f));
            binding.collapsedTitle.setAlpha(collapsedAlpha);
        });

        binding.songsRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.songsRecyclerView.setItemAnimator(null);

        songsAdapter = new ArtistSongsAdapter(artistSongs);
        DetailsHeaderAdapter headerAdapter = new DetailsHeaderAdapter();
        binding.songsRecyclerView.setAdapter(new ConcatAdapter(headerAdapter, songsAdapter));
        binding.songsRecyclerView.addItemDecoration(
                new BottomSpacingDecoration(XUtils.convertToPx(requireContext(), 16f))
        );

        if (rootActivity != null) {
            MediaController controller = rootActivity.getController();
            if (controller != null) {
                controller.addListener(playerListener);
                syncActiveSongFromController();
            }
        }
    }

    private void setupHeroScrim() {
        int surfaceContainer = MaterialColors.getColor(
                binding.coordinator,
                com.google.android.material.R.attr.colorSurfaceContainer
        );
        GradientDrawable scrim = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{
                        Color.TRANSPARENT,
                        ColorUtils.setAlphaComponent(surfaceContainer, 90),
                        ColorUtils.setAlphaComponent(surfaceContainer, 195),
                        surfaceContainer
                }
        );
        binding.heroBottomScrim.setBackground(scrim);
    }

    private void collectArtistSongs(@Nullable String artistName) {
        artistSongs.clear();
        if (artistName == null) return;
        for (Song song : RuntimeData.songs) {
            if (Objects.equals(artistName, song.artist)) {
                artistSongs.add(song);
            }
        }
    }

    private void playArtistSong(@NonNull Song song) {
        int localIndex = -1;
        for (int i = 0; i < artistSongs.size(); i++) {
            if (Objects.equals(artistSongs.get(i).path, song.path)) {
                localIndex = i;
                break;
            }
        }
        if (localIndex == -1) return;
        playArtistQueue(new ArrayList<>(artistSongs), localIndex, artistQueueKey);
    }

    private void playArtistQueue(@NonNull ArrayList<Song> queue, int startIndex, @NonNull String queueKey) {
        if (rootActivity == null || rootActivity.getController() == null) return;
        if (rootActivity.getBinding().miniPlayer.getState() == ExpressiveBottomSheet.STATE_SETTLING
                || rootActivity.getBinding().miniPlayer.getState() == ExpressiveBottomSheet.STATE_DRAGGING) {
            return;
        }
        if (startIndex < 0 || startIndex >= queue.size()) return;
        long now = System.currentTimeMillis();
        if (now - lastClickTime < DEBOUNCE_MS) return;
        lastClickTime = now;

        Song targetSong = queue.get(startIndex);
        rootActivity.playQueue(queue, startIndex, queueKey);
        activeSongPath = targetSong.path != null ? targetSong.path : "";
        if (songsAdapter != null) {
            songsAdapter.notifyDataSetChanged();
        }
    }

    private void syncActiveSongFromController() {
        if (rootActivity == null || rootActivity.getController() == null) return;
        String newPath = null;
        if (rootActivity.getUIManager() != null) {
            newPath = rootActivity.getUIManager().resolveActiveSongPath(-1);
        } else {
            MediaItem item = rootActivity.getController().getCurrentMediaItem();
            if (item != null) {
                newPath = item.mediaId;
                if ((newPath == null || newPath.isEmpty()) && item.localConfiguration != null && item.localConfiguration.uri != null) {
                    newPath = item.localConfiguration.uri.getPath();
                }
            }
        }
        String normalized = newPath != null ? newPath : "";
        if (!Objects.equals(activeSongPath, normalized)) {
            activeSongPath = normalized;
            if (songsAdapter != null) {
                songsAdapter.notifyDataSetChanged();
            }
        }
    }

    private void updateActiveVumeter(boolean isPlaying) {
        if (binding == null) return;
        for (int i = 0; i < binding.songsRecyclerView.getChildCount(); i++) {
            View child = binding.songsRecyclerView.getChildAt(i);
            RecyclerView.ViewHolder vh = binding.songsRecyclerView.getChildViewHolder(child);
            if (vh instanceof ArtistSongsAdapter.ViewHolder) {
                PlayingIndicatorView vu = child.findViewById(R.id.vumeter_view);
                View frame = child.findViewById(R.id.vumeter_frame);
                if (vu != null && frame != null && frame.getVisibility() == View.VISIBLE) {
                    if (isPlaying) vu.resume();
                    else vu.stop();
                }
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (rootActivity != null && rootActivity.getController() != null) {
            rootActivity.getController().removeListener(playerListener);
        }
        binding = null;
        rootActivity = null;
    }

    private class DetailsHeaderAdapter extends RecyclerView.Adapter<DetailsHeaderAdapter.HeaderViewHolder> {

        @NonNull
        @Override
        public HeaderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutArtistDetailsHeaderBinding headerBinding = LayoutArtistDetailsHeaderBinding.inflate(
                    LayoutInflater.from(parent.getContext()),
                    parent,
                    false
            );
            return new HeaderViewHolder(headerBinding);
        }

        @Override
        public void onBindViewHolder(@NonNull HeaderViewHolder holder, int position) {
            boolean hasSongs = !artistSongs.isEmpty();
            holder.headerBinding.playAllButton.setEnabled(hasSongs);
            holder.headerBinding.shuffleButton.setEnabled(hasSongs);

            holder.headerBinding.playAllButton.setOnClickListener(v -> {
                if (!artistSongs.isEmpty()) {
                    playArtistSong(artistSongs.get(0));
                }
            });

            holder.headerBinding.shuffleButton.setOnClickListener(v -> {
                if (!artistSongs.isEmpty()) {
                    ArrayList<Song> shuffled = new ArrayList<>(artistSongs);
                    Collections.shuffle(shuffled);
                    playArtistQueue(shuffled, 0, artistQueueKey + ":shuffled");
                }
            });
        }

        @Override
        public int getItemCount() {
            return 1;
        }

        class HeaderViewHolder extends RecyclerView.ViewHolder {
            final LayoutArtistDetailsHeaderBinding headerBinding;

            HeaderViewHolder(@NonNull LayoutArtistDetailsHeaderBinding headerBinding) {
                super(headerBinding.getRoot());
                this.headerBinding = headerBinding;
            }
        }
    }

    private class ArtistSongsAdapter extends RecyclerView.Adapter<ArtistSongsAdapter.ViewHolder> {

        private static final int TYPE_SINGLE = -1;
        private static final int TYPE_TOP = 0;
        private static final int TYPE_MIDDLE = 1;
        private static final int TYPE_BOTTOM = 2;

        private final int c1 = MaterialColorUtils.colorPrimary;
        private final int c2 = MaterialColorUtils.colorSecondary;
        private final int c3 = MaterialColorUtils.colorOnSurface;
        private final int c4 = MaterialColorUtils.colorOutline;

        private final ArrayList<Song> data;

        ArtistSongsAdapter(@NonNull ArrayList<Song> data) {
            this.data = data;
            setHasStableIds(true);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            int layout;
            if (viewType == TYPE_TOP) layout = R.layout.song_item_top;
            else if (viewType == TYPE_BOTTOM) layout = R.layout.song_item_bottom;
            else if (viewType == TYPE_SINGLE) layout = R.layout.song_item_single;
            else layout = R.layout.song_item_middle;
            return new ViewHolder(inflater.inflate(layout, parent, false));
        }

        @SuppressLint("SetTextI18n")
        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Song song = data.get(position);
            SongItemMiddleBinding itemBinding = holder.itemBinding;

            boolean isActive = Objects.equals(song.path, activeSongPath);
            boolean isPlaying = rootActivity != null
                    && rootActivity.getController() != null
                    && rootActivity.getController().isPlaying();

            if (isActive) {
                itemBinding.item.setChecked(true);
                itemBinding.vumeterFrame.setVisibility(View.VISIBLE);
                itemBinding.SongTitle.setTextColor(c1);
                itemBinding.SongArtist.setTextColor(c2);
                if (isPlaying) itemBinding.vumeterView.resume();
                else itemBinding.vumeterView.stop();
            } else {
                itemBinding.item.setChecked(false);
                itemBinding.vumeterFrame.setVisibility(View.INVISIBLE);
                itemBinding.SongTitle.setTextColor(c3);
                itemBinding.SongArtist.setTextColor(c4);
                itemBinding.vumeterView.pause();
            }

            Glide.with(ArtistDetailsFragment.this)
                    .load(song.getArtworkUri())
                    .centerCrop()
                    .fallback(songPlaceholder)
                    .error(songPlaceholder)
                    .placeholder(songPlaceholder)
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                    .signature(new ObjectKey(song.dateModified))
                    .dontAnimate()
                    .override(songImageSize, songImageSize)
                    .into(itemBinding.songCover);

            String title = song.title;
            itemBinding.SongTitle.setText((title == null || title.isEmpty()) ? getString(R.string.unknown) : title);

            String album = song.album;
            String duration = song.getFormattedDuration();
            if (album != null && !album.isEmpty()) {
                itemBinding.SongArtist.setText(album + " • " + duration);
            } else {
                itemBinding.SongArtist.setText(duration);
            }

            itemBinding.item.setOnClickListener(v -> playArtistSong(song));
            itemBinding.optionsIcon.setOnClickListener(v -> {
                // idk?
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        @Override
        public long getItemId(int position) {
            Song song = data.get(position);
            return song.id != 0 ? song.id : Objects.hashCode(song.path);
        }

        @Override
        public void onViewRecycled(@NonNull ViewHolder holder) {
            super.onViewRecycled(holder);
            Glide.with(holder.itemView.getContext()).clear(holder.itemBinding.songCover);
        }

        @Override
        public int getItemViewType(int position) {
            int count = getItemCount();
            if (count == 1) return TYPE_SINGLE;
            if (count == 2) return position == 0 ? TYPE_TOP : TYPE_BOTTOM;
            if (position == 0) return TYPE_TOP;
            if (position == count - 1) return TYPE_BOTTOM;
            return TYPE_MIDDLE;
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            final SongItemMiddleBinding itemBinding;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                this.itemBinding = SongItemMiddleBinding.bind(itemView);
            }
        }
    }

    private class BottomSpacingDecoration extends RecyclerView.ItemDecoration {
        private final int bottomSpacing;
        private final int spacing;
        private final int sideSpacing;

        BottomSpacingDecoration(int bottomSpacing) {
            this.sideSpacing = XUtils.convertToPx(requireContext(), 12f);
            this.bottomSpacing = bottomSpacing;
            this.spacing = XUtils.convertToPx(requireContext(), 2f);
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int position = parent.getChildAdapterPosition(view);
            if (position == RecyclerView.NO_POSITION) return;
            if (position == 0) {
                outRect.set(0, 0, 0, 0);
            } else if (position == state.getItemCount() - 1) {
                outRect.set(sideSpacing, 0, sideSpacing, bottomSpacing);
            } else {
                outRect.set(sideSpacing, 0, sideSpacing, spacing);
            }
        }
    }
}
