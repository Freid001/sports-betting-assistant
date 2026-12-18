package io.github.freid001.sportsbettingassistant.model.live;

import java.util.Locale;

/** A match stat's value: read from GOAL API's text ("56%"), and written as the pages show it. */
public final class StatValues {

    private StatValues() {
    }

    /** "56%" or "12" as a number; null if blank or not a number. */
    public static Double number(String v) {
        try {
            return v == null || v.isBlank() ? null : Double.valueOf(v.replace("%", "").trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A stat as the pages show it: xG to 2 places, counts whole, the unit after ("56%"). */
    public static String text(String label, Double v, String unit) {
        if (v == null) {
            return null;
        }
        String n = label != null && label.startsWith("xG") ? String.format(Locale.ROOT, "%.2f", v)
                : v == Math.rint(v) ? String.valueOf(v.longValue()) : String.valueOf(v);
        return unit == null ? n : n + unit;
    }
}
