package app.sai.fasting;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DialogFragment;
import android.app.FragmentManager;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class FastingGuide extends DialogFragment {
    private static final String TAG = "fasting-guide";
    private static final String HEALTH_SOURCE = "https://www.hopkinsmedicine.org/health/expert-qa/"
            + "intermittent-fasting-what-is-it-and-how-does-it-work";
    private static final int INK = 0xFF172F25, MUTED = 0xFF53695E, GREEN = 0xFF1D6149;
    private static final int DARK = 0xFF184B39, LIME = 0xFFD0F49F, PALE = 0xFFE3F0E3;
    private static final String[] TITLES = {"식사와 식사 사이", "단식 중엔 뭘 마실까요?", "내 하루 기록하기"};

    private int page;
    private Runnable onFinished;
    private LinearLayout content;
    private ScrollView scroll;

    public static void show(Activity activity, Runnable onFinished) {
        FragmentManager manager = activity.getFragmentManager();
        FastingGuide guide = (FastingGuide) manager.findFragmentByTag(TAG);
        if (guide != null) {
            guide.onFinished = onFinished;
            return;
        }
        guide = new FastingGuide();
        guide.onFinished = onFinished;
        manager.beginTransaction().add(guide, TAG).commitNow();
    }

    @Override public Dialog onCreateDialog(Bundle saved) {
        if (saved != null) page = saved.getInt("page");
        scroll = new ScrollView(getActivity());
        content = column();
        content.setPadding(dp(24), dp(22), dp(24), dp(10));
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(getActivity())
                .setView(scroll)
                .setNegativeButton("건너뛰기", null)
                .setPositiveButton("다음", null)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        return dialog;
    }

    @Override public void onStart() {
        super.onStart();
        AlertDialog dialog = (AlertDialog) getDialog();
        Button next = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(GREEN);
        fill.setCornerRadius(dp(12));
        next.setBackgroundTintList(null);
        next.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), fill, null));
        next.setPadding(dp(18), dp(8), dp(18), dp(8));
        next.setMinHeight(dp(48));
        next.setTextColor(Color.WHITE);
        next.setOnClickListener(v -> {
            if (page == TITLES.length - 1) finishGuide();
            else goTo(page + 1);
        });
        Button previous = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        previous.setTextColor(GREEN);
        previous.setOnClickListener(v -> {
            if (page == 0) finishGuide();
            else goTo(page - 1);
        });
        renderPage();
    }

    @Override public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", page);
    }

    @Override public void onCancel(DialogInterface dialog) {
        super.onCancel(dialog);
        notifyFinished();
    }

    private void finishGuide() {
        dismiss();
        notifyFinished();
    }

    private void notifyFinished() {
        Runnable finished = onFinished;
        onFinished = null;
        if (finished != null) finished.run();
    }

    private void goTo(int target) {
        page = target;
        renderPage();
        scroll.announceForAccessibility(TITLES[page] + ", 전체 3단계 중 " + (page + 1) + "단계");
    }

    private void renderPage() {
        content.removeAllViews();
        TextView progress = text("단식 가이드  ·  " + (page + 1) + " / " + TITLES.length, 14, GREEN, true);
        content.addView(progress);
        TextView title = text(TITLES[page], 26, INK, true);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        addBelow(content, title, 8);
        if (page == 0) {
            addBelow(content, text("하루 중 식사하는 시간과 공복으로 보내는 시간을 정해 반복하는 방법이에요.", 16, MUTED, false), 9);
            LinearLayout example = card(DARK);
            example.addView(text("예를 들어, 16:8 루틴이라면", 16, LIME, true));
            scheduleRow(example, Art.Shape.MOON, "단식 16시간", "저녁 8시부터 다음 날 낮 12시까지");
            scheduleRow(example, Art.Shape.SUN, "식사 8시간", "낮 12시부터 저녁 8시까지");
        } else if (page == 1) {
            addBelow(content, text("단식 중에는 물이나 설탕·우유를 넣지 않은 차를 마실 수 있어요. 주스나 라테처럼 열량이 있는 음료와 간식은 식사 시간에 드세요.", 16, MUTED, false), 9);
            LinearLayout safety = card(PALE);
            safety.addView(text("시작하기 전에", 17, INK, true));
            addBelow(safety, text("만 18세 미만이거나 임신·수유 중이라면, 또는 섭식장애를 겪은 적이 있다면 단식을 피하세요. 당뇨약을 사용한다면 시작 전에 의료진과 상의하세요.", 15, INK, false), 7);
            Button source = new Button(getActivity(), null, android.R.attr.borderlessButtonStyle);
            source.setText("존스홉킨스 의학 안내 보기 ↗");
            source.setContentDescription("존스홉킨스 의학 안내, 영문 웹페이지 열기");
            source.setTextColor(GREEN);
            source.setAllCaps(false);
            source.setMinHeight(dp(48));
            source.setOnClickListener(v -> openSource());
            addBelow(content, source, 4);
        } else {
            addBelow(content, text("마지막 식사를 마치면 ‘나의 루틴’에서 시간을 고르고 ‘단식 시작’을 눌러요.", 16, MUTED, false), 9);
            LinearLayout actions = card(PALE);
            actions.addView(text("다시 식사할 때", 17, INK, true));
            addBelow(actions, text("앱의 ‘단식 마치기’에서 식사 시작을 확인하거나 목표 알림의 ‘식사할게요’를 누르면 그 시각에 한 끼가 기록돼요.", 15, INK, false), 6);
            addBelow(actions, text("식사와 간식 돌아보기", 17, INK, true), 15);
            addBelow(actions, text("‘식사 일지’에서 ‘식사 기록하기’로 식사나 간식을 추가하세요. ‘습관’에서 내 기록의 통계를 볼 수 있어요.", 15, INK, false), 6);
            addBelow(content, text("타이머를 잘못 켰다면 ‘타이머 초기화’를 누르세요. 이전 기록은 보관돼요.", 15, MUTED, false), 12);
        }
        AlertDialog dialog = (AlertDialog) getDialog();
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setText(page == 0 ? "건너뛰기" : "이전");
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setText(page == TITLES.length - 1 ? "완료" : "다음");
        scroll.scrollTo(0, 0);
    }

    private void scheduleRow(LinearLayout parent, Art.Shape icon, String label, String interval) {
        LinearLayout row = new LinearLayout(getActivity());
        row.setGravity(Gravity.TOP);
        row.addView(new Art(getActivity(), icon, LIME), new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout times = column();
        times.setPadding(dp(9), 0, 0, 0);
        times.addView(text(label, 16, Color.WHITE, true));
        addBelow(times, text(interval, 15, 0xFFD6E6D8, false), 2);
        row.addView(times, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        addBelow(parent, row, 14);
    }

    private void openSource() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(HEALTH_SOURCE)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(getActivity(), "이 기기에서 웹페이지를 열 브라우저를 찾을 수 없어요.", Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getActivity());
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private LinearLayout card(int background) {
        LinearLayout card = column();
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(background);
        shape.setCornerRadius(dp(16));
        card.setBackground(shape);
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        addBelow(content, card, 16);
        return card;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(getActivity());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(view.getTypeface(), Typeface.BOLD);
        view.setLineSpacing(dp(2), 1f);
        return view;
    }

    private void addBelow(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }
}
