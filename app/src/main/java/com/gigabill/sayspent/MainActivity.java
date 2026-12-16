package com.gigabill.sayspent;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import java.util.List;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.util.ArrayList;

public class MainActivity extends Activity {
    private String appLang = null;   // 앱 언어 (JS에서 알려줌), 없으면 폰 언어
    private boolean ja() { String l = appLang != null ? appLang : Locale.getDefault().getLanguage(); return "ja".equals(l); }
    private boolean ko() { String l = appLang != null ? appLang : Locale.getDefault().getLanguage(); return "ko".equals(l); }

    private static final int REQ_MIC = 8;
    private static final int REQ_CAL = 9;
    private static final int REQ_SHOT = 21;
    private static final int REQ_SAVE = 22;
    private static final int REQ_OPEN = 23;
    private String pendSave = null;
    private byte[] pendBytes = null;

    // 파일로 저장: 저장할 곳을 사용자가 고름 (권한 필요 없음)
    private void saveFile(String name, String mime, String text) {
        pendSave = text;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE); i.setType(mime); i.putExtra(Intent.EXTRA_TITLE, name);
        try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { js("window.onFileSaved && window.onFileSaved(false)"); }
    }
    private void openFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/*", "text/csv", "text/comma-separated-values", "application/csv", "application/json", "application/vnd.ms-excel", "application/octet-stream"});
        try { startActivityForResult(i, REQ_OPEN); } catch (Exception e) { js("window.onFileText && window.onFileText(null)"); }
    }
    // 엑셀이 저장한 CSV는 한글이 EUC-KR(CP949)일 때가 있어요 → UTF-8이 아니면 CP949로 읽기
    private static String decodeText(byte[] b) {
        int off = (b.length >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF) ? 3 : 0;
        try {
            return java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(b, off, b.length - off)).toString();
        } catch (Exception e) {
            try { return new String(b, "MS949"); } catch (Exception e2) { return new String(b); }
        }
    }
    private android.net.Uri shotUri;

    // 영수증: 사진 찍기 또는 앨범에서 고르기 → 폰 안에서 글자 읽기(한국어) → 화면으로 글자 넘김
    private void pickReceipt() {
        try {
            java.io.File dir = new java.io.File(getCacheDir(), "shots"); dir.mkdirs();
            java.io.File f = new java.io.File(dir, "r" + System.currentTimeMillis() + ".jpg");
            shotUri = androidx.core.content.FileProvider.getUriForFile(this, "com.gigabill.sayspent.files", f);
            Intent cam = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            cam.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, shotUri);
            cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent gal = new Intent(Intent.ACTION_GET_CONTENT); gal.setType("image/*"); gal.addCategory(Intent.CATEGORY_OPENABLE);
            Intent ch = Intent.createChooser(gal, "영수증 사진");
            ch.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{ cam });
            startActivityForResult(ch, REQ_SHOT);
        } catch (Exception e) { js("window.onReceipt && window.onReceipt(null)"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SAVE) {
            boolean ok = false;
            if (res == RESULT_OK && data != null && data.getData() != null && (pendSave != null || pendBytes != null)) {
                try (java.io.OutputStream o = getContentResolver().openOutputStream(data.getData(), "wt")) { o.write(pendBytes != null ? pendBytes : pendSave.getBytes(java.nio.charset.StandardCharsets.UTF_8)); ok = true; } catch (Exception ignored) {}
            }
            pendSave = null; pendBytes = null; js("window.onFileSaved && window.onFileSaved(" + (res == RESULT_OK ? ok : "null") + ")"); return;
        }
        if (req == REQ_OPEN) {
            if (res != RESULT_OK || data == null || data.getData() == null) { js("window.onFileText && window.onFileText('')"); return; }
            try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 20_000_000) break; }
                js("window.onFileText && window.onFileText(" + org.json.JSONObject.quote(decodeText(bo.toByteArray())) + ")");
            } catch (Exception e) { js("window.onFileText && window.onFileText(null)"); }
            return;
        }
        if (req != REQ_SHOT) return;
        if (res != RESULT_OK) { js("window.onReceipt && window.onReceipt('')"); return; }
        android.net.Uri u = data != null && data.getData() != null ? data.getData() : shotUri;
        js("window.onReceiptBusy && window.onReceiptBusy()");
        try {
            com.google.mlkit.vision.common.InputImage img = com.google.mlkit.vision.common.InputImage.fromFilePath(this, u);
            com.google.mlkit.vision.text.TextRecognizer r = com.google.mlkit.vision.text.TextRecognition.getClient(new com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions.Builder().build());
            r.process(img)
                .addOnSuccessListener(t -> js("window.onReceipt && window.onReceipt(" + org.json.JSONObject.quote(t.getText()) + ")"))
                .addOnFailureListener(e -> js("window.onReceipt && window.onReceipt(" + ((e instanceof com.google.mlkit.common.MlKitException && ((com.google.mlkit.common.MlKitException) e).getErrorCode() == com.google.mlkit.common.MlKitException.UNAVAILABLE) ? "'__dl__'" : "null") + ")"));   // UNAVAILABLE = 글자 인식 모델을 아직 받는 중 (처음 한 번)
        } catch (Exception e) { js("window.onReceipt && window.onReceipt(null)"); }
    }
    private WebView web;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // 길게 듣기: 말이 끊겨도 '완료'를 누르거나 누를 때까지 계속 들어요
    private SpeechRecognizer rec, warm;   // warm: 미리 만들어 둔 인식기 (처음 말할 때 준비 시간을 줄이려고)
    private boolean active = false;
    private final StringBuilder acc = new StringBuilder();
    private String pend = "";   // 아직 확정 안 된 마지막 중간 결과 (끊겨도 버리지 않음)
    private void commitPend() { String p = pend.trim(); pend = ""; if (!p.isEmpty()) { if (acc.length() > 0) acc.append(' '); acc.append(p); } }
    private long startedAt = 0;
    private String lang = "ko-KR";
    private boolean muted = false;

    // 앱이 먼저 말 걸기 · 정리한 내용 읽어 주기 (폰에 들어 있는 읽어 주는 목소리)
    private TextToSpeech tts;
    private boolean ttsOk = false;
    private boolean listenAfter = false;
    // 대화 모드: 한 번 대답하고 잠깐 조용하면 알아서 넘김 (생각하며 쉬는 건 기다려 줌)
    private boolean turnMode = false;
    private int quietErr = 0;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setBar("#F5F6F8", true);
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#F5F6F8"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new android.webkit.WebChromeClient() {   // 확인 창: 위에 "file://…" 주소 없이 내용만
            @Override public boolean onJsConfirm(WebView v, String url, String msg, final android.webkit.JsResult r) {
                new android.app.AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton(ko() ? "확인" : ja() ? "OK" : "OK", (d, w) -> r.confirm()).setNegativeButton(ko() ? "취소" : ja() ? "キャンセル" : "Cancel", (d, w) -> r.cancel())
                    .setOnCancelListener(d -> r.cancel()).show();
                return true;
            }
            @Override public boolean onJsAlert(WebView v, String url, String msg, final android.webkit.JsResult r) {
                new android.app.AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton(ko() ? "확인" : ja() ? "OK" : "OK", (d, w) -> r.confirm()).setOnCancelListener(d -> r.confirm()).show();
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        pendDay = dayOf(getIntent()); pendMic = micOf(getIntent()); pendJoin = joinOf(getIntent());
        web.loadUrl("file:///android_asset/app.html");
        // 상냥한 여자 목소리: 구글 음성 엔진의 한국어 여성 음성(ism·kob)을 골라 씀
        String eng = null;
        try { getPackageManager().getPackageInfo("com.google.android.tts", 0); eng = "com.google.android.tts"; } catch (Exception ignored) {}
        if (false) tts = new TextToSpeech(this, st -> {   // 목소리는 뺌
            if (st != TextToSpeech.SUCCESS) return;
            int r = tts.setLanguage(Locale.KOREAN);
            ttsOk = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
            pickVoice();
            tts.setSpeechRate(0.95f);
            tts.setPitch(1.08f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                public void onStart(String id) {}
                public void onDone(String id) { if ("ask".equals(id) && listenAfter) { listenAfter = false; ui.postDelayed(MainActivity.this::beginListen, 250); } }
                public void onError(String id) { onDone(id); }
            });
        }, eng);
    }

    private void pickVoice() {
        try {
            java.util.Set<android.speech.tts.Voice> vs = tts.getVoices();
            if (vs == null) return;
            android.speech.tts.Voice best = null; int bs = -1;
            for (android.speech.tts.Voice v : vs) {
                if (v.getLocale() == null || !"ko".equals(v.getLocale().getLanguage())) continue;
                String n = v.getName().toLowerCase(Locale.ROOT);
                if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                int sc = 0;
                if (n.contains("ism")) sc += 50; else if (n.contains("kob")) sc += 40; else if (n.contains("female") || n.contains("여")) sc += 30;
                if (n.contains("koc") || n.contains("kod") || n.contains("male") && !n.contains("female")) sc -= 100;
                if (!v.isNetworkConnectionRequired()) sc += 10;
                sc += v.getQuality() / 100;
                if (sc > bs) { bs = sc; best = v; }
            }
            if (best != null) tts.setVoice(best);
        } catch (Exception ignored) {}
    }

    private void say(String text, boolean thenListen) {
        if (!ttsOk || text == null || text.isEmpty()) { if (thenListen) beginListen(); return; }
        listenAfter = thenListen;
        Bundle b = new Bundle();
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, b, thenListen ? "ask" : "tell");
    }

    private void setBar(String hex, boolean light) {
        try {
            Window w = getWindow();
            w.setStatusBarColor(Color.parseColor(hex));
            w.setNavigationBarColor(Color.parseColor(hex));
            w.getDecorView().setSystemUiVisibility(light ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) : 0);
        } catch (Exception ignored) {}
    }


    // ── 캘린더 연동 (2026-12-11): 폰 캘린더를 거쳐 구글 캘린더와 맞춰져요 (구글 로그인 없음)
    //   내보내기: 날짜마다 '💰 지출 합계' 하루 종일 일정 1개 (UID_2445 = vmb-날짜 로 우리 것만 구별)
    //   가져오기: 그날 일정을 읽어서 보여 주기만 (밖으로 보내지 않음)
    private static final String VMB_ACC = "음성 머니북";
    private boolean calOk() { return checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED; }
    private static String jq(String s) { if (s == null) return "\"\""; StringBuilder b = new StringBuilder("\""); for (char c : s.toCharArray()) { if (c == '"' || c == '\\') b.append('\\').append(c); else if (c == '\n') b.append("\\n"); else if (c < 32) b.append(' '); else b.append(c); } return b.append('"').toString(); }
    private long localCalId(boolean make) {
        android.content.ContentResolver cr = getContentResolver();
        try (android.database.Cursor c = cr.query(android.provider.CalendarContract.Calendars.CONTENT_URI, new String[]{android.provider.CalendarContract.Calendars._ID},
                android.provider.CalendarContract.Calendars.ACCOUNT_NAME + "=? AND " + android.provider.CalendarContract.Calendars.ACCOUNT_TYPE + "=?",
                new String[]{VMB_ACC, android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL}, null)) {
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception e) { return -1; }
        if (!make) return -1;
        try {
            android.net.Uri u = android.provider.CalendarContract.Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(android.provider.CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(android.provider.CalendarContract.Calendars.ACCOUNT_NAME, VMB_ACC)
                .appendQueryParameter(android.provider.CalendarContract.Calendars.ACCOUNT_TYPE, android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL).build();
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.CalendarContract.Calendars.ACCOUNT_NAME, VMB_ACC);
            v.put(android.provider.CalendarContract.Calendars.ACCOUNT_TYPE, android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL);
            v.put(android.provider.CalendarContract.Calendars.NAME, VMB_ACC);
            v.put(android.provider.CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, ko() ? "음성 머니북" : ja() ? "音声家計簿" : "Voice Moneybook");
            v.put(android.provider.CalendarContract.Calendars.CALENDAR_COLOR, 0xFFF2683A);
            v.put(android.provider.CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, android.provider.CalendarContract.Calendars.CAL_ACCESS_OWNER);
            v.put(android.provider.CalendarContract.Calendars.OWNER_ACCOUNT, VMB_ACC);
            v.put(android.provider.CalendarContract.Calendars.VISIBLE, 1);
            v.put(android.provider.CalendarContract.Calendars.SYNC_EVENTS, 1);
            v.put(android.provider.CalendarContract.Calendars.CALENDAR_TIME_ZONE, java.util.TimeZone.getDefault().getID());
            android.net.Uri r = getContentResolver().insert(u, v);
            return r == null ? -1 : Long.parseLong(r.getLastPathSegment());
        } catch (Exception e) { return -1; }
    }
    private long calIdOf(String id, boolean make) { if (id == null || id.isEmpty() || "local".equals(id)) return localCalId(make); try { return Long.parseLong(id); } catch (Exception e) { return -1; } }
    // 쓸 수 있는 캘린더 목록 (구글 계정 캘린더들). 우리 로컬 캘린더는 빼고
    private String calListJson() {
        if (!calOk()) return "[]";
        StringBuilder b = new StringBuilder("[");
        try (android.database.Cursor c = getContentResolver().query(android.provider.CalendarContract.Calendars.CONTENT_URI,
                new String[]{android.provider.CalendarContract.Calendars._ID, android.provider.CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, android.provider.CalendarContract.Calendars.ACCOUNT_NAME, android.provider.CalendarContract.Calendars.ACCOUNT_TYPE, android.provider.CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL},
                null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (VMB_ACC.equals(c.getString(2)) && android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL.equals(c.getString(3))) continue;
                boolean w = c.getInt(4) >= android.provider.CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR;
                if (b.length() > 1) b.append(',');
                b.append("{\"id\":\"").append(c.getLong(0)).append("\",\"name\":").append(jq(c.getString(1))).append(",\"acc\":").append(jq(c.getString(2))).append(",\"type\":").append(jq(c.getString(3))).append(",\"w\":").append(w).append('}');
            }
        } catch (Exception ignored) {}
        return b.append(']').toString();
    }
    private static long utcDay(String ymd) { java.util.Calendar k = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")); k.clear(); k.set(Integer.parseInt(ymd.substring(0, 4)), Integer.parseInt(ymd.substring(5, 7)) - 1, Integer.parseInt(ymd.substring(8, 10))); return k.getTimeInMillis(); }
    // want: {"2026-12-11":{"t":"제목","d":"내용"}, ...} → 이 캘린더의 우리 일정을 그대로 맞춤 (없는 날은 지움)
    private void calSyncNow(String calId, String want) {
        if (!calOk()) return;
        long cid = calIdOf(calId, true); if (cid < 0) return;
        android.content.ContentResolver cr = getContentResolver();
        org.json.JSONObject W; try { W = new org.json.JSONObject(want == null || want.isEmpty() ? "{}" : want); } catch (Exception e) { return; }
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        try (android.database.Cursor c = cr.query(android.provider.CalendarContract.Events.CONTENT_URI,
                new String[]{android.provider.CalendarContract.Events._ID, android.provider.CalendarContract.Events.UID_2445, android.provider.CalendarContract.Events.TITLE, android.provider.CalendarContract.Events.DESCRIPTION},
                android.provider.CalendarContract.Events.CALENDAR_ID + "=? AND " + android.provider.CalendarContract.Events.UID_2445 + " LIKE 'vmb-%' AND " + android.provider.CalendarContract.Events.DELETED + "=0",
                new String[]{String.valueOf(cid)}, null)) {
            while (c != null && c.moveToNext()) {
                long id = c.getLong(0); String day = c.getString(1).substring(4);
                android.net.Uri eu = android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, id);
                org.json.JSONObject o = W.optJSONObject(day);
                if (o == null || seen.contains(day)) { cr.delete(eu, null, null); continue; }
                seen.add(day);
                String t = o.optString("t"), d = o.optString("d");
                if (!t.equals(c.getString(2)) || !d.equals(c.getString(3) == null ? "" : c.getString(3))) {
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put(android.provider.CalendarContract.Events.TITLE, t); v.put(android.provider.CalendarContract.Events.DESCRIPTION, d);
                    cr.update(eu, v, null, null);
                }
            }
        } catch (Exception ignored) {}
        java.util.Iterator<String> it = W.keys();
        while (it.hasNext()) {
            String day = it.next(); if (seen.contains(day) || day.length() != 10) continue;
            org.json.JSONObject o = W.optJSONObject(day); if (o == null) continue;
            try {
                long st = utcDay(day);
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.CalendarContract.Events.CALENDAR_ID, cid);
                v.put(android.provider.CalendarContract.Events.TITLE, o.optString("t"));
                v.put(android.provider.CalendarContract.Events.DESCRIPTION, o.optString("d"));
                v.put(android.provider.CalendarContract.Events.DTSTART, st);
                v.put(android.provider.CalendarContract.Events.DTEND, st + 86400000L);
                v.put(android.provider.CalendarContract.Events.ALL_DAY, 1);
                v.put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, "UTC");
                v.put(android.provider.CalendarContract.Events.UID_2445, "vmb-" + day);
                v.put(android.provider.CalendarContract.Events.AVAILABILITY, android.provider.CalendarContract.Events.AVAILABILITY_FREE);
                v.put(android.provider.CalendarContract.Events.HAS_ALARM, 0);
                cr.insert(android.provider.CalendarContract.Events.CONTENT_URI, v);
            } catch (Exception ignored) {}
        }
    }
    // from~to (YYYY-MM-DD, to 포함) 사이 내 일정 — 우리 지출 일정은 빼고
    private String calEventsJson(String from, String to) {
        if (!calOk()) return "[]";
        StringBuilder b = new StringBuilder("[");
        try {
            java.util.Calendar a = java.util.Calendar.getInstance(); a.clear(); a.set(Integer.parseInt(from.substring(0, 4)), Integer.parseInt(from.substring(5, 7)) - 1, Integer.parseInt(from.substring(8, 10)));
            java.util.Calendar z = java.util.Calendar.getInstance(); z.clear(); z.set(Integer.parseInt(to.substring(0, 4)), Integer.parseInt(to.substring(5, 7)) - 1, Integer.parseInt(to.substring(8, 10))); z.add(java.util.Calendar.DATE, 1);
            long mine = localCalId(false);
            // 공휴일 캘린더(구글 '대한민국의 휴일', 'Holidays in ...' 등)는 빼요 — 공휴일은 앱이 직접 보여줘서 겹침
            java.util.HashSet<Long> holCal = new java.util.HashSet<>();
            try (android.database.Cursor q = getContentResolver().query(android.provider.CalendarContract.Calendars.CONTENT_URI,
                    new String[]{android.provider.CalendarContract.Calendars._ID, android.provider.CalendarContract.Calendars.OWNER_ACCOUNT, android.provider.CalendarContract.Calendars.CALENDAR_DISPLAY_NAME}, null, null, null)) {
                while (q != null && q.moveToNext()) {
                    String ow = String.valueOf(q.getString(1)).toLowerCase(java.util.Locale.ROOT), nm = String.valueOf(q.getString(2)).toLowerCase(java.util.Locale.ROOT);
                    if (ow.contains("#holiday@") || ow.contains("holiday@group") || nm.contains("holiday") || nm.contains("휴일") || nm.contains("祝日") || nm.contains("祝祭日")) holCal.add(q.getLong(0));
                }
            } catch (Exception ignored) {}
            android.net.Uri.Builder ub = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(ub, a.getTimeInMillis() - 86400000L); android.content.ContentUris.appendId(ub, z.getTimeInMillis() + 86400000L);
            try (android.database.Cursor c = getContentResolver().query(ub.build(),
                    new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY, android.provider.CalendarContract.Instances.CALENDAR_ID, android.provider.CalendarContract.Instances.UID_2445, android.provider.CalendarContract.Instances.VISIBLE},
                    null, null, android.provider.CalendarContract.Instances.BEGIN + " ASC")) {
                while (c != null && c.moveToNext()) {
                    if (c.getLong(4) == mine) continue;
                    if (holCal.contains(c.getLong(4))) continue;
                    String uid = c.getString(5); if (uid != null && (uid.startsWith("vmb-") || uid.startsWith("vmbp-") || uid.startsWith("vmba-"))) continue;   // 우리 지출·약속 일정은 빼요 (약속은 앱이 따로 보여줘요)
                    if (c.getInt(6) == 0) continue;
                    boolean all = c.getInt(3) == 1; long bg = c.getLong(1), en = c.getLong(2);
                    if (all) { // 하루 종일 일정은 UTC 날짜 → 그날로
                        java.util.Calendar u = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")); u.setTimeInMillis(bg);
                        java.util.Calendar l = java.util.Calendar.getInstance(); l.clear(); l.set(u.get(java.util.Calendar.YEAR), u.get(java.util.Calendar.MONTH), u.get(java.util.Calendar.DATE));
                        long days = Math.max(1, (en - bg + 3600000L) / 86400000L);
                        for (int i = 0; i < days && i < 62; i++) { if (b.length() > 1) b.append(','); b.append("{\"t\":").append(jq(c.getString(0))).append(",\"s\":").append(l.getTimeInMillis()).append(",\"a\":true}"); l.add(java.util.Calendar.DATE, 1); }
                    } else { if (b.length() > 1) b.append(','); b.append("{\"t\":").append(jq(c.getString(0))).append(",\"s\":").append(bg).append(",\"a\":false}"); }
                }
            }
        } catch (Exception ignored) {}
        return b.append(']').toString();
    }

    // ── 오늘 일정 (2026-12-12): 앱에서 잡은 약속을 캘린더에 넣고 지우기 (UID_2445 = vmbp-번호)
    private long calAddNow(String calId, String pid, String day, String tm, String title) { return calAddNow(calId, pid, day, tm, title, -1); }
    private long calAddNow(String calId, String pid, String day, String tm, String title, int alarmMin) {
        if (!calOk()) return -1;
        long cid = calIdOf(calId, true); if (cid < 0) return -1;
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.CalendarContract.Events.CALENDAR_ID, cid);
            v.put(android.provider.CalendarContract.Events.TITLE, title);
            if (tm != null && tm.matches("\\d{1,2}:\\d{2}")) {
                java.util.Calendar k = java.util.Calendar.getInstance(); k.clear();
                k.set(Integer.parseInt(day.substring(0, 4)), Integer.parseInt(day.substring(5, 7)) - 1, Integer.parseInt(day.substring(8, 10)), Integer.parseInt(tm.split(":")[0]), Integer.parseInt(tm.split(":")[1]));
                v.put(android.provider.CalendarContract.Events.DTSTART, k.getTimeInMillis()); v.put(android.provider.CalendarContract.Events.DTEND, k.getTimeInMillis() + 3600000L);
                v.put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().getID());
            } else {
                long st = utcDay(day);
                v.put(android.provider.CalendarContract.Events.DTSTART, st); v.put(android.provider.CalendarContract.Events.DTEND, st + 86400000L);
                v.put(android.provider.CalendarContract.Events.ALL_DAY, 1); v.put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, "UTC");
            }
            v.put(android.provider.CalendarContract.Events.UID_2445, "vmbp-" + pid);
            v.put(android.provider.CalendarContract.Events.HAS_ALARM, alarmMin > 0 ? 1 : 0);
            android.net.Uri r = getContentResolver().insert(android.provider.CalendarContract.Events.CONTENT_URI, v);
            if (r == null) return -1;
            long eid = Long.parseLong(r.getLastPathSegment());
            if (alarmMin > 0) try { // 사용자가 고른 약속만 알림 (캘린더 앱이 울림)
                android.content.ContentValues m = new android.content.ContentValues();
                m.put(android.provider.CalendarContract.Reminders.EVENT_ID, eid);
                m.put(android.provider.CalendarContract.Reminders.MINUTES, alarmMin);
                m.put(android.provider.CalendarContract.Reminders.METHOD, android.provider.CalendarContract.Reminders.METHOD_ALERT);
                getContentResolver().insert(android.provider.CalendarContract.Reminders.CONTENT_URI, m);
            } catch (Exception ignored) {}
            return eid;
        } catch (Exception e) { return -1; }
    }
    // ── 기념일: 해마다의 날짜를 하루 종일 일정으로 (UID vmba-번호-연도). 알림 1=당일 9시(9시 일정), 2=하루 전 9시, 3=3일 전 9시, 4=일주일 전 9시
    private void annDelNow(String aid) {
        if (!calOk()) return;
        try { getContentResolver().delete(android.provider.CalendarContract.Events.CONTENT_URI, android.provider.CalendarContract.Events.UID_2445 + " LIKE ?", new String[]{"vmba-" + aid + "-%"}); } catch (Exception ignored) {}
    }
    private void annSyncNow(String calId, String aid, String json, String title, int al) {
        if (!calOk()) return;
        annDelNow(aid);
        long cid = calIdOf(calId, true); if (cid < 0) return;
        try {
            org.json.JSONArray a = new org.json.JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                String day = a.getString(i);
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.CalendarContract.Events.CALENDAR_ID, cid);
                v.put(android.provider.CalendarContract.Events.TITLE, title);
                if (al == 1) {
                    java.util.Calendar k = java.util.Calendar.getInstance(); k.clear();
                    k.set(Integer.parseInt(day.substring(0, 4)), Integer.parseInt(day.substring(5, 7)) - 1, Integer.parseInt(day.substring(8, 10)), 9, 0);
                    v.put(android.provider.CalendarContract.Events.DTSTART, k.getTimeInMillis()); v.put(android.provider.CalendarContract.Events.DTEND, k.getTimeInMillis() + 1800000L);
                    v.put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().getID());
                } else {
                    long st = utcDay(day);
                    v.put(android.provider.CalendarContract.Events.DTSTART, st); v.put(android.provider.CalendarContract.Events.DTEND, st + 86400000L);
                    v.put(android.provider.CalendarContract.Events.ALL_DAY, 1); v.put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, "UTC");
                }
                v.put(android.provider.CalendarContract.Events.UID_2445, "vmba-" + aid + "-" + day.substring(0, 4));
                int min = al == 1 ? 0 : al == 2 ? 900 : al == 3 ? 3780 : al == 4 ? 9540 : -1;
                v.put(android.provider.CalendarContract.Events.HAS_ALARM, min >= 0 ? 1 : 0);
                android.net.Uri r = getContentResolver().insert(android.provider.CalendarContract.Events.CONTENT_URI, v);
                if (r != null && min >= 0) try {
                    android.content.ContentValues m = new android.content.ContentValues();
                    m.put(android.provider.CalendarContract.Reminders.EVENT_ID, Long.parseLong(r.getLastPathSegment()));
                    m.put(android.provider.CalendarContract.Reminders.MINUTES, min);
                    m.put(android.provider.CalendarContract.Reminders.METHOD, android.provider.CalendarContract.Reminders.METHOD_ALERT);
                    getContentResolver().insert(android.provider.CalendarContract.Reminders.CONTENT_URI, m);
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }
    private boolean calDelNow(long id) {
        try { return calOk() && getContentResolver().delete(android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, id), null, null) > 0; } catch (Exception e) { return false; }
    }

    // ── 캘린더 링크로 열기: https://moneybook-ai.domain00sw.workers.dev/m/2026-12-11 · moneybook://open/2026-12-11
    private volatile String pendDay = null;
    // ── 초대 링크로 열기: https://moneybook-ai.domain00sw.workers.dev/j/K7Q29M · moneybook://join/K7Q29M
    private volatile String pendJoin = null;
    private static String joinOf(Intent i) {
        try { if (i == null || i.getData() == null) return null; String t = i.getData().toString(); java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:/j/|join/)([A-Za-z0-9]{6})").matcher(t); return m.find() ? m.group(1).toUpperCase() : null; } catch (Exception e) { return null; }
    }
    private volatile boolean pendMic = false;
    private static boolean micOf(Intent i) { try { return i != null && i.getData() != null && "1".equals(i.getData().getQueryParameter("mic")); } catch (Exception e) { return false; } }
    private static String dayOf(Intent i) {
        try { if (i == null || i.getData() == null) return null; String t = i.getData().toString(); java.util.regex.Matcher m = java.util.regex.Pattern.compile("(20\\d{2}-\\d{2}-\\d{2})").matcher(t); return m.find() ? m.group(1) : null; } catch (Exception e) { return null; }
    }
    @Override
    protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); String jn = joinOf(i); if (jn != null) { pendJoin = jn; js("window.onJoin && window.onJoin()"); return; } String d = dayOf(i); if (d != null) { pendDay = d; pendMic = micOf(i); js("window.onOpenDay && window.onOpenDay()"); } }

    private void js(String code) { ui.post(() -> web.evaluateJavascript(code, null)); }
    private static String q(String t) { return t == null ? "null" : "\"" + t.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""; }

    // 다시 들을 때마다 '띵' 소리가 나지 않게 잠깐 소리 줄이기
    private void mute(boolean on) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            int d = on ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE;
            if (on == muted) return;
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, d, 0);
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, d, 0);
            muted = on;
        } catch (Exception ignored) {}
    }

    private void beginListen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "이 폰에서 음성 인식을 쓸 수 없어요. 연필 버튼으로 써 주세요", Toast.LENGTH_LONG).show();
            js("window.onVoiceState && window.onVoiceState('off')");
            return;
        }
        acc.setLength(0);
        pend = "";
        quietErr = 0;
        active = true;
        startedAt = System.currentTimeMillis();
        mute(true);
        js("window.onVoiceState && window.onVoiceState('on')");
        startOnce();
    }

    private SpeechRecognizer makeRec() {
        ComponentName g = googleService();   // 처음 구글 음성 창과 같은 '구글' 인식기를 씀 (폰 기본 인식기는 한국어 금액을 잘 틀림)
        return g != null ? SpeechRecognizer.createSpeechRecognizer(this, g) : SpeechRecognizer.createSpeechRecognizer(this);
    }

    // 앱이 화면에 나오면 인식기를 미리 만들어 둠 → 말하기를 눌렀을 때 바로 들음
    private void warmUp() {
        try {
            if (warm != null || active) return;
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
            warm = makeRec();
        } catch (Exception ignored) { warm = null; }
    }

    private void startOnce() {
        if (!active) return;
        try {
            if (rec != null) { rec.destroy(); rec = null; }
            if (warm != null) { rec = warm; warm = null; } else rec = makeRec();
            rec.setRecognitionListener(listener);
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false);
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                ArrayList<String> bias = new ArrayList<>(java.util.Arrays.asList("원", "만원", "천원", "만 원", "천 원", "백원", "반반", "썼어", "샀어", "결제", "스타벅스", "이마트", "쿠팡", "편의점", "택시", "점심", "저녁"));
                i.putExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, bias);
            }
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 6000);
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000);
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 10000);
            rec.startListening(i);
        } catch (Exception e) { restartSoon(400); }
    }

    private void restartSoon(long ms) {
        if (!active) return;
        if (System.currentTimeMillis() - startedAt > 3 * 60 * 1000) { stopListen(true); return; }   // 3분 넘으면 알아서 마무리
        ui.postDelayed(this::startOnce, ms);
    }

    // 후보 여러 개 중 금액(숫자·원·만·천)이 들어간 것을 먼저 고름
    private static String best(ArrayList<String> r) {
        if (r == null || r.isEmpty()) return "";
        for (String c : r) if (c != null && c.matches(".*([0-9]|원|만|천).*")) return c;
        return r.get(0);
    }

    private ComponentName googleService() {
        try {
            List<ResolveInfo> L = getPackageManager().queryIntentServices(new Intent("android.speech.RecognitionService"), 0);
            for (ResolveInfo ri : L) if (ri.serviceInfo != null && ri.serviceInfo.packageName.startsWith("com.google.android")) return new ComponentName(ri.serviceInfo.packageName, ri.serviceInfo.name);
        } catch (Exception ignored) {}
        return null;
    }


    private void stopListen(boolean deliver) {
        active = false;
        ui.removeCallbacksAndMessages(null);
        try { if (rec != null) { rec.cancel(); rec.destroy(); } } catch (Exception ignored) {}
        rec = null;
        mute(false);
        if (deliver) commitPend(); else pend = "";
        String t = acc.toString().trim();
        js("window.onVoiceState && window.onVoiceState('off')");
        if (deliver) js("window.onVoice && window.onVoice(" + q(t) + ")");
        ui.postDelayed(this::warmUp, 600);   // 다음 말하기를 위해 다시 준비
    }

    private final RecognitionListener listener = new RecognitionListener() {
        public void onReadyForSpeech(Bundle b) { js("window.onVoiceReady && window.onVoiceReady()"); }
        public void onBeginningOfSpeech() {}
        public void onRmsChanged(float v) { js("window.onVoiceLevel && window.onVoiceLevel(" + v + ")"); }
        public void onBufferReceived(byte[] b) {}
        public void onEndOfSpeech() {}
        public void onEvent(int t, Bundle b) {}
        public void onPartialResults(Bundle b) {
            ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String p = r != null && !r.isEmpty() ? r.get(0) : "";
            if (!p.trim().isEmpty()) pend = p;
            js("window.onVoicePartial && window.onVoicePartial(" + q((acc + " " + p).trim()) + ")");
        }
        public void onResults(Bundle b) {
            String p = best(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
            if (!p.trim().isEmpty()) pend = p;
            commitPend();
            js("window.onVoicePartial && window.onVoicePartial(" + q(acc.toString()) + ")");
            restartSoon(60);   // '완료'를 누를 때까지 계속 들어요
        }
        public void onError(int err) {
            if (!active) return;
            commitPend();
            js("window.onVoicePartial && window.onVoicePartial(" + q(acc.toString()) + ")");
            if (err == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { stopListen(false); return; }
            if (turnMode && (err == SpeechRecognizer.ERROR_NO_MATCH || err == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                if (acc.length() > 0) { stopListen(true); return; }          // 대답하고 조용해짐 → 넘김
                if (++quietErr >= 3) { stopListen(true); return; }         // 한참 아무 말 없음 → 빈 대답
            }
            restartSoon(err == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 600 : 200);   // 조용해서 끊겨도 다시 들어요
        }
    };

    class Bridge {
        // 한 줄이 끝났을 때 알려주기: "vibe" 짧은 진동 · "sound" 짧은 '똑' 소리
        @JavascriptInterface
        public void setLang(String l) { appLang = l; }

        @JavascriptInterface
        public String country() {   // 사는 나라 (유심 → 통신망 → 폰 지역 순서), 예: "US", "KR"
            try {
                android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE);
                if (tm != null) {
                    String c = tm.getSimCountryIso(); if (c != null && c.length() == 2) return c.toUpperCase(Locale.ROOT);
                    c = tm.getNetworkCountryIso(); if (c != null && c.length() == 2) return c.toUpperCase(Locale.ROOT);
                }
            } catch (Exception e) { }
            return Locale.getDefault().getCountry();
        }

        @JavascriptInterface
        public void buzz(final String mode) {
            runOnUiThread(() -> {
                try {
                    if ("vibe".equals(mode) || "both".equals(mode)) {
                        android.os.Vibrator v = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
                        if (v != null && v.hasVibrator()) v.vibrate(android.os.VibrationEffect.createOneShot(45, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                    }
                    if ("sound".equals(mode) || "both".equals(mode)) {
                        final android.media.ToneGenerator tg = new android.media.ToneGenerator(AudioManager.STREAM_ALARM, 35);   // 녹음 중엔 미디어·시스템 소리를 꺼 두므로 알람 소리 통로로, 작게
                        tg.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 70);
                        ui.postDelayed(() -> { try { tg.release(); } catch (Exception ignored) {} }, 400);
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void setBar(final String hex, final boolean light) { runOnUiThread(() -> MainActivity.this.setBar(hex, light)); }

        @JavascriptInterface
        public void listen(final String l) { runOnUiThread(() -> { lang = l == null || l.isEmpty() ? "ko-KR" : l; turnMode = false; beginListen(); }); }

        @JavascriptInterface
        public void ask(final String text, final String l) { runOnUiThread(() -> { lang = l == null || l.isEmpty() ? "ko-KR" : l; turnMode = true; say(text, true); }); }   // 물어본 뒤 듣기 (대화 모드)

        @JavascriptInterface
        public boolean isNight() { return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES; }

        @JavascriptInterface
        public void speak(final String text) { runOnUiThread(() -> say(text, false)); }

        @JavascriptInterface
        public void hush() { runOnUiThread(() -> { listenAfter = false; try { if (tts != null) tts.stop(); } catch (Exception ignored) {} }); }

        @JavascriptInterface
        public void done() { runOnUiThread(() -> stopListen(true)); }      // '완료' 버튼

        @JavascriptInterface
        public void cancel() { runOnUiThread(() -> { listenAfter = false; try { if (tts != null) tts.stop(); } catch (Exception ignored) {} stopListen(false); }); }   // '취소' 버튼

        @JavascriptInterface
        public String takeJoin() { String c = pendJoin; pendJoin = null; return c == null ? "" : c; }

        @JavascriptInterface
        public void shareText(final String text, final String pkg) {   // 초대 보내기: 나라별 메신저(카톡·라인·왓츠앱)가 있으면 바로, 없으면 공유 창
            runOnUiThread(() -> {
                Intent it = new Intent(Intent.ACTION_SEND); it.setType("text/plain"); it.putExtra(Intent.EXTRA_TEXT, text);
                if (pkg != null && !pkg.isEmpty()) { try { Intent p = new Intent(it); p.setPackage(pkg); startActivity(p); return; } catch (Exception ignored) {} }
                try { startActivity(Intent.createChooser(it, null)); } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void copy(final String text) { runOnUiThread(() -> { try { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("음성 머니북 백업", text)); } catch (Exception ignored) {} }); }

        @JavascriptInterface
        public String paste() { try { android.content.ClipboardManager c = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE); android.content.ClipData d = c.getPrimaryClip(); if (d == null || d.getItemCount() == 0) return ""; CharSequence t = d.getItemAt(0).coerceToText(MainActivity.this); return t == null ? "" : t.toString(); } catch (Exception e) { return ""; } }

        @JavascriptInterface
        public void saveFile(final String name, final String mime, final String text) { runOnUiThread(() -> MainActivity.this.saveFile(name, mime, text)); }

        @JavascriptInterface
        public void saveFileB64(final String name, final String mime, final String b64) { runOnUiThread(() -> { try { byte[] b = android.util.Base64.decode(b64, android.util.Base64.DEFAULT); MainActivity.this.saveFile(name, mime, null); pendBytes = b; } catch (Exception e) { js("window.onFileSaved && window.onFileSaved(false)"); } }); }

        @JavascriptInterface
        public void openFile() { runOnUiThread(MainActivity.this::openFile); }

        @JavascriptInterface
        public void receipt() { runOnUiThread(MainActivity.this::pickReceipt); }

        @JavascriptInterface
        public void annSync(String calId, String aid, String json, String title, int al) { new Thread(() -> annSyncNow(calId, aid, json, title, al)).start(); }
        @JavascriptInterface
        public void annDel(String aid) { new Thread(() -> annDelNow(aid)).start(); }
        @JavascriptInterface
        public String takePlanOps() { try { android.content.SharedPreferences sp = CalWidget.sp(MainActivity.this); String o = sp.getString("ops", "[]"); sp.edit().putString("ops", "[]").apply(); return o; } catch (Exception e) { return "[]"; } }
        @JavascriptInterface
        public boolean takeMic() { boolean b = pendMic; pendMic = false; return b; }
        @JavascriptInterface
        public void wgData(String json) { try { CalWidget.setData(MainActivity.this, json); } catch (Exception ignored) {} }
        @JavascriptInterface
        public boolean pinWidget() { return pinWidget2("s"); }
        @JavascriptInterface
        public int widgetCount() { try { return CalWidget.ids(MainActivity.this).length; } catch (Exception e) { return 0; } }
        @JavascriptInterface
        public void widgetStyle(String st) { try { CalWidget.setStyleAll(MainActivity.this, "f".equals(st) ? "f" : "s"); } catch (Exception ignored) {} }   // 이미 놓인 위젯 모양 바꾸기
        @JavascriptInterface
        public boolean pinWidget2(String st) {   // 고른 모양으로 홈 화면에 추가 (작게 5×2 · 크게 5×6)
            try { android.appwidget.AppWidgetManager m = getSystemService(android.appwidget.AppWidgetManager.class);
                if (m == null || !m.isRequestPinAppWidgetSupported()) return false;
                return m.requestPinAppWidget(new android.content.ComponentName(MainActivity.this, "f".equals(st) ? CalWidgetF.class : CalWidget.class), null, null);
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface
        public String takeDay() { String d = pendDay; pendDay = null; return d == null ? "" : d; }
        @JavascriptInterface
        public boolean calHas() { return calOk(); }
        @JavascriptInterface
        public void calPerm() { runOnUiThread(() -> { if (calOk()) js("window.onCalPerm && window.onCalPerm(true)"); else requestPermissions(new String[]{Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR}, REQ_CAL); }); }
        @JavascriptInterface
        public String calList() { return calListJson(); }
        @JavascriptInterface
        public void calSync(final String calId, final String want) { new Thread(() -> { synchronized (MainActivity.this) { calSyncNow(calId, want); } }).start(); }
        @JavascriptInterface
        public String calEvents(String from, String to) { return calEventsJson(from, to); }
        @JavascriptInterface
        public String calAdd(String calId, String pid, String day, String tm, String title) { return String.valueOf(calAddNow(calId, pid, day, tm, title)); }
        @JavascriptInterface
        public String calAdd2(String calId, String pid, String day, String tm, String title, String alarmMin) { int a = -1; try { a = Integer.parseInt(alarmMin); } catch (Exception ignored) {} return String.valueOf(calAddNow(calId, pid, day, tm, title, a)); }
        @JavascriptInterface
        public boolean calDel(String id) { try { return calDelNow(Long.parseLong(id)); } catch (Exception e) { return false; } }

        @JavascriptInterface
        public void backupNow() { try { new android.app.backup.BackupManager(MainActivity.this).dataChanged(); } catch (Exception ignored) {} }   // 구글 자동 백업에 "바뀐 게 있어요" 알리기 (다음 백업 때 올라감)
        @JavascriptInterface
        public void openUrl(final String u) { runOnUiThread(() -> { try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))); } catch (Exception ignored) {} }); }   // 앱 구매(플레이 스토어) 열기
        @JavascriptInterface
        public void toast(final String msg) { runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show()); }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req == REQ_CAL) { js("window.onCalPerm && window.onCalPerm(" + calOk() + ")"); return; }
        if (req != REQ_MIC) return;
        if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) beginListen();
        else { Toast.makeText(this, "마이크를 허용해야 말로 기록할 수 있어요", Toast.LENGTH_LONG).show(); js("window.onVoiceState && window.onVoiceState('off')"); }
    }

    @Override
    protected void onResume() { super.onResume(); ui.postDelayed(this::warmUp, 300); js("window.onCalResume && window.onCalResume()"); js("window.onPlanOps && window.onPlanOps()"); }
    @Override
    protected void onPause() { super.onPause(); try { if (warm != null) { warm.destroy(); warm = null; } } catch (Exception ignored) {} if (active) stopListen(true); try { if (tts != null) tts.stop(); } catch (Exception ignored) {} }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); js("window.onSystemTheme && window.onSystemTheme()"); }

    @Override
    protected void onDestroy() { try { if (tts != null) tts.shutdown(); } catch (Exception ignored) {} super.onDestroy(); }

    @Override
    public void onBackPressed() {
        if (active) { stopListen(false); return; }
        web.evaluateJavascript("window.onBack ? window.onBack() : false", v -> {
            if (!"true".equals(v)) MainActivity.super.onBackPressed();
        });
    }
}
