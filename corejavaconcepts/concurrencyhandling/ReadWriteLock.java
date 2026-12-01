import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.concurrent.atomic.AtomicLong;


public class ReadWriteLock {
    public static void main(String[] args) {
        Node A = new Node("A");
        Node B = new Node("B");
        Node C = new Node("C");
        
        WriteTask task1 = new WriteTask(A, B, "T1");
        WriteTask task2 = new WriteTask(A, B, "T2");

        task1.start();
        task2.start();

    }
}

class Node{
    private static final AtomicLong ID_GENERATOR = new AtomicLong(0);
    final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);

    final long nodeId;
    final String name;

    public Node(String name){
        this.nodeId = ID_GENERATOR.incrementAndGet();
        this.name = name;
    }
}


class WriteTask extends  Thread{
    private final Node a;
    private final Node b;
    private final String name;


    WriteTask(Node a, Node b, String name) {
        this.a = a;
        this.b = b;
        this.name = name;
    }

    @Override 
    public void run(){
        System.out.println("Acquiring lock on node.." + name);
        a.lock.writeLock().lock();
        try {
            System.out.println("Lock acquired by:: " + name);
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            System.out.println("Unlocking the write lock on Thread:: " + name);
            a.lock.writeLock().unlock();
        }
    }
}

