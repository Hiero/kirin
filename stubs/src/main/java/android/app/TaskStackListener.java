package android.app;

public abstract class TaskStackListener {
    public TaskStackListener() {}
    public void onTaskDisplayChanged(int taskId, int newDisplayId) {}
}
