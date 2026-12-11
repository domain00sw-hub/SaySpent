package com.gigabill.sayspent;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

// 위젯에서 날짜·월 합계를 누르면 뜨는 세부사항 창 (2026-12-12): 총액·항목·일정 + 하단 [🎙 말하기] [음성 머니북 열기]
public class WgDetail extends Activity {
    private float dp;
    private int px(float v) { return Math.round(v * dp); }

    private TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    private GradientDrawable round(int fill, float r, int stroke) {
        GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(px(r)); if (stroke != 0) g.setStroke(px(1.5f), stroke); return g;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        final String day = getIntent().getStringExtra("day"), month = getIntent().getStringExtra("month");
        JSONObject o; try { o = new JSONObject(CalWidget.sp(this).getString("data", "{}")); } catch (Exception e) { o = new JSONObject(); }
        final boolean en = o.has("en") ? o.optBoolean("en") : !Locale.getDefault().getLanguage().equals("ko");
        final boolean us = "US".equals(o.optString("c"));
        final int ORANGE = Color.parseColor("#F2683A");

        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Color.parseColor("#73000000"));
        root.setOnClickListener(v -> finish());
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(Color.WHITE, 24, 0)); card.setPadding(px(18), px(18), px(18), px(16)); card.setClickable(true);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        clp.setMargins(px(24), px(24), px(24), px(24)); root.addView(card, clp);

        // 머리: 날짜/월 + 공휴일 + ✕
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        String title, total; JSONArray rows; JSONArray plans = null;
        String[] EN_M = {"January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"};
        if (day != null) {
            Calendar k = Calendar.getInstance(); k.clear();
            int y = Integer.parseInt(day.substring(0, 4)), m = Integer.parseInt(day.substring(5, 7)), d = Integer.parseInt(day.substring(8, 10));
            k.set(y, m - 1, d);
            String[] wk = en ? new String[]{"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"} : new String[]{"일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일"};
            String w = wk[k.get(Calendar.DAY_OF_WEEK) - 1];
            title = en ? w + ", " + EN_M[m - 1] + " " + d : m + "월 " + d + "일 " + w;
            JSONObject dt = o.optJSONObject("dt"), dd = o.optJSONObject("d");
            total = dt != null && dt.has(day) ? dt.optString(day) : dd != null && dd.has(day) ? dd.optString(day) : (us ? "$0" : "0원");
            JSONObject dl = o.optJSONObject("dl"); rows = dl != null ? dl.optJSONArray(day) : null;
            JSONObject pl = o.optJSONObject("pl"); plans = pl != null ? pl.optJSONArray(day) : null;
        } else {
            int y = Integer.parseInt(month.substring(0, 4)), m = Integer.parseInt(month.substring(5, 7));
            title = en ? EN_M[m - 1] + " " + y + " total" : y + "년 " + m + "월 합계";
            JSONObject mt = o.optJSONObject("mt"), mm = o.optJSONObject("m");
            total = mt != null && mt.has(month) ? mt.optString(month) : mm != null && mm.has(month) ? mm.optString(month) : (us ? "$0" : "0원");
            JSONObject ml = o.optJSONObject("ml"); rows = ml != null ? ml.optJSONArray(month) : null;
        }
        TextView tt = tv(title, 14, Color.parseColor("#666666"), false); head.addView(tt);
        JSONObject H = o.optJSONObject("h");
        if (day != null && H != null && H.has(day)) {
            TextView hb = tv(H.optString(day), 12, Color.parseColor("#E5484D"), false); hb.setBackground(round(Color.parseColor("#FDECEC"), 8, 0)); hb.setPadding(px(8), px(2), px(8), px(2));
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); hp.leftMargin = px(8); head.addView(hb, hp);
        }
        TextView sp = new TextView(this); head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView x = tv("✕", 20, Color.parseColor("#AAAAAA"), false); x.setPadding(px(8), 0, 0, 0); x.setOnClickListener(v -> finish()); head.addView(x);
        card.addView(head);
        TextView tot = tv(total, 26, ORANGE, true); tot.setPadding(0, px(2), 0, px(10)); card.addView(tot);

        // 항목 목록 (길면 스크롤)
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        int n = rows == null ? 0 : rows.length();
        for (int i = 0; i < n; i++) {
            JSONArray r = rows.optJSONArray(i); if (r == null) continue;
            View line = new View(this); line.setBackgroundColor(Color.parseColor("#EEEEEE")); list.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1)));
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, px(9), 0, px(9));
            TextView c = tv(r.optString(0), 11.5f, Color.parseColor("#C2410C"), true); c.setBackground(round(Color.parseColor("#FFF0EA"), 8, 0)); c.setPadding(px(8), px(3), px(8), px(3)); row.addView(c);
            String name = day != null ? r.optString(1) : "", amt = day != null ? r.optString(2) : r.optString(1);
            TextView nm = tv(name, 14.5f, Color.parseColor("#222222"), false); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); nm.setPadding(px(10), 0, px(8), 0);
            row.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv(amt, 14.5f, Color.parseColor("#15171C"), true));
            list.addView(row);
        }
        if (n == 0) { TextView em = tv(en ? "Nothing recorded" : "기록이 없어요", 14, Color.parseColor("#999999"), false); em.setPadding(0, px(6), 0, px(6)); list.addView(em); }
        if (plans != null && plans.length() > 0) {
            TextView ph = tv(en ? "Plans" : "일정", 12, Color.parseColor("#999999"), false); ph.setPadding(0, px(12), 0, px(4)); list.addView(ph);
            for (int i = 0; i < plans.length(); i++) {
                JSONArray p = plans.optJSONArray(i); if (p == null) continue;
                LinearLayout pr = new LinearLayout(this); pr.setPadding(0, px(4), 0, px(4));
                TextView tm = tv(p.optString(0).isEmpty() ? (en ? "All day" : "종일") : p.optString(0), 14, Color.parseColor("#4285F4"), true);
                pr.addView(tm, new LinearLayout.LayoutParams(px(54), ViewGroup.LayoutParams.WRAP_CONTENT));
                pr.addView(tv(p.optString(1), 14, Color.parseColor("#222222"), false)); list.addView(pr);
            }
        }
        ScrollView sv = new ScrollView(this); sv.addView(list);
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.5);
        list.measure(View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels - px(84), View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED);
        card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(maxH, list.getMeasuredHeight())));

        // 하단 버튼
        LinearLayout bt = new LinearLayout(this); bt.setPadding(0, px(16), 0, 0);
        final String target = day != null ? day : month + "-01";
        if (day != null) {
            TextView mic = tv(en ? "🎙 Talk" : "🎙 말하기", 15, ORANGE, true); mic.setGravity(Gravity.CENTER); mic.setBackground(round(Color.WHITE, 14, ORANGE));
            mic.setOnClickListener(v -> go(target, true));
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(px(110), px(48)); mp.rightMargin = px(8); bt.addView(mic, mp);
        }
        TextView op = tv(en ? "Open Voice Moneybook" : "음성 머니북 열기", 15, Color.WHITE, true); op.setGravity(Gravity.CENTER); op.setBackground(round(ORANGE, 14, 0));
        op.setOnClickListener(v -> go(target, false));
        bt.addView(op, new LinearLayout.LayoutParams(0, px(48), 1f));
        card.addView(bt);
        setContentView(root);
    }

    private void go(String day, boolean mic) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("moneybook://open/" + day + (mic ? "?mic=1" : "")), this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        } catch (Exception ignored) {}
        finish();
    }
}
