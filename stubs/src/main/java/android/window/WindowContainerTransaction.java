package android.window;

import android.graphics.Rect;

public final class WindowContainerTransaction {
    public WindowContainerTransaction() {}
    public WindowContainerTransaction setBounds(WindowContainerToken t, Rect bounds) { throw new RuntimeException(); }
    public WindowContainerTransaction setWindowingMode(WindowContainerToken t, int mode) { throw new RuntimeException(); }
    public WindowContainerTransaction reorder(WindowContainerToken t, boolean onTop) { throw new RuntimeException(); }
    public WindowContainerTransaction reparent(WindowContainerToken child, WindowContainerToken parent, boolean onTop) { throw new RuntimeException(); }
}
