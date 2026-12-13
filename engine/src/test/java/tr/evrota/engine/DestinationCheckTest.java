package tr.evrota.engine;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DestinationCheckTest {
    private static Station st(String id, double kw, double lat, double lon) {
        return new Station(id, id, "op", kw, 2, "CCS", lat, lon, "t", "", false, false, false, "");
    }

    @Test public void cityWithFastStationNoSuggestion() {
        List<Station> s = Arrays.asList(st("a", 120, 39.92, 32.85));
        assertNull(DestinationCheck.check(39.925, 32.86, s, 170, 60, 7, 10, 15));
    }

    @Test public void ruralFarFromFastSuggestsEnoughToReachIt() {
        // ~0.45 derece enlem ~50 km kus ucusu -> ~67 km yol; 170 Wh/km * 1.07 -> ~12 kWh / 60 = %20 + %10 = %30
        List<Station> s = Arrays.asList(st("far", 120, 40.40, 32.85), st("slow", 22, 39.951, 32.85));
        DestinationCheck.Suggestion r = DestinationCheck.check(39.95, 32.85, s, 170, 60, 7, 10, 15);
        assertNotNull(r);
        assertEquals(35, r.pct, 0.01);
        assertEquals("far", r.nearestFast.id);
        assertEquals(1, r.slowNearby);
        assertEquals(22, r.slowMaxKw, 0.01);
        assertFalse(r.capped);
    }

    @Test public void noFastStationCaps() {
        List<Station> s = Arrays.asList(st("slow", 30, 39.95, 32.85));
        DestinationCheck.Suggestion r = DestinationCheck.check(39.95, 32.85, s, 170, 60, 7, 10, 15);
        assertNotNull(r);
        assertEquals(DestinationCheck.CAP_PCT, r.pct, 0.01);
        assertTrue(r.capped);
    }

    @Test public void userAlreadyHighEnough() {
        List<Station> s = Arrays.asList(st("far", 120, 40.40, 32.85));
        assertNull(DestinationCheck.check(39.95, 32.85, s, 170, 60, 7, 10, 35));
    }
}
