// package concurrencyhandling;

import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

//java concurrencyhandling/HashmapConcurrency.java

public class HashmapConcurrency {
    public static void main(String[] args) throws InterruptedException {
        System.out.println("hi");

        HashMap<String, Integer> map = new HashMap<>();
        
        String key = "user-1" ;
       
        
        // run 2-3 times, you will see both threads passed the condition and read 99 at a time. 
        map.put(key, 99);
        Thread t1 = new Thread(() -> {
            System.out.println("Inside thread1 for updating hashmap:: ");
            int limit = map.get(key);
            if(limit == 99){
                System.out.println("condition passed in thread1. ");

                map.put(key, limit+1);
            }
        });

        Thread t2 = new Thread(() -> {
            System.out.println("Inside thread2 for updating hashmap:: ");
            int limit = map.get(key);
            if(limit == 99){
                System.out.println("condition passed in thread2. ");
                map.put(key, limit+1);
            }
        });

        // t1.start();
        // t2.start();
        // t1.join();
        // t2.join();



        // using concurrent hashmap.

        ConcurrentHashMap<String, Integer> conMap = new ConcurrentHashMap<>();
        AtomicBoolean allowed = new AtomicBoolean(false);

        conMap.put(key, 99);
        Thread ct1 = new Thread(() -> {
            System.out.println("Inside thread1 for updating hashmap:: ");
            conMap.compute(key, (k, currentCount) -> {
                if (currentCount == null) {
                    currentCount = 0;
                }
            
                if (currentCount == 99) {
                    allowed.set(true);
                    System.out.println("condition passed in concurrent thread1. ");
                    return currentCount + 1;
                }
            
                allowed.set(false);
                return currentCount;
            });
        });

        Thread ct2 = new Thread(() -> {
            System.out.println("Inside thread2 for updating hashmap:: ");
            conMap.compute(key, (k, currentCount) -> {
                if (currentCount == null) {
                    currentCount = 0;
                }
            
                if (currentCount == 99) {
                    allowed.set(true);
                    System.out.println("condition passed in concurrent thread2. ");
                    return currentCount + 1;
                }
            
                allowed.set(false);
                return currentCount;
            });

        });

        ct2.start();
        ct1.start();
        ct1.join();
        ct2.join();
        
    }
}
