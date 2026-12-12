package pt.klx.learninghub.shared.util;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tolerant parsing of the heterogeneous source formats (FD §3.2). Missing values return null, never zero. */
public final class Parse {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DMY_HM = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter OUT_DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** LinkedIn: "10/23/26, 8:18 AM" (labelled PST/PDT; the local date is kept as supplied). */
    private static final Pattern US_SHORT = Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(\\d{2,4}),?.*$");
    private static final Pattern HMS = Pattern.compile("^(\\d+):(\\d{1,2}):(\\d{1,2})$");

    private Parse() {
    }

    public static String text(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    public static String email(String s) {
        String t = text(s);
        return t == null ? null : t.toLowerCase(Locale.ROOT);
    }

    public static boolean bool(String s) {
        String t = text(s);
        return t != null && (t.equalsIgnoreCase("true") || t.equals("1") || t.equalsIgnoreCase("yes"));
    }

    /** ISO date, ISO date-time (with or without zone), or dd/MM/yyyy[ HH:mm]. */
    public static LocalDate date(String s) {
        String t = text(s);
        if (t == null) {
            return null;
        }
        try {
            if (t.length() >= 10 && t.charAt(4) == '-') {
                return LocalDate.parse(t.substring(0, 10));
            }
            if (t.length() >= 10 && t.charAt(2) == '/') {
                return t.length() > 10 ? LocalDateTime.parse(t, DMY_HM).toLocalDate() : LocalDate.parse(t, DMY);
            }
            Matcher m = US_SHORT.matcher(t);
            if (m.matches()) {
                int year = Integer.parseInt(m.group(3));
                return LocalDate.of(year < 100 ? 2000 + year : year, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            }
        } catch (java.time.DateTimeException e) {
            return null;
        }
        return null;
    }

    public static BigDecimal decimal(String s) {
        String t = text(s);
        if (t == null) {
            return null;
        }
        t = t.replace("%", "").replace(',', '.').trim();
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** "hh:mm:ss" as decimal hours, or a plain number as hours (FD §3.7 Total Training Hours). */
    public static BigDecimal hours(String s) {
        String t = text(s);
        if (t == null) {
            return null;
        }
        Matcher m = HMS.matcher(t);
        if (m.matches()) {
            double h = Integer.parseInt(m.group(1)) + Integer.parseInt(m.group(2)) / 60.0 + Integer.parseInt(m.group(3)) / 3600.0;
            return BigDecimal.valueOf(h);
        }
        return decimal(t);
    }

    public static String dmy(LocalDate d) {
        return d == null ? "" : OUT_DMY.format(d);
    }

    public static String nz(String s) {
        return s == null ? "" : s;
    }
}
