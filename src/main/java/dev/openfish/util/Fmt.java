package dev.openfish.util;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Fmt {
    private Fmt() {
    }

    public static String number(int value) {
        return number((long) value);
    }

    public static String number(long value) {
        return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US)).format(value);
    }

    /**
     * A compact text progress bar, for example 7 of 10 filled. The boss bar
     * carries the big HUD bar; this is for tooltips and menu headers.
     */
    public static String bar(long current, long target, int width) {
        int cells = Math.max(1, Math.min(40, width));
        double ratio = target <= 0 ? (current > 0 ? 1.0 : 0.0) : (double) current / target;
        int filled = (int) Math.round(Math.max(0.0, Math.min(1.0, ratio)) * cells);
        return "▰".repeat(filled) + "▱".repeat(cells - filled);
    }

    /** Weights are grouped so a two-tonne shark still reads cleanly. */
    public static String kg(double value) {
        return decimal("#,##0.00", value) + " kg";
    }

    public static String cm(double value) {
        return decimal("#,##0.0", value) + " cm";
    }

    public static String compactCm(double value) {
        return decimal("#,##0", value) + "cm";
    }

    public static String compactKg(double value) {
        return decimal("#,##0.00", value) + "kg";
    }

    public static String average(double value) {
        return decimal("#,##0.00", value) + " kg";
    }

    public static String coins(long value) {
        return decimal("#,##0", value) + " coins";
    }

    public static String compactCoins(long value) {
        return decimal("#,##0", value);
    }

    private static String decimal(String pattern, double value) {
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.US)).format(value);
    }

    public static String date(long epochMillis) {
        return new SimpleDateFormat("MMM d, yyyy HH:mm", Locale.US).format(new Date(epochMillis));
    }

    public static String plural(int count, String singular, String plural) {
        return count == 1 ? singular : plural;
    }
}
