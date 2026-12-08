package com.xapps.media.xmusic.service.manager;
import com.xapps.media.xmusic.fragment.base.*;
import com.xapps.media.xmusic.fragment.main.*;
import com.xapps.media.xmusic.fragment.settings.*;
import com.xapps.media.xmusic.fragment.info.*;
import com.xapps.media.xmusic.ui.widget.*;
import com.xapps.media.xmusic.ui.lyrics.*;
import com.xapps.media.xmusic.ui.scroll.*;
import com.xapps.media.xmusic.ui.behavior.*;
import com.xapps.media.xmusic.lyrics.*;
import com.xapps.media.xmusic.callback.*;
import com.xapps.media.xmusic.models.*;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.util.ExperimentalApi;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import com.xapps.media.xmusic.data.RuntimeData;
import com.xapps.media.xmusic.models.Song;
import com.xapps.media.xmusic.R;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class ExoPlayerManager {

    public static final String QUEUE_MAIN = "main";

    private final Handler playerHandler;
    private ExoPlayer player;
    private final ArrayList<Song> mainSongs = new ArrayList<>();
    private final ArrayList<Song> activeQueue = new ArrayList<>();
    private final ArrayList<Song> unshuffledQueue = new ArrayList<>();
    private List<MediaItem> mainMediaItems = new ArrayList<>();
    private List<MediaItem> activeMediaItems = new ArrayList<>();
    private List<MediaItem> unshuffledMediaItems = new ArrayList<>();
    private String activeQueueKey = QUEUE_MAIN;
    private volatile boolean queueShuffled = false;
    private final Context context;
    private final Uri fallbackUri;

    private int previousPlayerState, playerState;

    @OptIn(markerClass = UnstableApi.class)
    @ExperimentalApi
    public ExoPlayerManager(Context context) {
        fallbackUri = Uri.parse("android.resource://" + context.getPackageName() + "/" + R.drawable.placeholder);
        
        this.context = context;
        HandlerThread playerThread = new HandlerThread("ExoPlayerThread");
        playerThread.start();
        playerHandler = new Handler(Looper.getMainLooper());
        
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(context)
                                                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                                                .setEnableAudioFloatOutput(false);

        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build();

        player = new ExoPlayer.Builder(context, renderers)
                .setLooper(Looper.getMainLooper())
                .experimentalSetDynamicSchedulingEnabled(false)
                .setAudioAttributes(attrs, true)
                .build();

        playerHandler.post(() -> player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY || state == Player.STATE_IDLE) {
                    previousPlayerState = playerState;
                    playerState = state;
                }
            }
        }));
                
        context.registerReceiver(noisyReceiver, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    public ExoPlayer getPlayer() {
        return player;
    }
    
    public Handler getPlayerHandler() {
        return playerHandler;
    }
    
    public void destroy() {
        playerHandler.post(() -> {
            if (player != null) {
                player.release();
                player = null;
            }
        });
        context.unregisterReceiver(noisyReceiver);
    }
    
    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
				playerHandler.post(() -> {
                    if (player.isPlaying()) {
                        player.pause();
                    }
				});
            }
        }
    };
    
    public synchronized void updateMediaItems() {
        updateMainSongs(RuntimeData.songs);
    }

    public synchronized void updateMainSongs(List<Song> songs) {
        boolean sameMain = songs != null
                && sameSongsByPath(mainSongs, songs)
                && mainMediaItems.size() == mainSongs.size();
        if (!sameMain) {
            mainSongs.clear();
            if (songs != null) {
                mainSongs.addAll(songs);
            }
            mainMediaItems = buildMediaItems(mainSongs);
        }
        enrichActiveQueueFromMain();
    }

    public synchronized List<MediaItem> setActiveQueue(List<Song> songs, String queueKey) {
        String targetKey = (queueKey != null && !queueKey.isEmpty()) ? queueKey : QUEUE_MAIN;
        if (songs != null
                && Objects.equals(activeQueueKey, targetKey)
                && sameSongsByPath(activeQueue, songs)
                && activeMediaItems.size() == activeQueue.size()) {
            return new ArrayList<>(activeMediaItems);
        }

        if (songs != null
                && QUEUE_MAIN.equals(targetKey)
                && sameSongsByPath(mainSongs, songs)
                && mainMediaItems.size() == mainSongs.size()) {
            activeQueue.clear();
            activeQueue.addAll(mainSongs);
            unshuffledQueue.clear();
            unshuffledQueue.addAll(mainSongs);
            activeQueueKey = QUEUE_MAIN;
            activeMediaItems = new ArrayList<>(mainMediaItems);
            unshuffledMediaItems = new ArrayList<>(mainMediaItems);
            queueShuffled = false;
            return new ArrayList<>(activeMediaItems);
        }

        activeQueue.clear();
        if (songs != null) {
            activeQueue.addAll(songs);
        }
        unshuffledQueue.clear();
        unshuffledQueue.addAll(activeQueue);
        activeQueueKey = targetKey;
        activeMediaItems = buildMediaItems(activeQueue);
        unshuffledMediaItems = new ArrayList<>(activeMediaItems);
        queueShuffled = false;
        return new ArrayList<>(activeMediaItems);
    }

    private static boolean sameSongsByPath(List<Song> a, List<Song> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Song sa = a.get(i);
            Song sb = b.get(i);
            String pa = sa != null ? sa.path : null;
            String pb = sb != null ? sb.path : null;
            if (!Objects.equals(pa, pb)) return false;
        }
        return true;
    }

    public synchronized void restoreActiveQueueFromResume(com.xapps.media.xmusic.service.resume.ResumeState state) {
        activeQueue.clear();
        if (state == null || state.songs == null || state.songs.isEmpty()) {
            activeMediaItems = new ArrayList<>();
            activeQueueKey = QUEUE_MAIN;
            return;
        }
        Map<String, Song> byPath = new HashMap<>();
        for (Song s : mainSongs) {
            if (s.path != null) byPath.put(s.path, s);
        }
        for (Song s : RuntimeData.songs) {
            if (s.path != null && !byPath.containsKey(s.path)) byPath.put(s.path, s);
        }
        for (com.xapps.media.xmusic.service.resume.ResumeSong rs : state.songs) {
            Song matched = rs.path != null ? byPath.get(rs.path) : null;
            if (matched != null) {
                activeQueue.add(matched);
            } else if (rs.path != null) {
                activeQueue.add(new Song(0L, rs.path, rs.title, rs.artist, "", 0L, "", 0, 0, 0L, 0L, 0L, "", 0L));
            }
        }
        unshuffledQueue.clear();
        unshuffledQueue.addAll(activeQueue);
        activeQueueKey = (state.queueKey != null && !state.queueKey.isEmpty()) ? state.queueKey : QUEUE_MAIN;
        activeMediaItems = buildMediaItems(activeQueue);
        unshuffledMediaItems = new ArrayList<>(activeMediaItems);
        queueShuffled = false;
    }

    private void enrichActiveQueueFromMain() {
        if (activeQueue.isEmpty() || mainSongs.isEmpty()) return;
        Map<String, Song> byPath = new HashMap<>(mainSongs.size());
        for (Song s : mainSongs) {
            if (s.path != null) byPath.put(s.path, s);
        }
        for (int i = 0; i < activeQueue.size(); i++) {
            Song cur = activeQueue.get(i);
            if (cur.id == 0L && cur.duration == 0L && cur.path != null) {
                Song full = byPath.get(cur.path);
                if (full != null) {
                    activeQueue.set(i, full);
                }
            }
        }
    }

    public List<MediaItem> buildMediaItems(List<Song> songs) {
        if (songs == null || songs.isEmpty()) return new ArrayList<>();
        ArrayList<MediaItem> items = new ArrayList<>(songs.size());
        for (Song song : songs) {
            if (song == null || song.path == null) continue;
            String title = (song.title != null && !song.title.trim().isEmpty())
                    ? song.title
                    : new File(song.path).getName();
            String artist = (song.artist != null && !song.artist.trim().isEmpty())
                    ? song.artist
                    : "Unknown Artist";
            Uri artworkUri = song.getArtworkUri() != null ? song.getArtworkUri() : fallbackUri;

            MediaMetadata metadata = new MediaMetadata.Builder()
                    .setTitle(title)
                    .setDisplayTitle(title)
                    .setArtist(artist)
                    .setSubtitle(artist)
                    .setArtworkUri(artworkUri)
                    .build();

            items.add(
                    new MediaItem.Builder()
                            .setMediaId(song.path)
                            .setMediaMetadata(metadata)
                            .setUri(Uri.fromFile(new File(song.path)))
                            .build()
            );
        }
        return items;
    }

    public synchronized List<MediaItem> getMediaItems() {
        return new ArrayList<>(activeMediaItems);
    }

    public synchronized List<MediaItem> getMainMediaItems() {
        if (mainMediaItems.isEmpty() && !RuntimeData.songs.isEmpty()) {
            updateMainSongs(RuntimeData.songs);
        }
        return new ArrayList<>(mainMediaItems);
    }

    public synchronized ArrayList<Song> getMainSongsSnapshot() {
        if (mainSongs.isEmpty() && !RuntimeData.songs.isEmpty()) {
            return new ArrayList<>(RuntimeData.songs);
        }
        return new ArrayList<>(mainSongs);
    }

    public synchronized ArrayList<Song> getActiveQueueSnapshot() {
        return new ArrayList<>(activeQueue);
    }

    public synchronized int getActiveQueueSize() {
        return activeQueue.size();
    }

    public synchronized String getActiveQueueKey() {
        return activeQueueKey;
    }

    public synchronized Song getActiveSong(int index) {
        if (index < 0) return null;
        if (index < activeQueue.size()) {
            return activeQueue.get(index);
        }
        return null;
    }

    public synchronized Song findMainSongByPath(String path) {
        if (path == null) return null;
        for (Song s : mainSongs) {
            if (Objects.equals(s.path, path)) return s;
        }
        for (Song s : RuntimeData.songs) {
            if (Objects.equals(s.path, path)) return s;
        }
        return null;
    }

    public int resolveCurrentQueueIndex() {
        if (player == null || player.getMediaItemCount() == 0) return -1;
        MediaItem currentItem = player.getCurrentMediaItem();
        String currentPath = extractMediaItemPath(currentItem);
        int idx = player.getCurrentMediaItemIndex();
        synchronized (this) {
            if (idx >= 0 && idx < activeQueue.size()) {
                if (currentPath == null || Objects.equals(activeQueue.get(idx).path, currentPath)) {
                    return idx;
                }
            }
            if (currentPath != null) {
                for (int i = 0; i < activeQueue.size(); i++) {
                    if (Objects.equals(activeQueue.get(i).path, currentPath)) {
                        return i;
                    }
                }
            }
        }
        return -1;
    }

    private String extractMediaItemPath(MediaItem item) {
        if (item == null) return null;
        if (item.localConfiguration != null && item.localConfiguration.uri != null) {
            return item.localConfiguration.uri.getPath();
        }
        return item.mediaId;
    }

    public boolean moveQueueItem(int fromIndex, int toIndex) {
        synchronized (this) {
            if (fromIndex < 0 || fromIndex >= activeQueue.size()
                    || toIndex < 0 || toIndex >= activeQueue.size()
                    || fromIndex == toIndex) {
                return false;
            }
            Song movedSong = activeQueue.remove(fromIndex);
            activeQueue.add(toIndex, movedSong);
            if (fromIndex < activeMediaItems.size() && toIndex <= activeMediaItems.size()) {
                MediaItem movedItem = activeMediaItems.remove(fromIndex);
                activeMediaItems.add(toIndex, movedItem);
            }
        }
        runOnPlayerThread(() -> {
            if (player != null && fromIndex < player.getMediaItemCount() && toIndex < player.getMediaItemCount()) {
                player.moveMediaItem(fromIndex, toIndex);
            }
        });
        return true;
    }

    public boolean isQueueShuffled() {
        return queueShuffled;
    }

    public Song removeQueueItem(int index) {
        final Song removed;
        synchronized (this) {
            if (index < 0 || index >= activeQueue.size() || activeQueue.size() <= 1) {
                return null;
            }
            removed = activeQueue.remove(index);
            if (index < activeMediaItems.size()) {
                activeMediaItems.remove(index);
            }
            int unIdx = unshuffledQueue.indexOf(removed);
            if (unIdx < 0 && removed.path != null) {
                for (int i = 0; i < unshuffledQueue.size(); i++) {
                    if (Objects.equals(unshuffledQueue.get(i).path, removed.path)) {
                        unIdx = i;
                        break;
                    }
                }
            }
            if (unIdx >= 0) {
                unshuffledQueue.remove(unIdx);
                if (unIdx < unshuffledMediaItems.size()) {
                    unshuffledMediaItems.remove(unIdx);
                }
            }
        }
        runOnPlayerThread(() -> {
            if (player != null && index < player.getMediaItemCount() && player.getMediaItemCount() > 1) {
                player.removeMediaItem(index);
            }
        });
        return removed;
    }

    public boolean insertQueueItem(int index, Song song) {
        if (song == null || song.path == null) return false;
        List<MediaItem> built = buildMediaItems(Collections.singletonList(song));
        if (built.isEmpty()) return false;
        MediaItem newItem = built.get(0);
        int targetIndex;
        synchronized (this) {
            targetIndex = Math.max(0, Math.min(index, activeQueue.size()));
            activeQueue.add(targetIndex, song);
            int mediaTarget = Math.min(targetIndex, activeMediaItems.size());
            activeMediaItems.add(mediaTarget, newItem);
            int unTarget = Math.max(0, Math.min(targetIndex, unshuffledQueue.size()));
            unshuffledQueue.add(unTarget, song);
            int unMediaTarget = Math.min(unTarget, unshuffledMediaItems.size());
            unshuffledMediaItems.add(unMediaTarget, newItem);
        }
        final int insertAt = targetIndex;
        runOnPlayerThread(() -> {
            if (player != null) {
                int clamped = Math.max(0, Math.min(insertAt, player.getMediaItemCount()));
                player.addMediaItem(clamped, newItem);
            }
        });
        return true;
    }

    public boolean shuffleQueueKeepingCurrent() {
        int resolvedIdx = resolveCurrentQueueIndex();
        final List<MediaItem> remainingItems;
        final String currentPath;
        synchronized (this) {
            int size = activeQueue.size();
            if (size <= 1) return false;
            int curIdx = (resolvedIdx >= 0 && resolvedIdx < size) ? resolvedIdx : 0;

            if (!queueShuffled) {
                unshuffledQueue.clear();
                unshuffledQueue.addAll(activeQueue);
                unshuffledMediaItems = new ArrayList<>(activeMediaItems);
                queueShuffled = true;
            }

            Song currentSong = activeQueue.get(curIdx);
            currentPath = currentSong.path;
            MediaItem currentItem = curIdx < activeMediaItems.size()
                    ? activeMediaItems.get(curIdx)
                    : buildMediaItems(Collections.singletonList(currentSong)).get(0);

            ArrayList<Integer> otherIndices = new ArrayList<>(size - 1);
            for (int i = 0; i < size; i++) {
                if (i != curIdx) otherIndices.add(i);
            }
            Collections.shuffle(otherIndices);

            ArrayList<Song> newSongs = new ArrayList<>(size);
            ArrayList<MediaItem> newItems = new ArrayList<>(size);
            newSongs.add(currentSong);
            newItems.add(currentItem);
            for (int idx : otherIndices) {
                Song s = activeQueue.get(idx);
                newSongs.add(s);
                MediaItem item = idx < activeMediaItems.size()
                        ? activeMediaItems.get(idx)
                        : buildMediaItems(Collections.singletonList(s)).get(0);
                newItems.add(item);
            }

            activeQueue.clear();
            activeQueue.addAll(newSongs);
            activeMediaItems.clear();
            activeMediaItems.addAll(newItems);
            remainingItems = new ArrayList<>(newItems.subList(1, newItems.size()));
        }
        runOnPlayerThread(() -> {
            if (player == null) return;
            if (player.getShuffleModeEnabled()) {
                player.setShuffleModeEnabled(false);
            }
            int count = player.getMediaItemCount();
            if (count <= 1) return;
            int playerCur = findPlayerItemIndex(currentPath);
            if (playerCur > 0 && playerCur < count) {
                player.moveMediaItem(playerCur, 0);
            }
            int updatedCount = player.getMediaItemCount();
            if (updatedCount > 1) {
                player.removeMediaItems(1, updatedCount);
                player.addMediaItems(1, remainingItems);
            }
        });
        return true;
    }

    public boolean unshuffleQueueKeepingCurrent() {
        int resolvedIdx = resolveCurrentQueueIndex();
        final List<MediaItem> beforeItems;
        final List<MediaItem> afterItems;
        final int targetIdx;
        final String currentPath;
        synchronized (this) {
            if (!queueShuffled) {
                return false;
            }
            int size = activeQueue.size();
            int curIdx = (resolvedIdx >= 0 && resolvedIdx < size) ? resolvedIdx : 0;
            Song currentSong = size > 0 ? activeQueue.get(curIdx) : null;
            currentPath = currentSong != null ? currentSong.path : null;

            ArrayList<Song> restoredSource;
            List<MediaItem> restoredMedia;
            if (QUEUE_MAIN.equals(activeQueueKey) && !mainSongs.isEmpty()) {
                restoredSource = new ArrayList<>(mainSongs);
                restoredMedia = mainMediaItems.size() == mainSongs.size()
                        ? new ArrayList<>(mainMediaItems)
                        : buildMediaItems(mainSongs);
            } else {
                restoredSource = new ArrayList<>(unshuffledQueue);
                restoredMedia = unshuffledMediaItems.size() == unshuffledQueue.size()
                        ? new ArrayList<>(unshuffledMediaItems)
                        : buildMediaItems(unshuffledQueue);
            }

            if (restoredSource.isEmpty()) {
                queueShuffled = false;
                return false;
            }

            int foundIdx = currentSong != null ? restoredSource.indexOf(currentSong) : -1;
            if (foundIdx < 0 && currentPath != null) {
                for (int i = 0; i < restoredSource.size(); i++) {
                    if (Objects.equals(restoredSource.get(i).path, currentPath)) {
                        foundIdx = i;
                        break;
                    }
                }
            }
            if (foundIdx < 0 && currentSong != null) {
                restoredSource.add(0, currentSong);
                MediaItem curItem = curIdx < activeMediaItems.size()
                        ? activeMediaItems.get(curIdx)
                        : buildMediaItems(Collections.singletonList(currentSong)).get(0);
                restoredMedia.add(0, curItem);
                foundIdx = 0;
            }

            targetIdx = Math.max(0, Math.min(foundIdx >= 0 ? foundIdx : 0, restoredSource.size() - 1));

            activeQueue.clear();
            activeQueue.addAll(restoredSource);
            activeMediaItems = new ArrayList<>(restoredMedia);
            unshuffledQueue.clear();
            unshuffledQueue.addAll(restoredSource);
            unshuffledMediaItems = new ArrayList<>(restoredMedia);
            queueShuffled = false;

            beforeItems = targetIdx > 0 ? new ArrayList<>(activeMediaItems.subList(0, targetIdx)) : Collections.emptyList();
            afterItems = (targetIdx + 1 < activeMediaItems.size())
                    ? new ArrayList<>(activeMediaItems.subList(targetIdx + 1, activeMediaItems.size()))
                    : Collections.emptyList();
        }
        runOnPlayerThread(() -> {
            if (player == null) return;
            if (player.getShuffleModeEnabled()) {
                player.setShuffleModeEnabled(false);
            }
            int count = player.getMediaItemCount();
            if (count == 0) return;
            int playerCur = findPlayerItemIndex(currentPath);
            if (playerCur > 0 && playerCur < count) {
                player.moveMediaItem(playerCur, 0);
            }
            int updatedCount = player.getMediaItemCount();
            if (updatedCount > 1) {
                player.removeMediaItems(1, updatedCount);
            }
            if (!beforeItems.isEmpty()) {
                player.addMediaItems(0, beforeItems);
            }
            if (!afterItems.isEmpty()) {
                player.addMediaItems(targetIdx + 1, afterItems);
            }
        });
        return true;
    }

    private int findPlayerItemIndex(String targetPath) {
        if (player == null || player.getMediaItemCount() == 0) return -1;
        int cur = player.getCurrentMediaItemIndex();
        String curPath = extractMediaItemPath(player.getCurrentMediaItem());
        if (cur >= 0 && cur < player.getMediaItemCount() && (targetPath == null || Objects.equals(curPath, targetPath))) {
            return cur;
        }
        if (targetPath != null) {
            int count = player.getMediaItemCount();
            for (int i = 0; i < count; i++) {
                if (Objects.equals(extractMediaItemPath(player.getMediaItemAt(i)), targetPath)) {
                    return i;
                }
            }
        }
        return cur;
    }

    private void runOnPlayerThread(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper() || playerHandler == null) {
            action.run();
        } else {
            playerHandler.post(action);
        }
    }

    public int getPreviousPlayerState() {
        return previousPlayerState;
    }

}