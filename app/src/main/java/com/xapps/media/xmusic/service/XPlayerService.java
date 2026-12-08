package com.xapps.media.xmusic.service;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.ExperimentalApi;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaLibraryService;
import androidx.media3.session.MediaSession;

import com.xapps.media.xmusic.R;
import com.xapps.media.xmusic.callback.ActivityCallback;
import com.xapps.media.xmusic.callback.CallbackInterface;
import com.xapps.media.xmusic.callback.ServiceCallback;
import com.xapps.media.xmusic.data.DataManager;
import com.xapps.media.xmusic.data.RuntimeData;
import com.xapps.media.xmusic.models.Scheme;
import com.xapps.media.xmusic.models.Song;
import com.xapps.media.xmusic.service.manager.ExoPlayerManager;
import com.xapps.media.xmusic.service.manager.SessionManager;
import com.xapps.media.xmusic.service.resume.ResumeSong;
import com.xapps.media.xmusic.service.resume.ResumeState;
import com.xapps.media.xmusic.stats.StatsAudioAnalyzer;
import com.xapps.media.xmusic.utils.CoverArtThemeExtractor;
import com.xapps.media.xmusic.utils.Log;
import com.xapps.media.xmusic.utils.MaterialColorUtils;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public class XPlayerService extends MediaLibraryService implements ServiceCallback {
    private ExoPlayerManager playerManager;
    private Player player;
    private Handler playerHandler;
    private SessionManager sessionManager;
    private StatsAudioAnalyzer statsAnalyzer;
    private volatile boolean handlerRunning;
    private volatile boolean saveHandlerRunning;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile long currentProgress;
    private volatile int currentPosition = -1;
    private List<MediaItem> mediaItems;

    private final Context playerContext = this;

    private volatile boolean isPlaying, isIdle;

    @OptIn(markerClass = {ExperimentalApi.class, UnstableApi.class})
    @Override
    public void onCreate() {
        super.onCreate();
        CallbackInterface.setServiceCallback(this);
        playerManager = new ExoPlayerManager(this);
        player = playerManager.getPlayer();
        playerHandler = playerManager.getPlayerHandler();
        sessionManager = new SessionManager(this, playerManager);
        statsAnalyzer = new StatsAudioAnalyzer(getApplicationContext());

        CustomNotificationProvider cnp = new CustomNotificationProvider(this);
        cnp.setSmallIcon(R.drawable.service_icon);
        setMediaNotificationProvider(cnp);
        setupPlayerListeners();
        playerManager.updateMediaItems();
    }

    @Override
    public MediaLibraryService.MediaLibrarySession onGetSession(
            @NonNull MediaSession.ControllerInfo controllerInfo) {
        return sessionManager.getSession();
    }

    @OptIn(markerClass = UnstableApi.class)
    @Override
    public void onTaskRemoved(Intent i) {
        if (isIdle) pauseAllPlayersAndStopSelf();
        super.onTaskRemoved(i);
    }

    @Override
    public void onDestroy() {
        sessionManager.release();
        playerManager.destroy();
        statsAnalyzer.release();
        stopUpdates();
        stopPeriodicSave();
        CallbackInterface.clearServiceCallback(this);
        super.onDestroy();
    }

    @Override
    public void updateSongs() {
        playerManager.updateMediaItems();
    }

    @Override
    public void updateMainSongs(List<Song> songs) {
        playerManager.updateMainSongs(songs);
    }

    @Override
    public List<MediaItem> setActiveQueue(List<Song> songs, String queueKey) {
        return playerManager.setActiveQueue(songs, queueKey);
    }

    @Override
    public List<MediaItem> getMainMediaItems() {
        return playerManager.getMainMediaItems();
    }

    @Override
    public ArrayList<Song> getMainSongs() {
        return playerManager.getMainSongsSnapshot();
    }

    @Override
    public Song getSongAt(int position) {
        return playerManager.getActiveSong(position);
    }

    @Override
    public Song getCurrentSong() {
        int index = player != null ? player.getCurrentMediaItemIndex() : currentPosition;
        return playerManager.getActiveSong(index);
    }

    @Override
    public String getActiveQueueKey() {
        return playerManager.getActiveQueueKey();
    }

    private void setupPlayerListeners() {
        playerHandler.post(() -> player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                ActivityCallback activityCallback = CallbackInterface.activity();
                boolean activePlay = player.isPlaying() || (state == Player.STATE_BUFFERING && player.getPlayWhenReady());
                if (activityCallback != null) activityCallback.onPlaybackStateChanged(activePlay);

                if (state == Player.STATE_READY) {
                    startUpdates();
                    if (playerManager.getPreviousPlayerState() == Player.STATE_IDLE) playerHandler.postDelayed(CallbackInterface.activity()::onPlayerReady, 500);
                }

                if (state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
                    isIdle = (state == Player.STATE_IDLE);
                    saveResumeState();
                    stopPeriodicSave();
                }

                if (activityCallback != null) CallbackInterface.activity().updateState();
            }

            @Override
            public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
                int index = player.getCurrentMediaItemIndex();
                currentPosition = index;
                if (mediaItem == null || mediaItem.localConfiguration == null) {
                    statsAnalyzer.stopAnalysis();
                } else {
                    Song activeSong = playerManager.getActiveSong(index);
                    if (activeSong == null && mediaItem.mediaId != null) {
                        activeSong = playerManager.findMainSongByPath(mediaItem.mediaId);
                    }
                    if (activeSong != null) {
                        statsAnalyzer.startAnalysis(activeSong);
                    }
                }
                if (CallbackInterface.activity() != null) CallbackInterface.activity().onSongChanged(mediaItem == null ? -1 : index);
                if (player.getPlaybackState() != Player.STATE_IDLE || mediaItem != null) {
                    genColors(index);
                }
                if (player.getMediaItemCount() > 0) saveResumeState();
            }

            @Override
            public void onIsPlayingChanged(boolean playing) {
                currentPosition = player.getCurrentMediaItemIndex();
                isPlaying = playing;
                ActivityCallback activityCallback = CallbackInterface.activity();
                if (activityCallback != null) activityCallback.onPlaybackStateChanged(player.isPlaying());

                if (playing) {
                    statsAnalyzer.resumeAnalysis();
                    startPeriodicSave();
                } else {
                    statsAnalyzer.pauseAnalysis();
                    stopPeriodicSave();
                    saveResumeState();
                }
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                android.util.Log.e("XMusicError", "Player Exception Caught", error);
                Throwable cause = error.getCause();
                if (cause != null) {
                    android.util.Log.e("XMusicError", "Underlying Cause", cause);
                }
            }

            @Override
            public void onRepeatModeChanged(int repeatMode) {
                sessionManager.rebuildCustomLayout(repeatMode);
                if (CallbackInterface.activity() != null) CallbackInterface.activity().onNotificationButtonsUsed(repeatMode);
            }

            @Override
            public void onShuffleModeEnabledChanged(boolean shuffleEnabled) {
                boolean effective = playerManager != null && playerManager.isQueueShuffled();
                sessionManager.rebuildCustomLayout(effective);
                if (CallbackInterface.activity() != null) CallbackInterface.activity().onNotificationButtonsUsed(effective);
            }
        }));
    }

    private void genColors(int index) {
        executor.execute(() -> {
            Bitmap transparentBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.transparent);
            Bitmap bmp;
            Song activeSong = playerManager.getActiveSong(index);
            if (activeSong == null) {
                bmp = transparentBitmap;
            } else {
                Uri thumb = activeSong.getArtworkUri();
                boolean exists = false;
                try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(thumb, "r")) {
                    exists = pfd != null;
                } catch (Exception ignored) { }
                bmp = exists ? loadBitmapFromPath(thumb) : transparentBitmap;
            }

            CoverArtThemeExtractor.resetHash();
            if (DataManager.areStableColors()) {
                CoverArtThemeExtractor.generateFromColor(MaterialColorUtils.colorPrimary, (light, dark) -> {
                    ActivityCallback activityCallback = CallbackInterface.activity();
                    if (activityCallback != null)
                        activityCallback.onColorsChanged();
                });
            } else {
                CoverArtThemeExtractor.generateFromBitmap(bmp, (light, dark) -> {
                    ActivityCallback activityCallback = CallbackInterface.activity();
                    if (activityCallback != null) activityCallback.onColorsChanged();
                });
            }
        });
    }

    private Bitmap loadBitmapFromPath(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            Log.e("XPlayerService:loadBitmapFromPath", e.toString());
            return null;
        }
    }

    private void saveResumeState() {
        if (player == null || player.getPlaybackState() == Player.STATE_IDLE || player.getMediaItemCount() == 0) return;
        ArrayList<Song> queueSnapshot = playerManager.getActiveQueueSnapshot();
        if (queueSnapshot.isEmpty()) return;
        String queueKey = playerManager.getActiveQueueKey();
        playerHandler.post(() -> {
            ResumeState state = buildResumeState(queueSnapshot, queueKey);
            executor.execute(() -> {
                try (FileOutputStream fos = openFileOutput("resume_state.dat", MODE_PRIVATE);
                     ObjectOutputStream oos = new ObjectOutputStream(fos)) {
                     oos.writeObject(state);
                } catch (Exception e) {
                    Log.e("XPlayerService:saveResumeState", "FAILED", e);
                }
            });
        });
    }

    private ResumeState buildResumeState(List<Song> queueSnapshot, String queueKey) {
        ResumeState state = new ResumeState();
        state.shuffle = player.getShuffleModeEnabled();
        state.repeatMode = player.getRepeatMode();
        state.currentIndex = player.getCurrentMediaItemIndex();
        state.positionMs = player.getCurrentPosition();
        state.speed = player.getPlaybackParameters().speed;
        state.queueKey = queueKey;

        for (Song song : queueSnapshot) {
            state.songs.add(new ResumeSong(song.title, song.artist, song.path, song.getArtworkUri() != null ? song.getArtworkUri().toString() : null));
        }
        return state;
    }

    @Override
    public long getCurrentProgress() {
        return currentProgress;
    }

    @Override
    public List<MediaItem> getMediaItems() {
        return playerManager.getMediaItems();
    }

    @Override
    public Scheme getLightColors() {
        return RuntimeData.lightColors;
    }

    @Override
    public Scheme getDarkColors() {
        return RuntimeData.darkColors;
    }

    @Override
    public boolean isAnythingPlaying() {
        return player.getMediaItemCount() > 0 && player.getCurrentMediaItemIndex() != -1;
    }

    @Override
    public boolean isPlaying() {
        return isPlaying;
    }

    @Override
    public void regenColors(int position) {
        int targetIndex = (position >= 0) ? position : (player != null ? player.getCurrentMediaItemIndex() : -1);
        genColors(targetIndex);
    }

    @Override
    public void saveState() {
        saveResumeState();
    }

    @Override
    public int getCurrentPosition() {
        return isAnythingPlaying() ? currentPosition : -1;
    }

    @Override
    public MediaSession getSession() {
        return sessionManager.getSession();
    }

    @Override
    public ArrayList<Song> getActiveQueue() {
        return playerManager != null ? playerManager.getActiveQueueSnapshot() : new ArrayList<>();
    }

    @Override
    public int resolveCurrentQueueIndex() {
        return playerManager != null ? playerManager.resolveCurrentQueueIndex() : -1;
    }

    @Override
    public boolean moveQueueItem(int fromIndex, int toIndex) {
        if (playerManager == null || !playerManager.moveQueueItem(fromIndex, toIndex)) return false;
        syncPositionAndSave();
        return true;
    }

    @Override
    public Song removeQueueItem(int index) {
        if (playerManager == null) return null;
        Song removed = playerManager.removeQueueItem(index);
        if (removed != null) {
            syncPositionAndSave();
        }
        return removed;
    }

    @Override
    public boolean insertQueueItem(int index, Song song) {
        if (playerManager == null || !playerManager.insertQueueItem(index, song)) return false;
        syncPositionAndSave();
        return true;
    }

    @Override
    public boolean isQueueShuffled() {
        return playerManager != null && playerManager.isQueueShuffled();
    }

    @Override
    public boolean shuffleQueueKeepingCurrent() {
        if (playerManager == null || !playerManager.shuffleQueueKeepingCurrent()) return false;
        currentPosition = 0;
        sessionManager.rebuildCustomLayout(true);
        if (CallbackInterface.activity() != null) {
            CallbackInterface.activity().onNotificationButtonsUsed(true);
        }
        saveResumeState();
        return true;
    }

    @Override
    public boolean toggleQueueShuffle() {
        if (playerManager == null) return false;
        boolean nowShuffled;
        if (playerManager.isQueueShuffled()) {
            playerManager.unshuffleQueueKeepingCurrent();
            nowShuffled = false;
        } else {
            nowShuffled = playerManager.shuffleQueueKeepingCurrent();
        }
        currentPosition = Math.max(0, playerManager.resolveCurrentQueueIndex());
        sessionManager.rebuildCustomLayout(nowShuffled);
        if (CallbackInterface.activity() != null) {
            CallbackInterface.activity().onNotificationButtonsUsed(nowShuffled);
        }
        saveResumeState();
        return nowShuffled;
    }

    private void syncPositionAndSave() {
        if (player != null && isAnythingPlaying()) {
            currentPosition = player.getCurrentMediaItemIndex();
        }
        saveResumeState();
    }

    private final Runnable progressUpdater =
            new Runnable() {
                @Override
                public void run() {
                    long currentTime = System.currentTimeMillis();
                    currentProgress = player.getCurrentPosition();
                    if (CallbackInterface.activity() != null) {
                        CallbackInterface.activity().onProgressChanged(currentProgress);
                    }

                    playerHandler.postDelayed(this, 10);
                }
            };

    private final Runnable periodicSaveRunnable =
            new Runnable() {
                @Override
                public void run() {
                    if (player.getMediaItemCount() > 0) saveResumeState();
                    playerHandler.postDelayed(this, 5000);
                }
            };

    private void startUpdates() {
        if (handlerRunning) return;
        if (playerHandler != null) playerHandler.post(progressUpdater);
        handlerRunning = true;
    }

    private void stopUpdates() {
        if (!handlerRunning) return;
        if (playerHandler != null) playerHandler.removeCallbacks(progressUpdater);
        handlerRunning = false;
    }

    private void startPeriodicSave() {
        if (saveHandlerRunning) return;
        if (playerHandler != null) playerHandler.postDelayed(periodicSaveRunnable, 10000);
        saveHandlerRunning = true;
    }

    private void stopPeriodicSave() {
        if (!saveHandlerRunning) return;
        if (playerHandler != null) playerHandler.removeCallbacks(periodicSaveRunnable);
        saveHandlerRunning = false;
    }
}
