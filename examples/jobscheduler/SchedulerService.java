package jobscheduler;

public class SchedulerService {

    private volatile boolean running = false;
    private Thread schedulerThread;

    public synchronized void start() {

        if (schedulerThread != null) {
            return;
        }

        running = true;

        schedulerThread = new Thread(
                this::runScheduler,
                "job-scheduler-thread"
        );

        schedulerThread.start();
    }

    private void runScheduler() {

        System.out.println(
                "Scheduler started: " +
                Thread.currentThread().getName()
        );

        try {
            while (running) {

                try {
                    System.out.println(
                            "Checking scheduled jobs..."
                    );

                    // Simulating waiting for next job
                    Thread.sleep(10000);

                } catch (InterruptedException e) {

                    if (!running) {
                        break;
                    }

                    System.out.println(
                            "Schedule changed. Rechecking..."
                    );
                }
            }
        } finally {
            running = false;
            System.out.println("Scheduler stopped");
        }
    }

    public synchronized void notifyScheduleChange() {

        if (running) {
            schedulerThread.interrupt();
        }
    }

    public synchronized void shutdown()
            throws InterruptedException {

        running = false;

        if (schedulerThread != null) {
            schedulerThread.interrupt();
            schedulerThread.join();
            schedulerThread = null;
        }
    }
}
