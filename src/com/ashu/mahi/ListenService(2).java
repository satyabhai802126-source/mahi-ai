package com.ashu.mahi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class ListenService extends Service {
  static boolean running = false;
  static boolean torchOn = false;
  SpeechRecognizer sr;
  TextToSpeech tts;
  boolean ttsReady = false;
  boolean speaking = false;
  boolean busy = false;
  long awaitUntil = 0;
  View ov;
  Handler h = new Handler(Looper.getMainLooper());
  String[] WAKE = {"\u092e\u093e\u0939\u0940", "\u092e\u093e\u0939\u093f", "\u092e\u0939\u093f", "\u092e\u0939\u0940\u0902", "mahi", "maahi", "mahee"};
  String PERSONA = "You are Mahi, a sweet and caring friend and voice assistant made by Ashu Pandit. Reply in the language the user spoke: Hindi in Devanagari script, or Bhojpuri or English if they used it. Use only 1 or 2 short sentences. Never use markdown, asterisks or emojis. You are an AI, not a human, and you are a good friend, not a romantic partner.";

  Runnable lr = new Runnable() {
    public void run() { listen(); }
  };

  public IBinder onBind(Intent in) { return null; }

  public int onStartCommand(Intent in, int fl, int sid) {
    if (in != null && "stop".equals(in.getAction())) {
      stopSelf();
      return START_NOT_STICKY;
    }
    if (!running) {
      running = true;
      startFg();
      ensureOverlay();
      tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
        public void onInit(int st) {
          ttsReady = (st == TextToSpeech.SUCCESS);
          if (ttsReady) {
            tts.setPitch(1.1f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
              public void onStart(String id) {}
              public void onDone(String id) { speaking = false; relisten(500); }
              public void onError(String id) { speaking = false; relisten(500); }
            });
          }
          relisten(300);
        }
      });
    }
    return START_STICKY;
  }

  void startFg() {
    NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    String ch = "mahi_listen";
    if (Build.VERSION.SDK_INT >= 26) {
      nm.createNotificationChannel(new NotificationChannel(ch, "Mahi", NotificationManager.IMPORTANCE_LOW));
    }
    PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    Intent stIntent = new Intent(this, ListenService.class);
    stIntent.setAction("stop");
    PendingIntent stop = PendingIntent.getService(this, 1, stIntent, PendingIntent.FLAG_IMMUTABLE);
    Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, ch) : new Notification.Builder(this);
    b.setContentTitle("Mahi is listening");
    b.setContentText("Say Hey Mahi. Tap to open the app.");
    b.setSmallIcon(android.R.drawable.ic_btn_speak_now);
    b.setContentIntent(open);
    b.setOngoing(true);
    b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop);
    Notification n = b.build();
    if (Build.VERSION.SDK_INT >= 29) {
      startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
    } else {
      startForeground(1, n);
    }
  }

  void ensureOverlay() {
    if (ov != null) return;
    try {
      if (!Settings.canDrawOverlays(this)) return;
      WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
      WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT);
      lp.gravity = Gravity.TOP | Gravity.START;
      View v = new View(this);
      v.setBackgroundColor(0x01FFFFFF);
      wm.addView(v, lp);
      ov = v;
    } catch (Exception e) {
      ov = null;
    }
  }

  void removeOverlay() {
    try {
      if (ov != null) {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        wm.removeView(ov);
      }
    } catch (Exception e) {}
    ov = null;
  }

  String lang() {
    return getSharedPreferences("mahi", MODE_PRIVATE).getString("lang", "hi-IN");
  }

  void relisten(long ms) {
    h.removeCallbacks(lr);
    h.postDelayed(lr, ms);
  }

  void resetSr() {
    try { if (sr != null) sr.destroy(); } catch (Exception e) {}
    sr = null;
    relisten(2000);
  }

  void listen() {
    if (!running || speaking || busy) return;
    if (getSharedPreferences("mahi", MODE_PRIVATE).getString("stt", "g").equals("g")) {
      listenG();
      return;
    }
    try {
      if (sr == null) {
        sr = SpeechRecognizer.createSpeechRecognizer(this);
        sr.setRecognitionListener(new Heard());
      }
      Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
      i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
      i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang());
      i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
      sr.startListening(i);
    } catch (Exception e) {
      resetSr();
    }
  }

  void listenG() {
    if (Rec.busyRec) {
      relisten(300);
      return;
    }
    Rec.cancel = false;
    new Thread(new Runnable() {
      public void run() {
        byte[] pcm = Rec.capture(60000, 12000);
        if (!running) return;
        if (pcm == null) {
          h.post(new Runnable() {
            public void run() { relisten(200); }
          });
          return;
        }
        android.content.SharedPreferences sp = getSharedPreferences("mahi", MODE_PRIVATE);
        final String tx = Rec.transcribe(pcm, sp.getString("key", ""), sp.getString("model", ""), lang());
        h.post(new Runnable() {
          public void run() {
            if (!running) return;
            if (tx.length() == 0) {
              relisten(200);
              return;
            }
            ArrayList<String> a = new ArrayList<String>();
            a.add(tx);
            handle(a);
          }
        });
      }
    }).start();
  }

  int wakeEnd(String s) {
    String l = s.toLowerCase();
    int best = -1;
    int bestStart = 1 << 30;
    for (String w : WAKE) {
      int p = l.indexOf(w);
      if (p >= 0 && p < bestStart) {
        bestStart = p;
        best = p + w.length();
      }
    }
    return best;
  }

  void handle(ArrayList<String> a) {
    String t = (a != null && a.size() > 0) ? a.get(0) : "";
    if (t.trim().length() == 0) {
      relisten(300);
      return;
    }
    long now = System.currentTimeMillis();
    if (now < awaitUntil) {
      awaitUntil = 0;
      route(t);
      return;
    }
    String hit = null;
    int end = -1;
    if (a != null) {
      for (String s : a) {
        int p = wakeEnd(s);
        if (p >= 0) {
          hit = s;
          end = p;
          break;
        }
      }
    }
    if (hit == null) {
      relisten(200);
      return;
    }
    String rest = hit.substring(Math.min(end, hit.length())).replaceAll("^[\\s,.!?]+", "").trim();
    if (rest.length() >= 3) {
      route(rest);
    } else {
      awaitUntil = now + 9000;
      speak("\u0939\u093e\u0901, \u092c\u094b\u0932\u094b");
    }
  }

  boolean has(String l, String... ws) {
    for (String w : ws) {
      if (l.contains(w)) return true;
    }
    return false;
  }

  void route(String text) {
    String l = text.toLowerCase();
    if (has(l, "\u091f\u0949\u0930\u094d\u091a", "\u091f\u093e\u0930\u094d\u091a", "torch", "flashlight", "\u092b\u094d\u0932\u0948\u0936")) {
      boolean off = has(l, "\u092c\u0902\u0926", "\u092c\u0928\u094d\u0926", "\u092c\u0901\u0926", "\u092c\u0941\u091d\u093e", "band", "off", "\u0911\u092b", "\u0906\u092b", "\u0911\u092b\u093c", "stop", "\u0930\u094b\u0915");
      boolean on = has(l, "\u091c\u0932\u093e", "\u091a\u093e\u0932\u0942", "\u0911\u0928", "\u0906\u0928", " on", "start", "\u0936\u0941\u0930\u0942");
      boolean want = off ? false : (on ? true : !torchOn);
      boolean ok = torch(want);
      if (ok) torchOn = want;
      speak(ok ? (want ? "\u091f\u0949\u0930\u094d\u091a \u091c\u0932\u093e \u0926\u0940" : "\u091f\u0949\u0930\u094d\u091a \u092c\u0902\u0926 \u0915\u0930 \u0926\u0940") : "\u091f\u0949\u0930\u094d\u091a \u0928\u0939\u0940\u0902 \u091a\u0932 \u092a\u093e\u0908");
      return;
    }
    if (has(l, "\u0906\u0935\u093e\u091c\u093c", "\u0906\u0935\u093e\u091c", "volume", "\u0935\u0949\u0932\u094d\u092f\u0942\u092e")) {
      if (has(l, "\u092c\u0922\u093c\u093e", "\u092c\u0922\u093e", "\u0924\u0947\u091c", "\u091c\u093c\u094d\u092f\u093e\u0926\u093e", "\u091c\u094d\u092f\u093e\u0926\u093e", " up")) {
        vol(true);
        speak("\u0906\u0935\u093e\u091c\u093c \u092c\u0922\u093c\u093e \u0926\u0940");
        return;
      }
      if (has(l, "\u0915\u092e", "\u0918\u091f\u093e", "\u0927\u0940\u092e\u0940", "\u0927\u0940\u0930\u0947", "down")) {
        vol(false);
        speak("\u0906\u0935\u093e\u091c\u093c \u0915\u092e \u0915\u0930 \u0926\u0940");
        return;
      }
    }
    if (has(l, "\u0916\u094b\u0932", "open", "\u0913\u092a\u0928", "\u0913\u092a\u0947\u0928", "\u0905\u0932\u093e\u0930\u094d\u092e", "alarm", "\u091f\u093e\u0907\u092e\u0930", "timer", "\u0915\u0949\u0932", "call", "\u0921\u093e\u092f\u0932", "\u0938\u0947\u091f\u093f\u0902\u0917", "settings", "\u0935\u093e\u0908\u092b\u093e\u0908", "\u0935\u093e\u0908-\u092b\u093e\u0908", "wifi", "\u092c\u094d\u0932\u0942\u091f\u0942\u0925", "bluetooth", "\u092f\u0942\u091f\u094d\u092f\u0942\u092c", "youtube", "\u092f\u0942 \u091f\u094d\u092f\u0942\u092c", "\u092f\u0941\u091f\u0941\u092c", "\u092e\u0948\u092a", "\u0928\u0915\u094d\u0936\u093e", "\u0938\u0930\u094d\u091a", "search", "\u091a\u0932\u093e\u0913", "\u092c\u091c\u093e\u0913", "\u0917\u093e\u0928\u093e", "\u0917\u093e\u0928\u0947", "song", "play", "\u092a\u094d\u0932\u0947", "\u0935\u0940\u0921\u093f\u092f\u094b", "video", "\u092e\u0948\u0938\u0947\u091c", "\u092e\u0947\u0938\u0947\u091c", "message", "\u0938\u0902\u0926\u0947\u0936", "\u0935\u094d\u0939\u093e\u091f\u094d\u0938\u090f\u092a", "whatsapp", "\u092d\u0947\u091c")) {
      handoff(text);
      return;
    }
    ask(text);
  }

  boolean torch(boolean on) {
    try {
      CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
      for (String id : cm.getCameraIdList()) {
        CameraCharacteristics cc = cm.getCameraCharacteristics(id);
        Boolean f = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
        Integer lf = cc.get(CameraCharacteristics.LENS_FACING);
        if (f != null && f && lf != null && lf == CameraCharacteristics.LENS_FACING_BACK) {
          cm.setTorchMode(id, on);
          return true;
        }
      }
    } catch (Exception e) {}
    return false;
  }

  void vol(boolean up) {
    try {
      AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
      int d = up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
      for (int k = 0; k < 3; k++) {
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, d, 0);
      }
    } catch (Exception e) {}
  }

  void handoff(String text) {
    boolean can = false;
    try { can = Settings.canDrawOverlays(this); } catch (Exception e) {}
    if (!can) {
      speak("\u092a\u0939\u0932\u0947 \u092e\u093e\u0939\u0940 \u0915\u094b \u0926\u0942\u0938\u0930\u0947 \u0910\u092a \u0915\u0947 \u090a\u092a\u0930 \u0926\u093f\u0916\u0928\u0947 \u0915\u0940 \u0905\u0928\u0941\u092e\u0924\u093f \u0926\u094b");
      return;
    }
    ensureOverlay();
    final long sent = System.currentTimeMillis();
    try {
      Intent i = new Intent(this, MainActivity.class);
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
      i.putExtra("cmd", text);
      startActivity(i);
    } catch (Exception e) {
      speak("\u0910\u092a \u0928\u0939\u0940\u0902 \u0916\u0941\u0932 \u092a\u093e\u092f\u093e");
      return;
    }
    h.postDelayed(new Runnable() {
      public void run() {
        if (running && MainActivity.cmdAck < sent) {
          speak("\u0910\u092a \u0928\u0939\u0940\u0902 \u0916\u0941\u0932 \u092a\u093e\u092f\u093e\u0964 \u092b\u093c\u094b\u0928 \u0928\u0947 \u0930\u094b\u0915 \u0926\u093f\u092f\u093e \u0939\u0948");
        }
      }
    }, 3500);
    relisten(5000);
  }

  String readAll(InputStream is) throws Exception {
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    byte[] buf = new byte[4096];
    int n;
    while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
    return bo.toString("UTF-8");
  }

  void ask(final String q) {
    busy = true;
    new Thread(new Runnable() {
      public void run() {
        String ans;
        try {
          android.content.SharedPreferences sp = getSharedPreferences("mahi", MODE_PRIVATE);
          String key = sp.getString("key", "");
          String model = sp.getString("model", "");
          if (model.length() == 0) model = "gemini-3.5-flash-lite";
          if (key.length() == 0) {
            ans = "Please open the app and save your key first.";
          } else {
            URL u = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key);
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setDoOutput(true);
            JSONObject body = new JSONObject();
            body.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", PERSONA))));
            body.put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray().put(new JSONObject().put("text", q)))));
            OutputStream os = c.getOutputStream();
            os.write(body.toString().getBytes("UTF-8"));
            os.close();
            int code = c.getResponseCode();
            String s = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
            JSONObject j = new JSONObject(s);
            ans = j.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
          }
        } catch (Exception e) {
          ans = "Internet or key problem.";
        }
        final String fa = ans;
        h.post(new Runnable() {
          public void run() { busy = false; speak(fa); }
        });
      }
    }).start();
  }

  void speak(final String t) {
    h.post(new Runnable() {
      public void run() {
        Rec.cancel = true;
        busy = false;
        String c = t.replaceAll("[*_#`]", "").replaceAll("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]", "").trim();
        if (c.length() > 300) c = c.substring(0, 300);
        if (!ttsReady || c.length() == 0) {
          relisten(500);
          return;
        }
        speaking = true;
        try { if (sr != null) sr.cancel(); } catch (Exception e) {}
        tts.setLanguage(Locale.forLanguageTag(lang()));
        tts.speak(c, TextToSpeech.QUEUE_FLUSH, null, "u");
      }
    });
  }

  class Heard implements RecognitionListener {
    public void onResults(Bundle r) {
      handle(r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
    }
    public void onError(int e) {
      if (e == 9) {
        stopSelf();
        return;
      }
      if (e == 5 || e == 8) {
        resetSr();
        return;
      }
      relisten(300);
    }
    public void onReadyForSpeech(Bundle b) {}
    public void onBeginningOfSpeech() {}
    public void onRmsChanged(float v) {}
    public void onBufferReceived(byte[] b) {}
    public void onEndOfSpeech() {}
    public void onPartialResults(Bundle b) {}
    public void onEvent(int t, Bundle b) {}
  }

  public void onDestroy() {
    running = false;
    Rec.cancel = true;
    h.removeCallbacks(lr);
    removeOverlay();
    try { if (sr != null) sr.destroy(); } catch (Exception e) {}
    try { if (tts != null) { tts.stop(); tts.shutdown(); } } catch (Exception e) {}
    super.onDestroy();
  }
}
