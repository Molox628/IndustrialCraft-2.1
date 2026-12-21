package ic2.port.devices;

import ic2.port.devices.SalePlan.Move;
import ic2.port.devices.SalePlan.Space;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class SalePlanTest {
    @Test void stockAndRoomMustBothExistBeforeTheExchange() {
        var slots=List.of(new Space(1,0),new Space(0,2),new Space(2,0),new Space(0,3));
        assertEquals(1,SalePlan.available(slots,2));
        assertEquals(0,SalePlan.available(slots,0));
        assertEquals(List.of(new Move(0,1,0),new Move(1,0,2),new Move(2,1,0),new Move(3,0,1)),
                SalePlan.reserve(slots,3,2).moves());
        assertNull(SalePlan.reserve(slots,6,3));
        assertNull(SalePlan.reserve(slots,5,4));
        assertNull(SalePlan.reserve(slots,0,1));
        assertNull(SalePlan.reserve(List.of(new Space(1,0)),1,1));
        assertEquals(List.of(new Move(1,0,1)),SalePlan.reserve(slots,1,0).moves());
    }

    @Test void splitTransfersConserveBothStacksEvenIfThePriceEqualsTheGoods() {
        var random=new Random(222);
        for (int repeat=0; repeat<2000; repeat++) {
            var inventory=new ArrayList<Space>();
            int stock=0,room=0;
            for (int i=0; i<8; i++) {
                int take=random.nextInt(17), put=random.nextInt(17);
                inventory.add(new Space(take,put));
                stock+=take;
                room+=put;
            }
            int payment=random.nextInt(64)+1, goods=random.nextInt(65);
            var plan=SalePlan.reserve(inventory,payment,goods);
            if (stock<goods || room<payment) {
                assertNull(plan);
                continue;
            }
            assertNotNull(plan);
            int previous=-1;
            for (var move : plan.moves()) {
                assertTrue(move.index()>previous);
                previous=move.index();
                var slot=inventory.get(previous);
                assertTrue(move.put()>=0 && move.put()<=slot.room());
                assertTrue(move.take()>=0 && move.take()<=slot.stock());
                goods-=move.take();
                payment-=move.put();
            }
            assertEquals(0,goods);
            assertEquals(0,payment);
        }
    }
    @Test void creditAndOfferDoNotOverflow() {
        for (int i=0; i<4; i++) {
            var step=List.of(100_000,10_000,1000,100).get(i);
            assertEquals(200_000-step,SalePlan.offer(200_000,i));
            assertEquals(200_000+step,SalePlan.offer(200_000,i+4));
            assertEquals(100,SalePlan.offer(100,i));
            assertEquals(Integer.MAX_VALUE,SalePlan.offer(Integer.MAX_VALUE-1,i+4));
        }
        assertTrue(SalePlan.canCredit(0,Integer.MAX_VALUE));
        assertFalse(SalePlan.canCredit(1,Integer.MAX_VALUE));
        assertFalse(SalePlan.canCredit(0,99));
        assertFalse(SalePlan.canCredit(-100,1000));
        assertEquals(250,SalePlan.offer(250,8));
    }
}
