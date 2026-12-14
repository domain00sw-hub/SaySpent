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
    static final String A_PREV = "com.gigabill.sayspent.WG_PREV", A_NEXT = "com.gigabill.sayspent.WG_NEXT", A_HOME = "com.gigabill.sayspent.WG_HOME", A_SEL = "com.gigabill.sayspent.WG_SEL";

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("wg", Context.MODE_PRIVATE); }

    // 0 금액 표시 (앱이 나라 화폐로 넘겨줌: $0 · £0 · C$0 · ¥0 · 0원)
    static String zero(Context c, boolean us, boolean jp) { try { String z = new JSONObject(sp(c).getString("data", "{}")).optString("z", ""); if (!z.isEmpty()) return z; } catch (Exception ignored) {} return us ? "$0" : jp ? "¥0" : "0원"; }
    static void setData(Context c, String json) { sp(c).edit().putString("data", json).apply(); refresh(c); }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, CalWidget.class));
        for (int id : ids) draw(c, m, id);
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }
    // 위젯 크기를 바꾸면 다시 그림 (작으면 2주 + 지출 내역, 크면 한 달)
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle o) { draw(c, m, id); }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction(); if (a == null) return;
        if (A_SEL.equals(a)) { String d = i.getStringExtra("d"); if (d != null) sp(c).edit().putString("sel", d).apply(); refresh(c); return; }
        boolean two = i.getBooleanExtra("two", false);
        String key = two ? "woff" : "off"; int off = sp(c).getInt(key, 0);
        if (A_PREV.equals(a)) off--; else if (A_NEXT.equals(a)) off++; else if (A_HOME.equals(a)) off = 0; else return;
        SharedPreferences.Editor e = sp(c).edit().putInt(key, Math.max(-2600, Math.min(2600, off)));
        if (A_HOME.equals(a)) e.remove("sel").putInt("off", 0).putInt("woff", 0);
        e.apply();
        refresh(c);
    }

    private static PendingIntent bc(Context c, String act, int rq) { return bc(c, act, rq, false); }
    private static PendingIntent bc(Context c, String act, int rq, boolean two) {
        Intent i = new Intent(c, CalWidget.class).setAction(act).putExtra("two", two);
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
    private static PendingIntent sel(Context c, String day, int rq) {
        Intent i = new Intent(c, CalWidget.class).setAction(A_SEL).putExtra("d", day);
        i.setData(Uri.parse("moneybook://sel/" + day));
        return PendingIntent.getBroadcast(c, rq, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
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
        // 위젯 높이: 380dp 아래면 2주 보기
        int hDp = 0; try { android.os.Bundle op = m.getAppWidgetOptions(wid); hDp = op.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0); } catch (Exception ignored) {}
        boolean two = hDp > 0 && hDp < 380;
        int off = sp(c).getInt("off", 0), woff = sp(c).getInt("woff", 0);
        Calendar now = Calendar.getInstance(), k = Calendar.getInstance();
        Calendar g = Calendar.getInstance();
        if (two) {   // 이번 주 일요일부터 2주, ‹ › 는 1주씩
            g.add(Calendar.DAY_OF_MONTH, -(g.get(Calendar.DAY_OF_WEEK) - 1) + 7 * woff);
            k = (Calendar) g.clone(); k.add(Calendar.DAY_OF_MONTH, 3); k.set(Calendar.DAY_OF_MONTH, 1); off = woff == 0 ? 0 : 1;
        } else { k.set(Calendar.DAY_OF_MONTH, 1); k.add(Calendar.MONTH, off); }
        int y = k.get(Calendar.YEAR), mo = k.get(Calendar.MONTH);
        String today = ymd(now), mkey = String.format(java.util.Locale.US, "%04d-%02d", y, mo + 1);
        String[] EN_M = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

        if (two && k.get(Calendar.YEAR) == now.get(Calendar.YEAR) && k.get(Calendar.MONTH) == now.get(Calendar.MONTH)) off = 0;
        RemoteViews v = new RemoteViews(c.getPackageName(), two ? R.layout.wg_cal2 : R.layout.wg_cal);
        v.setTextViewText(R.id.wTitle, en ? EN_M[mo] : ja ? (mo + 1) + "月" : (mo + 1) + "월");   // 위에 작게 연도, 아래 크게 월
        v.setTextViewText(R.id.wYear, String.valueOf(y));
        v.setTextViewText(R.id.wTotL, off == 0 ? (en ? "This month" : ja ? "今月" : "이번 달") : (en ? EN_M[mo] + " total" : ja ? (mo + 1) + "月の合計" : (mo + 1) + "월 합계"));
        String tot = M.optString(mkey, ""); v.setTextViewText(R.id.wTot, tot.isEmpty() ? CalWidget.zero(c, us, jp) : tot);
        String[] wk = en ? new String[]{"S", "M", "T", "W", "T", "F", "S"} : ja ? new String[]{"日", "月", "火", "水", "木", "金", "土"} : new String[]{"일", "월", "화", "수", "목", "금", "토"};
        int[] wids = {R.id.w0, R.id.w1, R.id.w2, R.id.w3, R.id.w4, R.id.w5, R.id.w6};
        for (int i = 0; i < 7; i++) v.setTextViewText(wids[i], wk[i]);
        v.setOnClickPendingIntent(R.id.wPrev, bc(c, A_PREV, two ? 11 : 1, two));
        v.setOnClickPendingIntent(R.id.wNext, bc(c, A_NEXT, two ? 12 : 2, two));
        v.setOnClickPendingIntent(R.id.wHome, bc(c, A_HOME, 3));
        v.setOnClickPendingIntent(R.id.wMic, open(c, today, true, 4));
        v.setOnClickPendingIntent(R.id.wTotBox, detail(c, "month", mkey, 5));

        v.removeAllViews(R.id.wRows);
        String selD = sp(c).getString("sel", today);
        if (!two) g = (Calendar) k.clone(); if (!two) g.add(Calendar.DAY_OF_MONTH, -(g.get(Calendar.DAY_OF_WEEK) - 1));
        int weeks = 2; if (!two) { Calendar e = (Calendar) k.clone(); e.add(Calendar.MONTH, 1); e.add(Calendar.DAY_OF_MONTH, -1); long span = (e.getTimeInMillis() - g.getTimeInMillis()) / 86400000L; weeks = (int) (span / 7) + 1; if (weeks < 5) weeks = 5; }
        for (int w = 0; w < weeks; w++) {
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.wg_row);
            for (int d = 0; d < 7; d++) {
                RemoteViews cell = new RemoteViews(c.getPackageName(), R.layout.wg_cell);
                String ds = ymd(g); boolean inM = two || g.get(Calendar.MONTH) == mo;
                String hol = H.optString(ds, "");
                cell.setTextViewText(R.id.cD, String.valueOf(g.get(Calendar.DAY_OF_MONTH)));
                boolean isToday = ds.equals(today);
                int col = !inM ? Color.parseColor("#D0D3D8") : isToday ? Color.WHITE : (!hol.isEmpty() || d == 0) ? Color.parseColor("#E5484D") : d == 6 ? Color.parseColor("#3B7BFF") : Color.parseColor("#2A2D33");
                if (isToday) cell.setInt(R.id.cD, "setBackgroundResource", R.drawable.wg_today_c);
                else if (two && ds.equals(selD)) cell.setInt(R.id.cD, "setBackgroundResource", R.drawable.wg_sel_c);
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
                int rqc = 100 + Integer.parseInt(ds.replace("-", "").substring(2));
                cell.setOnClickPendingIntent(R.id.wCell, two ? sel(c, ds, rqc) : detail(c, "day", ds, rqc));   // 2주 보기: 누르면 아래 내역이 그날로
                row.addView(R.id.wRow, cell);
                g.add(Calendar.DAY_OF_MONTH, 1);
            }
            v.addView(R.id.wRows, row);
        }
        if (two) drawList(c, v, selD, today, hDp, en, ja, us, jp);
        m.updateAppWidget(wid, v);
    }

    // 2주 보기 아래: 고른 날의 총액 + 지출 내역 (누르면 세부 내역 창), 왼쪽 아래 녹음 버튼
    static void drawList(Context c, RemoteViews v, String day, String today, int hDp, boolean en, boolean ja, boolean us, boolean jp) {
        JSONObject o; try { o = new JSONObject(sp(c).getString("data", "{}")); } catch (Exception e) { o = new JSONObject(); }
        int room = (hDp - 316) / 30;   // 머리 + 2주 + 날짜줄 + 버튼줄을 빼고 남는 줄 수
        boolean list = hDp >= 316;
        v.setViewVisibility(R.id.wLst, list ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.wMic, list ? View.GONE : View.VISIBLE);
        if (!list) return;
        int y = Integer.parseInt(day.substring(0, 4)), mo = Integer.parseInt(day.substring(5, 7)), d = Integer.parseInt(day.substring(8, 10));
        Calendar k = Calendar.getInstance(); k.set(y, mo - 1, d);
        Calendar yd = Calendar.getInstance(); yd.add(Calendar.DAY_OF_MONTH, -1);
        String[] wk = en ? new String[]{"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"} : ja ? new String[]{"日", "月", "火", "水", "木", "金", "土"} : new String[]{"일", "월", "화", "수", "목", "금", "토"};
        String w = wk[k.get(Calendar.DAY_OF_WEEK) - 1], md = mo + "/" + d;
        String lab = day.equals(today) ? (en ? "Today · " : ja ? "今日 · " : "오늘 · ") + md : day.equals(ymd(yd)) ? (en ? "Yesterday · " : ja ? "昨日 · " : "어제 · ") + md : md + " (" + w + ")";
        JSONObject dt = o.optJSONObject("dt"), dd = o.optJSONObject("d");
        String tot = dt != null && dt.has(day) ? dt.optString(day) : dd != null && dd.has(day) ? dd.optString(day) : CalWidget.zero(c, us, jp);
        v.setTextViewText(R.id.wDayL, lab); v.setTextViewText(R.id.wDayT, tot);
        PendingIntent det = detail(c, "day", day, 9000);
        v.setOnClickPendingIntent(R.id.wDay, det);
        v.removeAllViews(R.id.wItems);
        org.json.JSONArray rows = o.optJSONObject("dl") != null ? o.optJSONObject("dl").optJSONArray(day) : null;
        int n = rows == null ? 0 : rows.length(), show = Math.max(0, Math.min(n, room));
        if (n > show && show > 0) show--;   // 넘치면 마지막 줄은 '+N건 더'
        for (int i = 0; i < show; i++) {
            org.json.JSONArray r = rows.optJSONArray(i); if (r == null) continue;
            RemoteViews it = new RemoteViews(c.getPackageName(), R.layout.wg_item);
            String nm = r.optString(1); if (nm.isEmpty()) nm = r.optString(0);
            it.setTextViewText(R.id.iN, nm); it.setTextViewText(R.id.iC, nm.equals(r.optString(0)) ? "" : r.optString(0)); it.setTextViewText(R.id.iA, r.optString(2));
            it.setOnClickPendingIntent(R.id.iRow, det);
            v.addView(R.id.wItems, it);
        }
        if (room > 0 && (n == 0 || n > show)) {
            RemoteViews it = new RemoteViews(c.getPackageName(), R.layout.wg_item);
            it.setTextViewText(R.id.iN, n == 0 ? (en ? "Nothing recorded" : ja ? "記録がありません" : "기록이 없어요") : (en ? "+" + (n - show) + " more" : ja ? "ほか" + (n - show) + "件" : "+" + (n - show) + "건 더"));
            it.setTextColor(R.id.iN, Color.parseColor("#9AA0A8")); it.setTextViewText(R.id.iC, ""); it.setTextViewText(R.id.iA, "");
            it.setOnClickPendingIntent(R.id.iRow, det);
            v.addView(R.id.wItems, it);
        }
        v.setOnClickPendingIntent(R.id.wMic2, open(c, today, true, 4));
        v.setTextViewText(R.id.wAll, en ? "See all ›" : ja ? "すべて見る ›" : "전체 보기 ›");
        v.setOnClickPendingIntent(R.id.wAll, open(c, day, false, 6));
    }
}
