package app.sai.fasting;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.DialogFragment;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MealForm extends DialogFragment {
    private final Calendar time=Calendar.getInstance();
    private long id;
    private Button dateButton, timeButton;
    private EditText food;
    private TextView amount, detail, error;
    private LinearLayout selectedFoods;
    private List<DbFood> dbFoods;
    private String pendingInput="", pendingQuery="";
    private Integer totalKcal;
    private static final String SEPARATOR="[,，+、·;\\r\\n]+";
    private static final Pattern WEIGHT=Pattern.compile("^(.+?)\\s*(\\d+(?:\\.\\d+)?)\\s*(kg|g|ml|l|킬로그램|그램|밀리리터|리터)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern PORTION=Pattern.compile("^(.+?)\\s*(?:\\d+(?:[./]\\d+)?|한|두|세|반)\\s*(?:인분|그릇|공기|개|줄|잔|봉지|접시|장)$");
    private static final int INK=0xFF172F25, GREEN=0xFF1D6149, MUTED=0xFF53695E;

    static MealForm forMeal(Meal meal) {
        MealForm dialog=new MealForm();
        Bundle args=new Bundle();
        args.putLong("id",meal==null?0:meal.id);
        args.putLong("at",meal==null?System.currentTimeMillis():meal.eatenAt);
        args.putString("food",meal==null?"":meal.foods);
        args.putString("dbFoods",meal==null?"[]":meal.dbFoods);
        dialog.setArguments(args);
        return dialog;
    }
    @Override public void onSaveInstanceState(Bundle saved) {
        super.onSaveInstanceState(saved);
        saved.putLong("at",time.getTimeInMillis());
        saved.putString("food",food.getText().toString());
        saved.putString("dbFoods",DbFood.encode(dbFoods));
        saved.putString("pendingInput",pendingInput);
        saved.putString("pendingQuery",pendingQuery);
    }
    private int dp(int n) { return Math.round(getResources().getDisplayMetrics().density*n); }
    private TextView label(String s,int size,int color,boolean bold) {
        TextView t=new TextView(getActivity());
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold) t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return t;
    }
    private GradientDrawable bg(int color,int stroke) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(12));
        if(stroke!=0)d.setStroke(dp(1),stroke);
        return d;
    }
    private void add(LinearLayout parent,android.view.View v,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(top);parent.addView(v,p);
    }
    private Button timeControl(LinearLayout row,String description,Runnable click) {
        Button b=new Button(getActivity(),null,android.R.attr.borderlessButtonStyle);
        b.setTextSize(16);b.setTextColor(GREEN);b.setAllCaps(false);
        b.setMinimumHeight(dp(48));b.setMinWidth(0);b.setPadding(dp(2),0,dp(2),0);
        b.setContentDescription(description);b.setOnClickListener(v->click.run());
        row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;
    }
    @Override public Dialog onCreateDialog(Bundle saved) {
        Bundle args=getArguments();
        id=args.getLong("id");time.setTimeInMillis((saved==null?args:saved).getLong("at"));
        dbFoods=DbFood.decode((saved==null?args:saved).getString("dbFoods","[]"));
        if (saved!=null) {
            pendingInput=saved.getString("pendingInput","");
            pendingQuery=saved.getString("pendingQuery","");
        }
        ScrollView scroll=new ScrollView(getActivity());
        LinearLayout body=new LinearLayout(getActivity());body.setOrientation(LinearLayout.VERTICAL);
        body.setFocusableInTouchMode(true);body.setPadding(dp(22),dp(14),dp(22),dp(4));scroll.addView(body);
        add(body,label("먹은 시각",15,INK,true),0);
        LinearLayout controls=new LinearLayout(getActivity());
        controls.setBackground(bg(0xFFE7F1E8,0));add(body,controls,7);
        dateButton=timeControl(controls,"식사 날짜 변경",this::pickDate);
        timeButton=timeControl(controls,"식사 시간 변경",this::pickTime);
        refreshTime();
        add(body,label("먹은 음식과 양 (선택)",15,INK,true),18);
        food=new EditText(getActivity());food.setTextSize(16);food.setTextColor(INK);
        food.setGravity(Gravity.TOP|Gravity.START);food.setMinLines(2);food.setMaxLines(5);
        food.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        food.setBackground(bg(Color.WHITE,0xFFB7CABB));food.setPadding(dp(12),dp(9),dp(12),dp(9));
        food.setHint(FoodEstimate.examples());food.setContentDescription("먹은 음식과 양");
        food.setFilters(new InputFilter[]{new InputFilter.LengthFilter(400)});
        food.setText((saved==null?args:saved).getString("food",""));add(body,food,7);
        Button search=new Button(getActivity());
        search.setAllCaps(false); search.setText("식약처 DB에서 찾기"); search.setTextColor(GREEN);
        search.setOnClickListener(v->searchDatabase()); add(body,search,4);
        selectedFoods=new LinearLayout(getActivity());selectedFoods.setOrientation(LinearLayout.VERTICAL);
        add(body,selectedFoods,0); renderDbFoods();
        LinearLayout estimate=new LinearLayout(getActivity());estimate.setOrientation(LinearLayout.VERTICAL);
        estimate.setPadding(dp(12),dp(10),dp(12),dp(10));estimate.setBackground(bg(0xFFF1F5EF,0));
        add(body,estimate,10);
        amount=label("",16,GREEN,true);detail=label("",14,MUTED,false);add(estimate,amount,0);add(estimate,detail,4);
        TextView source=label("빠른 입력 음식 38종과 출처",14,GREEN,true);
        source.setGravity(Gravity.CENTER_VERTICAL);source.setMinHeight(dp(48));
        source.setOnClickListener(v->{
            String[] catalog=FoodEstimate.supportedFoods().split(", ");
            new AlertDialog.Builder(getActivity()).setTitle("음식별 열량 자료")
                    .setItems(catalog,(d,index)->openSource(FoodEstimate.sourceUrl(catalog[index])))
                    .setNegativeButton("닫기",null).show();
        });add(body,source,0);
        error=label("",14,0xFF9D382D,false);error.setVisibility(android.view.View.GONE);add(body,error,3);
        food.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { refreshEstimate(); }
            public void afterTextChanged(Editable s) {}
        });
        refreshEstimate();
        return new AlertDialog.Builder(getActivity()).setTitle(id==0?"식사 기록하기":"식사 수정")
                .setView(scroll).setNegativeButton("취소",null).setPositiveButton("저장",null).create();
    }
    @Override public void onStart() {
        super.onStart();
        AlertDialog dialog=(AlertDialog)getDialog();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            long at=time.getTimeInMillis();
            if(at>System.currentTimeMillis()) {
                error.setText("이미 식사한 날짜와 시각을 골라 주세요.");error.setVisibility(android.view.View.VISIBLE);return;
            }
            String text=food.getText().toString().trim();
            ((MainActivity)getActivity()).saveMealDraft(this,id,at,text,totalKcal,DbFood.encode(dbFoods));
        });
    }
    private void refreshTime() {
        dateButton.setText(new SimpleDateFormat("yyyy. M. d.",Locale.KOREA).format(time.getTime()));
        timeButton.setText(new SimpleDateFormat("HH:mm",Locale.KOREA).format(time.getTime()));
        if(error!=null) error.setVisibility(android.view.View.GONE);
    }
    private void openSource(String address) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(address)));
        } catch (ActivityNotFoundException unavailable) {
            new AlertDialog.Builder(getActivity()).setTitle("열량 자료").setMessage(address)
                    .setPositiveButton("닫기",null).show();
        }
    }
    private void refreshEstimate() {
        String input=food.getText().toString().trim();
        FoodEstimate.Result r=FoodEstimate.calculate(input);
        boolean complete=input.isEmpty() || r.energy!=null;
        double total=r.energy==null?0:r.energy;
        for (DbFood item:dbFoods) total+=item.energy();
        totalKcal=complete && (!input.isEmpty() || !dbFoods.isEmpty()) && total<Integer.MAX_VALUE
                ? Integer.valueOf((int)Math.round(total)) : null;
        amount.setText(totalKcal==null?"예상 열량":"예상 열량  ·  약 "+totalKcal+" kcal");
        if (!complete) detail.setText("음식이나 분량을 확인해 주세요. ‘식약처 DB에서 찾기’로 골라 담으면 한 끼 합계를 볼 수 있어요.");
        else if (!input.isEmpty()) detail.setText(r.detail);
        else if (dbFoods.isEmpty()) detail.setText("음식을 비워 두고 시각만 기록해도 돼요.");
        else detail.setText("선택한 음식 "+dbFoods.size()+"개의 섭취량 기준");
    }
    private void searchDatabase() {
        String input=food.getText().toString().trim();
        String[] parts=input.split(SEPARATOR);
        pendingInput="";
        for (String part:parts) {
            if (!part.trim().isEmpty() && (parts.length==1 || FoodEstimate.calculate(part).kcal==null)) {
                pendingInput=part.trim(); break;
            }
        }
        pendingQuery=pendingInput;
        String numeric="", unit="";
        Matcher weight=WEIGHT.matcher(pendingInput), serving=PORTION.matcher(pendingInput);
        if (weight.matches()) {
            pendingQuery=weight.group(1).trim();
            String raw=weight.group(3).toLowerCase(Locale.ROOT);
            unit=raw.equals("g") || raw.equals("kg") || raw.endsWith("그램")?"g":"mL";
            java.math.BigDecimal value=new java.math.BigDecimal(weight.group(2));
            if (raw.equals("kg") || raw.equals("킬로그램") || raw.equals("l") || raw.equals("리터")) value=value.movePointRight(3);
            numeric=value.stripTrailingZeros().toPlainString();
        } else if (serving.matches()) pendingQuery=serving.group(1).trim();
        FoodSearchDialog.open(this,pendingQuery,numeric,unit);
    }
    void addDatabaseFood(String name,String description,String sourceUrl,double basis,String unit,double basisKcal,double quantity,String query) {
        DbFood item=new DbFood(name,description,sourceUrl,basis,unit,basisKcal,quantity);
        if (!item.valid()) return;
        dbFoods.add(item);
        if (!pendingInput.isEmpty() && query.trim().equalsIgnoreCase(pendingQuery)) {
            StringJoiner rest=new StringJoiner(", ");
            boolean removed=false;
            for (String part:food.getText().toString().split(SEPARATOR)) {
                String token=part.trim();
                if (!removed && token.equals(pendingInput)) removed=true;
                else if (!token.isEmpty()) rest.add(token);
            }
            if (removed) food.setText(rest.toString());
        }
        pendingQuery="";pendingInput="";
        renderDbFoods();refreshEstimate();
    }
    private void renderDbFoods() {
        selectedFoods.removeAllViews();
        for (int i=0;i<dbFoods.size();i++) {
            final int index=i;
            DbFood item=dbFoods.get(i);
            LinearLayout card=new LinearLayout(getActivity());card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12),dp(8),dp(12),0);card.setBackground(bg(0xFFF1F5EF,0));add(selectedFoods,card,6);
            add(card,label(item.summary()+"  ·  약 "+Math.round(item.energy())+" kcal",16,INK,true),0);
            if (!item.description.isEmpty()) add(card,label(item.description,14,MUTED,false),3);
            add(card,label("기준 "+DbFood.number(item.basis)+item.unit+"당 "+DbFood.number(item.basisKcal)+" kcal",14,MUTED,false),3);
            LinearLayout actions=new LinearLayout(getActivity());add(card,actions,0);
            foodAction(actions,"분량 수정",()->editQuantity(index));
            foodAction(actions,"출처",()->openSource(item.sourceUrl));
            foodAction(actions,"빼기",()->{dbFoods.remove(index);renderDbFoods();refreshEstimate();});
        }
    }
    private void foodAction(LinearLayout row,String title,Runnable action) {
        TextView link=label(title,14,GREEN,true);
        link.setGravity(Gravity.CENTER);link.setMinHeight(dp(48));link.setFocusable(true);
        link.setOnClickListener(v->action.run());row.addView(link,new LinearLayout.LayoutParams(0,-2,1));
    }
    private void editQuantity(int index) {
        DbFood item=dbFoods.get(index);
        LinearLayout area=new LinearLayout(getActivity());area.setOrientation(LinearLayout.VERTICAL);
        area.setPadding(dp(24),dp(12),dp(24),0);
        area.addView(label(item.name+" · 먹은 양 ("+item.unit+")",16,INK,false));
        EditText input=new EditText(getActivity());input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setContentDescription("섭취량 수정");input.setText(DbFood.number(item.quantity));input.selectAll();area.addView(input);
        AlertDialog dialog=new AlertDialog.Builder(getActivity()).setTitle("분량 수정").setView(area)
                .setNegativeButton("취소",null).setPositiveButton("적용",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            double value;
            try { value=Double.parseDouble(input.getText().toString().trim().replace(',','.')); }
            catch (NumberFormatException e) { value=Double.NaN; }
            DbFood updated=item.withQuantity(value);
            if (!updated.valid()) {input.setError("0보다 큰 섭취량을 입력해 주세요.");return;}
            dbFoods.set(index,updated);renderDbFoods();refreshEstimate();dialog.dismiss();
        })); dialog.show();
    }
    private void pickDate() {
        DatePickerDialog picker=new DatePickerDialog(getActivity(),(v,y,m,d)->{
            time.set(y,m,d);refreshTime();},time.get(Calendar.YEAR),time.get(Calendar.MONTH),time.get(Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMaxDate(System.currentTimeMillis());picker.show();
    }
    private void pickTime() {
        new TimePickerDialog(getActivity(),(v,h,m)->{
            time.set(Calendar.HOUR_OF_DAY,h);time.set(Calendar.MINUTE,m);time.set(Calendar.SECOND,0);
            time.set(Calendar.MILLISECOND,0);refreshTime();
        },time.get(Calendar.HOUR_OF_DAY),time.get(Calendar.MINUTE),true).show();
    }
}
