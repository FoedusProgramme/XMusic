package com.xapps.media.xmusic.utils;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;

import com.google.android.material.color.utilities.Hct;
import com.google.android.material.color.utilities.QuantizerCelebi;
import com.google.android.material.color.utilities.Score;
import com.xapps.media.xmusic.data.RuntimeData;
import com.xapps.media.xmusic.models.Scheme;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CoverArtThemeExtractor {

    private static final ExecutorService executor =
            Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());

    private static volatile long lastBitmapHash = Long.MIN_VALUE;

    public interface ResultCallback {
        void onResult(
                Scheme lightColors,
                Scheme darkColors
        );
    }

    public static void resetHash() {
        lastBitmapHash = Long.MIN_VALUE;
    }

    public static void generateFromBitmap(Bitmap bitmap, ResultCallback callback) {
        if (bitmap == null) return;

        executor.execute(() -> {
            try {
                long hash = hashBitmap(bitmap);

                if (hash == lastBitmapHash && RuntimeData.hasCoverColors) {
                    if (callback != null) {
                        callback.onResult(RuntimeData.lightColors, RuntimeData.darkColors);
                    }
                    return;
                }

                Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 128, 128, false);

                int[] pixels = new int[scaled.getWidth() * scaled.getHeight()];
                scaled.getPixels(
                        pixels, 0, scaled.getWidth(),
                        0, 0, scaled.getWidth(), scaled.getHeight()
                );

                @SuppressLint("RestrictedApi") Map<Integer, Integer> colorMap =
                        QuantizerCelebi.quantize(pixels, 16);

                @SuppressLint("RestrictedApi") List<Integer> ranked =
                        Score.score(colorMap, 0, 1, false);

                int seedColor = ranked.isEmpty() ? 0xFF6750A4 : ranked.get(0);
                @SuppressLint("RestrictedApi") Hct seed = Hct.fromInt(seedColor);

                Scheme newLight = generateMaterialTones(seed, false);
                Scheme newDark = generateMaterialTones(seed, true);

                if (!RuntimeData.hasCoverColors) {
                    RuntimeData.oldLightColors = newLight;
                    RuntimeData.oldDarkColors = newDark;
                } else {
                    RuntimeData.oldLightColors = RuntimeData.lightColors;
                    RuntimeData.oldDarkColors = RuntimeData.darkColors;
                }

                RuntimeData.lightColors = newLight;
                RuntimeData.darkColors = newDark;
                RuntimeData.hasCoverColors = true;

                lastBitmapHash = hash;

                if (callback != null) {
                    callback.onResult(RuntimeData.lightColors, RuntimeData.darkColors);
                }

            } catch (Exception e) {
                if (callback != null) {
                    callback.onResult(
                            RuntimeData.oldLightColors != null ? RuntimeData.oldLightColors : new Scheme(),
                            RuntimeData.oldDarkColors != null ? RuntimeData.oldDarkColors : new Scheme()
                    );
                }
            }
        });
    }

    public static void generateFromColor(int color, ResultCallback callback) {

        if (color == lastBitmapHash && RuntimeData.hasCoverColors) {
            if (callback != null) {
                callback.onResult(RuntimeData.lightColors, RuntimeData.darkColors);
            }
            return;
        }
        @SuppressLint("RestrictedApi") Hct seed = Hct.fromInt(color);

        Scheme newLight = generateMaterialTones(seed, false);
        Scheme newDark = generateMaterialTones(seed, true);

        if (!RuntimeData.hasCoverColors) {
            RuntimeData.oldLightColors = newLight;
            RuntimeData.oldDarkColors = newDark;
        } else {
            RuntimeData.oldLightColors = RuntimeData.lightColors;
            RuntimeData.oldDarkColors = RuntimeData.darkColors;
        }

        RuntimeData.lightColors = newLight;
        RuntimeData.darkColors = newDark;
        RuntimeData.hasCoverColors = true;

        lastBitmapHash = color;

        if (callback != null) {
            callback.onResult(RuntimeData.lightColors, RuntimeData.darkColors);
        }
    }

    private static long hashBitmap(Bitmap bitmap) {
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 64, 64, false);

        int[] pixels = new int[scaled.getWidth() * scaled.getHeight()];
        scaled.getPixels(
                pixels, 0, scaled.getWidth(),
                0, 0, scaled.getWidth(), scaled.getHeight()
        );

        long hash = 1125899906842597L;
        for (int p : pixels) {
            hash = 31 * hash + p;
        }
        return hash;
    }

    @SuppressLint("RestrictedApi")
    private static Scheme generateMaterialTones(Hct hct, boolean isDark) {
        double hue = hct.getHue() % 360;
        double chroma = hct.getChroma();
        boolean lowChroma = chroma < 10;

        Scheme scheme = new Scheme();
        scheme.colorPrimary = Hct.from(hue, lowChroma ? chroma : 40, isDark ? 80 : 30).toInt();
        scheme.colorOnPrimary = Hct.from(hue, lowChroma ? chroma : 40, isDark ? 20 : 80).toInt();
        scheme.colorOnPrimaryDark = Hct.from(hue, lowChroma ? chroma : 40, isDark ? 10 : 90).toInt();

        scheme.colorTertiary = Hct.from((hue + 25) % 360, lowChroma ? chroma : 40, isDark ? 80 : 40).toInt();
        scheme.colorOnTertiary = Hct.from((hue + 25) % 360, lowChroma ? chroma : 40, isDark ? 20 : 80).toInt();

        scheme.colorPrimaryContainer = Hct.from(hue, chroma, isDark ? 30 : 90).toInt();
        scheme.colorOnPrimaryContainer = Hct.from(hue, chroma, isDark ? 90 : 10).toInt();

        scheme.colorSurface = Hct.from(hue, lowChroma ? chroma : 25, isDark ? 7 : 92).toInt();
        scheme.colorOnSurface = Hct.from(hue, lowChroma ? chroma : 30, isDark ? 90 : 10).toInt();

        scheme.colorSurfaceContainer = Hct.from(hue, lowChroma ? chroma : 25, isDark ? 15 : 88).toInt();
        scheme.colorOnSurfaceContainer = Hct.from(hue, lowChroma ? chroma : 30, isDark ? 70 : 10).toInt();

        scheme.colorOutline = Hct.from(hue, lowChroma ? chroma : 25, isDark ? 60 : 70).toInt();
        return scheme;
    }
}
