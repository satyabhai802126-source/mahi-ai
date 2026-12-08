package com.ashu.mahi;
import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;
import android.content.Intent;
import android.net.Uri;
import android.Manifest;
import android.content.pm.PackageManager;
import android.speech.*;
import android.speech.tts.*;
import android.media.*;
import java.util.*;

public class MainActivity extends Activity {
  WebView w;
  SpeechRecognizer sr;
  TextToSpeech tts;
  volatile AudioTrack cur;

  public void onCreate(Bundle b) {
    super.onCreate(b);
    String p = Manifest.permission.RECORD_AUDIO;
    if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{p}, 1);
    }
    tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
      public void onInit(int st) {
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
          public void onStart(String id) { js("mouth(true)"); }
          public void onDone(String id) { js("mouth(false)"); }
          public void onError(String id) { js("mouth(false)"); }
        });
      }
    });
    w = new WebView(this);
    setContentView(w);
    WebSettings s = w.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    w.setWebChromeClient(new WebChromeClient());
    w.addJavascriptInterface(new Bridge(), "Android");
    w.loadUrl("file:///android_asset/index.html");
  }

  void js(final String c) {
    runOnUiThread(new Runnable() {
      public void run() { w.evaluateJavascript(c, null); }
    });
  }

  void stopPlay() {
    AudioTrack x = cur;
    cur = null;
    if (x != null) {
      try { x.stop(); } catch (Exception e) {}
      try { x.release(); } catch (Exception e) {}
    }
  }

  class Bridge {
    @JavascriptInterface
    public void open(String u) {
      try {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
      } catch (Exception e) {}
    }
    @JavascriptInterface
    public void call(String n) {
      try {
        startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + n)));
      } catch (Exception e) {}
    }
    @JavascriptInterface
    public void speak(final String t, final String lang) {
      runOnUiThread(new Runnable() {
        public void run() {
          tts.setLanguage(Locale.forLanguageTag(lang));
          tts.setPitch(1.1f);
          tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "m");
        }
      });
    }
    @JavascriptInterface
    public void stopAudio() {
      stopPlay();
      runOnUiThread(new Runnable() {
        public void run() {
          tts.stop();
          if (sr != null) sr.cancel();
        }
      });
    }
    @JavascriptInterface
    public void playAudio(final String b64, final String mime) {
      new Thread(new Runnable() {
        public void run() {
          try {
            stopPlay();
            byte[] d = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
            int rate = 24000;
            int off = 0;
            if (d.length > 44 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F') {
              rate = (d[24] & 255) | ((d[25] & 255) << 8) | ((d[26] & 255) << 16) | ((d[27] & 255) << 24);
              off = 44;
            } else if (mime != null && mime.contains("rate=")) {
              try {
                String r = mime.substring(mime.indexOf("rate=") + 5).replaceAll("[^0-9].*", "");
                rate = Integer.parseInt(r);
              } catch (Exception e) {}
            }
            int len = d.length - off;
            int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, len), AudioTrack.MODE_STATIC);
            cur = t;
            t.write(d, off, len);
            js("mouth(true)");
            t.play();
            long end = System.currentTimeMillis() + (long) (len / 2.0 / rate * 1000) + 300;
            while (System.currentTimeMillis() < end && cur == t) Thread.sleep(100);
            if (cur == t) {
              cur = null;
              t.release();
              js("mouth(false)");
            }
          } catch (Exception e) {
            js("mouth(false)");
          }
        }
      }).start();
    }
    @JavascriptInterface
    public void listen(final String lang) {
      runOnUiThread(new Runnable() {
        public void run() {
          if (sr == null) {
            sr = SpeechRecognizer.createSpeechRecognizer(MainActivity.this);
            sr.setRecognitionListener(new Heard());
          }
          Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
          i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
          i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
          sr.startListening(i);
        }
      });
    }
  }

  class Heard implements RecognitionListener {
    public void onResults(Bundle r) {
      ArrayList<String> a = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
      String t = (a != null && a.size() > 0) ? a.get(0) : "";
      js("onHeard(" + org.json.JSONObject.quote(t) + ")");
    }
    public void onError(int e) { js("onHeard('')"); }
    public void onReadyForSpeech(Bundle b) {}
    public void onBeginningOfSpeech() {}
    public void onRmsChanged(float v) {}
    public void onBufferReceived(byte[] b) {}
    public void onEndOfSpeech() {}
    public void onPartialResults(Bundle b) {}
    public void onEvent(int t, Bundle b) {}
  }
}
