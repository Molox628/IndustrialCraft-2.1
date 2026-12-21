package ic2.port.devices;

import org.junit.jupiter.api.Test;
import static ic2.port.devices.SafeDoor.Sound.*;
import static org.junit.jupiter.api.Assertions.*;

final class SafeDoorTest {
    @Test void tenStepsOneOpeningAndOneLatch() {
        var door=new SafeDoor();
        assertEquals(NONE,door.tick(false));
        assertEquals(OPEN,door.tick(true));
        assertEquals(0f,door.angle(0),1e-6f);
        for (int i=1; i<10; i++) assertEquals(NONE,door.tick(true));
        assertEquals(-90f,door.angle(1),1e-6f);
        assertEquals(NONE,door.tick(true));
        for (int i=0; i<5; i++) assertEquals(NONE,door.tick(false));
        assertEquals(-11.25f,door.angle(1),1e-6f);
        assertEquals(CLOSE,door.tick(false));
        assertEquals(-11.25f,door.angle(0),1e-6f);
        assertEquals(NONE,door.tick(true)); // Reopen before the door returns to rest.
        for (int i=0; i<10; i++) door.tick(false);
        assertEquals(OPEN,door.tick(true));
    }
}
