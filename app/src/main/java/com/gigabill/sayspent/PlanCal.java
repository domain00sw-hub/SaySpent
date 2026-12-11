package com.gigabill.sayspent;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

// 위젯 창에서 잡은 약속을 캘린더에 넣고 지우기 (앱의 오늘 일정과 같은 방식: UID vmbp-번호, 고른 알림만)
final class PlanCal {
    private PlanCal() {}
    static boolean ok(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            && c.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }
    private static long calId(Context c, String id) {
        if (id != null && !id.isEmpty() && !"local".equals(id)) { try { return Long.parseLong(id); } catch (Exception e) { return -1; } }
        try (Cursor k = c.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI, new String[]{CalendarContract.Calendars._ID},
                CalendarContract.Calendars.ACCOUNT_NAME + "=? AND " + CalendarContract.Calendars.ACCOUNT_TYPE + "=?",
                new String[]{"음성 머니북", CalendarContract.ACCOUNT_TYPE_LOCAL}, null)) {
            if (k != null && k.moveToFirst()) return k.getLong(0);
        } catch (Exception ignored) {}
        return -1;
    }
    static long add(Context c, String cal, String pid, String day, String tm, String title, int alarmMin) {
        if (!ok(c)) return -1;
        long cid = calId(c, cal); if (cid < 0) return -1;
        try {
            ContentValues v = new ContentValues();
            v.put(CalendarContract.Events.CALENDAR_ID, cid);
            v.put(CalendarContract.Events.TITLE, title);
            if (tm != null && tm.matches("\\d{1,2}:\\d{2}")) {
                java.util.Calendar k = java.util.Calendar.getInstance(); k.clear();
                k.set(Integer.parseInt(day.substring(0, 4)), Integer.parseInt(day.substring(5, 7)) - 1, Integer.parseInt(day.substring(8, 10)), Integer.parseInt(tm.split(":")[0]), Integer.parseInt(tm.split(":")[1]));
                v.put(CalendarContract.Events.DTSTART, k.getTimeInMillis()); v.put(CalendarContract.Events.DTEND, k.getTimeInMillis() + 3600000L);
                v.put(CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().getID());
            } else {
                java.util.Calendar k = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")); k.clear();
                k.set(Integer.parseInt(day.substring(0, 4)), Integer.parseInt(day.substring(5, 7)) - 1, Integer.parseInt(day.substring(8, 10)));
                long st = k.getTimeInMillis();
                v.put(CalendarContract.Events.DTSTART, st); v.put(CalendarContract.Events.DTEND, st + 86400000L);
                v.put(CalendarContract.Events.ALL_DAY, 1); v.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC");
            }
            v.put(CalendarContract.Events.UID_2445, "vmbp-" + pid);
            v.put(CalendarContract.Events.HAS_ALARM, alarmMin > 0 ? 1 : 0);
            Uri r = c.getContentResolver().insert(CalendarContract.Events.CONTENT_URI, v);
            if (r == null) return -1;
            long eid = Long.parseLong(r.getLastPathSegment());
            if (alarmMin > 0) try {
                ContentValues m = new ContentValues();
                m.put(CalendarContract.Reminders.EVENT_ID, eid);
                m.put(CalendarContract.Reminders.MINUTES, alarmMin);
                m.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
                c.getContentResolver().insert(CalendarContract.Reminders.CONTENT_URI, m);
            } catch (Exception ignored) {}
            return eid;
        } catch (Exception e) { return -1; }
    }
    static void del(Context c, long id) {
        if (id <= 0 || !ok(c)) return;
        try { c.getContentResolver().delete(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null); } catch (Exception ignored) {}
    }
}
