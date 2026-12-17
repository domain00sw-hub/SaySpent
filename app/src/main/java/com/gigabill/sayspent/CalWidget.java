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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

// 홈 화면 위젯 (2026-12-15 새 디자인)
//  작게 "s" (5×2): 왼쪽 고른 날(🎙·날짜·요일 배지·공휴일·총액·약속·지출) + 오른쪽 점 달력(지출 주황 점, 약속 파랑 점)
//  크게 "f" (5×6): 위 고른 날 + 아래 큰 달력(날짜 밑 금액·공휴일·약속 칩)
//  모양은 위젯마다 따로 저장 (st_<id>) — 앱의 '위젯 추가'나 위젯 길게 눌러 '설정'에서 고르고 바꿈
public class CalWidget extends AppWidgetProvider {
    static final String A_PREV = "com.gigabill.sayspent.WG_PREV", A_NEXT = "com.gigabill.sayspent.WG_NEXT", A_HOME = "com.gigabill.sayspent.WG_HOME", A_SEL = "com.gigabill.sayspent.WG_SEL";
    static final int C_TXT = Color.parseColor("#15171C"), C_DAY = Color.parseColor("#2A2D33"), C_RED = Color.parseColor("#E5484D"), C_BLUE = Color.parseColor("#3B7BFF"), C_DIM = Color.parseColor("#C9CDD3"), C_MUT = Color.parseColor("#9AA0A8");

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("wg", Context.MODE_PRIVATE); }

    // 0 금액 표시 (앱이 나라 화폐로 넘겨줌: $0 · £0 · C$0 · ¥0 · 0원)
    static String zero(Context c, boolean us, boolean jp) { try { String z = new JSONObject(sp(c).getString("data", "{}")).optString("z", ""); if (!z.isEmpty()) return z; } catch (Exception ignored) {} return us ? "$0" : jp ? "¥0" : "0원"; }
    static void setData(Context c, String json) { sp(c).edit().putString("data", json).apply(); refresh(c); }

    // 위젯 목록에 두 개로 보임: 작게(CalWidget, 5×2) · 크게(CalWidgetF, 5×6) — 놓은 뒤에도 '설정'에서 모양을 바꿀 수 있음
    static int[] ids(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] a = m.getAppWidgetIds(new ComponentName(c, CalWidget.class)), b = m.getAppWidgetIds(new ComponentName(c, CalWidgetF.class));
        int[] r = new int[a.length + b.length]; System.arraycopy(a, 0, r, 0, a.length); System.arraycopy(b, 0, r, a.length, b.length); return r;
    }
    static void refresh(Context c) { AppWidgetManager m = AppWidgetManager.getInstance(c); for (int id : ids(c)) draw(c, m, id); }

    // 모양: 위젯마다. 처음엔 앱에서 고른 모양(pend) → 없으면 크기로 정함
    static String style(Context c, AppWidgetManager m, int wid) {
        String st = sp(c).getString("st_" + wid, null); if (st != null) return st;
        boolean big = false; try { android.appwidget.AppWidgetProviderInfo pi = m.getAppWidgetInfo(wid); big = pi != null && pi.provider.getClassName().endsWith("CalWidgetF"); } catch (Exception ignored) {}
        st = big ? "f" : "s";
        sp(c).edit().putString("st_" + wid, st).apply(); return st;
    }
    static void setStyle(Context c, int wid, String st) { sp(c).edit().putString("st_" + wid, st).apply(); draw(c, AppWidgetManager.getInstance(c), wid); }
    static void setStyleAll(Context c, String st) { for (int id : ids(c)) sp(c).edit().putString("st_" + id, st).apply(); refresh(c); }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle o) { draw(c, m, id); }
    @Override public void onDeleted(Context c, int[] ids) { SharedPreferences.Editor e = sp(c).edit(); for (int id : ids) e.remove("st_" + id); e.apply(); }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction(); if (a == null) return;
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) { refresh(c); return; }   // 앱 업데이트 직후 새 모양으로
        if (A_SEL.equals(a)) { String d = i.getStringExtra("d"); if (d != null) sp(c).edit().putString("sel", d).putString("selOn", ymd(Calendar.getInstance())).apply(); refresh(c); return; }
        int off = sp(c).getInt("off", 0);
        if (A_PREV.equals(a)) off--; else if (A_NEXT.equals(a)) off++; else if (A_HOME.equals(a)) off = 0; else return;
        SharedPreferences.Editor e = sp(c).edit().putInt("off", Math.max(-600, Math.min(600, off)));
        if (A_HOME.equals(a)) e.remove("sel");
        e.apply();
        refresh(c);
    }

    private static PendingIntent bc(Context c, String act, int rq) {
        Intent i = new Intent(c, CalWidget.class).setAction(act);   // 두 위젯 모두 CalWidget 이 받아서 전부 다시 그림
        return PendingIntent.getBroadcast(c, rq, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private static PendingIntent sel(Context c, String day, int rq) {
        Intent i = new Intent(c, CalWidget.class).setAction(A_SEL).putExtra("d", day);
        i.setData(Uri.parse("moneybook://sel/" + day));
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
    private static PendingIntent addPlan(Context c, String day, int rq) {   // 세부 창을 일정 넣는 칸이 열린 채로
        Intent i = new Intent(c, WgDetail.class).putExtra("day", day).putExtra("add", true);
        i.setData(Uri.parse("moneybook://detail/add/" + day));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return PendingIntent.getActivity(c, rq, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static String ymd(Calendar k) { return String.format(Locale.US, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH)); }
    private static JSONObject obj(JSONObject o, String k) { JSONObject x = o.optJSONObject(k); return x == null ? new JSONObject() : x; }

    static void draw(Context c, AppWidgetManager m, int wid) {
        JSONObject o = new JSONObject();
        try { o = new JSONObject(sp(c).getString("data", "{}")); } catch (Exception ignored) {}
        String lg = Locale.getDefault().getLanguage();
        boolean ja = lg.equals("ja"), en = !lg.equals("ko") && !ja;
        if (o.has("l")) { String l = o.optString("l"); ja = "ja".equals(l); en = !"ko".equals(l) && !ja; }   // 새 언어(중국어·유럽어)는 영어로
        String ct = o.optString("c"); boolean jp = "JP".equals(ct), us = !ct.isEmpty() && !"KR".equals(ct) && !jp;
        JSONObject D = obj(o, "d"), M = obj(o, "m"), H = obj(o, "h"), CH = obj(o, "ch"), LU = obj(o, "lu"), P = obj(o, "p");
        int hDp = 0; try { hDp = m.getAppWidgetOptions(wid).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0); } catch (Exception ignored) {}
        boolean small = "s".equals(style(c, m, wid)) || (hDp > 0 && hDp < 330);   // 크게를 낮게 줄이면 작은 모양으로 그림
        boolean tight = small && hDp > 0 && hDp < 200;   // 아주 낮으면 달력 칸을 촘촘하게

        Calendar now = Calendar.getInstance();
        String today = ymd(now);
        String selD = sp(c).getString("sel", null);
        if (selD == null || !today.equals(sp(c).getString("selOn", ""))) selD = today;   // 날이 바뀌면 다시 오늘
        int off = sp(c).getInt("off", 0);
        Calendar k = Calendar.getInstance(); k.set(Calendar.DAY_OF_MONTH, 1); k.add(Calendar.MONTH, off);
        int y = k.get(Calendar.YEAR), mo = k.get(Calendar.MONTH);
        String mkey = String.format(Locale.US, "%04d-%02d", y, mo + 1);
        String[] EN_M = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

        RemoteViews v = new RemoteViews(c.getPackageName(), small ? R.layout.wg_s : R.layout.wg_f);

        // ── 고른 날 (기본 오늘)
        int sy = Integer.parseInt(selD.substring(0, 4)), sm = Integer.parseInt(selD.substring(5, 7)), sd = Integer.parseInt(selD.substring(8, 10));
        Calendar sk = Calendar.getInstance(); sk.set(sy, sm - 1, sd);
        int sw = sk.get(Calendar.DAY_OF_WEEK) - 1;
        String hol = H.optString(selD, "");
        String[] WD = en ? new String[]{"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"} : ja ? new String[]{"日", "月", "火", "水", "木", "金", "土"} : new String[]{"일", "월", "화", "수", "목", "금", "토"};
        boolean red = sw == 0 || !hol.isEmpty(), blue = !red && sw == 6;
        v.setTextViewText(R.id.wApp, small ? "" : en ? "Voice Moneybook" : ja ? "音声家計簿" : "음성 머니북");   // 작은 위젯은 앱 이름 없이
        v.setTextViewText(R.id.wDate, en ? sm + "/" + sd : sm + "." + sd);
        v.setTextColor(R.id.wDate, red ? C_RED : blue ? C_BLUE : C_TXT);
        v.setTextViewText(R.id.wWd, WD[sw]);
        if (en) {   // 영어 요일 세 글자(FRI)가 두 줄로 깨지지 않게 (2026-12-17)
            v.setTextViewTextSize(R.id.wWd, android.util.TypedValue.COMPLEX_UNIT_SP, 11f);
            if (small) v.setTextViewTextSize(R.id.wDate, android.util.TypedValue.COMPLEX_UNIT_SP, 31f);
        }
        v.setInt(R.id.wWd, "setBackgroundResource", red ? R.drawable.wg_bd_r : blue ? R.drawable.wg_bd_b : R.drawable.wg_bd_k);
        if (!hol.isEmpty()) { v.setTextViewText(R.id.wHol, hol); v.setViewVisibility(R.id.wHol, View.VISIBLE); } else v.setViewVisibility(R.id.wHol, View.GONE);
        JSONObject dt = obj(o, "dt");
        String dayTot = dt.has(selD) ? dt.optString(selD) : D.has(selD) ? D.optString(selD) : zero(c, us, jp);
        v.setTextViewText(R.id.wDayT, dayTot);
        if (!small) v.setTextViewText(R.id.wDayL, selD.equals(today) ? (en ? "Today" : ja ? "今日" : "오늘") : (en ? "Day total" : ja ? "この日の合計" : "이날 합계"));
        PendingIntent det = detail(c, "day", selD, 9000);
        v.setOnClickPendingIntent(R.id.wDay, det);
        v.setOnClickPendingIntent(R.id.wMic, open(c, today, true, 4));

        Calendar g0 = (Calendar) k.clone(); g0.add(Calendar.DAY_OF_MONTH, -(g0.get(Calendar.DAY_OF_WEEK) - 1));
        Calendar e0 = (Calendar) k.clone(); e0.add(Calendar.MONTH, 1); e0.add(Calendar.DAY_OF_MONTH, -1);
        int weeks = (int) ((e0.getTimeInMillis() - g0.getTimeInMillis()) / 86400000L / 7) + 1;
        int H0 = hDp > 0 ? hDp : 560;
        int rowH = Math.max(44, Math.min(60, (H0 - 92 - 120) / weeks));   // 큰 달력 한 줄 높이 (남는 자리는 위 칸으로)
        // 약속(파랑) 먼저, 그다음 지출
        List<String[]> plans = new ArrayList<>();
        JSONArray pl = obj(o, "pl").optJSONArray(selD);
        if (pl != null) for (int i = 0; i < pl.length(); i++) { JSONArray p = pl.optJSONArray(i); if (p != null && !p.optBoolean(4)) plans.add(new String[]{p.optString(0), p.optString(1)}); }
        JSONArray chs = CH.optJSONArray(selD);
        if (chs != null) for (int i = 0; i < chs.length(); i++) { JSONArray x = chs.optJSONArray(i); if (x != null && !"p".equals(x.optString(0))) plans.add(new String[]{"", x.optString(1)}); }
        JSONArray rows = obj(o, "dl").optJSONArray(selD);
        int nPlan0 = plans.size(), nPlan = nPlan0, nItem = rows == null ? 0 : rows.length(), n = nPlan + nItem;
        boolean sBtn = small && !tight;   // 작은 위젯도 자리가 되면 버튼 줄 (2026-12-17)
        int room = small ? Math.max(1, ((hDp > 0 ? hDp : 180) - 120 - (sBtn ? 46 : 0)) / (sBtn && nPlan0 > 0 ? 44 : 22)) : Math.max(1, Math.min(8, (H0 - 92 - rowH * weeks - 86) / (nPlan0 > 0 ? 40 : 22)));
        if (!hol.isEmpty() && small) room = Math.max(1, room - 1);
        if (!small && n > 0) room = Math.max(1, room - (nPlan0 > 0 ? 1 : 2));   // 아래 버튼 줄 자리
        int show = n <= room ? n : room - 1;
        v.removeAllViews(R.id.wItems);
        for (int i = 0; i < show; i++) {
            if (i < nPlan) {
                RemoteViews r = new RemoteViews(c.getPackageName(), small && tight ? R.layout.wg_plan : R.layout.wg_plan_f);
                String[] p = plans.get(i);
                r.setTextViewText(R.id.pT, p[0]); r.setViewVisibility(R.id.pT, p[0].isEmpty() ? View.GONE : View.VISIBLE);
                r.setTextViewText(R.id.pN, p[1]);
                r.setOnClickPendingIntent(R.id.pRow, det);
                v.addView(R.id.wItems, r);
            } else {
                JSONArray x = rows.optJSONArray(i - nPlan); if (x == null) continue;
                RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.wg_item);
                String nm = x.optString(1); if (nm.isEmpty()) nm = x.optString(0);
                r.setTextViewText(R.id.iN, nm); r.setTextViewText(R.id.iA, x.optString(2));
                r.setOnClickPendingIntent(R.id.iRow, det);
                v.addView(R.id.wItems, r);
            }
        }
        if (n == 0 && !small) {   // 빈 날 (2026-12-17): 일정 추가 · 이날 지출 말하기 안내
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.wg_empty);
            r.setTextViewText(R.id.eT, en ? "No spending or plans this day" : ja ? "この日は記録も予定もありません" : "이날은 기록도 일정도 없어요");
            r.setTextViewText(R.id.eAdd, en ? "＋ Add plan" : ja ? "＋ 予定を追加" : "＋ 일정 추가");
            r.setTextViewText(R.id.eMic, en ? "🎙 Log spending" : ja ? "🎙 この日の支出を話す" : "🎙 이날 지출 말하기");
            r.setOnClickPendingIntent(R.id.eAdd, addPlan(c, selD, 9001));
            r.setOnClickPendingIntent(R.id.eMic, open(c, selD, true, 9002));
            v.addView(R.id.wItems, r);
        } else if (n == 0 && sBtn) {   // 작은 위젯: 짧은 글자로
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.wg_empty);
            r.setTextViewText(R.id.eT, en ? "Nothing yet" : ja ? "記録・予定なし" : "기록·일정이 없어요");
            r.setTextViewText(R.id.eAdd, en ? "＋ Plan" : ja ? "＋ 予定" : "＋ 일정");
            r.setTextViewText(R.id.eMic, en ? "🎙 Spend" : ja ? "🎙 支出" : "🎙 지출");
            r.setOnClickPendingIntent(R.id.eAdd, addPlan(c, selD, 9001));
            r.setOnClickPendingIntent(R.id.eMic, open(c, selD, true, 9002));
            v.addView(R.id.wItems, r);
        } else if (n == 0) {   // 아주 낮은 작은 위젯은 일정 추가 한 줄만
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.wg_item);
            r.setTextViewText(R.id.iN, en ? "＋ Add plan" : ja ? "＋ 予定を追加" : "＋ 일정 추가");
            r.setTextColor(R.id.iN, Color.parseColor("#2457C5")); r.setTextViewText(R.id.iA, "");
            r.setOnClickPendingIntent(R.id.iRow, addPlan(c, selD, 9001));
            v.addView(R.id.wItems, r);
        } else if (n > show) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.wg_item);
            r.setTextViewText(R.id.iN, n == 0 ? (en ? "Nothing recorded yet" : ja ? "まだ記録がありません" : "아직 기록이 없어요") : (en ? "+" + (n - show) + " more" : ja ? "ほか" + (n - show) + "件" : "+" + (n - show) + "건 더"));
            r.setTextColor(R.id.iN, C_MUT); r.setTextViewText(R.id.iA, "");
            r.setOnClickPendingIntent(R.id.iRow, det);
            v.addView(R.id.wItems, r);
        }
        if (n > 0 && (!small || sBtn)) {   // 일정·지출이 있는 날도 아래에 같은 두 버튼 (2026-12-17)
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.wg_empty);
            r.setViewVisibility(R.id.eT, View.GONE);
            r.setViewPadding(R.id.eRoot, 0, 0, 0, 0);
            r.setTextViewText(R.id.eAdd, small ? (en ? "＋ Plan" : ja ? "＋ 予定" : "＋ 일정") : en ? "＋ Add plan" : ja ? "＋ 予定を追加" : "＋ 일정 추가");
            r.setTextViewText(R.id.eMic, small ? (en ? "🎙 Spend" : ja ? "🎙 支出" : "🎙 지출") : en ? "🎙 Log spending" : ja ? "🎙 この日の支出を話す" : "🎙 이날 지출 말하기");
            r.setOnClickPendingIntent(R.id.eAdd, addPlan(c, selD, 9001));
            r.setOnClickPendingIntent(R.id.eMic, open(c, selD, true, 9002));
            v.addView(R.id.wItems, r);
        }

        // ── 달력 머리
        // 연도는 항상 (작은 위젯은 칸이 좁아 짧게: 2026.12 · Dec '26)
        v.setTextViewText(R.id.wTitle, small ? (en ? EN_M[mo] + " '" + String.format(Locale.US, "%02d", y % 100) : y + "." + String.format(Locale.US, "%02d", mo + 1))
                : en ? EN_M[mo] + " " + y : ja ? y + "年" + (mo + 1) + "月" : y + "년 " + (mo + 1) + "월");
        String tot = obj(o, "mt").optString(mkey, ""); if (tot.isEmpty()) tot = M.optString(mkey, "");   // 이번 달 합계는 정확한 금액 (80,000원)
        v.setTextViewText(R.id.wTot, tot.isEmpty() ? zero(c, us, jp) : tot);
        v.setOnClickPendingIntent(R.id.wTot, detail(c, "month", mkey, 5));
        if (small) {   // 작은 위젯: 이번 달 합계는 왼쪽 날짜 아래 ("이번 달 47.5만원")
            String ml = off == 0 ? (en ? "This month " : ja ? "今月 " : "이번 달 ") : (en ? EN_M[mo] + " " : ja ? (mo + 1) + "月 " : (mo + 1) + "월 ");
            v.setTextViewText(R.id.wMonT, ml + (tot.isEmpty() ? zero(c, us, jp) : tot));
            v.setOnClickPendingIntent(R.id.wMonT, detail(c, "month", mkey, 5));
        }
        if (!small) {   // 큰 위젯: 이전·다음 달 이름을 버튼에 ("‹ 11월" · "1월 ›")
            int pm = (mo + 11) % 12, nm2 = (mo + 1) % 12;
            v.setTextViewText(R.id.wPrev, "‹  " + (en ? EN_M[pm] : ja ? (pm + 1) + "月" : (pm + 1) + "월"));
            v.setTextViewText(R.id.wNext, (en ? EN_M[nm2] : ja ? (nm2 + 1) + "月" : (nm2 + 1) + "월") + "  ›");
        }
        v.setOnClickPendingIntent(R.id.wPrev, bc(c, A_PREV, 1));
        v.setOnClickPendingIntent(R.id.wNext, bc(c, A_NEXT, 2));
        v.setOnClickPendingIntent(R.id.wTitle, bc(c, A_HOME, 3));
        String[] wk = en ? new String[]{"S", "M", "T", "W", "T", "F", "S"} : WD;
        int[] wids = {R.id.w0, R.id.w1, R.id.w2, R.id.w3, R.id.w4, R.id.w5, R.id.w6};
        for (int i = 0; i < 7; i++) v.setTextViewText(wids[i], wk[i]);

        // ── 달력 칸
        v.removeAllViews(R.id.wRows);
        Calendar g = (Calendar) g0.clone();
        for (int w = 0; w < weeks; w++) {
            RemoteViews row = new RemoteViews(c.getPackageName(), small ? R.layout.wg_mrow : R.layout.wg_row);
            if (!small && android.os.Build.VERSION.SDK_INT >= 31) row.setViewLayoutHeight(R.id.wRowBox, rowH, android.util.TypedValue.COMPLEX_UNIT_DIP);
            for (int d = 0; d < 7; d++) {
                String ds = ymd(g); boolean inM = g.get(Calendar.MONTH) == mo;
                String h = H.optString(ds, "");
                boolean isToday = ds.equals(today), isSel = !isToday && ds.equals(selD);
                int col = !inM ? C_DIM : isToday ? Color.WHITE : (!h.isEmpty() || d == 0) ? C_RED : d == 6 ? C_BLUE : C_DAY;
                int rq = 100 + Integer.parseInt(ds.replace("-", "").substring(2));
                JSONArray cc = inM ? CH.optJSONArray(ds) : null;
                if (small) {
                    RemoteViews cell = new RemoteViews(c.getPackageName(), tight ? R.layout.wg_mcell_t : R.layout.wg_mcell);
                    cell.setTextViewText(R.id.mD, String.valueOf(g.get(Calendar.DAY_OF_MONTH)));
                    cell.setTextColor(R.id.mD, col);
                    boolean hasPlan = inM && (P.has(ds) || (cc != null && cc.length() > 0));
                    if (isToday) cell.setInt(R.id.mD, "setBackgroundResource", R.drawable.wg_today_c);
                    else if (isSel) cell.setInt(R.id.mD, "setBackgroundResource", R.drawable.wg_sel_c);
                    else if (hasPlan) cell.setInt(R.id.mD, "setBackgroundResource", R.drawable.wg_plan_r);   // 약속 있는 날: 파란 테두리
                    if (inM && !isToday && D.has(ds)) cell.setViewVisibility(R.id.mS, View.VISIBLE);
                    cell.setOnClickPendingIntent(R.id.mC, sel(c, ds, rq));
                    row.addView(R.id.mR, cell);
                } else {
                    RemoteViews cell = new RemoteViews(c.getPackageName(), R.layout.wg_cell);
                    cell.setTextViewText(R.id.cD, String.valueOf(g.get(Calendar.DAY_OF_MONTH)));
                    cell.setTextColor(R.id.cD, col);
                    if (isToday) cell.setInt(R.id.cD, "setBackgroundResource", R.drawable.wg_today_c);
                    else if (isSel) cell.setInt(R.id.cD, "setBackgroundResource", R.drawable.wg_sel_c);
                    else if (inM && (P.has(ds) || (cc != null && cc.length() > 0))) cell.setInt(R.id.cD, "setBackgroundResource", R.drawable.wg_plan_r);   // 약속 있는 날: 파란 테두리
                    String lu = LU.optString(ds, "");
                    if (!h.isEmpty() && inM) { cell.setTextViewText(R.id.cH, h); cell.setViewVisibility(R.id.cH, View.VISIBLE); }
                    else if (!lu.isEmpty() && inM) { cell.setTextViewText(R.id.cL, lu); cell.setViewVisibility(R.id.cL, View.VISIBLE); }
                    String amt = inM ? D.optString(ds, "") : "";
                    if (!amt.isEmpty()) { cell.setTextViewText(R.id.cA, amt); cell.setViewVisibility(R.id.cA, View.VISIBLE); }
                    int[] cid = {R.id.c1, R.id.c2}; int nChip = cc == null ? 0 : cc.length(), rm = amt.isEmpty() ? 2 : 1;
                    for (int ci = 0; ci < Math.min(rm, nChip); ci++) {
                        JSONArray c2 = cc.optJSONArray(ci); if (c2 == null) continue;
                        String tx = c2.optString(1);
                        if (ci == rm - 1 && nChip > rm) tx = "+" + (nChip - ci) + " " + tx;
                        cell.setTextViewText(cid[ci], tx); cell.setInt(cid[ci], "setBackgroundResource", R.drawable.wg_chip_p); cell.setTextColor(cid[ci], Color.parseColor("#2457C5")); cell.setViewVisibility(cid[ci], View.VISIBLE);
                    }
                    cell.setOnClickPendingIntent(R.id.wCell, sel(c, ds, rq));
                    row.addView(R.id.wRow, cell);
                }
                g.add(Calendar.DAY_OF_MONTH, 1);
            }
            v.addView(R.id.wRows, row);
        }
        m.updateAppWidget(wid, v);
    }
}
