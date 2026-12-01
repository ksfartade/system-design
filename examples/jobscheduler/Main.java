// package jobscheduler;

import java.util.Comparator;
import java.util.PriorityQueue;
// import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Main {

    public static void main(String[] args)
            throws InterruptedException {

        JobScheduler scheduler = new JobScheduler();

        TaskManager taskManager =
                new TaskManager(scheduler);

        scheduler.start();

        taskManager.registerTask(
            "Task 1",
            15000,
            () -> System.out.println("Task 1 completed")
        );

        Thread.sleep(3000);

        taskManager.registerTask(
            "Task 2",
            2000,
            () -> System.out.println("Task 2 completed")
        );

        Thread.sleep(15000);

        scheduler.shutdown();
    }
}


class TaskManager {

    private final JobScheduler scheduler;

    public TaskManager(JobScheduler scheduler) {
        this.scheduler = scheduler;
    }

    public void registerTask(
            String name,
            long delay,
            Runnable action
    ) {

        Task task = new Task(name, delay, action);

        scheduler.addTask(task);
    }
}

class JobScheduler {

    private final Object lock = new Object();

    private final PriorityQueue<Task> pq =
            new PriorityQueue<>(
                Comparator.comparingLong(
                    task -> task.executionTime
                )
            );

    private final TaskExecutor executor =
            new TaskExecutor();

    private final Thread schedulerThread;

    private boolean running = true;

    public JobScheduler() {
        schedulerThread = new Thread(
                this::runScheduler,
                "scheduler-thread"
        );
    }

    public void start() {
        schedulerThread.start();
    }

    public void addTask(Task task) {

        synchronized (lock) {

            if (!running) {
                throw new IllegalStateException(
                    "Scheduler is stopped"
                );
            }

            pq.offer(task);

            System.out.println(
                "Task registered: " + task.name +
                " | Thread: " +
                Thread.currentThread().getName()
            );

            lock.notifyAll();
        }
    }

    private void runScheduler() {

        while (true) {

            Task task;

            synchronized (lock) {

                try {
                    while (true) {

                        if (!running) {
                            return;
                        }

                        if (pq.isEmpty()) {
                            System.out.println(
                                "Scheduler: Queue empty, waiting"
                            );

                            lock.wait();
                            continue;
                        }

                        long delay =
                            pq.peek().executionTime
                            - System.currentTimeMillis();

                        if (delay > 0) {

                            System.out.println(
                                "Scheduler waiting for " +
                                pq.peek().name +
                                " | Delay: " + delay + "ms"
                            );

                            lock.wait(delay);

                        } else {
                            task = pq.poll();
                            break;
                        }
                    }

                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }

            // Outside synchronized block
            executor.submitTask(task);
        }
    }

    public void shutdown() throws InterruptedException {

        synchronized (lock) {
            running = false;
            lock.notifyAll();
        }

        schedulerThread.join();

        executor.shutdown();
    }
}


class TaskExecutor{
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    public TaskExecutor(){
        
    }

    public void submitTask(Task task){
        pool.submit(() -> {
            System.out.println("Task submitted to the thread: " + Thread.currentThread().getName() + " Task name: " + task.name);

            task.action.run();
        });

    }

    public void shutdown(){
        System.out.println("Shutting down the pool..");
        pool.shutdown();
    }
}

class Task {
    final String name;
    final long executionTime;
    final Runnable action;

    public Task(String name, long delay, Runnable action) {
        this.name = name;
        this.executionTime =
                System.currentTimeMillis() + delay;
        this.action = action;
    }
}


