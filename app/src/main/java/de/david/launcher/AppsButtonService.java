package de.david.launcher;

import android.accessibilityservice.AccessibilityService;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Intercepts the Apps button on the remote and opens MyLauncher.
 * (Otherwise Sony sends the button to the Settings app, where nothing happens.)
 * Does not read any screen content, only this one button.
 */
public class AppsButtonService extends AccessibilityService {

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_ALL_APPS) return false;

        // Immediately on press, exactly like the Home button (same transition, no app-switch effect)
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
        return true; // Consume the button so the system doesn't handle it as well
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }
}
