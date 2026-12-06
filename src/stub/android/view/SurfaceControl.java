package android.view;

import android.graphics.Rect;

/** Compile-time stub for the platform's hidden SurfaceControl API.
 *  Never shipped: R8 is given this only as a library so the references
 *  resolve, and the device supplies the real class at runtime. */
public class SurfaceControl {
    public SurfaceControl() { }

    public static class Builder {
        public Builder() { }
        public Builder setName(String name) { return this; }
        public Builder setBufferSize(int w, int h) { return this; }
        public Builder setFormat(int format) { return this; }
        public Builder setHidden(boolean hidden) { return this; }
        public Builder setOpaque(boolean opaque) { return this; }
        public Builder setFlags(int flags) { return this; }
        public Builder setParent(SurfaceControl parent) { return this; }
        public Builder setMetadata(int key, long value) { return this; }
        public SurfaceControl build() { return null; }
    }

    public static class Transaction implements AutoCloseable {
        public Transaction() { }
        public Transaction addChild(SurfaceControl parent, SurfaceControl child) { return this; }
        public Transaction remove(SurfaceControl sc) { return this; }
        public Transaction reparent(SurfaceControl child, SurfaceControl newParent) { return this; }
        public Transaction setLayer(SurfaceControl sc, int layer) { return this; }
        public Transaction setPosition(SurfaceControl sc, float x, float y) { return this; }
        public Transaction setSize(SurfaceControl sc, int w, int h) { return this; }
        public Transaction setBufferSize(SurfaceControl sc, int w, int h) { return this; }
        public Transaction setMatrix(SurfaceControl sc, float dsdx, float dtdx, float dtdy, float dsdy) { return this; }
        public Transaction setAlpha(SurfaceControl sc, float alpha) { return this; }
        public Transaction setCrop(SurfaceControl sc, Rect crop) { return this; }
        public Transaction setVisibility(SurfaceControl sc, boolean visible) { return this; }
        public Transaction setFlags(SurfaceControl sc, int flags, int mask) { return this; }
        public Transaction show(SurfaceControl sc) { return this; }
        public Transaction hide(SurfaceControl sc) { return this; }
        public void apply() { }
        public void close() { }
    }

    public void release() { }
    public boolean isValid() { return true; }
}