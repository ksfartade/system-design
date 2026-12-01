import java.util.PriorityQueue;

public class WaitNotifyDemo {
    static Object lock = new Object();
    public static void main(String[] args) {
        System.out.println("Hii"); 
        SchedulerThread scheduler = new SchedulerThread(lock);
        scheduler.start();

        TaskManager taskManager = new TaskManager(scheduler, lock);
        taskManager.start();
    }
}

class SchedulerThread extends  Thread{
    private PriorityQueue<Integer> pq = new PriorityQueue<>();
    Object lock;
    public SchedulerThread(Object lock){
        this.lock = lock;
        for(int i=0; i<1000; i++){
            pq.add(i);
        }
    }

    @Override
    public void run() {
        synchronized(lock){
            if(pq.isEmpty()){
                System.out.println("No tasks present in the queue to schedule... Waiting for new tasks to register..");
                try {
                    lock.wait();
                } catch (Exception e) {
                    System.out.println("Received the itterup signal for new tasks added.. waking up man....");
                }
            }

            System.out.println("Checking the task for sheduling...");
            System.out.println("Sleepting now for 15 seconds... ");
            try {
                lock.wait(150 * 1000);
            } catch (Exception e) {
                System.out.println("Scheduler Woke up in exception....");
            }

        }
    }
}


class TaskManager extends  Thread{
    private PriorityQueue<Integer> pq = new PriorityQueue<>();
    private final SchedulerThread schedulerThread;
    private  Object lock;

    public TaskManager(SchedulerThread schedulerThread, Object lock){
        this.lock = lock;

        this.schedulerThread = schedulerThread;
        for(int i=0; i<1000; i++){
            pq.add(i);
        }
    }

    @Override
    public void run() {
        System.out.println("task manager sleepint for 5 seconds..");
        try {
            Thread.sleep(5 * 1000);
        } catch (Exception e) {
            System.out.println("Task manager Woke up in exception....");
        }

        System.out.println("Registering the task and waking the scheduler thread...");
        this.schedulerThread.interrupt();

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
