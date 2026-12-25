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
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    Rec.cancel = true;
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

  void listenG(final String lang) {
    if (Rec.busyRec) {
      js("onHeard('')");
      return;
    }
    Rec.cancel = false;
    final SharedPreferences sp = getSharedPreferences("mahi", MODE_PRIVATE);
    new Thread(new Runnable() {
      public void run() {
        Rec.lastInfo = "";
        byte[] pcm = Rec.capture(9000, 15000);
        js("onLevel(" + org.json.JSONObject.quote(Rec.lastInfo) + ")");
        if (pcm == null) {
          js("onHeard('')");
          return;
        }
        String t = Rec.transcribe(pcm, sp.getString("key", ""), sp.getString("model", ""), lang);
        if (t.length() == 0 && Rec.lastErr.length() > 0) {
          js("onSttErr(" + org.json.JSONObject.quote(Rec.lastErr) + ")");
        } else {
          js("onHeard(" + org.json.JSONObject.quote(t) + ")");
        }
      }
    }).start();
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
    Intent i = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null));
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(i);
  }

  static String skel(String s) {
    String fa = "\u0915\u0916\u0917\u0918\u091a\u091b\u091c\u091d\u091f\u0920\u0921\u0922\u0924\u0925\u0926\u0927\u0928\u0923\u092a\u092b\u092c\u092d\u092e\u092f\u0930\u0932\u0935\u0936\u0937\u0938\u0939\u0958\u0959\u095a\u095b\u095c\u095d\u095e\u095f\u0901\u0902";
    String ta = "kkggkkggttddttddnnppbbmyrlvsssh" + "kkggddpy" + "nn";
    StringBuilder o = new StringBuilder();
    String l = s.toLowerCase();
    for (int i = 0; i < l.length(); i++) {
      char c = l.charAt(i);
      int p = fa.indexOf(c);
      String m;
      if (p >= 0) {
        m = String.valueOf(ta.charAt(p));
      } else if (c >= 'a' && c <= 'z') {
        if (c == 'x') m = "ks";
        else if (c == 'c' || c == 'q') m = "k";
        else if (c == 'w') m = "v";
        else if (c == 'f') m = "p";
        else if (c == 'z' || c == 'j') m = "g";
        else m = String.valueOf(c);
      } else {
        continue;
      }
      for (int k = 0; k < m.length(); k++) {
        char ch = m.charAt(k);
        if ("aeiouhy".indexOf(ch) >= 0) continue;
        if (o.length() > 0 && o.charAt(o.length() - 1) == ch) continue;
        o.append(ch);
      }
    }
    return o.toString();
  }

  static int lev(String a, String b) {
    int[] p = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) p[j] = j;
    for (int i = 1; i <= a.length(); i++) {
      int prev = p[0];
      p[0] = i;
      for (int j = 1; j <= b.length(); j++) {
        int t = p[j];
        int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
        p[j] = Math.min(Math.min(p[j] + 1, p[j - 1] + 1), prev + cost);
        prev = t;
      }
    }
    return p[b.length()];
  }

  static int climit(int mx) {
    return mx <= 3 ? 1 : (mx <= 6 ? 2 : 3);
  }

  String[] findContact(String who) {
    String lw = who.toLowerCase().trim();
    String sw = skel(lw);
    String[] best = null;
    int bd = 99;
    int tie = 0;
    Cursor c = getContentResolver().query(
      ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
      new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
      null, null, null);
    if (c == null) return null;
    try {
      while (c.moveToNext()) {
        String nm = c.getString(0);
        String no = c.getString(1);
        if (nm == null || no == null) continue;
        String ln = nm.toLowerCase();
        if (lw.length() > 1 && ln.contains(lw)) return new String[]{nm, no, "strong"};
        if (sw.length() < 1) continue;
        ArrayList<String> cand = new ArrayList<String>();
        cand.add(ln);
        for (String tk : ln.split("\\s+")) {
          if (tk.length() > 1) cand.add(tk);
        }
        for (String cd : cand) {
          String sc = skel(cd);
          if (sc.length() < 1) continue;
          int d = lev(sw, sc);
          int mx = Math.max(sw.length(), sc.length());
          if (d > climit(mx)) continue;
          if (d < bd) {
            bd = d;
            tie = 0;
            best = new String[]{nm, no, d == 0 ? "strong" : "weak"};
          } else if (d == bd && best != null && !nm.equals(best[0])) {
            tie++;
          }
        }
      }
    } finally {
      c.close();
    }
    if (best != null && tie > 0) best[2] = "weak";
    return best;
  }

  String placeCall(String number, String name, boolean direct) {
    boolean can = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
    if (direct && !can) {
      runOnUiThread(new Runnable() {
        public void run() {
          requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 3);
        }
      });
      return "perm";
    }
    if (direct) {
      Intent i = new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null));
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      startActivity(i);
      return "called:" + name;
    }
    dial(number);
    return "dial:" + name;
  }

  String ytFirstId(String query) {
    try {
      URL u = new URL("https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(query, "UTF-8") + "&sp=EgIQAQ%3D%3D");
      HttpURLConnection c = (HttpURLConnection) u.openConnection();
      c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36");
      c.setRequestProperty("Accept-Language", "en-US,en;q=0.9,hi;q=0.8");
      c.setConnectTimeout(8000);
      c.setReadTimeout(10000);
      InputStream is = c.getInputStream();
      ByteArrayOutputStream bo = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = is.read(buf)) > 0) {
        bo.write(buf, 0, n);
        if (bo.size() > 1500000) break;
      }
      String s = bo.toString("UTF-8");
      Matcher m = Pattern.compile("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"").matcher(s);
      if (m.find()) return m.group(1);
      m = Pattern.compile("\"videoId\":\"([A-Za-z0-9_-]{11})\"").matcher(s);
      if (m.find()) return m.group(1);
    } catch (Exception e) {}
    return "";
  }

  class Bridge {
    @JavascriptInterface
    public void saveSettings(String key, String model, String lang, String stt) {
      String sm = stt.trim().equals("s") ? "s" : "g";
      getSharedPreferences("mahi", MODE_PRIVATE).edit()
        .putString("key", key.trim())
        .putString("model", model.trim())
        .putString("lang", lang.trim())
        .putString("stt", sm)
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
          if (best == null && n.length() > 1 && (lab.contains(n) || (lab.length() > 3 && n.contains(lab)))) best = r;
        }
        if (best == null) {
          String sn = skel(n);
          if (sn.length() >= 2) {
            int bd = 99;
            for (ResolveInfo r : l) {
              String sl = skel(r.loadLabel(pm).toString());
              if (sl.length() < 2) continue;
              int d = lev(sn, sl);
              int mx = Math.max(sn.length(), sl.length());
              int lm = mx <= 3 ? 0 : (mx <= 5 ? 1 : (mx <= 8 ? 2 : 3));
              if (d <= lm && d < bd) { bd = d; best = r; }
            }
          }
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
        if (digits.length() >= 6) return placeCall(digits, digits, true);
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
          runOnUiThread(new Runnable() {
            public void run() {
              requestPermissions(new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE}, 2);
            }
          });
          return "perm";
        }
        String[] hit = findContact(who);
        if (hit == null) return "no";
        return placeCall(hit[1], hit[0], hit[2].equals("strong"));
      } catch (Exception e) { return "no"; }
    }

    @JavascriptInterface
    public void ytPlay(final String query) {
      new Thread(new Runnable() {
        public void run() {
          String id = ytFirstId(query);
          Uri uri = id.length() == 11
            ? Uri.parse("https://www.youtube.com/watch?v=" + id)
            : Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query));
          Intent i = new Intent(Intent.ACTION_VIEW, uri);
          i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          try {
            i.setPackage("com.google.android.youtube");
            startActivity(i);
          } catch (Exception e) {
            try {
              i.setPackage(null);
              startActivity(i);
            } catch (Exception e2) {}
          }
        }
      }).start();
    }

    @JavascriptInterface
    public String contactInfo(String who) {
      try {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
          runOnUiThread(new Runnable() {
            public void run() {
              requestPermissions(new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE}, 2);
            }
          });
          return "perm";
        }
        String[] hit = findContact(who);
        if (hit == null) return "no";
        return hit[0] + "|" + hit[1] + "|" + hit[2];
      } catch (Exception e) { return "no"; }
    }

    @JavascriptInterface
    public String accessState() {
      return MahiService.inst != null ? "on" : "off";
    }

    @JavascriptInterface
    public String sendWa(String number, String text, String auto) {
      try {
        String d = number.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.length() == 11 && d.startsWith("0")) d = d.substring(1);
        if (d.length() == 10) d = "91" + d;
        Uri uri = Uri.parse("https://wa.me/" + d + "?text=" + Uri.encode(text));
        Intent i = new Intent(Intent.ACTION_VIEW, uri);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (auto.equals("1")) MahiService.armedUntil = System.currentTimeMillis() + 25000;
        String[] pk = {"com.whatsapp", "com.whatsapp.w4b"};
        for (String p : pk) {
          try {
            i.setPackage(p);
            startActivity(i);
            return "ok";
          } catch (Exception e) {}
        }
        MahiService.armedUntil = 0;
        return "noapp";
      } catch (Exception e) { return "noapp"; }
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
      Rec.cancel = true;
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
      if (getSharedPreferences("mahi", MODE_PRIVATE).getString("stt", "g").equals("g")) {
        listenG(lang);
        return;
      }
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
