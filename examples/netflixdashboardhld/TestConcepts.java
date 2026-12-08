package netflixdashboardhld;
import java.util.*;

public class TestConcepts {
    public static void main(String[] args) {
        String[] words = {"apple", "banana", "apple", "orange", "banana", "apple"};
        Map<String, Integer> map = new HashMap<>();

        for(String s: words){
            map.merge(s, 10, Integer::sum);
        }

        System.out.println("Updated hashmap:: " + map);

    }
}
