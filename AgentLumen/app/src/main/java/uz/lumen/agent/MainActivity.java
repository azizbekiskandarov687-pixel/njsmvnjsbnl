package uz.lumen.agent;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_AUDIO = 101;

    private WebView web;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private String pendingLang = "uz-UZ";
    private long lastRms = 0;
    private boolean speakStarted = false;
    private boolean ttsOk = false;
    private boolean finalized = true;
    private int pending = 0;
    private int utt = 0;
    private final Object lock = new Object();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#050A22"));
        getWindow().setNavigationBarColor(Color.parseColor("#050A22"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#050A22"));
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);

        web.addJavascriptInterface(new Bridge(), "LumenVoice");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if ("file".equals(u.getScheme())) {
                    return false;
                }
                startActivity(new Intent(Intent.ACTION_VIEW, u));
                return true;
            }
        });

        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                ttsReady = (status == TextToSpeech.SUCCESS);
                if (ttsReady) {
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String utteranceId) {
                            if (!speakStarted) {
                                speakStarted = true;
                                ev("tts-start", null, null);
                            }
                        }

                        @Override
                        public void onDone(String utteranceId) {
                            finishOne();
                        }

                        @Override
                        public void onError(String utteranceId) {
                            finishOne();
                        }
                    });
                }
            }
        });

        web.loadUrl("file:///android_asset/index.html");
    }

    // ---------- JS -> Java ----------
    private class Bridge {
        @JavascriptInterface
        public void listen(String lang) {
            startListen(lang);
        }

        @JavascriptInterface
        public void stopListen() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (recognizer != null) {
                        recognizer.stopListening();
                    }
                }
            });
        }

        @JavascriptInterface
        public void cancelListen() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (recognizer != null) {
                        recognizer.cancel();
                    }
                }
            });
        }

        @JavascriptInterface
        public void speak(String text, String lang) {
            startSpeak(text, lang, true);
            endSpeak();
        }

        @JavascriptInterface
        public void speakStream(String text, String lang, boolean first) {
            startSpeak(text, lang, first);
        }

        @JavascriptInterface
        public void speakEnd() {
            endSpeak();
        }

        @JavascriptInterface
        public void stopSpeak() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    haltSpeech();
                }
            });
        }

        @JavascriptInterface
        public boolean available() {
            return SpeechRecognizer.isRecognitionAvailable(MainActivity.this);
        }
    }

    // ---------- Java -> JS ----------
    private void ev(String type, String key, String value) {
        try {
            JSONObject o = new JSONObject();
            o.put("t", type);
            if (key != null) {
                o.put(key, value);
            }
            final String js = "window.onVoice && window.onVoice(" + o.toString() + ")";
            web.post(new Runnable() {
                @Override
                public void run() {
                    web.evaluateJavascript(js, null);
                }
            });
        } catch (JSONException ignored) {
        }
    }

    // ---------- Speech recognition ----------
    private void startListen(final String lang) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    pendingLang = lang;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
                    return;
                }
                if (!SpeechRecognizer.isRecognitionAvailable(MainActivity.this)) {
                    ev("error", "code", "-1");
                    return;
                }
                if (recognizer == null) {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(MainActivity.this);
                    recognizer.setRecognitionListener(listener);
                }
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
                i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                i.putExtra("android.speech.extra.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", 1100L);
                i.putExtra("android.speech.extra.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS", 900L);
                recognizer.startListening(i);
            }
        });
    }

    private final RecognitionListener listener = new RecognitionListener() {
        @Override
        public void onReadyForSpeech(Bundle params) {
            ev("listening", null, null);
        }

        @Override
        public void onBeginningOfSpeech() {
            ev("speech", null, null);
        }

        @Override
        public void onRmsChanged(float rmsdB) {
            long now = System.currentTimeMillis();
            if (now - lastRms > 90) {
                lastRms = now;
                ev("rms", "v", String.valueOf(rmsdB));
            }
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEndOfSpeech() {
            ev("end", null, null);
        }

        @Override
        public void onError(int error) {
            ev("error", "code", String.valueOf(error));
        }

        @Override
        public void onResults(Bundle results) {
            ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = (list != null && !list.isEmpty()) ? list.get(0) : "";
            ev("result", "text", text);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            ArrayList<String> list = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (list != null && !list.isEmpty()) {
                ev("partial", "text", list.get(0));
            }
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }
    };

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO) {
            boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (ok) {
                startListen(pendingLang);
            } else {
                ev("perm", "ok", "false");
            }
        }
    }

    // ---------- Text to speech ----------
    private String applyLanguage(String lang) {
        String[] chain = new String[]{lang, "tr-TR", "ru-RU", "en-US"};
        for (String c : chain) {
            int r = tts.setLanguage(Locale.forLanguageTag(c));
            if (r >= TextToSpeech.LANG_AVAILABLE) {
                return c;
            }
        }
        return "";
    }

    private ArrayList<String> chunks(String text) {
        ArrayList<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (String part : text.split("(?<=[.!?\\n])\\s*")) {
            if (cur.length() + part.length() > 350 && cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            cur.append(part).append(' ');
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }

    private void finishOne() {
        boolean done;
        synchronized (lock) {
            if (pending > 0) {
                pending--;
            }
            done = finalized && pending == 0;
        }
        if (done) {
            ev("tts-done", null, null);
        }
    }

    private void haltSpeech() {
        synchronized (lock) {
            pending = 0;
            finalized = true;
        }
        if (tts != null) {
            tts.stop();
        }
    }

    private void endSpeak() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                boolean done;
                synchronized (lock) {
                    finalized = true;
                    done = (pending == 0);
                }
                if (done) {
                    ev("tts-done", null, null);
                }
            }
        });
    }

    private void startSpeak(final String text, final String lang, final boolean first) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!ttsReady || tts == null) {
                    if (first) {
                        ev("tts-done", null, null);
                    }
                    return;
                }
                if (first) {
                    tts.stop();
                    synchronized (lock) {
                        pending = 0;
                        finalized = false;
                    }
                    speakStarted = false;
                    String used = applyLanguage(lang);
                    ttsOk = !used.isEmpty();
                    ev("tts-lang", "lang", used);
                    if (!ttsOk) {
                        synchronized (lock) {
                            finalized = true;
                        }
                        ev("tts-done", null, null);
                        return;
                    }
                }
                if (!ttsOk || text == null || text.trim().isEmpty()) {
                    return;
                }
                ArrayList<String> parts = chunks(text);
                for (int k = 0; k < parts.size(); k++) {
                    synchronized (lock) {
                        pending++;
                    }
                    int r = tts.speak(parts.get(k), TextToSpeech.QUEUE_ADD, null, "s" + (utt++));
                    if (r != TextToSpeech.SUCCESS) {
                        finishOne();
                    }
                }
            }
        });
    }

    // ---------- lifecycle ----------
    @Override
    protected void onPause() {
        super.onPause();
        if (recognizer != null) {
            recognizer.cancel();
        }
        haltSpeech();
    }

    @Override
    protected void onDestroy() {
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.lumenBack ? window.lumenBack() : false", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (!"true".equals(value)) {
                    MainActivity.super.onBackPressed();
                }
            }
        });
    }
}
