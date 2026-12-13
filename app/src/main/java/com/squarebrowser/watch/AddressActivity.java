package com.squarebrowser.watch;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Dedicated address input screen; keeps the text field above the keyboard. */
public class AddressActivity extends Activity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_RESULT = "result";

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Store store;
    private EditText input;
    private final List<Item> items = new ArrayList<>();
    private ItemAdapter adapter;

    private static final class Item {
        final String title;
        final String url;

        Item(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        buildUi();

        String initial = getIntent().getStringExtra(EXTRA_URL);
        input.setText(initial == null ? "" : initial);
        input.selectAll();
        input.requestFocus();
        refresh();
        input.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 200);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 4), Ui.dp(this, 4),
                Ui.dp(this, 4), Ui.dp(this, 4));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        input = new EditText(this);
        input.setTextSize(14);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.DIM);
        input.setHint("搜索或输入网址");
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setBackground(Ui.bg(Ui.SURFACE2, this, 9));
        input.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        row.addView(input, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1));

        ImageButton paste = Ui.icon(this, R.drawable.ic_paste, 26, Ui.DIM,
                "粘贴", v -> {
                    String text = clipboardText();
                    if (text == null || text.isEmpty()) {
                        return;
                    }
                    input.setText(text);
                    input.setSelection(input.length());
                });
        row.addView(paste);

        ImageButton open = Ui.icon(this, R.drawable.ic_forward, 26, Ui.ACCENT,
                "打开", v -> submit());
        row.addView(open);

        ImageButton close = Ui.icon(this, R.drawable.ic_close, 26, Ui.DIM,
                "取消", v -> finish());
        row.addView(close);

        root.addView(row, new LinearLayout.LayoutParams(MP, Ui.dp(this, 46)));
        root.addView(Ui.divider(this));

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setBackgroundColor(Ui.BG);
        adapter = new ItemAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) ->
                returnUrl(items.get(position).url));
        root.addView(list, new LinearLayout.LayoutParams(MP, 0, 1));

        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO) {
                submit();
                return true;
            }
            return false;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                refresh();
            }
        });

        setContentView(root);
    }

    private void submit() {
        String value = input.getText().toString().trim();
        if (value.isEmpty()) {
            finish();
            return;
        }
        returnUrl(value);
    }

    private void returnUrl(String url) {
        Intent data = new Intent();
        data.putExtra(EXTRA_RESULT, url);
        setResult(RESULT_OK, data);
        finish();
    }

    private void refresh() {
        if (adapter == null) return;
        items.clear();
        String needle = input.getText().toString().trim().toLowerCase(Locale.ROOT);
        Set<String> seen = new HashSet<>();

        for (Store.Bookmark bookmark : store.bookmarks()) {
            if (bookmark.url == null || seen.contains(bookmark.url)) continue;
            String haystack = (bookmark.title + " " + bookmark.url)
                    .toLowerCase(Locale.ROOT);
            if (needle.isEmpty() || haystack.contains(needle)) {
                seen.add(bookmark.url);
                items.add(new Item(bookmark.title, bookmark.url));
            }
        }
        for (Store.HistoryItem history : store.history()) {
            if (items.size() >= 10) break;
            if (history.url == null || seen.contains(history.url)) continue;
            String haystack = (history.title + " " + history.url)
                    .toLowerCase(Locale.ROOT);
            if (needle.isEmpty() || haystack.contains(needle)) {
                seen.add(history.url);
                items.add(new Item(history.title, history.url));
            }
        }
        while (items.size() > 10) {
            items.remove(items.size() - 1);
        }
        adapter.notifyDataSetChanged();
    }

    private String clipboardText() {
        ClipboardManager manager =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager == null || !manager.hasPrimaryClip()) return "";
        ClipData clip = manager.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return "";
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        return text == null ? "" : text.toString().trim();
    }

    private final class ItemAdapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Item getItem(int position) { return items.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row = new LinearLayout(AddressActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(AddressActivity.this, 10), Ui.dp(AddressActivity.this, 8),
                    Ui.dp(AddressActivity.this, 10), Ui.dp(AddressActivity.this, 8));
            row.setBackground(Ui.rippleBg(AddressActivity.this,
                    Ui.SURFACE, 9, Ui.RIPPLE));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MP, WC);
            lp.setMargins(Ui.dp(AddressActivity.this, 4), Ui.dp(AddressActivity.this, 3),
                    Ui.dp(AddressActivity.this, 4), 0);
            row.setLayoutParams(lp);

            Item item = items.get(position);
            TextView title = Ui.text(AddressActivity.this,
                    item.title == null || item.title.isEmpty() ? "无标题" : item.title,
                    13, Ui.TEXT);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(title);
            TextView subtitle = Ui.text(AddressActivity.this,
                    item.url == null ? "" : item.url, 9, Ui.DIM);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            subtitle.setPadding(0, Ui.dp(AddressActivity.this, 2), 0, 0);
            row.addView(subtitle);
            return row;
        }
    }
}
