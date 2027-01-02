package javax.swing;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Android shim of javax.swing.Timer: tells its listeners on the event thread, and of ticks that thread has not come to, once. */
public class Timer implements java.io.Serializable {
    private static final ScheduledThreadPoolExecutor CLOCK = new ScheduledThreadPoolExecutor(1, r -> { Thread t = new Thread(r, "TimerQueue"); t.setDaemon(true); return t; });
    static { CLOCK.setRemoveOnCancelPolicy(true); }

    private final List<ActionListener> listeners = new CopyOnWriteArrayList<>();
    private int delay, initialDelay;
    private boolean repeats = true, coalesce = true;
    private String command;
    private ScheduledFuture<?> running;   // null: it does not run
    private Object run;                   // another with each start
    private boolean told;                 // a tick waits for the event thread

    public Timer(int delay, ActionListener listener) {
        this.delay = initialDelay = delay;
        addActionListener(listener);
    }

    public void addActionListener(ActionListener l) { if (l != null) listeners.add(l); }
    public void removeActionListener(ActionListener l) { listeners.remove(l); }
    public ActionListener[] getActionListeners() { return listeners.toArray(new ActionListener[0]); }

    public synchronized void start() {
        if (running != null) return;
        Object mine = run = new Object();
        told = false;
        schedule(mine, initialDelay);
    }
    private void schedule(Object mine, int in) { running = CLOCK.schedule(() -> tick(mine), Math.max(0, in), TimeUnit.MILLISECONDS); }

    private synchronized void tick(Object mine) {
        if (run != mine) return;
        if (repeats) schedule(mine, Math.max(1, delay));
        if (told && coalesce) return;
        told = true;
        SwingUtilities.invokeLater(() -> {
            synchronized (this) {
                if (run != mine) return;   // stopped since
                told = false;
                if (!repeats) running = null;
            }
            fireActionPerformed(new ActionEvent(this, 0, command, System.currentTimeMillis(), 0));
        });
    }
    protected void fireActionPerformed(ActionEvent e) { for (ActionListener l : listeners) l.actionPerformed(e); }

    public synchronized void stop() {
        if (running != null) running.cancel(false);
        running = null;
        run = null;
    }
    public synchronized void restart() { stop(); start(); }
    public synchronized boolean isRunning() { return running != null; }

    public synchronized void setDelay(int delay) { this.delay = delay; }
    public synchronized int getDelay() { return delay; }
    public synchronized void setInitialDelay(int delay) { initialDelay = delay; }
    public synchronized int getInitialDelay() { return initialDelay; }
    public synchronized void setRepeats(boolean on) { repeats = on; }
    public synchronized boolean isRepeats() { return repeats; }
    public synchronized void setCoalesce(boolean on) { coalesce = on; }
    public synchronized boolean isCoalesce() { return coalesce; }
    public void setActionCommand(String command) { this.command = command; }
    public String getActionCommand() { return command; }
}
