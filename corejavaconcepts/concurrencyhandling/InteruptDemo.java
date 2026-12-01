import java.time.LocalTime;
import java.util.PriorityQueue;



public class InteruptDemo {
    public static void main(String[] args) {
        SchedulerThread scheduler = new SchedulerThread();
        scheduler.start();

        TaskManager taskManager = new TaskManager(scheduler);
        taskManager.start();

    }
}


class SchedulerThread extends  Thread{
    private PriorityQueue<Integer> pq = new PriorityQueue<>();
    public SchedulerThread(){
        for(int i=0; i<1000; i++){
            pq.add(i);
        }
    }

    @Override
    public void run() {
        while(true){
            System.out.println("Checking the task for sheduling...");
            System.out.println("Sleepting now for 15 seconds... ");
            try {
                Thread.sleep(150 * 1000);
            } catch (Exception e) {
                System.out.println("Scheduler Woke up in exception....");
            }

        }
    }
}


class TaskManager extends  Thread{
    private PriorityQueue<Integer> pq = new PriorityQueue<>();
    private final SchedulerThread schedulerThread;

    public TaskManager(SchedulerThread schedulerThread){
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
