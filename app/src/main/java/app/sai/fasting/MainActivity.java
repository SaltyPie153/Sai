package app.sai.fasting;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int INK=0xFF172F25, MUTE=0xFF53695E, PAPER=0xFFF6F8F5, WHITE=Color.WHITE,
            GREEN=0xFF1D6149, DARK=0xFF184B39, LIME=0xFFD0F49F, STROKE=0xFFCFDBD1, PALE=0xFFE3F0E3;
    private static final int FULL=-1, WRAP=-2, CENTER=Gravity.CENTER;
    private static final int AUTO_NOTIFICATION = 71, MANUAL_NOTIFICATION = 72;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean resumed;
    private final BroadcastReceiver mealStarted = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { render(); }
    };
    private long lastClockMinute = Long.MIN_VALUE;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            updateClock(now);
            scheduleScreenTick(now);
        }
    };
    private Journal journal;
    private Cycle cycle;
    private int plan;
    private enum Tab { TIMER, MEALS, HABITS, FASTS }
    private Tab tab=Tab.TIMER;
    private int historyLimit=30, mealLimit=30;
    private HashSet<Long> selectedMeals;
    private TextView deleteSelection;
    private boolean guideOpen;
    private LinearLayout page, body;
    private ScrollView scroll;
    private TextView headerDate, status, clock, clockLabel, phaseStart, phaseEnd;
    private Art dial;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        journal = new Journal(this);
        if (saved != null) {
            tab=Tab.valueOf(saved.getString("tab",saved.getBoolean("history")?"FASTS":"TIMER"));
            historyLimit=saved.getInt("limit",30);
            mealLimit=saved.getInt("mealLimit",30);
            long[] selected=saved.getLongArray("selectedMeals");
            if (tab==Tab.MEALS && selected!=null) {
                selectedMeals=new HashSet<>();
                for (long id:selected) selectedMeals.add(id);
            }
            guideOpen=saved.getBoolean("guideOpen");
        }
        Reminder.channel(this);
    }
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        IntentFilter filter = new IntentFilter(Reminder.MEAL_STARTED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(mealStarted, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(mealStarted, filter);
        render();
        if (guideOpen || !Reminder.prefs(this).getBoolean("guide14Seen",false)) {
            Reminder.schedule(this,cycle);
            showGuide();
        } else updateReminder();
    }
    @Override protected void onPause() {
        resumed = false;
        unregisterReceiver(mealStarted);
        handler.removeCallbacks(ticker);
        super.onPause();
    }
    private void scheduleScreenTick(long now) {
        if (!resumed || tab!=Tab.TIMER) return;
        boolean secondsChange = cycle != null && (cycle.fasting() || cycle.remaining(now) > 0);
        long interval = secondsChange ? 1000 : 60_000;
        handler.postDelayed(ticker, interval - now % interval);
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Reminder.OPEN_TIMER.equals(intent.getAction()) && tab!=Tab.TIMER) {
            selectedMeals=null;
            tab = Tab.TIMER;
            render();
        }
    }
    @Override protected void onDestroy() { journal.close(); super.onDestroy(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("tab",tab.name());
        state.putBoolean("guideOpen",guideOpen);
        state.putInt("mealLimit",mealLimit);
        if (selectedMeals!=null) state.putLongArray("selectedMeals",selectedMealIds());
        state.putInt("limit", historyLimit);
    }
    @Override public void onBackPressed() {
        if (selectedMeals!=null) endMealSelection();
        else if (tab==Tab.TIMER) super.onBackPressed();
        else { tab=tab==Tab.FASTS?Tab.MEALS:Tab.TIMER; render(); }
    }
    private void showGuide() {
        guideOpen=true;
        FastingGuide.show(this,()->{
            guideOpen=false;
            Reminder.prefs(this).edit().putBoolean("guide14Seen",true).apply();
            if (resumed) updateReminder();
        });
    }
    private int dp(float value) { return Math.round(getResources().getDisplayMetrics().density * value); }
    private int px(int size) { return size < 0 ? size : dp(size); }
    private LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(px(w),px(h)); }
    private LinearLayout column() { LinearLayout v=new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v=new LinearLayout(this); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private void pad(View v, int l, int t, int r, int b) { v.setPadding(dp(l),dp(t),dp(r),dp(b)); }
    private void gap(LinearLayout v, int size) {
        boolean col=v.getOrientation()==LinearLayout.VERTICAL;
        v.addView(new View(this),lp(col?1:size,col?size:1));
    }
    private void flex(LinearLayout row, View v) { row.addView(v,new LinearLayout.LayoutParams(0,WRAP,1)); }
    private GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
        if (border!=0) d.setStroke(dp(1),border);
        return d;
    }
    private void button(View v, int color, int radius, int border, String label, Runnable action) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2284AA8F),shape(color,radius,border),null));
        v.setContentDescription(label); v.setFocusable(true); v.setOnClickListener(view -> action.run());
    }
    private TextView text(String s, float size, int color, boolean bold) {
        TextView v=new TextView(this); v.setText(s); v.setTextSize(size); v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif",bold ? Typeface.BOLD : Typeface.NORMAL));
        v.setIncludeFontPadding(false); return v;
    }
    private Art art(Art.Shape s,int color) { return new Art(this,s,color); }
    private String format(long when,String pattern) {
        return DateTimeFormatter.ofPattern(pattern,Locale.KOREA).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(when));
    }
    private String relativeClock(long when, long now) {
        ZoneId zone=ZoneId.systemDefault();
        LocalDate date=Instant.ofEpochMilli(when).atZone(zone).toLocalDate();
        LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        String day=date.equals(today)?"오늘":date.equals(today.plusDays(1))?"내일":
                date.equals(today.minusDays(1))?"어제":format(when,"M/d");
        return day+" "+format(when,"HH:mm");
    }

    private void render() {
        handler.removeCallbacks(ticker);
        lastClockMinute = Long.MIN_VALUE;
        cycle=journal.latest();
        plan=Reminder.prefs(this).getInt("hours",16);
        page=column(); page.setBackgroundColor(PAPER);
        if (Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            page.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets b=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(b.left,b.top,b.right,b.bottom); return insets;
            });
        }
        setContentView(page);
        page.requestApplyInsets();
        scroll=new ScrollView(this); scroll.setVerticalScrollBarEnabled(false);
        page.addView(scroll,new LinearLayout.LayoutParams(FULL,0,1));
        FrameLayout scrollInner=new FrameLayout(this); scroll.addView(scrollInner);
        body=column(); pad(body,20,17,20,22);
        int width=Math.min(dp(550),getResources().getDisplayMetrics().widthPixels);
        FrameLayout.LayoutParams centered=new FrameLayout.LayoutParams(width,WRAP,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        scrollInner.addView(body,centered);
        LinearLayout content=body;
        scrollInner.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int available=Math.min(dp(550),r-l);
            if (available>0 && centered.width!=available) { centered.width=available; v.post(()->content.setLayoutParams(centered)); }
        });
        header();
        switch (tab) {
            case MEALS: showMeals(); break;
            case HABITS: showHabits(); break;
            case FASTS: showHistory(); break;
            default: showTimer();
        }
        navigation();
        scheduleScreenTick(System.currentTimeMillis());
    }
    private void header() {
        LinearLayout bar=row(); body.addView(bar,lp(FULL,WRAP));
        FrameLayout mark=new FrameLayout(this); mark.setBackground(shape(DARK,9,0));
        mark.addView(art(Art.Shape.MARK,LIME),new FrameLayout.LayoutParams(dp(24),dp(24),CENTER));
        bar.addView(mark,lp(35,35)); gap(bar,9);
        flex(bar,text("사이",25,INK,true));
        headerDate=text(format(System.currentTimeMillis(),"M월 d일 EEEE"),14,MUTE,false);
        bar.addView(headerDate); gap(bar,4);
        TextView guide=text("안내",14,GREEN,true); guide.setGravity(CENTER);
        button(guide,PAPER,12,0,"사용 안내",this::showGuide);
        bar.addView(guide,lp(48,48));
        FrameLayout bell=new FrameLayout(this);
        bell.addView(art(Art.Shape.BELL,GREEN),new FrameLayout.LayoutParams(dp(23),dp(23),CENTER));
        button(bell,PAPER,24,0,"목표 시간 알림 설정",this::reminderDialog);
        bar.addView(bell,lp(48,48));
        gap(body,18);
        if (tab!=Tab.HABITS && tab!=Tab.MEALS) {
            String title=tab==Tab.FASTS?"지난 단식 기록":"단식 타이머";
            body.addView(text(title,30,INK,true)); gap(body,15);
        }
    }
    private void showTimer() {
        boolean meal=cycle!=null && !cycle.fasting();
        FrameLayout panel=new FrameLayout(this); panel.setBackground(shape(DARK,24,0)); panel.setClipToOutline(true);
        body.addView(panel,lp(FULL,WRAP));
        panel.addView(art(Art.Shape.CONTOURS,0x175FC791),new FrameLayout.LayoutParams(FULL,FULL));
        LinearLayout hero=column(); pad(hero,18,16,18,16); panel.addView(hero,new FrameLayout.LayoutParams(FULL,WRAP));
        LinearLayout top=row(); hero.addView(top,lp(FULL,WRAP));
        status=text("",14,WHITE,true); status.setBackground(shape(0xFF36664F,16,0)); pad(status,12,5,12,5);
        top.addView(status); top.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        top.addView(text(Cycle.ratio(cycle==null?plan:cycle.hours)+" 루틴",14,0xFFD6E6D8,true));
        gap(hero,4);
        float scale=getResources().getConfiguration().fontScale;
        int ringHeight=Math.round(201*Math.max(1,Math.min(scale,1.4f)));
        FrameLayout face=new FrameLayout(this);
        hero.addView(face,lp(FULL,ringHeight));
        dial=art(Art.Shape.DIAL,LIME); face.addView(dial,new FrameLayout.LayoutParams(FULL,FULL));
        LinearLayout digits=column(); digits.setGravity(CENTER); face.addView(digits,new FrameLayout.LayoutParams(FULL,FULL));
        digits.addView(art(meal ? Art.Shape.SUN : Art.Shape.MOON,meal?0xFFFFD69C:LIME),lp(21,21)); gap(digits,8);
        clockLabel=text("",14,0xFFDAE6DA,false); clockLabel.setGravity(CENTER); digits.addView(clockLabel);
        gap(digits,3); clock=text("",35,WHITE,false); clock.setTypeface(Typeface.create("sans-serif-condensed",Typeface.NORMAL));
        clock.setFontFeatureSettings("tnum"); clock.setGravity(CENTER); digits.addView(clock);
        gap(hero,9);
        LinearLayout times=row(); hero.addView(times,lp(FULL,WRAP));
        phaseStart=timeColumn(times,cycle==null?"시작 예정":meal?"식사 시작":"단식 시작",Gravity.START);
        View divider=new View(this); divider.setBackgroundColor(0x7056856F); times.addView(divider,lp(1,27));
        phaseEnd=timeColumn(times,meal?"식사 종료 예정":"단식 목표 시각",Gravity.END);
        gap(hero,14);
        boolean fasting=cycle!=null&&cycle.fasting();
        LinearLayout cta=row(); cta.setGravity(CENTER); pad(cta,12,12,12,12); cta.setMinimumHeight(dp(50));
        String action=fasting?"단식 마치기":meal?"다음 단식 시작":"단식 시작";
        cta.addView(art(fasting?Art.Shape.STOP:Art.Shape.PLAY,DARK),lp(18,18)); gap(cta,7);
        cta.addView(text(action,17,DARK,true));
        button(cta,LIME,14,0,action,this::handleAction); hero.addView(cta,lp(FULL,WRAP));
        if (cycle!=null) {
            gap(body,6);
            body.addView(actionButton("타이머 초기화",false,this::confirmReset),lp(FULL,WRAP));
        }
        gap(body,22);
        if (fasting) currentRoutine(); else routinePicker(meal);
        updateClock(System.currentTimeMillis());
    }
    private TextView timeColumn(LinearLayout parent,String label,int gravity) {
        LinearLayout col=column(); col.setGravity(gravity); flex(parent,col);
        TextView caption=text(label,13,0xFFC3D7C7,false); caption.setGravity(gravity); col.addView(caption); gap(col,3);
        TextView value=text("",17,WHITE,true); value.setGravity(gravity); col.addView(value); return value;
    }
    private void updateClock(long now) {
        if (clock==null) return;
        boolean idle=cycle==null, fast=idle || cycle.fasting();
        long remain=idle?plan*Cycle.HOUR:cycle.remaining(now);
        boolean reached=!idle && remain==0;
        status.setText(idle?"시작 전":fast?(reached?"목표 도달":"단식 중"):(reached?"식사 시간 종료":"식사 중"));
        clockLabel.setText(idle?"목표 단식 시간":fast&&reached?"총 단식 시간":fast?"남은 단식 시간":"남은 식사 시간");
        clock.setText(Cycle.clock(fast&&reached?cycle.duration(now)/1000*1000:remain));
        dial.setDial(idle?plan/24.0:cycle.progress(now),!fast);
        if (lastClockMinute != now / 60_000) {
            lastClockMinute = now / 60_000;
            phaseStart.setText(relativeClock(idle?now:cycle.phaseStart(),now));
            phaseEnd.setText(relativeClock(idle?now+plan*Cycle.HOUR:cycle.deadline(),now));
            headerDate.setText(format(now,"M월 d일 EEEE"));
        }
    }
    private void currentRoutine() {
        body.addView(text("진행 중인 루틴",19,INK,true)); gap(body,10);
        LinearLayout card=row(); pad(card,16,15,16,15); card.setBackground(shape(WHITE,15,STROKE));
        body.addView(card,lp(FULL,WRAP)); card.addView(art(Art.Shape.MARK,GREEN),lp(29,29)); gap(card,12);
        card.addView(text("단식 "+cycle.hours+"시간  ·  식사 "+(24-cycle.hours)+"시간",16,GREEN,true));
    }
    private void routinePicker(boolean next) {
        LinearLayout title=row(); body.addView(title,lp(FULL,WRAP));
        flex(title,text(next?"다음 단식 루틴":"나의 루틴",19,INK,true));
        TextView custom=text("직접 설정",14,GREEN,true); pad(custom,8,0,4,0); custom.setGravity(CENTER);
        button(custom,PAPER,10,0,"단식 시간 직접 설정",this::pickHours); title.addView(custom,lp(WRAP,48));
        LinearLayout options=row(); body.addView(options,lp(FULL,WRAP));
        int[] choices=(plan==12||plan==14||plan==16)?new int[]{12,14,16}:new int[]{12,14,16,plan};
        for (int i=0;i<choices.length;i++) {
            int h=choices[i]; boolean selected=h==plan;
            if (i>0) gap(options,6);
            TextView option=text(Cycle.ratio(h),18,selected?GREEN:MUTE,selected);
            option.setGravity(CENTER); pad(option,1,11,1,11); option.setMinHeight(dp(49)); option.setSelected(selected);
            button(option,selected?PALE:WHITE,13,selected?GREEN:STROKE,"단식 "+h+"시간, 식사 "+(24-h)+"시간",()->choose(h));
            flex(options,option);
        }
        gap(body,11);
        body.addView(text("단식 "+plan+"시간  ·  식사 "+(24-plan)+"시간",14,MUTE,false));
    }
    private void choose(int h) { Reminder.prefs(this).edit().putInt("hours",h).apply(); render(); }
    private void pickHours() {
        LinearLayout area=column(); area.setGravity(CENTER); pad(area,16,12,16,12);
        NumberPicker picker=new NumberPicker(this); picker.setMinValue(1); picker.setMaxValue(23); picker.setValue(plan);
        picker.setWrapSelectorWheel(false); picker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        picker.setContentDescription("단식 시간"); area.addView(picker);
        TextView eating=text("식사 "+(24-plan)+"시간",16,GREEN,true); eating.setGravity(CENTER); area.addView(eating);
        picker.setOnValueChangedListener((p,old,n)->eating.setText("식사 "+(24-n)+"시간"));
        new AlertDialog.Builder(this).setTitle("하루 단식 시간").setView(area).setNegativeButton("취소",null)
                .setPositiveButton("적용",(d,w)->choose(picker.getValue())).show();
    }
    private void handleAction() {
        if (cycle==null) { startFast(); return; }
        if (cycle.fasting()) {
            Cycle active=cycle;
            new AlertDialog.Builder(this).setTitle("단식을 마칠까요?")
                    .setMessage("지금 시각을 식사 일지에 기록하고 식사 타이머를 시작합니다.")
                    .setNegativeButton("계속 단식",null).setPositiveButton("기록하고 마치기",(d,w)->{
                        if (journal.finish(active,System.currentTimeMillis())) phaseChanged();
                        else render(); }).show();
        } else if (cycle.remaining(System.currentTimeMillis())>0) {
            new AlertDialog.Builder(this).setTitle("식사를 마치고 단식을 시작할까요?")
                    .setMessage("선택한 "+Cycle.ratio(plan)+" 루틴으로 새 단식을 시작합니다.").setNegativeButton("취소",null)
                    .setPositiveButton("단식 시작",(d,w)->startFast()).show();
        } else startFast();
    }
    private void startFast() { journal.start(System.currentTimeMillis(),plan); phaseChanged(); }
    private void confirmReset() {
        final Cycle expected=cycle;
        if (expected==null) return;
        new AlertDialog.Builder(this).setTitle("타이머를 초기화할까요?")
                .setMessage("현재 타이머와 예약된 알림을 끄고 시작 전으로 돌아가요. 저장한 식사와 완료한 단식 기록은 보관해요.")
                .setNegativeButton("취소",null).setPositiveButton("초기화",(d,w)->{
                    if (journal.reset(expected)) phaseChanged(); else render();
                }).show();
    }
    private void phaseChanged() {
        getSystemService(NotificationManager.class).cancel(Reminder.COMPLETION_ID);
        render();
        updateReminder();
    }
    private boolean needsNotificationPermission() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
    }
    private void requestNotification(int reason) {
        Reminder.prefs(this).edit().putBoolean("notificationPromptShown", true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, reason);
    }
    private void updateReminder() {
        Reminder.schedule(this, cycle);
        if (!guideOpen && cycle != null && cycle.remaining(System.currentTimeMillis()) > 0
                && needsNotificationPermission() && Reminder.enabled(this)
                && !Reminder.prefs(this).contains("remind")
                && !Reminder.prefs(this).getBoolean("notificationPromptShown", false)) {
            requestNotification(AUTO_NOTIFICATION);
        }
    }
    private TextView actionButton(String label,boolean primary,Runnable action) {
        TextView b=text(label,16,primary?WHITE:GREEN,true);
        b.setGravity(CENTER); pad(b,12,9,12,9); b.setMinHeight(dp(48));
        button(b,primary?GREEN:WHITE,13,primary?0:STROKE,label,action);
        return b;
    }
    private void openMeal(Meal meal) {
        if (getFragmentManager().findFragmentByTag("mealForm")==null)
            MealForm.forMeal(meal).show(getFragmentManager(),"mealForm");
    }
    void saveMealDraft(MealForm form,long id,long at,String foods,Integer kcal,String dbFoods) {
        Cycle active=journal.latest();
        Runnable saveOnly=()->{
            boolean saved=journal.saveMeal(id,at,foods,kcal,dbFoods);
            form.dismiss(); render();
            Toast.makeText(this,saved?"식사를 기록했어요":"이미 삭제된 식사예요",Toast.LENGTH_SHORT).show();
        };
        if (id==0 && active!=null && active.fasting() && at>=active.start) {
            new AlertDialog.Builder(this).setTitle("이 식사 시각에 단식도 마칠까요?")
                    .setMessage(format(at,"M월 d일 HH:mm")+"에 먹은 식사를 기록해요.")
                    .setNegativeButton("취소",null).setNeutralButton("식사만 기록",(d,w)->saveOnly.run())
                    .setPositiveButton("단식도 마치기",(d,w)->{
                        if (journal.finishWithMeal(active,at,foods,kcal,dbFoods)) {
                            form.dismiss(); phaseChanged();
                        } else {
                            render();
                            Toast.makeText(this,"타이머가 바뀌었어요. 식사 일지를 확인해 주세요.",Toast.LENGTH_LONG).show();
                        }
                    }).show();
        } else saveOnly.run();
    }
    private void showMeals() {
        List<Meal> meals=journal.meals(mealLimit+1);
        if (meals.isEmpty()) selectedMeals=null;
        LinearLayout heading=row(); body.addView(heading,lp(FULL,WRAP));
        flex(heading,text(selectedMeals==null?"식사 일지":"삭제할 식사 선택",30,INK,true));
        if (selectedMeals==null && !meals.isEmpty()) {
            heading.addView(actionButton("선택",false,()->{selectedMeals=new HashSet<>(); render();}));
        }
        gap(body,15);
        if (selectedMeals==null) {
            body.addView(actionButton("식사 기록하기",true,()->openMeal(null)),lp(FULL,WRAP)); gap(body,6);
            body.addView(actionButton("지난 단식 기록",false,()->{tab=Tab.FASTS;render();}),lp(FULL,WRAP)); gap(body,18);
        }
        if (meals.isEmpty()) {
            LinearLayout empty=column(); pad(empty,18,28,18,28); empty.setGravity(CENTER);
            empty.setBackground(shape(WHITE,16,STROKE)); body.addView(empty,lp(FULL,WRAP));
            empty.addView(text("아직 기록한 식사가 없어요",19,INK,true)); gap(empty,8);
            TextView help=text("먹은 시각만 남겨도 돼요. 음식은 나중에 추가할 수 있어요.",15,MUTE,false);
            help.setGravity(CENTER); empty.addView(help); return;
        }
        String previous="";
        for (int i=0;i<Math.min(mealLimit,meals.size());i++) {
            Meal meal=meals.get(i);
            String date=format(meal.eatenAt,"yyyy년 M월 d일 EEEE");
            if (!date.equals(previous)) { body.addView(text(date,15,MUTE,true)); gap(body,7); previous=date; }
            LinearLayout card=column(); pad(card,15,5,12,12); card.setBackground(shape(WHITE,15,STROKE));
            body.addView(card,lp(FULL,WRAP));
            LinearLayout top=row(); card.addView(top,lp(FULL,WRAP)); flex(top,text(format(meal.eatenAt,"HH:mm"),24,INK,true));
            if (selectedMeals!=null) addMealCheckbox(card,top,meal);
            else {
                mealControl(top,meal,"수정",()->openMeal(meal));
                mealControl(top,meal,"삭제",()->confirmMealDelete(meal));
            }
            String mealSummary=meal.summary();
            card.addView(text(mealSummary.isEmpty()?"식사 시각만 기록":mealSummary,16,mealSummary.isEmpty()?MUTE:INK,false));
            if (meal.kcal!=null) { gap(card,5); card.addView(text("약 "+meal.kcal+" kcal",14,GREEN,true)); }
            gap(body,12);
        }
        if (meals.size()>mealLimit) body.addView(actionButton("이전 식사 더 보기",false,()->{
            int y=scroll.getScrollY(); mealLimit+=30; render(); scroll.post(()->scroll.scrollTo(0,y));
        }),lp(FULL,WRAP));
    }
    private void mealControl(LinearLayout row,Meal meal,String title,Runnable action) {
        TextView b=text(title,14,MUTE,false); b.setGravity(CENTER);
        button(b,WHITE,10,0,format(meal.eatenAt,"M월 d일 HH:mm")+" 식사 "+title,action); row.addView(b,lp(48,48));
    }
    private void addMealCheckbox(LinearLayout card,LinearLayout top,Meal meal) {
        CheckBox box=new CheckBox(this);
        box.setContentDescription(format(meal.eatenAt,"M월 d일 HH:mm")+" "+meal.summary()+" 식사 선택");
        box.setChecked(selectedMeals.contains(meal.id));
        top.addView(box,lp(48,48));
        if (box.isChecked()) card.setBackground(shape(PALE,15,GREEN));
        box.setOnCheckedChangeListener((view,checked)->{
            if (checked) selectedMeals.add(meal.id); else selectedMeals.remove(meal.id);
            card.setBackground(shape(checked?PALE:WHITE,15,checked?GREEN:STROKE));
            updateDeleteSelection();
        });
        card.setOnClickListener(v->box.toggle());
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private long[] selectedMealIds() {
        return selectedMeals.stream().mapToLong(Long::longValue).toArray();
    }
    private void updateDeleteSelection() {
        int count=selectedMeals.size();
        String label=count+"개 삭제";
        deleteSelection.setText(label);
        deleteSelection.setContentDescription(label);
        deleteSelection.setEnabled(count>0);
        deleteSelection.setAlpha(count==0?0.45f:1f);
    }
    private void endMealSelection() {
        int y=scroll.getScrollY();
        selectedMeals=null;
        render();
        scroll.post(()->scroll.scrollTo(0,y));
    }
    private void confirmSelectedMeals() {
        long[] ids=selectedMealIds();
        if (ids.length==0) return;
        new AlertDialog.Builder(this).setTitle("선택한 식사 "+ids.length+"개를 삭제할까요?")
                .setMessage("삭제한 식사는 식사 일지와 습관 통계에서 빠져요.")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(dialog,which)->{
                    int count=journal.deleteMeals(ids);
                    endMealSelection();
                    Toast.makeText(this,"식사 "+count+"개를 삭제했어요",Toast.LENGTH_SHORT).show();
                }).show();
    }
    private void confirmMealDelete(Meal meal) {
        String when=format(meal.eatenAt,"M월 d일 HH:mm");
        new AlertDialog.Builder(this).setTitle("이 식사 기록을 삭제할까요?")
                .setMessage(when+" 식사를 지우면 식사 일지와 습관 통계에서 빠져요.")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{
                    int y=scroll.getScrollY(); journal.deleteMeals(meal.id); render();
                    scroll.post(()->scroll.scrollTo(0,y));
                    Toast.makeText(this,"식사 기록을 삭제했어요",Toast.LENGTH_SHORT).show();
                }).show();
    }
    private void showHabits() {
        ZoneId zone=ZoneId.systemDefault(); LocalDate today=LocalDate.now(zone);
        long from=today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli();
        long until=today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        body.addView(MealInsights.create(this,journal.mealTimes(from,until),today),lp(FULL,WRAP));
    }
    private void showHistory() {
        List<Cycle> records=journal.historyPage(Long.MAX_VALUE,historyLimit+1);
        if (records.isEmpty()) {
            LinearLayout blank=column(); blank.setGravity(CENTER); pad(blank,18,35,18,35);
            blank.setBackground(shape(WHITE,20,STROKE)); body.addView(blank,lp(FULL,WRAP));
            FrameLayout badge=new FrameLayout(this); badge.setBackground(shape(PALE,18,0));
            badge.addView(art(Art.Shape.JOURNAL,GREEN),new FrameLayout.LayoutParams(dp(25),dp(25),CENTER)); blank.addView(badge,lp(50,50));
            gap(blank,15); TextView heading=text("아직 단식 기록이 없어요",19,INK,true); heading.setGravity(CENTER); blank.addView(heading); gap(blank,7);
            TextView help=text("단식을 마치면 시간과 루틴이 여기에 쌓여요.",15,MUTE,false);
            help.setGravity(CENTER); blank.addView(help); return;
        }
        for (int i=0; i<Math.min(historyLimit,records.size()); i++) {
            Cycle item=records.get(i); long elapsed=item.duration(item.end);
            LinearLayout card=column(); pad(card,16,14,16,14); card.setBackground(shape(WHITE,15,STROKE));
            body.addView(card,lp(FULL,WRAP));
            LinearLayout top=row(); card.addView(top,lp(FULL,WRAP));
            flex(top,text(format(item.end,"yyyy년 M월 d일"),14,MUTE,false));
            if (elapsed>=item.hours*Cycle.HOUR) {
                TextView badge=text("목표 도달",13,GREEN,true); pad(badge,8,3,8,3); badge.setBackground(shape(PALE,10,0)); top.addView(badge);
            }
            TextView remove=text("삭제",14,MUTE,false);
            remove.setGravity(CENTER);
            button(remove,WHITE,10,0,format(item.end,"M월 d일 HH:mm")+" 단식 기록 삭제",()->confirmDelete(item));
            top.addView(remove,lp(48,48));
            gap(card,8); card.addView(text(Cycle.length(elapsed),24,INK,true)); gap(card,5);
            card.addView(text(Cycle.ratio(item.hours)+" 루틴  ·  "+format(item.start,"M/d HH:mm")+" – "+format(item.end,"M/d HH:mm"),14,MUTE,false));
            gap(body,9);
        }
        if (records.size()>historyLimit) {
            TextView more=text("이전 기록 더 보기",16,GREEN,true); more.setGravity(CENTER);
            button(more,PALE,14,0,"이전 기록 더 보기",()->{
                int y=scroll.getScrollY(); historyLimit+=30; render(); scroll.post(()->scroll.scrollTo(0,y)); });
            body.addView(more,lp(FULL,50));
        }
    }
    private void confirmDelete(Cycle item) {
        String summary=format(item.start,"M월 d일 HH:mm")+" – "+format(item.end,"M월 d일 HH:mm")
                +"\n단식 "+Cycle.length(item.duration(item.end));
        if (cycle != null && cycle.id == item.id && cycle.remaining(System.currentTimeMillis()) > 0)
            summary+="\n\n진행 중인 식사 타이머는 계속됩니다.";
        new AlertDialog.Builder(this).setTitle("이 단식 기록을 삭제할까요?").setMessage(summary)
                .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{
                    int position=scroll.getScrollY();
                    journal.deleteHistory(item.id);
                    render();
                    scroll.post(()->scroll.scrollTo(0,position));
                    Toast.makeText(this,"단식 기록을 삭제했어요",Toast.LENGTH_SHORT).show();
                }).show();
    }
    private void navigation() {
        View line=new View(this); line.setBackgroundColor(STROKE); page.addView(line,lp(FULL,1));
        LinearLayout bar=row(); bar.setGravity(CENTER); bar.setBackgroundColor(WHITE); pad(bar,16,7,16,7);
        page.addView(bar,lp(FULL,WRAP));
        if (selectedMeals!=null) {
            flex(bar,actionButton("선택 취소",false,this::endMealSelection)); gap(bar,8);
            deleteSelection=actionButton("삭제",true,this::confirmSelectedMeals);
            flex(bar,deleteSelection); updateDeleteSelection(); return;
        }
        navItem(bar,Tab.TIMER,"타이머",Art.Shape.TIMER); gap(bar,4);
        navItem(bar,Tab.MEALS,"식사 일지",Art.Shape.JOURNAL); gap(bar,4);
        navItem(bar,Tab.HABITS,"습관",Art.Shape.CHART);
    }
    private void navItem(LinearLayout bar,Tab target,String label,Art.Shape icon) {
        boolean active=tab==target || (target==Tab.MEALS && tab==Tab.FASTS);
        LinearLayout item=column(); item.setGravity(CENTER); pad(item,2,5,2,5); item.setMinimumHeight(dp(48));
        item.addView(art(icon,active?GREEN:MUTE),lp(19,19)); gap(item,2);
        TextView caption=text(label,13,active?GREEN:MUTE,active);
        caption.setGravity(CENTER); item.addView(caption);
        item.setSelected(active); button(item,active?PALE:WHITE,14,0,label,()->{ if (target!=tab) {tab=target; render();} });
        flex(bar,item);
    }
    private void reminderDialog() {
        boolean enabled=Reminder.enabled(this) && Reminder.allowed(this);
        boolean exact=Reminder.exactAvailable(this);
        String message="진행 중에는 알림창에 남은 시간이 표시되고, 목표 시각에는 짧은 진동이 두 번 울려요. 방해 금지 모드와 기기의 진동 설정이 적용돼요.";
        if (!exact) message+=" 정시에 받으려면 기기 설정에서 ‘알람 및 리마인더’를 허용해 주세요.";
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("목표 시간 알림")
                .setMessage(message)
                .setNegativeButton("닫기",null).setPositiveButton(enabled?"알림 끄기":"알림 켜기",(d,w)->{
                    if (enabled) setReminder(false);
                    else if (needsNotificationPermission()) requestNotification(MANUAL_NOTIFICATION);
                    else if (Reminder.allowed(this)) setReminder(true);
                    else notificationSettings();
                });
        if (!exact && Build.VERSION.SDK_INT>=31) {
            dialog.setNeutralButton("정시 알림 설정",(d,w)->{
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:"+getPackageName())));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(this,"기기 설정의 알람 및 리마인더에서 사이를 선택해 주세요.",Toast.LENGTH_LONG).show();
                }
            });
        } else {
            dialog.setNeutralButton("기기 알림 설정",(d,w)->openNotificationSettings());
        }
        dialog.show();
    }
    private void setReminder(boolean enabled) {
        Reminder.prefs(this).edit().putBoolean("remind",enabled).apply();
        Reminder.schedule(this,journal.latest());
        Toast.makeText(this,enabled?"목표 시간 알림을 켰어요":"목표 시간 알림을 껐어요",Toast.LENGTH_SHORT).show();
    }
    private void notificationSettings() {
        new AlertDialog.Builder(this).setTitle("알림 권한 설정")
                .setMessage("기기 설정에서 사이의 알림을 허용한 뒤, 앱에서 목표 시간 알림을 켜 주세요.")
                .setNegativeButton("닫기",null).setPositiveButton("설정 열기",(d,w)->openNotificationSettings()).show();
    }
    private void openNotificationSettings() {
        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] result) {
        super.onRequestPermissionsResult(code,p,result);
        if (code!=AUTO_NOTIFICATION && code!=MANUAL_NOTIFICATION) return;
        if (result.length>0 && result[0]==PackageManager.PERMISSION_GRANTED && Reminder.allowed(this)) setReminder(true);
        else if (result.length>0 && code==MANUAL_NOTIFICATION) notificationSettings();
    }
}
