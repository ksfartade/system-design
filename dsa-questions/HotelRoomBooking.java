public class HotelRoomBooking{
    public static void main(String[] args) {
        String[] arr = new String[]{"+3A", "+1B", "-3A", "-1B", "+3A", "+1B"};


        int[] dp = new int[261];
        
        int res = 0;
        for(String s: arr){
            if(s.charAt(0) == '-'){
                continue;
            }
            int idx = (s.charAt(1) - '0') * 26 ;
            idx += (s.charAt(2) - 'A');

            dp[idx] ++;
            if(dp[res] < dp[idx]){
                res = idx;
            }
            else if(dp[res] == dp[idx] && idx < res){
                res = idx;
            }
        }
        
        char room = 'A';
        room += (res%26);

        char floor = '0';
        floor += (res/26);
        
        String result = floor + "" + room;
        System.out.println("Output:: " + result);

    }
}