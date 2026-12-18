package tr.evrota.engine;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class CampaignsTest {
    static final String J = "{\"updated\":\"2026-12-18\",\"items\":["
            + "{\"id\":\"a\",\"operator\":\"Z\",\"title\":\"suresiz\",\"until\":null},"
            + "{\"id\":\"b\",\"operator\":\"Y\",\"title\":\"yakin\",\"until\":\"2026-12-20\"},"
            + "{\"id\":\"c\",\"operator\":\"X\",\"title\":\"gecmis\",\"until\":\"2026-12-01\"},"
            + "{\"id\":\"d\",\"operator\":\"W\",\"title\":\"sali\",\"weekday\":2},"
            + "{\"id\":\"f\",\"operator\":\"V\",\"title\":\"aysonu\",\"monthday\":-1},"
            + "{\"id\":\"e\",\"title\":\"isletmecisiz\"}]}";

    @Test public void expiredHiddenAndSortedByDeadline() {
        Campaigns c = new Campaigns(J);
        assertEquals("2026-12-18", c.updated);
        assertEquals(5, c.items.size());            // isletmecisiz kayit atlanir
        List<Campaigns.Item> a = c.active("2026-12-18");
        assertEquals(4, a.size());                  // gecmis olan yok
        assertEquals("b", a.get(0).id);             // son gunu yakin olan once
        assertTrue(c.active("2026-12-20").stream().anyMatch(i -> i.id.equals("b")));   // son gun dahil
        assertFalse(c.active("2026-12-21").stream().anyMatch(i -> i.id.equals("b")));
    }

    @Test public void weekdayCampaignUsableOnlyThatDay() {
        Campaigns.Item sali = new Campaigns(J).items.stream().filter(i -> i.id.equals("d")).findFirst().get();
        assertTrue(sali.usableToday("2026-12-22", 2, 22, false));
        assertFalse(sali.usableToday("2026-12-23", 3, 23, false));
    }

    @Test public void lastDayOfMonthCampaign() {
        Campaigns.Item ay = new Campaigns(J).items.stream().filter(i -> i.id.equals("f")).findFirst().get();
        assertTrue(ay.dayBound());
        assertTrue(ay.usableToday("2026-12-31", 4, 31, true));
        assertFalse(ay.usableToday("2026-12-30", 3, 30, false));
    }

    @Test public void embeddedCopyParses() {
        Campaigns c = Campaigns.embedded();
        assertNotNull(c.updated);
        assertFalse(c.items.isEmpty());
        for (Campaigns.Item i : c.items) { assertNotNull(i.url); assertNotNull(i.source); }
    }
}
