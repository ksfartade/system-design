// package concurrencyhandling;

// run file: java concurrencyhandling/ThreadLearning.java

import java.util.concurrent.atomic.AtomicInteger;

public class ThreadLearning {

    private static  int count =0;
    public static  synchronized void increment(){
        count = count + 1;
    }
    public static synchronized void decrement() {
        count--;
    }

    private static AtomicInteger atomicCount = new AtomicInteger(0);


    public static void main(String[] args) throws InterruptedException {
        Thread t1 = new Thread(() -> {
            System.out.println("Inside the first thread...");
            for(int i=0; i<10000; i++){
                // System.out.println(i);
            }
            System.out.println("Frist thread execution completed.");
        });

        Thread t2 = new Thread(() -> {
            System.out.println("Inside the Second thread...");
            for(int i=10; i<20000; i++){
                // System.out.println(i);
            }
            System.out.println("Second thread execution completed.");
        });

        // t1.start();
        // t2.start();
        // run method don't start a thread, it is just method calls run as regualr sequential execution.
        // t1.run();
        // t2.run();



        // threads creation by extending thread class
        class MyThread extends Thread{
            @Override 
            public void run(){
                System.out.println("Inside the exntended thread...");
            }
        }

        Thread t3 = new MyThread();
        // t3.run();



        // problem of int incrementing.
        // int count = 0;
        Thread t4 = new Thread(() -> {
            for(int i=0; i<10000; i++){
                increment();
            }
        });

        Thread t5 = new Thread(() -> {
            for(int i=0; i<10000; i++){
                decrement();
            }
        });    

        // t4.start();
        // t5.start();

        // t4.join();
        // t5.join();

        System.out.println("Count value after 2 threads execution:: " + count);



        // atomic int testing

        Thread at1 = new Thread(() -> {
            System.out.println("Updating atomic count in thread1...");

            for(int i=0; i<10000; i++){
                atomicCount.incrementAndGet();
            }
            System.out.println("completed atomic count update in thread1...");

        });

        Thread at2 = new Thread(() -> {
            System.out.println("Updating atomic count in thread2...");

            for(int i=0; i<10000; i++){
                atomicCount.incrementAndGet();
            }
            System.out.println("completed atomic count update in thread2...");

        });

        at1.start();
        at2.start();
        at1.join();
        at2.join();

        System.out.println("Atomic count value :: " + atomicCount);


    
    }
}
