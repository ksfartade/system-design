import  java.util.concurrent.*;;


public class ThreadPoolDemo {


    public static void main(String[] args) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            2, 
            4, 
            0L, 
            TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(2),
            new ThreadPoolExecutor.CallerRunsPolicy()
        );


        System.out.println("Submitting tasks to the queue...");

        for(int i=0; i<8; i++){
            int threadI = i;
            executor.submit(()-> {
                System.out.println("Thread started.. Id: "+threadI + " Name: " + Thread.currentThread().getName());

                try {
                    Thread.sleep(5*1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                System.out.println("Completed task: id: " + threadI);

            });
        }


        System.out.println("Active threads in executor:: " + executor.getActiveCount());

        System.out.println("active workers:: " + executor.getPoolSize());
        System.out.println("Waiting tasks in the queue: " + executor.getQueue().size());

        executor.shutdown();
    }
}
