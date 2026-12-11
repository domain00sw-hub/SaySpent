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
    private boolean ko() { String l = appLang != null ? appLang : Locale.getDefault().getLanguage(); return "ko".equals(l); }

    private static final int REQ_MIC = 8;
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
                .addOnFailureListener(e -> js("window.onReceipt && window.onReceipt(null)"));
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
                    .setPositiveButton(ko() ? "확인" : "OK", (d, w) -> r.confirm()).setNegativeButton(ko() ? "취소" : "Cancel", (d, w) -> r.cancel())
                    .setOnCancelListener(d -> r.cancel()).show();
                return true;
            }
            @Override public boolean onJsAlert(WebView v, String url, String msg, final android.webkit.JsResult r) {
                new android.app.AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton(ko() ? "확인" : "OK", (d, w) -> r.confirm()).setOnCancelListener(d -> r.confirm()).show();
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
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
        public void toast(final String msg) { runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show()); }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req != REQ_MIC) return;
        if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) beginListen();
        else { Toast.makeText(this, "마이크를 허용해야 말로 기록할 수 있어요", Toast.LENGTH_LONG).show(); js("window.onVoiceState && window.onVoiceState('off')"); }
    }

    @Override
    protected void onResume() { super.onResume(); ui.postDelayed(this::warmUp, 300); }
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
