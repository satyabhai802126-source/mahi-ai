package com.ashu.mahi;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

public class Rec {
  static volatile boolean cancel = false;
  static volatile boolean busyRec = false;
  static volatile String lastErr = "";
  static volatile String lastInfo = "";

  static final String PROMPT = "Transcribe the speech in this audio exactly as spoken. The language is Hindi (write Hindi in Devanagari script), Bhojpuri or English. The speaker often says Hey Mahi (\u0939\u0947 \u092e\u093e\u0939\u0940) followed by a request. Output only the transcript and nothing else. If there is no clear human speech, output exactly [NONE].";

  static byte[] capture(long waitMs, long maxMs) {
    busyRec = true;
    AudioRecord ar = null;
    try {
      int rate = 16000;
      int chunk = rate / 10;
      int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
      ar = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, chunk * 8));
      if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
        lastErr = "mic busy";
        return null;
      }
      ar.startRecording();
      Dsp.Vad vad = new Dsp.Vad(rate, waitMs, maxMs);
      short[] buf = new short[chunk];
      while (!cancel) {
        int n = ar.read(buf, 0, chunk);
        if (n < 0) break;
        if (n == 0) continue;
        if (vad.feed(buf, n)) break;
      }
      byte[] res = vad.result();
      lastInfo = "max " + Math.round(vad.maxRms) + " / limit " + Math.round(vad.thNow) + (vad.ok ? " / gain x" + Math.round(Dsp.lastGain) : " / no speech");
      return res;
    } catch (Exception e) {
      lastErr = "mic error";
      return null;
    } finally {
      if (ar != null) {
        try { ar.stop(); } catch (Exception e) {}
        try { ar.release(); } catch (Exception e) {}
      }
      busyRec = false;
    }
  }

  static String readAll(InputStream is) throws Exception {
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    byte[] buf = new byte[4096];
    int n;
    while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
    return bo.toString("UTF-8");
  }

  static String transcribe(byte[] pcm, String key, String model, String lang) {
    lastErr = "";
    try {
      if (key == null || key.length() == 0) {
        lastErr = "API key missing";
        return "";
      }
      if (model == null || model.length() == 0) model = "gemini-3.5-flash-lite";
      String b64 = Base64.encodeToString(Dsp.wav(pcm), Base64.NO_WRAP);
      JSONObject p1 = new JSONObject().put("text", PROMPT);
      JSONObject inl = new JSONObject().put("mimeType", "audio/wav").put("data", b64);
      JSONObject p2 = new JSONObject().put("inlineData", inl);
      JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(p1).put(p2))));
      URL u = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key);
      HttpURLConnection c = (HttpURLConnection) u.openConnection();
      c.setRequestMethod("POST");
      c.setRequestProperty("Content-Type", "application/json");
      c.setConnectTimeout(10000);
      c.setReadTimeout(25000);
      c.setDoOutput(true);
      OutputStream os = c.getOutputStream();
      os.write(body.toString().getBytes("UTF-8"));
      os.close();
      int code = c.getResponseCode();
      String s = readAll(code < 400 ? c.getInputStream() : c.getErrorStream());
      JSONObject j = new JSONObject(s);
      if (j.has("error")) {
        lastErr = j.getJSONObject("error").optString("message", "error");
        return "";
      }
      String t = j.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim();
      if (t.indexOf("[NONE]") >= 0) return "";
      return t;
    } catch (Exception e) {
      lastErr = "network or key problem";
      return "";
    }
  }
}
