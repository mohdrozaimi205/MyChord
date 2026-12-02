package com.mychord.app;

public class ThemeUtil {
    // Hanya satu tema: Liquid Glass
    public static final String[] IDS = {"iosglass"};
    public static final int[] STYLES = {R.style.Theme_MyChord_IosGlass};
    public static final int[] NAMES = {R.string.theme_iosglass};
    /** {latar, aksen} untuk pratonton */
    public static final int[][] COLORS = {{0xFFF0F4FF, 0xFF007AFF}};

    public static int style() {
        return STYLES[0];
    }

    /** Sentiasa true — tema Glass liquid adalah satu-satunya tema */
    public static boolean isGlass() {
        return true;
    }
}
