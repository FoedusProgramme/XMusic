package com.xapps.media.xmusic.data;
import com.xapps.media.xmusic.models.Artist;
import com.xapps.media.xmusic.models.Scheme;
import com.xapps.media.xmusic.models.Song;
import java.util.ArrayList;

public class RuntimeData {
    public static ArrayList<Song> songs = new ArrayList<>();
    public static ArrayList<Artist> artists = new ArrayList<>();

    public static volatile Scheme darkColors = new Scheme();
    public static volatile Scheme lightColors = new Scheme();
    public static volatile Scheme oldDarkColors = new Scheme();
    public static volatile Scheme oldLightColors = new Scheme();
    public static volatile boolean hasCoverColors = false;
    public static Scheme themeColors = new Scheme();

}
