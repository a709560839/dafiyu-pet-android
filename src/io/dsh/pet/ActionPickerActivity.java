package io.dsh.pet;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 106 个动画的动作点播：搜索 + 分类 + 两列大按钮，适合手指点。 */
public final class ActionPickerActivity extends Activity {
    private PetConfig cfg;
    private String category = "全部";
    private String query = "";
    private LinearLayout grid;
    private LinearLayout chipRow;
    private TextView count;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        AppCtx.init(this);
        cfg = PetConfig.get(this);
        Ui.styleWindow(this);
        setContentView(build());
        PetManager.get(this).setUiMode("actions");
        PetManager.get(this).pauseAll(true);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        try { PetManager.get(this).clearUiMode("actions"); } catch (Throwable ignored) {}
        try { PetManager.get(this).resumeAll(); } catch (Throwable ignored) {}
    }

    private View build() {
        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = Ui.hbox(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 12) + Ui.statusBarH(this), Ui.dp(this, 12), Ui.dp(this, 4));
        TextView back = Ui.text(this, "‹", 28, Ui.TEXT, false);
        back.setGravity(Gravity.CENTER);
        back.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 10), Ui.dp(this, 4));
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        TextView title = Ui.text(this, "动作点播", 20, Ui.TEXT, true);
        title.setTypeface(Ui.font(this));
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        count = Ui.text(this, "", 12, Ui.SUB, false);
        bar.addView(count);
        root.addView(bar);

        LinearLayout searchBox = Ui.hbox(this);
        searchBox.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 6));
        EditText search = Ui.input(this, "搜索动作，比如：魔方 / 火锅 / 余额", "", InputType.TYPE_CLASS_TEXT);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                query = e.toString().trim();
                rebuild();
            }
        });
        searchBox.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView random = Ui.smallButton(this, "🎲 随机", v -> {
            List<String> list = filtered();
            if (list.isEmpty()) return;
            String name = list.get((int) (Math.random() * list.size()));
            play(name);
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = Ui.dp(this, 8);
        searchBox.addView(random, rlp);
        root.addView(searchBox);

        android.widget.HorizontalScrollView chips = new android.widget.HorizontalScrollView(this);
        chips.setHorizontalScrollBarEnabled(false);
        chipRow = Ui.hbox(this);
        chipRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 6));
        chips.addView(chipRow);
        root.addView(chips);
        rebuildChips();

        ScrollView scroll = new ScrollView(this);
        grid = Ui.vbox(this);
        int pad = Ui.dp(this, 12);
        grid.setPadding(pad, pad, pad, Ui.dp(this, 24));
        scroll.addView(grid, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rebuild();
        return root;
    }

    private List<String> categories() {
        List<String> out = new ArrayList<>();
        out.add("全部");
        for (String c : cfg.categoryNames()) if (!out.contains(c)) out.add(c);
        for (String c : new String[]{"余额", "碎碎念", "工作状态", "点击回应", "待机", "转向", "拖拽", "其他"}) {
            if (!out.contains(c)) out.add(c);
        }
        return out;
    }

    private void rebuildChips() {
        chipRow.removeAllViews();
        for (String c : categories()) {
            chipRow.addView(Ui.chip(this, c, c.equals(category), v -> {
                category = c;
                rebuildChips();
                rebuild();
            }));
        }
    }

    private List<String> filtered() {
        List<String> out = new ArrayList<>();
        for (String name : cfg.allNames) {
            if (!"全部".equals(category) && !category.equals(cfg.categoryOf(name))) continue;
            if (!query.isEmpty()) {
                String q = query.toLowerCase();
                if (!name.toLowerCase().contains(q)
                        && !cfg.categoryOf(name).toLowerCase().contains(q)) continue;
            }
            out.add(name);
        }
        return out;
    }

    private void rebuild() {
        if (grid == null) return;
        grid.removeAllViews();
        List<String> list = filtered();
        count.setText(list.size() + " 个");
        if (list.isEmpty()) {
            TextView empty = Ui.text(this, "没有找到这个动作\n换个关键词试试～", 14, Ui.SUB, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 50), 0, 0);
            grid.addView(empty);
            return;
        }
        for (int i = 0; i < list.size(); i += 2) {
            LinearLayout row = Ui.hbox(this);
            row.addView(card(list.get(i)), new LinearLayout.LayoutParams(0, Ui.dp(this, 74), 1f));
            if (i + 1 < list.size()) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 74), 1f);
                lp.leftMargin = Ui.dp(this, 8);
                row.addView(card(list.get(i + 1)), lp);
            } else {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(this, 8);
            grid.addView(row, rlp);
        }
    }

    private View card(String name) {
        LinearLayout box = Ui.vbox(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(this, 13), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        box.setBackground(Ui.ripple(0xFF151E2E, 16));
        box.setClickable(true);
        box.setFocusable(true);
        LinearLayout top = Ui.hbox(this);
        TextView cat = Ui.text(this, cfg.categoryOf(name), 9.5f, Ui.ACCENT, true);
        cat.setLetterSpacing(0.04f);
        top.addView(cat);
        TextView play = Ui.text(this, "▶", 10, Ui.DIM, false);
        play.setGravity(Gravity.END);
        top.addView(play, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(top);
        TextView t = Ui.text(this, name, 13.5f, Ui.TEXT, true);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(this, 2), 0, 0);
        box.addView(t);
        box.setOnClickListener(v -> play(name));
        return box;
    }

    private void play(String name) {
        PetManager.get(this).playAction(name);
        Ui.toast(this, "已点播：" + name);
    }
}
