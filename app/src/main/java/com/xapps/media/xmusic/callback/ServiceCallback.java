package com.xapps.media.xmusic.callback;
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
import androidx.media3.common.MediaItem;
import androidx.media3.session.MediaSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.xapps.media.xmusic.models.*;

public interface ServiceCallback {

    default void seekTo(long position) {
        
    }
    
    default void saveState() {
        
    }
    
    default void stop() {
        
    }
    
    default void updateSongs() {
        
    }

    default void updateMainSongs(List<Song> songs) {

    }

    default List<MediaItem> setActiveQueue(List<Song> songs, String queueKey) {
        return new ArrayList<>();
    }

    default List<MediaItem> getMainMediaItems() {
        return new ArrayList<>();
    }

    default ArrayList<Song> getMainSongs() {
        return new ArrayList<>();
    }

    default Song getSongAt(int position) {
        return null;
    }

    default Song getCurrentSong() {
        return null;
    }

    default String getActiveQueueKey() {
        return "main";
    }

    default ArrayList<Song> getActiveQueue() {
        return new ArrayList<>();
    }

    default int resolveCurrentQueueIndex() {
        return -1;
    }

    default boolean moveQueueItem(int fromIndex, int toIndex) {
        return false;
    }

    default Song removeQueueItem(int index) {
        return null;
    }

    default boolean insertQueueItem(int index, Song song) {
        return false;
    }

    default boolean shuffleQueueKeepingCurrent() {
        return false;
    }

    default boolean isQueueShuffled() {
        return false;
    }

    default boolean toggleQueueShuffle() {
        return false;
    }
    
    default void regenColors(int position) {
        
    }
    
    default long getCurrentProgress() {
        return 0L;
    }
    
    default List<MediaItem> getMediaItems() {
        return new ArrayList<>();
    }
    
    default Scheme getDarkColors() {
        return null;
    }
    
    default Scheme getLightColors() {
        return null;
    }

    default boolean isAnythingPlaying() {
        return false;
    }

    default boolean isPlaying() {
        return false;
    }

    default int getCurrentPosition() {
        return -1;
    }

    default MediaSession getSession() {
        return null;
    }

}