package com.ashu.mahi;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;

public class Dsp {

  public static volatile double lastGain = 1;

  public static double rms(short[] b, int n) {
    if (n <= 0) return 0;
    double sum = 0;
    for (int i = 0; i < n; i++) sum += (double) b[i] * b[i];
    return Math.sqrt(sum / n);
  }

  public static class Vad {
    final int maxBytes;
    final long waitChunks;
    ArrayList<short[]> pre = new ArrayList<short[]>();
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    double floor = 40;
    boolean started = false;
    int silent = 0;
    int voiced = 0;
    long seen = 0;
    boolean done = false;
    boolean ok = false;
    public double maxRms = 0;
    public double thNow = 0;

    public Vad(int rate, long waitMs, long maxMs) {
      waitChunks = waitMs / 100;
      maxBytes = (int) (maxMs * rate * 2 / 1000);
    }

    void put(short[] b, int n) {
      for (int i = 0; i < n; i++) {
        bo.write(b[i] & 0xff);
        bo.write((b[i] >> 8) & 0xff);
      }
    }

    public boolean feed(short[] b, int n) {
      if (done) return true;
      seen++;
      double r = rms(b, n);
      double th = Math.max(floor * 2.5, 80);
      if (r > maxRms) maxRms = r;
      thNow = th;
      boolean loud = r > th;
      if (!started) {
        if (loud) {
          started = true;
          for (short[] p : pre) put(p, p.length);
          pre.clear();
          put(b, n);
          voiced = 1;
          silent = 0;
        } else {
          floor = floor * 0.95 + r * 0.05;
          short[] c = new short[n];
          System.arraycopy(b, 0, c, 0, n);
          pre.add(c);
          if (pre.size() > 3) pre.remove(0);
          if (seen > waitChunks) {
            done = true;
            ok = false;
          }
        }
      } else {
        put(b, n);
        if (loud) {
          voiced++;
          silent = 0;
        } else {
          silent++;
        }
        if (silent >= 9 || bo.size() >= maxBytes) {
          done = true;
          ok = voiced >= 4;
        }
      }
      return done;
    }

    public byte[] result() {
      if (!ok) return null;
      return amplify(bo.toByteArray());
    }
  }

  public static byte[] amplify(byte[] raw) {
    int ns = raw.length / 2;
    if (ns == 0) return raw;
    short[] s = new short[ns];
    double sumSq = 0;
    int peak = 1;
    for (int i = 0; i < ns; i++) {
      int v = (short) ((raw[2 * i] & 0xff) | (raw[2 * i + 1] << 8));
      s[i] = (short) v;
      sumSq += (double) v * v;
      if (Math.abs(v) > peak) peak = Math.abs(v);
    }
    double rmsAll = Math.sqrt(sumSq / ns);
    double gain = 3000.0 / Math.max(rmsAll, 1.0);
    gain = Math.min(gain, 30.0);
    gain = Math.min(gain, 30000.0 / peak);
    if (gain < 1.0) gain = 1.0;
    lastGain = gain;
    byte[] out = new byte[ns * 2];
    for (int i = 0; i < ns; i++) {
      int v = (int) Math.round(s[i] * gain);
      if (v > 32767) v = 32767;
      if (v < -32768) v = -32768;
      out[2 * i] = (byte) (v & 0xff);
      out[2 * i + 1] = (byte) ((v >> 8) & 0xff);
    }
    return out;
  }

  public static byte[] wav(byte[] pcm) {
    int len = pcm.length;
    ByteBuffer bb = ByteBuffer.allocate(44 + len).order(ByteOrder.LITTLE_ENDIAN);
    bb.put("RIFF".getBytes());
    bb.putInt(36 + len);
    bb.put("WAVE".getBytes());
    bb.put("fmt ".getBytes());
    bb.putInt(16);
    bb.putShort((short) 1);
    bb.putShort((short) 1);
    bb.putInt(16000);
    bb.putInt(32000);
    bb.putShort((short) 2);
    bb.putShort((short) 16);
    bb.put("data".getBytes());
    bb.putInt(len);
    bb.put(pcm);
    return bb.array();
  }
}
