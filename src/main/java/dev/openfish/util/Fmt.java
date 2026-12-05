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
        return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US)).format(value);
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
