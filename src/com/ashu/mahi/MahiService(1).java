package com.ashu.mahi;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

public class MahiService extends AccessibilityService {
  static MahiService inst;
  static volatile long armedUntil = 0;
  long lastTry = 0;

  protected void onServiceConnected() {
    inst = this;
  }

  public void onAccessibilityEvent(AccessibilityEvent e) {
    long now = System.currentTimeMillis();
    if (armedUntil < now) return;
    CharSequence pk = e.getPackageName();
    if (pk == null || !pk.toString().startsWith("com.whatsapp")) return;
    if (now - lastTry < 300) return;
    lastTry = now;
    AccessibilityNodeInfo root = getRootInActiveWindow();
    if (root == null) return;
    AccessibilityNodeInfo n = findSend(root);
    if (n != null && click(n)) {
      armedUntil = 0;
    }
  }

  AccessibilityNodeInfo findSend(AccessibilityNodeInfo root) {
    String[] ids = {"com.whatsapp:id/send", "com.whatsapp.w4b:id/send"};
    for (String id : ids) {
      List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId(id);
      if (l != null && !l.isEmpty()) return l.get(0);
    }
    String[] names = {"send", "\u092d\u0947\u091c\u0947\u0902"};
    for (String s : names) {
      List<AccessibilityNodeInfo> m = root.findAccessibilityNodeInfosByText(s);
      if (m == null) continue;
      for (AccessibilityNodeInfo x : m) {
        CharSequence cd = x.getContentDescription();
        if (cd != null && cd.toString().trim().equalsIgnoreCase(s)) return x;
      }
    }
    return null;
  }

  boolean click(AccessibilityNodeInfo n) {
    AccessibilityNodeInfo c = n;
    while (c != null && !c.isClickable()) c = c.getParent();
    if (c == null) return false;
    return c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
  }

  public void onInterrupt() {}

  public boolean onUnbind(android.content.Intent i) {
    inst = null;
    return super.onUnbind(i);
  }

  public void onDestroy() {
    inst = null;
    super.onDestroy();
  }
}
