package android.window;

import android.app.ActivityManager;
import android.view.SurfaceControl;
import java.util.List;

public class TaskOrganizer extends WindowOrganizer {
    public TaskOrganizer() {}
    public List<TaskAppearedInfo> registerOrganizer() { throw new RuntimeException(); }
    public void unregisterOrganizer() { throw new RuntimeException(); }
    public void copySplashScreenView(int taskId) {}
    public void onTaskAppeared(ActivityManager.RunningTaskInfo info, SurfaceControl leash) {}
    public void onTaskVanished(ActivityManager.RunningTaskInfo info) {}
    public void onTaskInfoChanged(ActivityManager.RunningTaskInfo info) {}
}
