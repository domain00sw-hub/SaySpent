package com.gigabill.sayspent;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_VOICE = 7;
    private WebView web;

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
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/app.html");
    }

    private void setBar(String hex, boolean light) {
        try {
            Window w = getWindow();
            w.setStatusBarColor(Color.parseColor(hex));
            w.setNavigationBarColor(Color.parseColor(hex));
            w.getDecorView().setSystemUiVisibility(light ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) : 0);
        } catch (Exception ignored) {}
    }

    class Bridge {
        @JavascriptInterface
        public void setBar(final String hex, final boolean light) { runOnUiThread(() -> MainActivity.this.setBar(hex, light)); }

        @JavascriptInterface
        public void listen(final String lang) {
            runOnUiThread(() -> {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang == null || lang.isEmpty() ? Locale.getDefault().toLanguageTag() : lang);
                i.putExtra(RecognizerIntent.EXTRA_PROMPT, "어디에 얼마 썼는지 말해 주세요");
                try { startActivityForResult(i, REQ_VOICE); }
                catch (Exception e) { Toast.makeText(MainActivity.this, "이 폰에서 음성 입력을 찾을 수 없어요", Toast.LENGTH_LONG).show(); web.evaluateJavascript("window.onVoice && window.onVoice(null)", null); }
            });
        }

        @JavascriptInterface
        public void toast(final String msg) { runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show()); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE) return;
        String text = null;
        if (res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) text = r.get(0);
        }
        String js = text == null ? "null" : ("\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\"");
        web.evaluateJavascript("window.onVoice && window.onVoice(" + js + ")", null);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.onBack ? window.onBack() : false", v -> {
            if (!"true".equals(v)) MainActivity.super.onBackPressed();
        });
    }
}
