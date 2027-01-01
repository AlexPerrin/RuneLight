package net.runelite.client.task;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import javax.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Replaces RuneLite's Scheduler (same name and methods): a plugin's @Schedule methods, called by reflection. RuneLite's own
 * makes a lambda of each through LambdaMetafactory, which Android has not.
 */
@Singleton
public class Scheduler {
    private static final Logger log = LoggerFactory.getLogger(Scheduler.class);

    private static final class Task {
        final Object object;
        final Method method;
        final Schedule schedule;
        Instant last = Instant.now();

        Task(Object object, Method method, Schedule schedule) {
            this.object = object;
            this.method = method;
            this.schedule = schedule;
            method.setAccessible(true);
        }
    }

    private final List<Task> tasks = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService executor;

    @Inject
    private Scheduler(ScheduledExecutorService executor) { this.executor = executor; }

    public <T> void register(T object) {
        for (Method m : object.getClass().getDeclaredMethods()) {
            Schedule s = m.getDeclaredAnnotation(Schedule.class);
            if (s != null) tasks.add(new Task(object, m, s));
        }
    }

    public <T> void unregister(T object) { tasks.removeIf(t -> t.object == object); }

    public void tick() {
        Instant now = Instant.now();
        for (Task t : tasks) {
            if (Duration.between(t.last, now).compareTo(Duration.of(t.schedule.period(), t.schedule.unit())) <= 0) continue;
            t.last = now;
            if (t.schedule.asynchronous()) executor.submit(() -> run(t));
            else run(t);
        }
    }

    private static void run(Task t) {
        try {
            t.method.invoke(t.object);
        } catch (InvocationTargetException e) {
            log.warn("error during scheduled task", e.getCause());
        } catch (Exception e) {
            log.warn("error invoking scheduled task", e);
        }
    }
}
