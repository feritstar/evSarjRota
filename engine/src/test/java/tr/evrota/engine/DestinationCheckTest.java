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

    @Test public void singleNearbyFastStationUsesBackupWhenRequired() {
        // Baydigin (Yozgat) benzeri: 120 kW istasyon ~13 km, yedegi ~27 km
        List<Station> s = Arrays.asList(st("near", 120, 40.1400, 35.2714), st("alaca", 120, 40.1585, 34.8493));
        assertNull(DestinationCheck.check(40.22, 35.162, s, 180, 74, 7, 10, 15, false));
        DestinationCheck.Suggestion r = DestinationCheck.check(40.22, 35.162, s, 180, 74, 7, 10, 15, true);
        assertNotNull(r);
        assertEquals(20, r.pct, 0.01);
        assertEquals("near", r.nearestFast.id);
        assertEquals("alaca", r.backupFast.id);
    }

    @Test public void sameSiteDoesNotCountAsBackup() {
        List<Station> s = Arrays.asList(st("a", 120, 39.92, 32.85), st("b", 120, 39.9201, 32.8501), st("c", 120, 39.95, 32.86));
        DestinationCheck.Suggestion r = DestinationCheck.check(39.9205, 32.85, s, 170, 60, 7, 10, 15, true);
        assertNull(r);
    }
}
