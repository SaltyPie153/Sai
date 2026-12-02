package app.sai.fasting;

import java.util.Locale;

final class Cycle {
    static final long HOUR = 3_600_000L;
    final long id;
    final long start;
    final Long end;
    final int hours;

    Cycle(long id, long start, Long end, int hours) {
        this.id = id;
        this.start = start;
        this.end = end;
        this.hours = hours;
    }

    boolean fasting() { return end == null; }
    long phaseStart() { return fasting() ? start : end; }
    long phaseLength() { return (fasting() ? hours : 24 - hours) * HOUR; }
    long deadline() { return phaseStart() + phaseLength(); }
    long remaining(long now) { return Math.max(0, deadline() - now); }
    long duration(long now) { return Math.max(0, (fasting() ? now : end) - start); }
    double progress(long now) {
        return Math.min(1, Math.max(0, (now - phaseStart()) / (double) phaseLength()));
    }
    static String ratio(int hours) { return hours + ":" + (24 - hours); }
    static String clock(long millis) {
        long seconds = (Math.max(0, millis) + 999) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }
    static String length(long millis) {
        long mins = Math.max(0, millis) / 60_000;
        if (mins == 0) return "1분 미만";
        if (mins < 60) return mins + "분";
        return (mins / 60) + "시간" + (mins % 60 == 0 ? "" : " " + (mins % 60) + "분");
    }
}
