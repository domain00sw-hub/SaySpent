package com.gigabill.sayspent;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

// 위젯 모양 고르기: 홈 화면에 처음 놓을 때, 또는 위젯을 길게 눌러 '설정'을 고를 때 뜸
public class WgPick extends Activity {
    private float dp;
    private int px(float v) { return Math.round(v * dp); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        final int wid = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid));   // 그냥 닫아도 위젯은 놓임 (기본 모양)
        if (wid == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        String lg = java.util.Locale.getDefault().getLanguage();
        try { String l = new org.json.JSONObject(CalWidget.sp(this).getString("data", "{}")).optString("l", ""); if (!l.isEmpty()) lg = l; } catch (Exception ignored) {}
        final boolean ja = lg.equals("ja"), en = !lg.equals("ko") && !ja;
        String cur = CalWidget.sp(this).getString("st_" + wid, null);

        FrameLayout dim = new FrameLayout(this); dim.setBackgroundColor(0x88000000);
        dim.setOnClickListener(v -> finish());
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(px(18), px(18), px(18), px(14));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.WHITE); bg.setCornerRadius(px(22)); card.setBackground(bg);
        card.setClickable(true);
        TextView t = new TextView(this); t.setText(en ? "Choose a widget style" : ja ? "ウィジェットの形を選ぶ" : "위젯 모양 고르기"); t.setTextSize(17); t.setTextColor(Color.parseColor("#15171C"));
        card.addView(t);
        TextView s = new TextView(this); s.setText(en ? "You can change it anytime: long-press the widget → Settings" : ja ? "ウィジェットを長押し → 設定 でいつでも変えられます" : "나중에 위젯을 길게 눌러 '설정'에서 바꿀 수 있어요"); s.setTextSize(12.5f); s.setTextColor(Color.parseColor("#8A9099")); s.setPadding(0, px(4), 0, px(12));
        card.addView(s);
        String[][] opts = {{"s", en ? "Small · 5×2" : ja ? "小 · 5×2" : "작게 · 5×2", en ? "Today + dot calendar" : ja ? "今日 + 点カレンダー" : "오늘 + 점 달력"}, {"f", en ? "Large · 5×6" : ja ? "大 · 5×6" : "크게 · 5×6", en ? "Today + full calendar" : ja ? "今日 + 大きいカレンダー" : "오늘 + 큰 달력"}};
        for (final String[] op : opts) {
            LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(px(10), px(10), px(10), px(10));
            GradientDrawable bb = new GradientDrawable(); bb.setColor(Color.parseColor("#F6F7F9")); bb.setCornerRadius(px(16));
            if (op[0].equals(cur)) bb.setStroke(px(2), Color.parseColor("#F2683A"));
            box.setBackground(bb);
            ImageView im = new ImageView(this); im.setImageResource(op[0].equals("s") ? R.drawable.wg_pv_s : R.drawable.wg_pv_f); im.setAdjustViewBounds(true);
            box.addView(im, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, op[0].equals("s") ? px(120) : px(200)));
            LinearLayout lr = new LinearLayout(this); lr.setGravity(Gravity.CENTER_VERTICAL); lr.setPadding(px(2), px(8), px(2), 0);
            TextView a = new TextView(this); a.setText(op[1]); a.setTextSize(15); a.setTextColor(Color.parseColor("#15171C")); lr.addView(a);
            TextView d = new TextView(this); d.setText("  " + op[2]); d.setTextSize(12.5f); d.setTextColor(Color.parseColor("#8A9099")); lr.addView(d);
            box.addView(lr);
            box.setOnClickListener(v -> {
                CalWidget.setStyle(this, wid, op[0]);
                setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid));
                finish();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.bottomMargin = px(10);
            card.addView(box, lp);
        }
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cp.leftMargin = cp.rightMargin = px(20);
        dim.addView(card, cp);
        setContentView(dim);
    }
}
