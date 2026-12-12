package com.ashu.mahi;
import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.webkit.*;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.Manifest;
import android.speech.*;
import android.speech.tts.*;
import android.media.*;
import java.util.*;

public class MainActivity extends Activity {
  static volatile long cmdAck = 0;
  WebView w;
  SpeechRecognizer sr;
  TextToSpeech tts;
  volatile AudioTrack cur;
  String pending = null;
  boolean loaded = false;

  public void onCreate(Bundle b) {
    super.onCreate(b);
    ArrayList<String> need = new ArrayList<String>();
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      need.add(Manifest.permission.RECORD_AUDIO);
    }
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
      need.add("android.permission.POST_NOTIFICATIONS");
    }
    if (!need.isEmpty()) {
      requestPermissions(need.toArray(new String[0]), 1);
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
    w.setWebViewClient(new WebViewClient() {
      public void onPageFinished(WebView v, String u) {
        loaded = true;
        runPending();
      }
    });
    w.addJavascriptInterface(new Bridge(), "Android");
    takeCmd(getIntent());
    w.loadUrl("file:///android_asset/index.html");
  }

  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    takeCmd(i);
  }

  void takeCmd(Intent i) {
    if (i == null) return;
    String c = i.getStringExtra("cmd");
    if (c != null) {
      i.removeExtra("cmd");
      pending = c;
      cmdAck = System.currentTimeMillis();
      if (loaded) runPending();
    }
  }

  void runPending() {
    if (pending != null && loaded) {
      String c = pending;
      pending = null;
      js("ask(" + org.json.JSONObject.quote(c) + ")");
    }
  }

  protected void onResume() {
    super.onResume();
    stopService(new Intent(this, ListenService.class));
  }

  protected void onPause() {
    super.onPause();
    try { if (sr != null) sr.cancel(); } catch (Exception e) {}
    SharedPreferences sp = getSharedPreferences("mahi", MODE_PRIVATE);
    if (sp.getBoolean("hey_on", false)
        && !ListenService.running
        && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
      try {
        Intent i = new Intent(this, ListenService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
      } catch (Exception e) {}
    }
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

  void dial(String n) {
    Intent i = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n)));
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(i);
  }

  class Bridge {
    @JavascriptInterface
    public void saveSettings(String key, String model, String lang) {
      getSharedPreferences("mahi", MODE_PRIVATE).edit()
        .putString("key", key.trim())
        .putString("model", model.trim())
        .putString("lang", lang.trim())
        .apply();
    }

    @JavascriptInterface
    public String heyState() {
      return getSharedPreferences("mahi", MODE_PRIVATE).getBoolean("hey_on", false) ? "on" : "off";
    }

    @JavascriptInterface
    public String overlayState() {
      try { return Settings.canDrawOverlays(MainActivity.this) ? "on" : "off"; } catch (Exception e) { return "off"; }
    }

    @JavascriptInterface
    public void overlaySettings() {
      try {
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
      } catch (Exception e) {}
    }

    @JavascriptInterface
    public String heySet(String on) {
      boolean b = on.trim().equals("on");
      if (b && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        runOnUiThread(new Runnable() {
          public void run() {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
          }
        });
        return "perm";
      }
      getSharedPreferences("mahi", MODE_PRIVATE).edit().putBoolean("hey_on", b).apply();
      if (!b) stopService(new Intent(MainActivity.this, ListenService.class));
      return b ? "on" : "off";
    }

    @JavascriptInterface
    public void open(String u) {
      try {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
      } catch (Exception e) {}
    }

    @JavascriptInterface
    public String openApp(String name) {
      try {
        PackageManager pm = getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN);
        q.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> l = pm.queryIntentActivities(q, 0);
        String n = name.toLowerCase().trim();
        ResolveInfo best = null;
        for (ResolveInfo r : l) {
          String lab = r.loadLabel(pm).toString().toLowerCase();
          if (lab.equals(n)) { best = r; break; }
          if (best == null && (lab.contains(n) || (lab.length() > 3 && n.contains(lab)))) best = r;
        }
        if (best == null) return "no";
        Intent i = pm.getLaunchIntentForPackage(best.activityInfo.packageName);
        if (i == null) return "no";
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        return "ok";
      } catch (Exception e) { return "no"; }
    }

    @JavascriptInterface
    public String call(final String who) {
      try {
        String digits = who.replaceAll("[^0-9+]", "");
        if (digits.length() >= 6) { dial(digits); return "ok"; }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
          runOnUiThread(new Runnable() {
            public void run() {
              requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 2);
            }
          });
          return "perm";
        }
        Cursor c = getContentResolver().query(
          ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
          new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
          ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
          new String[]{"%" + who + "%"}, null);
        if (c != null) {
          try {
            if (c.moveToFirst()) { dial(c.getString(0)); return "ok"; }
          } finally { c.close(); }
        }
      } catch (Exception e) {}
      return "no";
    }

    @JavascriptInterface
    public String alarm(String h, String m, String msg) {
      try {
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM);
        i.putExtra(AlarmClock.EXTRA_HOUR, Integer.parseInt(h.trim()));
        i.putExtra(AlarmClock.EXTRA_MINUTES, Integer.parseInt(m.trim()));
        i.putExtra(AlarmClock.EXTRA_MESSAGE, msg);
        i.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        return "ok";
      } catch (Exception e) { return "no"; }
    }

    @JavascriptInterface
    public String timer(String secs) {
      try {
        Intent i = new Intent(AlarmClock.ACTION_SET_TIMER);
        i.putExtra(AlarmClock.EXTRA_LENGTH, Integer.parseInt(secs.trim()));
        i.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        return "ok";
      } catch (Exception e) { return "no"; }
    }

    @JavascriptInterface
    public String torch(String on) {
      try {
        CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        for (String id : cm.getCameraIdList()) {
          CameraCharacteristics cc = cm.getCameraCharacteristics(id);
          Boolean f = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
          Integer lf = cc.get(CameraCharacteristics.LENS_FACING);
          if (f != null && f && lf != null && lf == CameraCharacteristics.LENS_FACING_BACK) {
            cm.setTorchMode(id, on.trim().equals("on"));
            return "ok";
          }
        }
      } catch (Exception e) {}
      return "no";
    }

    @JavascriptInterface
    public String volume(String dir) {
      try {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        int d = dir.trim().equals("up") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
        for (int k = 0; k < 3; k++) {
          am.adjustStreamVolume(AudioManager.STREAM_MUSIC, d, AudioManager.FLAG_SHOW_UI);
        }
        return "ok";
      } catch (Exception e) { return "no"; }
    }

    @JavascriptInterface
    public String settings(String which) {
      try {
        String a = Settings.ACTION_SETTINGS;
        String x = which.trim();
        if (x.equals("wifi")) a = Settings.ACTION_WIFI_SETTINGS;
        else if (x.equals("bluetooth")) a = Settings.ACTION_BLUETOOTH_SETTINGS;
        else if (x.equals("display")) a = Settings.ACTION_DISPLAY_SETTINGS;
        else if (x.equals("sound")) a = Settings.ACTION_SOUND_SETTINGS;
        Intent i = new Intent(a);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        return "ok";
      } catch (Exception e) { return "no"; }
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
