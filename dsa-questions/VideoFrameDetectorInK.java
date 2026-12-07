import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Map;

class VideoFrameDetector {
    private final LinkedHashMap<String, Long> map;
    private final int k;
    private long currentIndex = 0;


    public VideoFrameDetector(int k) {
        map = new LinkedHashMap<>();
        this.k = k;
    }

    public boolean processFrame(String frameId) {
        if(k == 0){
            return false;
        } 
        boolean result = false;
        
        if(map.containsKey(frameId)){
            result = true;
        }
        
        if(currentIndex >= k){
            Map.Entry<String, Long> first = map.firstEntry();
            if(first.getValue() == (currentIndex - k)){
                map.pollFirstEntry();
            }
        }
        
        map.remove(frameId);
        map.put(frameId, currentIndex++);
        return  result;
    }
}



public class VideoFrameDetectorInK {
    public static void main(String[] args) {
        
    }
}
