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

    public static String kg(double value) {
        return String.format(Locale.US, "%.2f kg", value);
    }

    public static String cm(double value) {
        return String.format(Locale.US, "%.1f cm", value);
    }

    public static String compactCm(double value) {
        return String.format(Locale.US, "%.0fcm", value);
    }

    public static String compactKg(double value) {
        return String.format(Locale.US, "%.2fkg", value);
    }

    public static String average(double value) {
        return String.format(Locale.US, "%.2f kg", value);
    }

    public static String date(long epochMillis) {
        return new SimpleDateFormat("MMM d, yyyy HH:mm", Locale.US).format(new Date(epochMillis));
    }

    public static String plural(int count, String singular, String plural) {
        return count == 1 ? singular : plural;
    }
}
