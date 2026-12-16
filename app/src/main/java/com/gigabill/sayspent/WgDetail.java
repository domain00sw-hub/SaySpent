package com.gigabill.sayspent;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.app.TimePickerDialog;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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

    static boolean JA = false;   // 日本語 (2026-12-14)
    private String eTm = "", eId = null; private int eAl = 0; private boolean eOpen = false; private String eTx = "";
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        if (getIntent().getBooleanExtra("add", false)) { eOpen = true; eId = null; }   // 위젯 '＋ 일정 추가'로 열면 넣는 칸부터
        render();
    }

    private void render() {
        final String day = getIntent().getStringExtra("day"), month = getIntent().getStringExtra("month");
        JSONObject o; try { o = new JSONObject(CalWidget.sp(this).getString("data", "{}")); } catch (Exception e) { o = new JSONObject(); }
        final boolean en = o.has("en") ? o.optBoolean("en") : !Locale.getDefault().getLanguage().equals("ko") && !Locale.getDefault().getLanguage().equals("ja");
        final boolean us = "US".equals(o.optString("c")), jp = "JP".equals(o.optString("c"));
        JA = o.has("l") ? "ja".equals(o.optString("l")) : Locale.getDefault().getLanguage().equals("ja");
        final int ORANGE = Color.parseColor("#F2683A");

        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Color.parseColor("#73000000"));
        root.setOnClickListener(v -> finish());
        ScrollView outer = new ScrollView(this);
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(Color.WHITE, 24, 0)); card.setPadding(px(18), px(18), px(18), px(16)); card.setClickable(true);
        FrameLayout wrap = new FrameLayout(this);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(px(24), px(24), px(24), px(24)); wrap.addView(card, clp);
        outer.addView(wrap);
        root.addView(outer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // 머리: 날짜/월 + 공휴일 + ✕
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        String title, total; JSONArray rows; JSONArray plans = null;
        String[] EN_M = {"January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"};
        if (day != null) {
            Calendar k = Calendar.getInstance(); k.clear();
            int y = Integer.parseInt(day.substring(0, 4)), m = Integer.parseInt(day.substring(5, 7)), d = Integer.parseInt(day.substring(8, 10));
            k.set(y, m - 1, d);
            String[] wk = en ? new String[]{"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"} : JA ? new String[]{"日曜日", "月曜日", "火曜日", "水曜日", "木曜日", "金曜日", "土曜日"} : new String[]{"일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일"};
            String w = wk[k.get(Calendar.DAY_OF_WEEK) - 1];
            title = en ? w + ", " + EN_M[m - 1] + " " + d : JA ? m + "月" + d + "日 " + w : m + "월 " + d + "일 " + w;
            JSONObject dt = o.optJSONObject("dt"), dd = o.optJSONObject("d");
            total = dt != null && dt.has(day) ? dt.optString(day) : dd != null && dd.has(day) ? dd.optString(day) : CalWidget.zero(this, us, jp);
            JSONObject dl = o.optJSONObject("dl"); rows = dl != null ? dl.optJSONArray(day) : null;
            JSONObject pl = o.optJSONObject("pl"); plans = pl != null ? pl.optJSONArray(day) : null;
        } else {
            int y = Integer.parseInt(month.substring(0, 4)), m = Integer.parseInt(month.substring(5, 7));
            title = en ? EN_M[m - 1] + " " + y + " total" : JA ? y + "年" + m + "月の合計" : y + "년 " + m + "월 합계";
            JSONObject mt = o.optJSONObject("mt"), mm = o.optJSONObject("m");
            total = mt != null && mt.has(month) ? mt.optString(month) : mm != null && mm.has(month) ? mm.optString(month) : CalWidget.zero(this, us, jp);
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
        if (n == 0) { TextView em = tv(en ? "Nothing recorded" : JA ? "記録がありません" : "기록이 없어요", 14, Color.parseColor("#999999"), false); em.setPadding(0, px(6), 0, px(6)); list.addView(em); }
        if (day != null) {
            final JSONArray P = plans == null ? new JSONArray() : plans;
            TextView ph = tv(en ? "Plans" : JA ? "予定" : "일정", 12, Color.parseColor("#999999"), false); ph.setPadding(0, px(12), 0, px(4)); list.addView(ph);
            JSONObject CHo = o.optJSONObject("ch"); JSONArray chs = CHo != null ? CHo.optJSONArray(day) : null;
            if (chs != null) for (int i = 0; i < chs.length(); i++) { JSONArray c = chs.optJSONArray(i); if (c == null || !"a".equals(c.optString(0))) continue;
                LinearLayout ar = new LinearLayout(this); ar.setGravity(Gravity.CENTER_VERTICAL); ar.setPadding(0, px(4), 0, px(4));
                ar.addView(tv(en ? "Every yr" : JA ? "毎年" : "매년", 13, Color.parseColor("#C2287A"), true), new LinearLayout.LayoutParams(px(58), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView at = tv(c.optString(1), 14, Color.parseColor("#C2287A"), true); at.setBackground(round(Color.parseColor("#FFE6F2"), 8, 0)); at.setPadding(px(8), px(3), px(8), px(3)); ar.addView(at);
                list.addView(ar); }
            for (int i = 0; i < P.length(); i++) {
                final JSONArray p = P.optJSONArray(i); if (p == null) continue;
                final String pid = p.optString(2, "");
                if (eOpen && pid.equals(eId)) { list.addView(editor(day, en, o)); continue; }
                LinearLayout pr = new LinearLayout(this); pr.setGravity(Gravity.CENTER_VERTICAL); pr.setPadding(0, px(4), 0, px(4));
                TextView tm = tv(p.optString(0).isEmpty() ? (en ? "All day" : JA ? "終日" : "종일") : p.optString(0), 14, Color.parseColor("#4285F4"), true);
                pr.addView(tm, new LinearLayout.LayoutParams(px(58), ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout tc = new LinearLayout(this); tc.setOrientation(LinearLayout.VERTICAL);
                TextView tt2 = tv(p.optString(1), 14, Color.parseColor(p.optBoolean(4) ? "#AAAAAA" : "#222222"), false); tc.addView(tt2);
                int al = p.optInt(3, 0);
                if (al > 0 && !p.optBoolean(4)) tc.addView(tv("🔔 " + alLb(al, p.optString(0), en), 11.5f, ORANGE, false));
                pr.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (!pid.isEmpty()) {
                    TextView ed = circ("✎"); ed.setOnClickListener(v -> { eOpen = true; eId = pid; eTm = p.optString(0); eTx = p.optString(1); eAl = p.optInt(3, 0); render(); });
                    TextView dl = circ("✕"); dl.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setMessage((en ? "Delete \"" : JA ? "「" : "\"") + p.optString(1) + (en ? "\"?" : JA ? "」を削除しますか？" : "\" 일정을 지울까요?"))
                        .setPositiveButton(en ? "Delete" : JA ? "削除" : "지우기", (d2, w2) -> { PlanCal.del(this, p.optLong(5, 0)); op(day, "del", pid, "", "", 0, 0); eOpen = false; render(); })
                        .setNegativeButton(en ? "Cancel" : JA ? "キャンセル" : "취소", null).show());
                    pr.addView(ed); pr.addView(dl);
                }
                list.addView(pr);
            }
            if (eOpen && eId == null) list.addView(editor(day, en, o));
            if (!eOpen) {
                TextView add = tv(en ? "＋ Add plan" : JA ? "＋ 予定を追加" : "＋ 일정 추가", 14, ORANGE, true); add.setPadding(0, px(10), 0, px(4));
                add.setOnClickListener(v -> { eOpen = true; eId = null; eTm = ""; eTx = ""; eAl = 0; render(); });
                list.addView(add);
            }
        }
        card.addView(list);

        // 하단 버튼
        LinearLayout bt = new LinearLayout(this); bt.setPadding(0, px(16), 0, 0);
        final String target = day != null ? day : month + "-01";
        if (day != null) {
            TextView mic = tv(en ? "🎙 Talk" : JA ? "🎙 話す" : "🎙 말하기", 15, ORANGE, true); mic.setGravity(Gravity.CENTER); mic.setBackground(round(Color.WHITE, 14, ORANGE));
            mic.setOnClickListener(v -> go(target, true));
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(px(110), px(48)); mp.rightMargin = px(8); bt.addView(mic, mp);
        }
        TextView op = tv(en ? "Open Voice Moneybook" : JA ? "音声家計簿を開く" : "음성 머니북 열기", 15, Color.WHITE, true); op.setGravity(Gravity.CENTER); op.setBackground(round(ORANGE, 14, 0));
        op.setOnClickListener(v -> go(target, false));
        bt.addView(op, new LinearLayout.LayoutParams(0, px(48), 1f));
        card.addView(bt);
        setContentView(root);
    }

    private TextView circ(String s) {
        TextView t = tv(s, 14, Color.parseColor("#666666"), false); t.setGravity(Gravity.CENTER); t.setBackground(round(Color.parseColor("#F2F3F5"), 15, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(30), px(30)); lp.leftMargin = px(6); t.setLayoutParams(lp); return t;
    }
    private static String alLb(int m, String tm, boolean en) {
        if (tm == null || tm.isEmpty()) return en ? "9 PM day before" : JA ? "前日の夜9時" : "전날 밤 9시";
        if (m >= 1440) return en ? "1 day before" : JA ? "1日前" : "하루 전";
        if (m >= 60) return en ? (m / 60) + " hr before" : JA ? (m / 60) + "時間前" : (m / 60) + "시간 전";
        return en ? m + " min before" : JA ? m + "分前" : m + "분 전";
    }
    private static final int[] ALS = {0, 30, 60, 180, 1440};

    // 일정 입력 칸 (추가·고치기)
    private View editor(final String day, final boolean en, final JSONObject o) {
        final int ORANGE = Color.parseColor("#F2683A");
        LinearLayout ed = new LinearLayout(this); ed.setOrientation(LinearLayout.VERTICAL);
        ed.setBackground(round(Color.parseColor("#FAFAFB"), 14, ORANGE)); ed.setPadding(px(10), px(10), px(10), px(10));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); elp.topMargin = px(8); ed.setLayoutParams(elp);
        LinearLayout row = new LinearLayout(this);
        final TextView tm = tv("🕒 " + (eTm.isEmpty() ? (en ? "All day" : JA ? "終日" : "종일") : eTm), 14, Color.parseColor("#222222"), false);
        tm.setGravity(Gravity.CENTER_VERTICAL); tm.setPadding(px(12), 0, px(12), 0); tm.setBackground(round(Color.WHITE, 10, Color.parseColor("#DDDDDD")));
        final EditText tx = new EditText(this); tx.setText(eTx); tx.setHint(en ? "Plan (e.g. team dinner)" : JA ? "予定（例：会社の飲み会）" : "약속·일정 (예: 회사 회식)"); tx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tx.setSingleLine(true); tx.setInputType(InputType.TYPE_CLASS_TEXT); tx.setBackground(round(Color.WHITE, 10, Color.parseColor("#DDDDDD"))); tx.setPadding(px(12), 0, px(12), 0);
        tm.setOnClickListener(v -> {
            eTx = tx.getText().toString();
            int h = 19, mi = 0; if (eTm.matches("\\d{1,2}:\\d{2}")) { h = Integer.parseInt(eTm.split(":")[0]); mi = Integer.parseInt(eTm.split(":")[1]); }
            TimePickerDialog d = new TimePickerDialog(this, (tp, hh, mm) -> { eTm = String.format(java.util.Locale.US, "%02d:%02d", hh, mm); eTx = tx.getText().toString(); render(); }, h, mi, false);
            d.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, en ? "All day" : JA ? "終日" : "종일", (dd, w) -> { eTm = ""; eTx = tx.getText().toString(); render(); });
            d.show();
        });
        row.addView(tm, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(42)));
        LinearLayout.LayoutParams txp = new LinearLayout.LayoutParams(0, px(42), 1f); txp.leftMargin = px(8); row.addView(tx, txp);
        ed.addView(row);
        LinearLayout al = new LinearLayout(this); al.setGravity(Gravity.CENTER_VERTICAL); al.setPadding(0, px(8), 0, 0);
        al.addView(tv("🔔", 12, Color.parseColor("#888888"), false));
        for (final int m : ALS) {
            boolean on = m == eAl;
            TextView ch = tv(m == 0 ? (en ? "None" : JA ? "なし" : "없음") : m == 1440 ? (en ? "1 day" : JA ? "1日前" : "하루 전") : m >= 60 ? (en ? (m / 60) + " hr" : JA ? (m / 60) + "時間" : (m / 60) + "시간") : (en ? m + " min" : JA ? m + "分" : m + "분"), 12, on ? Color.WHITE : Color.parseColor("#222222"), on);
            ch.setGravity(Gravity.CENTER); ch.setSingleLine(true); ch.setPadding(px(7), 0, px(7), 0); ch.setBackground(round(on ? ORANGE : Color.WHITE, 14, on ? ORANGE : Color.parseColor("#DDDDDD")));
            ch.setOnClickListener(v -> { eAl = m; eTx = tx.getText().toString(); render(); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(28)); cp.leftMargin = px(4); al.addView(ch, cp);
        }
        if (!PlanCal.ok(this)) { al.removeAllViews(); al.addView(tv(en ? "Connect a calendar in the app to get alerts" : JA ? "アプリでカレンダーを連携すると通知も受け取れます" : "앱에서 캘린더를 연결하면 알림도 받을 수 있어요", 11.5f, Color.parseColor("#999999"), false)); }
        ed.addView(al);
        LinearLayout bt = new LinearLayout(this); bt.setGravity(Gravity.END); bt.setPadding(0, px(10), 0, 0);
        TextView cancel = tv(en ? "Cancel" : JA ? "キャンセル" : "취소", 14, Color.parseColor("#666666"), true); cancel.setGravity(Gravity.CENTER); cancel.setPadding(px(16), 0, px(16), 0);
        cancel.setOnClickListener(v -> { eOpen = false; render(); });
        TextView save = tv(eId == null ? (en ? "Add" : JA ? "追加" : "추가") : (en ? "Save" : JA ? "保存" : "저장"), 14, Color.WHITE, true); save.setGravity(Gravity.CENTER); save.setPadding(px(18), 0, px(18), 0); save.setBackground(round(ORANGE, 10, 0));
        save.setOnClickListener(v -> {
            String t = tx.getText().toString().trim(); if (t.isEmpty()) { tx.requestFocus(); return; }
            boolean isNew = eId == null; String pid = isNew ? Long.toString(System.currentTimeMillis(), 36) : eId;
            long oldEv = 0;
            if (!isNew) { JSONArray pl = plansOf(o, day); for (int i = 0; i < pl.length(); i++) { JSONArray p = pl.optJSONArray(i); if (p != null && pid.equals(p.optString(2))) oldEv = p.optLong(5, 0); } }
            PlanCal.del(this, oldEv);
            long ev = PlanCal.add(this, o.optString("cal", "local"), pid, day, eTm, t, eAl > 0 ? (eTm.isEmpty() ? 180 : eAl) : -1);
            op(day, isNew ? "add" : "upd", pid, eTm, t, ev > 0 ? eAl : 0, ev);
            eOpen = false; render();
        });
        bt.addView(cancel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(36)));
        bt.addView(save, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(36)));
        ed.addView(bt);
        return ed;
    }
    private static JSONArray plansOf(JSONObject o, String day) { JSONObject pl = o.optJSONObject("pl"); JSONArray a = pl != null ? pl.optJSONArray(day) : null; return a == null ? new JSONArray() : a; }

    // 바뀐 일정을 위젯 자료에 바로 넣고, 앱이 다음에 열릴 때 반영하도록 쌓아 둠
    private void op(String day, String kind, String pid, String tm, String t, int al, long ev) {
        try {
            android.content.SharedPreferences sp = CalWidget.sp(this);
            JSONObject o = new JSONObject(sp.getString("data", "{}"));
            JSONObject pl = o.optJSONObject("pl"); if (pl == null) { pl = new JSONObject(); o.put("pl", pl); }
            JSONArray a = pl.optJSONArray(day); if (a == null) a = new JSONArray();
            JSONArray n = new JSONArray();
            for (int i = 0; i < a.length(); i++) { JSONArray p = a.optJSONArray(i); if (p != null && !pid.equals(p.optString(2))) n.put(p); }
            if (!"del".equals(kind)) n.put(new JSONArray().put(tm).put(t).put(pid).put(al).put(false).put(ev));
            // 시간순 정렬
            java.util.List<JSONArray> L = new java.util.ArrayList<>(); for (int i = 0; i < n.length(); i++) L.add(n.optJSONArray(i));
            java.util.Collections.sort(L, (x, y) -> x.optString(0).compareTo(y.optString(0)));
            JSONArray s2 = new JSONArray(); for (JSONArray x : L) s2.put(x);
            if (s2.length() > 0) pl.put(day, s2); else pl.remove(day);
            JSONObject P = o.optJSONObject("p"); if (P == null) { P = new JSONObject(); o.put("p", P); }
            boolean any = false; for (int i = 0; i < s2.length(); i++) if (!s2.optJSONArray(i).optBoolean(4)) any = true;
            if (any) P.put(day, 1); else P.remove(day);
            // 큰 위젯 달력 칸의 약속 칩(ch)도 같이 고침 — 안 고치면 지운 약속이 앱을 열 때까지 남아 있었음
            JSONObject CH = o.optJSONObject("ch"); if (CH == null) { CH = new JSONObject(); o.put("ch", CH); }
            JSONArray oc = CH.optJSONArray(day), nc = new JSONArray();
            for (JSONArray x : L) if (!x.optBoolean(4)) nc.put(new JSONArray().put("p").put(x.optString(1)));
            if (oc != null) for (int i = 0; i < oc.length(); i++) { JSONArray x = oc.optJSONArray(i); if (x != null && !"p".equals(x.optString(0))) nc.put(x); }
            if (nc.length() > 0) CH.put(day, nc); else CH.remove(day);
            JSONArray ops = new JSONArray(sp.getString("ops", "[]"));
            ops.put(new JSONObject().put("o", kind).put("d", day).put("id", pid).put("tm", tm).put("t", t).put("al", al).put("ev", ev));
            sp.edit().putString("data", o.toString()).putString("ops", ops.toString()).apply();
            CalWidget.refresh(this);
        } catch (Exception ignored) {}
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
