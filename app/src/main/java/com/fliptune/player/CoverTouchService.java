package com.fliptune.player;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Region;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import java.util.function.BooleanSupplier;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;

/** Optional, user-enabled, restricted to one reserved inert target in our own cover window. */
public final class CoverTouchService extends AccessibilityService {
    private static CoverTouchService instance;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean pending;
    private CoverPanel panel;
    private String lastMessage = "";
    static boolean connected() { return instance != null; }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        CoverDisplay.status(this, "Cover touch helper connected");
        CoverService.ensureStarted(this, false);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) { /* Do not inspect event content. */ }
    @Override public void onInterrupt() {}
    @Override public void onDestroy() {
        closePanel();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    static void tapOwnCover(CoverPlayerActivity owner, int displayId, int windowId, Rect target) {
        CoverTouchService svc = instance;
        if (svc != null) svc.tap(() -> owner.canAutoTouch(displayId), displayId, windowId, target);
    }

    static boolean showPanel(Display display) {
        CoverTouchService svc = instance;
        if (svc == null || !CoverService.running ||
                !CoverDisplay.isCover(display) || display.getState() != Display.STATE_ON) return false;
        svc.closePanel();
        try {
            svc.panel = new CoverPanel(svc, display);
            svc.lastMessage = "";
            svc.panel.show();
            return true;
        } catch (RuntimeException e) {
            svc.closePanel();
            CoverDisplay.status(svc, "Service overlay failed: " + e.getClass().getSimpleName());
            return false;
        }
    }

    static void hidePanel() {
        if(instance != null) instance.closePanel();
    }

    private void closePanel() {
        if(panel != null) {
            CoverPanel old = panel;
            panel = null;
            old.close();
        }
    }

    void tapPanel(CoverPanel owner, int displayId, int windowId, Rect target) {
        if (panel == owner) tap(() -> panel == owner && owner.canAutoTouch(),displayId,windowId,target);
    }

    private void reportOnce(String message) {
        if (!message.equals(lastMessage)) {
            lastMessage = message;
            CoverDisplay.status(this, message);
        }
    }

    private void tap(BooleanSupplier eligible, int displayId, int windowId, Rect target) {
        if (pending || displayId <= 0 || windowId < 0 || target.isEmpty() ||
                !eligible.getAsBoolean()) return;
        int x = target.centerX(), y = target.centerY();
        try {
            // Only inspect window IDs and regions, never read accessibility node text
            // or other app contents. Fail closed if the top touchable window at this
            // point is not our exact window, or if the display is absent.
            List<AccessibilityWindowInfo> windows = getWindowsOnAllDisplays().get(displayId);
            boolean verified = false;
            if (windows != null) for (AccessibilityWindowInfo w : windows) {
                Region region = new Region();
                w.getRegionInScreen(region);
                if (region.contains(x,y)) {
                    verified = w.getId() == windowId;
                    break;
                }
            }
            if (!verified || !eligible.getAsBoolean()) {
                reportOnce("Auto-touch paused: own window not verified on display " + displayId + " (windows " + (windows == null ? 0 : windows.size()) + ")");
                return;
            }
            Path path = new Path();
            path.moveTo(x,y);
            GestureDescription gesture = new GestureDescription.Builder()
                    .setDisplayId(displayId)
                    .addStroke(new GestureDescription.StrokeDescription(path,0,35))
                    .build();
            pending = true;
            boolean sent = dispatchGesture(gesture, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription g) {
                    pending = false;
                    reportOnce("Cover keep-awake touch completed");
                }
                @Override public void onCancelled(GestureDescription g) {
                    pending = false;
                    reportOnce("Cover keep-awake touch cancelled");
                }
            },handler);
            if (!sent) {
                pending = false;
                reportOnce("Android declined cover keep-awake touch");
            }
        } catch (RuntimeException e) {
            pending = false;
            reportOnce("Auto-touch unavailable: " + e.getClass().getSimpleName());
        }
    }
}
