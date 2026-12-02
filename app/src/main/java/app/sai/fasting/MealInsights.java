package app.sai.fasting;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class MealInsights {
    private static final int GREEN = 0xFF174C3C, LIME = 0xFFCFF69D, WHITE = 0xFFFFFFFF;
    private static final int INK = 0xFF202D27, MUTED = 0xFF516559, LIGHT = 0xFFCFE1D5;
    private static final int LINE = 0xFFDEE6DD, TRACK = 0xFF416D5B, PAPER = 0xFFF6F8F5;
    private static final int FULL = -1, WRAP = -2;
    private static final String[] PART = {"새벽", "오전", "오후", "저녁·밤"};
    private static final String[] RANGE = {"00:00–05:59", "06:00–11:59", "12:00–17:59", "18:00–23:59"};
    private static final DateTimeFormatter DAY = format("M/d (E)");
    private static final DateTimeFormatter WEEKDAY = format("E");
    private static final DateTimeFormatter CLOCK = format("HH:mm");
    private final Context context;
    private final Week week;

    public static View create(Context context, List<Long> mealTimes, LocalDate today) {
        return new MealInsights(context, new Week(mealTimes, today, ZoneId.systemDefault())).content();
    }

    private MealInsights(Context context, Week week) {
        this.context = context;
        this.week = week;
    }

    private static DateTimeFormatter format(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.KOREA);
    }

    static final class Week {
        final LocalDate first;
        final List<List<LocalTime>> days = new ArrayList<>();
        final int[] counts = new int[PART.length];
        int total;
        int maxDaily;

        Week(List<Long> meals, LocalDate today, ZoneId zone) {
            first = today.minusDays(6);
            for (int i = 0; i < 7; i++) days.add(new ArrayList<>());
            for (Long meal : meals) {
                if (meal == null) continue;
                ZonedDateTime at = Instant.ofEpochMilli(meal).atZone(zone);
                long index = at.toLocalDate().toEpochDay() - first.toEpochDay();
                if (index < 0 || index >= days.size()) continue;
                List<LocalTime> day = days.get((int) index);
                day.add(at.toLocalTime());
                maxDaily = Math.max(maxDaily, day.size());
                counts[at.getHour() / 6]++;
                total++;
            }
            for (List<LocalTime> day : days) Collections.sort(day);
        }

        String rank(int part) {
            int count = counts[part];
            if (count == 0) return "—";
            int rank = 1, tied = 0;
            for (int other : counts) {
                if (other > count) rank++;
                if (other == count) tied++;
            }
            return (tied > 1 ? "공동 " : "") + rank + "위";
        }
    }

    private LinearLayout content() {
        LinearLayout root = column();
        root.setBackgroundColor(PAPER);
        TextView title = text("내 식사 습관", 32, INK, true);
        heading(title);
        root.addView(title);
        LocalDate last = week.first.plusDays(6);
        String start = format("yyyy. M. d.").format(week.first);
        String end = format(week.first.getYear() == last.getYear() ? "M. d." : "yyyy. M. d.").format(last);
        add(root, text(start + " – " + end + "  ·  최근 7일", 14, MUTED, false), 6);
        add(root, dailyCard(), 18);
        add(root, rankings(), 14);
        return root;
    }

    private LinearLayout dailyCard() {
        LinearLayout card = column();
        card.setBackground(shape(GREEN, 22));
        pad(card, 18, 20, 18, 16);
        TextView title = text("날짜별 식사 기록", 16, LIGHT, true);
        heading(title);
        card.addView(title);
        add(card, text("총 " + week.total + "회", 32, WHITE, true), 4);
        boolean largeFont = context.getResources().getConfiguration().fontScale > 1.3f;
        if (largeFont) add(card, horizontalChart(), 14);
        else add(card, verticalChart(), 18);
        if (week.total == 0) {
            add(card, text("최근 7일간 기록한 식사가 없어요.", 15, WHITE, false), 14);
        } else {
            addTimeDetails(card);
        }
        return card;
    }

    private LinearLayout verticalChart() {
        LinearLayout chart = row();
        for (int i = 0; i < 7; i++) {
            int count = week.days.get(i).size();
            LocalDate date = week.first.plusDays(i);
            LinearLayout day = column();
            day.setGravity(Gravity.CENTER_HORIZONTAL);
            chart.addView(day, new LinearLayout.LayoutParams(0, WRAP, 1));
            day.setContentDescription(DAY.format(date) + ", 식사 기록 " + count + "회");
            day.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            TextView number = text(Integer.toString(count), 13, count == 0 ? LIGHT : WHITE, true);
            number.setGravity(Gravity.CENTER);
            day.addView(number);
            FrameLayout plot = new FrameLayout(context);
            day.addView(plot, new LinearLayout.LayoutParams(FULL, dp(57)));
            View baseline = new View(context);
            baseline.setBackgroundColor(TRACK);
            plot.addView(baseline, new FrameLayout.LayoutParams(FULL, dp(1), Gravity.BOTTOM));
            if (count != 0) {
                View bar = new View(context);
                bar.setBackground(shape(LIME, 4));
                int height = Math.max(1, Math.round(dp(53) * (count / (float) week.maxDaily)));
                plot.addView(bar, new FrameLayout.LayoutParams(dp(13), height,
                        Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            }
            boolean today = i == 6;
            TextView weekday = text(today ? "오늘" : WEEKDAY.format(date), 13, today ? LIME : WHITE, today);
            weekday.setGravity(Gravity.CENTER);
            add(day, weekday, 6);
            TextView shortDate = text(date.getMonthValue() + "/" + date.getDayOfMonth(), 11, LIGHT, false);
            shortDate.setGravity(Gravity.CENTER);
            add(day, shortDate, 1);
            for (int j = 0; j < day.getChildCount(); j++) {
                day.getChildAt(j).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
        }
        return chart;
    }

    private LinearLayout horizontalChart() {
        LinearLayout chart = column();
        for (int i = 0; i < 7; i++) {
            int count = week.days.get(i).size();
            String date = DAY.format(week.first.plusDays(i));
            LinearLayout line = row();
            TextView label = text(date + (i == 6 ? " · 오늘" : ""), 14, WHITE, i == 6);
            line.addView(label, new LinearLayout.LayoutParams(0, WRAP, 1));
            line.addView(text(count + "회", 14, WHITE, true));
            add(chart, line, i == 0 ? 0 : 8);
            LinearLayout track = row();
            track.setBackground(shape(TRACK, 4));
            track.setWeightSum(Math.max(1, week.maxDaily));
            if (count > 0) {
                View bar = new View(context);
                bar.setBackground(shape(LIME, 4));
                track.addView(bar, new LinearLayout.LayoutParams(0, dp(5), count));
            }
            track.setMinimumHeight(dp(5));
            add(chart, track, 4);
        }
        return chart;
    }

    private void addTimeDetails(LinearLayout card) {
        TextView toggle = text("기록한 시각 보기  ▾", 15, LIME, true);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setMinHeight(dp(48));
        toggle.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33779D84), null, null));
        toggle.setFocusable(true);
        add(card, toggle, 6);
        LinearLayout details = column();
        for (int i = 6; i >= 0; i--) {
            List<LocalTime> meals = week.days.get(i);
            if (meals.isEmpty()) continue;
            add(details, text(DAY.format(week.first.plusDays(i)), 14, LIGHT, true), 8);
            StringBuilder times = new StringBuilder();
            for (LocalTime time : meals) {
                if (times.length() > 0) times.append("  ·  ");
                times.append(CLOCK.format(time));
            }
            add(details, text(times.toString(), 16, WHITE, false), 2);
        }
        add(details, text("기기의 현지 시각 기준", 13, LIGHT, false), 12);
        details.setVisibility(View.GONE);
        card.addView(details);
        toggle.setOnClickListener(v -> {
            boolean expand = details.getVisibility() != View.VISIBLE;
            details.setVisibility(expand ? View.VISIBLE : View.GONE);
            toggle.setText(expand ? "기록한 시각 접기  ▴" : "기록한 시각 보기  ▾");
        });
    }

    private LinearLayout rankings() {
        LinearLayout card = column();
        GradientDrawable background = shape(WHITE, 22);
        background.setStroke(dp(1), LINE);
        card.setBackground(background);
        pad(card, 18, 20, 18, 16);
        TextView title = text("시간대별 식사 순위", 20, INK, true);
        heading(title);
        card.addView(title);
        if (week.total == 0) {
            add(card, text("식사를 기록하면 어느 시간대에 자주 먹었는지 볼 수 있어요.", 15, MUTED, false), 8);
            return card;
        }
        add(card, text(week.total == 1 ? "식사 기록 1회 기준" : "기록한 횟수가 많은 시간대부터", 14, MUTED, false), 5);
        Integer[] order = {0, 1, 2, 3};
        Arrays.sort(order, (a, b) -> Integer.compare(week.counts[b], week.counts[a]));
        for (int i = 0; i < order.length; i++) {
            int part = order[i];
            if (i > 0) {
                View divider = new View(context);
                divider.setBackgroundColor(LINE);
                card.addView(divider, new LinearLayout.LayoutParams(FULL, dp(1)));
            }
            LinearLayout row = row();
            pad(row, 0, 11, 0, 11);
            LinearLayout labels = column();
            boolean highest = week.counts[part] == week.counts[order[0]];
            String rank = week.rank(part);
            TextView label = text(week.counts[part] == 0 ? PART[part] : rank + "  " + PART[part], 16, INK, true);
            labels.addView(label);
            add(labels, text(RANGE[part], 13, MUTED, false), 3);
            row.addView(labels, new LinearLayout.LayoutParams(0, WRAP, 1));
            TextView count = text(week.counts[part] + "회", 15, highest ? GREEN : MUTED, true);
            count.setBackground(shape(highest ? LIME : PAPER, 10));
            pad(count, 9, 4, 9, 4);
            row.addView(count);
            add(card, row, i == 0 ? 6 : 0);
        }
        return card;
    }

    private static void heading(View view) {
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(context);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setIncludeFontPadding(false);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return view;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(FULL, WRAP);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private void pad(View view, int l, int t, int r, int b) {
        view.setPadding(dp(l), dp(t), dp(r), dp(b));
    }

    private int dp(int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }
}
