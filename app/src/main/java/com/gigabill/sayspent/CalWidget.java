package com.gigabill.sayspent;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.util.Calendar;

// 홈 화면 달력 위젯 (2026-12-12): 앱이 넘겨준 날짜별 합계·월 합계·일정·공휴일로 그림. ‹ › 로 달 이동, 가운데 월 = 이번 달
public class CalWidget extends AppWidgetProvider {
    static final String A_PREV = "com.gigabill.sayspent.WG_PREV", A_NEXT = "com.gigabill.sayspent.WG_NEXT", A_HOME = "com.gigabill.sayspent.WG_HOME";

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("wg", Context.MODE_PRIVATE); }

    static void setData(Context c, String json) { sp(c).edit().putString("data", json).apply(); refresh(c); }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, CalWidget.class));
        for (int id : ids) draw(c, m, id);
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction(); if (a == null) return;
        int off = sp(c).getInt("off", 0);
        if (A_PREV.equals(a)) off--; else if (A_NEXT.equals(a)) off++; else if (A_HOME.equals(a)) off = 0; else return;
        sp(c).edit().putInt("off", Math.max(-600, Math.min(600, off))).apply();
        refresh(c);
    }

    private static PendingIntent bc(Context c, String act, int rq) {
        Intent i = new Intent(c, CalWidget.class).setAction(act);
        return PendingIntent.getBroadcast(c, rq, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private static PendingIntent open(Context c, String day, boolean mic, int rq) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("moneybook://open/" + day + (mic ? "?mic=1" : "")), c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, rq, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private static PendingIntent detail(Context c, String key, String val, int rq) {
        Intent i = new Intent(c, WgDetail.class).putExtra(key, val);
        i.setData(Uri.parse("moneybook://detail/" + key + "/" + val));   // 날짜마다 다른 창이 되게
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return PendingIntent.getActivity(c, rq, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private static String ymd(Calendar k) { return String.format(java.util.Locale.US, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH)); }

    static void draw(Context c, AppWidgetManager m, int wid) {
        JSONObject D = new JSONObject(), M = new JSONObject(), P = new JSONObject(), H = new JSONObject(), CH = new JSONObject(), LU = new JSONObject();
        boolean en = !java.util.Locale.getDefault().getLanguage().equals("ko"), us = false, jp = false, ja = java.util.Locale.getDefault().getLanguage().equals("ja");
        try {
            JSONObject o = new JSONObject(sp(c).getString("data", "{}"));
            D = o.optJSONObject("d") != null ? o.optJSONObject("d") : D; M = o.optJSONObject("m") != null ? o.optJSONObject("m") : M;
            P = o.optJSONObject("p") != null ? o.optJSONObject("p") : P; H = o.optJSONObject("h") != null ? o.optJSONObject("h") : H;
            if (o.optJSONObject("ch") != null) CH = o.optJSONObject("ch"); if (o.optJSONObject("lu") != null) LU = o.optJSONObject("lu");
            if (o.has("en")) en = o.optBoolean("en"); us = "US".equals(o.optString("c")); jp = "JP".equals(o.optString("c")); if (o.has("l")) ja = "ja".equals(o.optString("l")); if (ja) en = false;
        } catch (Exception ignored) {}
        int off = sp(c).getInt("off", 0);
        Calendar now = Calendar.getInstance(), k = Calendar.getInstance();
        k.set(Calendar.DAY_OF_MONTH, 1); k.add(Calendar.MONTH, off);
        int y = k.get(Calendar.YEAR), mo = k.get(Calendar.MONTH);
        String today = ymd(now), mkey = String.format(java.util.Locale.US, "%04d-%02d", y, mo + 1);
        String[] EN_M = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.wg_cal);
        v.setTextViewText(R.id.wTitle, en ? EN_M[mo] : ja ? (mo + 1) + "月" : (mo + 1) + "월");   // 위에 작게 연도, 아래 크게 월
        v.setTextViewText(R.id.wYear, String.valueOf(y));
        v.setTextViewText(R.id.wTotL, off == 0 ? (en ? "This month" : ja ? "今月" : "이번 달") : (en ? EN_M[mo] + " total" : ja ? (mo + 1) + "月の合計" : (mo + 1) + "월 합계"));
        String tot = M.optString(mkey, ""); v.setTextViewText(R.id.wTot, tot.isEmpty() ? (us ? "$0" : jp ? "¥0" : "0원") : tot);
        String[] wk = en ? new String[]{"S", "M", "T", "W", "T", "F", "S"} : ja ? new String[]{"日", "月", "火", "水", "木", "金", "土"} : new String[]{"일", "월", "화", "수", "목", "금", "토"};
        int[] wids = {R.id.w0, R.id.w1, R.id.w2, R.id.w3, R.id.w4, R.id.w5, R.id.w6};
        for (int i = 0; i < 7; i++) v.setTextViewText(wids[i], wk[i]);
        v.setOnClickPendingIntent(R.id.wPrev, bc(c, A_PREV, 1));
        v.setOnClickPendingIntent(R.id.wNext, bc(c, A_NEXT, 2));
        v.setOnClickPendingIntent(R.id.wHome, bc(c, A_HOME, 3));
        v.setOnClickPendingIntent(R.id.wMic, open(c, today, true, 4));
        v.setOnClickPendingIntent(R.id.wTotBox, detail(c, "month", mkey, 5));

        v.removeAllViews(R.id.wRows);
        Calendar g = (Calendar) k.clone(); g.add(Calendar.DAY_OF_MONTH, -(g.get(Calendar.DAY_OF_WEEK) - 1));
        int weeks = 0; { Calendar e = (Calendar) k.clone(); e.add(Calendar.MONTH, 1); e.add(Calendar.DAY_OF_MONTH, -1); long span = (e.getTimeInMillis() - g.getTimeInMillis()) / 86400000L; weeks = (int) (span / 7) + 1; if (weeks < 5) weeks = 5; }
        for (int w = 0; w < weeks; w++) {
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.wg_row);
            for (int d = 0; d < 7; d++) {
                RemoteViews cell = new RemoteViews(c.getPackageName(), R.layout.wg_cell);
                String ds = ymd(g); boolean inM = g.get(Calendar.MONTH) == mo;
                String hol = H.optString(ds, "");
                cell.setTextViewText(R.id.cD, String.valueOf(g.get(Calendar.DAY_OF_MONTH)));
                boolean isToday = ds.equals(today);
                int col = !inM ? Color.parseColor("#D0D3D8") : isToday ? Color.WHITE : (!hol.isEmpty() || d == 0) ? Color.parseColor("#E5484D") : d == 6 ? Color.parseColor("#3B7BFF") : Color.parseColor("#2A2D33");
                if (isToday) cell.setInt(R.id.cD, "setBackgroundResource", R.drawable.wg_today_c);
                cell.setTextColor(R.id.cD, col);
                String lu = LU.optString(ds, "");
                if (!hol.isEmpty() && inM) { cell.setTextViewText(R.id.cH, hol); cell.setViewVisibility(R.id.cH, View.VISIBLE); }
                else if (!lu.isEmpty()) { cell.setTextViewText(R.id.cL, lu); cell.setViewVisibility(R.id.cL, View.VISIBLE); if (!inM) cell.setTextColor(R.id.cL, Color.parseColor("#D6D9DD")); }
                String amt = inM ? D.optString(ds, "") : "";
                if (!amt.isEmpty()) { cell.setTextViewText(R.id.cA, amt); cell.setViewVisibility(R.id.cA, View.VISIBLE); }
                org.json.JSONArray chips = inM ? CH.optJSONArray(ds) : null;
                int[] cid = {R.id.c1, R.id.c2}; int nChip = chips == null ? 0 : chips.length(), room = amt.isEmpty() ? 2 : 1;
                for (int ci = 0; ci < Math.min(room, nChip); ci++) {
                    org.json.JSONArray c2 = chips.optJSONArray(ci); if (c2 == null) continue;
                    String ty = c2.optString(0), tx = c2.optString(1);
                    if (ci == room - 1 && nChip > room) tx = "+" + (nChip - ci) + " " + tx;
                    int bg = "a".equals(ty) ? R.drawable.wg_chip_n : "g".equals(ty) ? R.drawable.wg_chip_g : R.drawable.wg_chip_p;
                    int fg = "a".equals(ty) ? Color.parseColor("#C2287A") : "g".equals(ty) ? Color.parseColor("#7A4CC2") : Color.parseColor("#2457C5");
                    cell.setTextViewText(cid[ci], tx); cell.setInt(cid[ci], "setBackgroundResource", bg); cell.setTextColor(cid[ci], fg); cell.setViewVisibility(cid[ci], View.VISIBLE);
                }
                cell.setOnClickPendingIntent(R.id.wCell, detail(c, "day", ds, 100 + Integer.parseInt(ds.replace("-", "").substring(2))));
                row.addView(R.id.wRow, cell);
                g.add(Calendar.DAY_OF_MONTH, 1);
            }
            v.addView(R.id.wRows, row);
        }
        m.updateAppWidget(wid, v);
    }
}
