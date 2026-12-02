package app.sai.fasting;

import android.app.Dialog;
import android.app.DialogFragment;
import android.app.LoaderManager;
import android.content.ActivityNotFoundException;
import android.content.AsyncTaskLoader;
import android.content.Context;
import android.content.Intent;
import android.content.Loader;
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
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;

/** Explicit online lookup. Only a confirmed quantity is returned to the meal draft. */
public class FoodSearchDialog extends DialogFragment implements LoaderManager.LoaderCallbacks<FoodSearchDialog.Fetch> {
    private static final int SEARCH = 1, DETAIL = 2, AMOUNT = 3;
    private static final int INK = 0xFF172F25, GREEN = 0xFF1D6149, MUTED = 0xFF53695E;
    private static final int MINT = 0xFFEAF3EB, BORDER = 0xFFB7CABB, WRAP = -2, FILL = -1;
    private static final String TAG = "k-find-food";

    private int stage = SEARCH, page = 1;
    private String query, draft, name, description, sourceUrl, unit, amount;
    private double referenceQuantity, referenceKcal;
    private KFind.Page results;
    private KFind.Hit selected;
    private String error;

    private LinearLayout body, pager;
    private ListView list;
    private EditText searchField, amountField;
    private TextView status, preview;
    private Button retry, confirm;

    public static void open(MealForm parent, String seed, String suggestedAmount, String suggestedUnit) {
        if (parent.getChildFragmentManager().findFragmentByTag(TAG) != null) return;
        FoodSearchDialog dialog = new FoodSearchDialog();
        Bundle args = new Bundle();
        args.putString("seed", seed == null ? "" : seed.trim());
        args.putString("suggestedAmount", suggestedAmount);
        args.putString("suggestedUnit", suggestedUnit);
        dialog.setArguments(args);
        dialog.show(parent.getChildFragmentManager(), TAG);
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        query = getArguments().getString("seed", "");
        draft = query;
        if (saved == null) return;
        stage = saved.getInt("stage", SEARCH);
        page = saved.getInt("page", 1);
        query = saved.getString("query", "");
        draft = saved.getString("draft", query);
        name = saved.getString("name");
        description = saved.getString("description");
        sourceUrl = saved.getString("url");
        unit = saved.getString("unit");
        amount = saved.getString("amount", "");
        referenceQuantity = saved.getDouble("referenceQuantity");
        referenceKcal = saved.getDouble("referenceKcal");
    }

    @Override public void onSaveInstanceState(Bundle saved) {
        super.onSaveInstanceState(saved);
        saved.putInt("stage", stage);
        saved.putInt("page", page);
        saved.putString("query", query);
        saved.putString("draft", searchField == null ? draft : searchField.getText().toString());
        saved.putString("name", name);
        saved.putString("description", description);
        saved.putString("url", sourceUrl);
        saved.putString("unit", unit);
        saved.putString("amount", amountField == null ? amount : amountField.getText().toString());
        saved.putDouble("referenceQuantity", referenceQuantity);
        saved.putDouble("referenceKcal", referenceKcal);
    }

    @Override public Dialog onCreateDialog(Bundle saved) {
        Dialog dialog = new Dialog(getActivity(), android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout panel = column();
        panel.setPadding(dp(18), dp(12), dp(18), dp(10));
        panel.setBackground(background(Color.WHITE, 0));
        panel.setFocusableInTouchMode(true);
        LinearLayout header = row();
        header.addView(label("K-FIND 식품 검색", 21, INK, true), weighted());
        header.addView(button("닫기", v -> dismiss()));
        panel.addView(header);
        body = column();
        panel.addView(body, new LinearLayout.LayoutParams(FILL, 0, 1));
        dialog.setContentView(panel);
        Window w = dialog.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                (query.isEmpty() && stage == SEARCH ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                        : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN));
        if (stage == SEARCH) showSearch();
        else showItem();
        return dialog;
    }

    @Override public void onStart() {
        super.onStart();
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        getDialog().getWindow().setLayout(Math.min(dp(490), width - dp(20)),
                Math.min(dp(550), height - dp(60)));
    }

    @Override public void onActivityCreated(Bundle saved) {
        super.onActivityCreated(saved);
        if (stage != AMOUNT && !query.isEmpty()) getLoaderManager().initLoader(stage, null, this);
    }

    @Override public void onDestroyView() {
        body = pager = null;
        list = null;
        searchField = amountField = null;
        status = preview = null;
        retry = confirm = null;
        super.onDestroyView();
    }

    private void showSearch() {
        body.removeAllViews();
        amountField = null;
        LinearLayout controls = row();
        searchField = field("식품명 또는 제품명", InputType.TYPE_CLASS_TEXT);
        searchField.setText(draft);
        searchField.setSelection(searchField.length());
        searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchField.setOnEditorActionListener((v, action, key) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH ||
                    (key != null && key.getKeyCode() == KeyEvent.KEYCODE_ENTER && key.getAction() == KeyEvent.ACTION_DOWN)) {
                submit();
                return true;
            }
            return false;
        });
        controls.addView(searchField, weighted());
        controls.addView(button("검색", v -> submit()));
        body.addView(controls);
        if (query.isEmpty()) searchField.requestFocus();
        status = label("", 15, MUTED, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(body, status, 10);
        retry = button("다시 시도", v -> requestPage(page));
        body.addView(retry);
        list = new ListView(getActivity());
        list.setDividerHeight(dp(1));
        body.addView(list, new LinearLayout.LayoutParams(FILL, 0, 1));
        list.setOnItemClickListener((parent, view, position, id) -> {
            KFind.Hit hit = (KFind.Hit) parent.getItemAtPosition(position);
            draft = searchField.getText().toString();
            hideKeyboard(searchField);
            selected = hit;
            name = hit.name;
            description = hit.description;
            sourceUrl = hit.sourceUrl;
            error = null;
            stage = DETAIL;
            showItem();
            getLoaderManager().restartLoader(DETAIL, null, this);
        });
        pager = row();
        body.addView(pager);
        showResults();
    }

    private void submit() {
        String input = searchField.getText().toString().trim();
        if (input.isEmpty()) {
            searchField.setError("찾을 식품명을 입력해 주세요.");
            searchField.requestFocus();
            return;
        }
        query = input;
        hideKeyboard(searchField);
        requestPage(1);
    }

    private void requestPage(int number) {
        page = number;
        results = null;
        error = null;
        showResults();
        getLoaderManager().restartLoader(SEARCH, null, this);
    }

    private void showResults() {
        String message;
        if (query.isEmpty()) message = "음식명이나 제품명으로 찾아보세요.";
        else if (error != null) message = error;
        else if (results == null) message = "‘" + query + "’ 검색 중…";
        else if (results.hits.isEmpty()) message = "‘" + query + "’ 검색 결과가 없어요. 다른 이름으로 찾아보세요.";
        else message = "‘" + query + "’ 검색 결과 " + results.total + "건";
        status.setText(message);
        retry.setVisibility(error != null ? View.VISIBLE : View.GONE);
        list.setAdapter(results == null ? null : new ArrayAdapter<KFind.Hit>(getActivity(),
                android.R.layout.simple_list_item_1, results.hits) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                LinearLayout view = (LinearLayout) recycled;
                if (view == null) {
                    view = column();
                    view.setGravity(Gravity.CENTER_VERTICAL);
                    view.setPadding(dp(4), dp(9), dp(4), dp(9));
                    view.setMinimumHeight(dp(56));
                    view.addView(label("", 17, INK, true));
                    view.addView(label("", 14, MUTED, false));
                }
                KFind.Hit hit = getItem(position);
                TextView title = (TextView) view.getChildAt(0);
                TextView detail = (TextView) view.getChildAt(1);
                title.setText(hit.name);
                detail.setText(hit.description);
                detail.setVisibility(hit.description == null || hit.description.isEmpty() ? View.GONE : View.VISIBLE);
                return view;
            }
        });
        pager.removeAllViews();
        if (page == 1 && (results == null || !results.hasNext)) return;
        Button prev = button("이전", v -> requestPage(page - 1));
        prev.setEnabled(page > 1);
        pager.addView(prev);
        TextView current = label(page + "페이지", 14, MUTED, false);
        current.setGravity(Gravity.CENTER);
        pager.addView(current, weighted());
        Button next = button("다음", v -> requestPage(page + 1));
        next.setEnabled(results != null && results.hasNext);
        pager.addView(next);
    }

    private void showItem() {
        body.removeAllViews();
        searchField = null;
        amountField = null;
        ScrollView scroll = new ScrollView(getActivity());
        LinearLayout item = column();
        scroll.addView(item);
        body.addView(scroll, new LinearLayout.LayoutParams(FILL, 0, 1));
        add(item, label(name, 21, INK, true), 8);
        if (description != null && !description.isEmpty()) add(item, label(description, 15, MUTED, false), 2);
        if (stage == DETAIL) {
            add(item, label(error != null ? error : "기준량과 열량을 확인하는 중…", 16, MUTED, false), 16);
            if (error != null) item.addView(button("다시 시도", v -> {
                error = null;
                showItem();
                getLoaderManager().restartLoader(DETAIL, null, this);
            }));
        } else {
            LinearLayout basis = column();
            basis.setPadding(dp(12), dp(10), dp(12), 0);
            basis.setBackground(background(MINT, 0));
            add(item, basis, 12);
            basis.addView(label("자료 기준  ·  " + DbFood.number(referenceQuantity) + " " + unit +
                    "당 " + DbFood.number(referenceKcal) + " kcal", 16, INK, true));
            Button source = button("식약처 K-FIND 원문 보기", v -> openSource());
            source.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            basis.addView(source);
            add(item, label("실제 섭취량 (" + unit + ")", 16, INK, true), 14);
            amountField = field("실제 섭취량", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            amountField.setHint("먹은 양을 " + unit + " 단위로 입력");
            amountField.setText(amount);
            amountField.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            add(item, amountField, 4);
            preview = label("", 18, GREEN, true);
            add(item, preview, 8);
        }
        LinearLayout actions = row();
        actions.addView(button("검색 결과로", v -> backToResults()), weighted());
        if (stage == AMOUNT) {
            confirm = button("음식 추가", v -> confirmAmount());
            actions.addView(confirm, weighted());
            amountField.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void onTextChanged(CharSequence s, int start, int before, int count) { updateAmount(); }
                public void afterTextChanged(Editable value) {}
            });
            updateAmount();
        }
        body.addView(actions);
    }

    private void backToResults() {
        if (amountField != null) hideKeyboard(amountField);
        stage = SEARCH;
        error = null;
        selected = null;
        getLoaderManager().destroyLoader(DETAIL);
        showSearch();
        if (results == null) getLoaderManager().initLoader(SEARCH, null, this);
    }

    private static double positive(String value) {
        if (value == null) return Double.NaN;
        try {
            double n = Double.parseDouble(value.trim());
            return Double.isFinite(n) && n > 0 ? n : Double.NaN;
        } catch (NumberFormatException invalid) { return Double.NaN; }
    }

    private void updateAmount() {
        if (amountField == null) return;
        amount = amountField.getText().toString();
        DbFood item = new DbFood(name, description, sourceUrl, referenceQuantity, unit, referenceKcal, positive(amount));
        boolean valid = item.valid();
        confirm.setEnabled(valid);
        preview.setText(valid ? "약 " + Math.round(item.energy()) + " kcal"
                : amount.isEmpty() ? "섭취량을 입력하면 열량이 표시돼요." : "0보다 큰 섭취량을 확인해 주세요.");
    }

    private void confirmAmount() {
        if (!confirm.isEnabled()) return;
        confirm.setEnabled(false);
        ((MealForm) getParentFragment()).addDatabaseFood(name, description, sourceUrl, referenceQuantity,
                unit, referenceKcal, positive(amount), query);
        dismiss();
    }

    private void openSource() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(sourceUrl)));
        } catch (ActivityNotFoundException unavailable) {
            Toast.makeText(getActivity(), "원문을 열 수 없어요. " + sourceUrl, Toast.LENGTH_LONG).show();
        }
    }

    @Override public Loader<Fetch> onCreateLoader(int id, Bundle args) {
        return new Lookup(getActivity(), query, page, id == DETAIL ? sourceUrl : null, id == DETAIL ? selected : null);
    }

    @Override public void onLoadFinished(Loader<Fetch> loader, Fetch data) {
        Lookup lookup = (Lookup) loader;
        if (body == null || !query.equals(lookup.query) || page != lookup.page || stage != loader.getId()) return;
        if (stage == SEARCH) {
            results = data.page;
            error = data.error;
            showResults();
        } else if (sourceUrl.equals(lookup.url)) {
            error = data.error;
            if (data.reference != null) {
                referenceQuantity = data.reference.quantity;
                referenceKcal = data.reference.kcal;
                unit = data.reference.unit;
                String suggestion = getArguments().getString("suggestedAmount");
                boolean matches = query.equalsIgnoreCase(getArguments().getString("seed", ""))
                        && unit.equalsIgnoreCase(getArguments().getString("suggestedUnit", ""));
                amount = matches && Double.isFinite(positive(suggestion)) ? suggestion : "";
                stage = AMOUNT;
            }
            showItem();
        }
    }

    @Override public void onLoaderReset(Loader<Fetch> loader) {}

    static final class Fetch {
        final KFind.Page page;
        final KFind.Reference reference;
        final String error;
        Fetch(KFind.Page page, KFind.Reference reference, String error) {
            this.page = page; this.reference = reference; this.error = error;
        }
    }

    /** The framework retains an active lookup across rotation. Workers never hold a dialog or activity. */
    private static final class Lookup extends AsyncTaskLoader<Fetch> {
        final String query, url;
        final int page;
        final KFind.Hit hit;
        Fetch cache;

        Lookup(Context context, String query, int page, String url, KFind.Hit hit) {
            super(context.getApplicationContext());
            this.query = query;
            this.page = page;
            this.url = url;
            this.hit = hit;
        }

        @Override public Fetch loadInBackground() {
            try {
                if (url == null) return new Fetch(KFind.search(query, page), null, null);
                KFind.Hit match = hit;
                if (match == null) {
                    for (KFind.Hit candidate : KFind.search(query, page).hits) {
                        if (url.equals(candidate.sourceUrl)) { match = candidate; break; }
                    }
                }
                if (match != null && !isLoadInBackgroundCanceled()) return new Fetch(null, KFind.detail(match), null);
                return new Fetch(null, null, "검색 결과가 바뀌었어요. 식품을 다시 검색해 주세요.");
            } catch (IOException unavailable) {
                // KFind supplies Korean messages for unavailable data, malformed responses and network errors.
                String reason = unavailable.getMessage();
                if (reason == null || !reason.matches("[가-힣].{0,140}")) {
                    reason = "식약처 자료를 불러오지 못했어요. 인터넷 연결을 확인하고 다시 시도해 주세요.";
                }
                return new Fetch(null, null, reason);
            }
        }

        @Override protected void onStartLoading() { if (cache == null) forceLoad(); else deliverResult(cache); }
        @Override public void deliverResult(Fetch value) {
            if (isReset()) return;
            cache = value;
            if (isStarted()) super.deliverResult(value);
        }
        @Override protected void onReset() { super.onReset(); cancelLoad(); cache = null; }
    }

    private int dp(int n) { return Math.round(getResources().getDisplayMetrics().density * n); }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(getActivity());
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }
    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(getActivity());
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }
    private LinearLayout.LayoutParams weighted() { return new LinearLayout.LayoutParams(0, WRAP, 1); }
    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(FILL, WRAP);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }
    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(getActivity());
        view.setText(text); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private GradientDrawable background(int fill, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill); shape.setCornerRadius(dp(12));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        return shape;
    }
    private EditText field(String name, int inputType) {
        EditText view = new EditText(getActivity());
        view.setSingleLine(); view.setInputType(inputType);
        view.setHint(name); view.setContentDescription(name); view.setTextSize(16); view.setTextColor(INK);
        view.setMinHeight(dp(48)); view.setPadding(dp(12), dp(4), dp(12), dp(4));
        if (inputType == InputType.TYPE_CLASS_TEXT) {
            view.setFilters(new InputFilter[]{new InputFilter.LengthFilter(400)});
        }
        view.setBackground(background(Color.WHITE, BORDER));
        return view;
    }
    private Button button(String text, View.OnClickListener click) {
        Button view = new Button(getActivity(), null, android.R.attr.borderlessButtonStyle);
        view.setText(text); view.setTextSize(16); view.setAllCaps(false);
        view.setTextColor(new android.content.res.ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{MUTED, GREEN}));
        view.setMinHeight(dp(48)); view.setMinWidth(dp(56)); view.setPadding(dp(9), 0, dp(9), 0);
        view.setOnClickListener(click);
        return view;
    }
    private void hideKeyboard(View view) {
        InputMethodManager keyboard = getActivity().getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
        view.clearFocus();
    }
}
