package ic2.port.devices;

import java.util.ArrayList;
import java.util.List;

/** Reserve a complete exchange using the stock and payment space present before the sale. */
public record SalePlan(List<Move> moves) {
    public record Space(int stock,int room) {}
    public record Move(int index,int take,int put) {}

    public static int available(List<Space> slots,int size) {
        if (size<=0) return 0;
        long count=0;
        for (var slot : slots) count+=Math.max(0,slot.stock);
        return Math.clamp(count/size,0,Integer.MAX_VALUE);
    }

    public static SalePlan reserve(List<Space> slots,int price,int goods) {
        if (price<1 || price>64 || goods<0 || goods>64) return null;
        var result=new ArrayList<Move>();
        for (int i=0; i<slots.size() && (price>0 || goods>0); i++) {
            var space=slots.get(i);
            int take=Math.clamp(space.stock,0,goods);
            int put=Math.clamp(space.room,0,price);
            if (take>0 || put>0) result.add(new Move(i,take,put));
            price-=put;
            goods-=take;
        }
        return price==0 && goods==0 ? new SalePlan(List.copyOf(result)) : null;
    }

    public static int offer(int current,int event) {
        int delta=switch(event) {
            case 0 -> -100000;
            case 1 -> -10000;
            case 2 -> -1000;
            case 3 -> -100;
            case 4 -> 100000;
            case 5 -> 10000;
            case 6 -> 1000;
            case 7 -> 100;
            default -> 0;
        };
        return Math.clamp((long)current+delta,100,Integer.MAX_VALUE);
    }
    public static boolean canCredit(int balance,int offered) {
        return balance>=0 && offered>=100 && balance<=Integer.MAX_VALUE-offered;
    }
}
