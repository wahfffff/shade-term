package android.view;

import android.graphics.Canvas;
import android.graphics.Rect;

/**
 * Compile-time stub for android.view.Surface.
 *
 * Android 15/16 moved Surface from android.graphics to android.view; the SDK
 * stub jar this builds against (android.jar, API 35) still only ships the old
 * android.graphics.Surface, which has no (SurfaceControl) constructor and is not
 * what the device loads.  Verified on the target: on SDK 36
 * `android.view.Surface` resolves and `android.graphics.Surface` does not.
 *
 * These declarations are compiled into a *library* jar placed in front of
 * android.jar, so R8 resolves the calls but emits nothing: the shipped dex
 * references the device's own class.  Only the four members Shade calls are
 * declared here, on purpose — a stub that invents API would compile and then
 * fail on the device.
 */
public class Surface {
    public Surface(SurfaceControl from) { }

    public Canvas lockCanvas(Rect dirty) { return null; }
    public void unlockCanvasAndPost(Canvas canvas) { }
    public void release() { }
    public boolean isValid() { return true; }
}
