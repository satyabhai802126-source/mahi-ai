package com.ashu.mahi;
import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

public class MahiService extends AccessibilityService {
  static MahiService inst;

  protected void onServiceConnected() {
    inst = this;
  }

  public void onAccessibilityEvent(AccessibilityEvent e) {}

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
