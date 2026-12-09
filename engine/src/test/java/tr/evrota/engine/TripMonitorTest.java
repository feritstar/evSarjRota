package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class TripMonitorTest {
    static Route route() { return DataLoader.defaultRoute(); }

    static TripMonitor.Target at(Route r, String name, double km) {
        double[] ll = r.latLonAt(km);
        return new TripMonitor.Target(name, km, ll[0], ll[1]);
    }

    /** km araliginda 0,5 km adimla 100 km/h surus; olaylari toplar. */
    static List<TripMonitor.Event> drive(TripMonitor m, Route r, double from, double to, long[] clock) {
        List<TripMonitor.Event> ev = new ArrayList<>();
        for (double km = from; km <= to + 1e-9; km += 0.5) {
            double[] ll = r.latLonAt(Math.min(km, r.totalKm()));
            clock[0] += 18_000;
            ev.addAll(m.update(ll[0], ll[1], clock[0], 100));
        }
        return ev;
    }

    static List<TripMonitor.Kind> kinds(List<TripMonitor.Event> ev) {
        List<TripMonitor.Kind> k = new ArrayList<>();
        for (TripMonitor.Event e : ev) k.add(e.kind);
        return k;
    }

    @Test public void stagedWarningsThenMissed() {
        Route r = route();
        TripMonitor m = new TripMonitor(r, Collections.singletonList(at(r, "A", 100)));
        long[] t = {0};
        List<TripMonitor.Event> ev = drive(m, r, 50, 110, t);
        assertEquals(Arrays.asList(TripMonitor.Kind.APPROACH_FAR, TripMonitor.Kind.APPROACH_NEAR,
                TripMonitor.Kind.APPROACH_EXIT, TripMonitor.Kind.MISSED), kinds(ev));
        assertTrue(ev.get(0).distKm <= 15 && ev.get(0).distKm > 14);
        assertTrue(m.missed(0));
        assertEquals(-1, m.nextStop());
        // kacirma bir kez bildirilir
        assertTrue(drive(m, r, 110.5, 130, t).isEmpty());
    }

    @Test public void dwellAtStopCountsAsArrival() {
        Route r = route();
        TripMonitor m = new TripMonitor(r, Arrays.asList(at(r, "A", 100), at(r, "B", 250)));
        long[] t = {0};
        drive(m, r, 80, 99.9, t);
        double[] ll = r.latLonAt(100);
        List<TripMonitor.Event> ev = new ArrayList<>();
        for (int i = 0; i < 12; i++) { t[0] += 15_000; ev.addAll(m.update(ll[0], ll[1], t[0], 0)); }
        assertTrue(kinds(ev).contains(TripMonitor.Kind.ARRIVED));
        assertTrue(m.arrived(0));
        assertEquals(1, m.nextStop());
        assertFalse(kinds(drive(m, r, 100.5, 120, t)).contains(TripMonitor.Kind.MISSED));
    }

    @Test public void startingMidRouteIgnoresStopsBehind() {
        Route r = route();
        TripMonitor m = new TripMonitor(r, Arrays.asList(at(r, "A", 100), at(r, "B", 300)));
        long[] t = {0};
        List<TripMonitor.Event> ev = drive(m, r, 200, 260, t);
        assertTrue(ev.toString(), ev.isEmpty());
        assertEquals(1, m.nextStop());
    }

    @Test public void rearmAllowsGoingBackWithoutRepeatedAlarm() {
        Route r = route();
        TripMonitor m = new TripMonitor(r, Collections.singletonList(at(r, "A", 100)));
        long[] t = {0};
        drive(m, r, 90, 105, t);
        assertTrue(m.missed(0));
        m.rearm(0);
        assertFalse(kinds(drive(m, r, 105, 108, t)).contains(TripMonitor.Kind.MISSED));
        double[] ll = r.latLonAt(100);
        List<TripMonitor.Event> ev = new ArrayList<>();
        for (int i = 0; i < 12; i++) { t[0] += 15_000; ev.addAll(m.update(ll[0], ll[1], t[0], 2)); }
        assertTrue(kinds(ev).contains(TripMonitor.Kind.ARRIVED));
    }

    @Test public void destinationReported() {
        Route r = route();
        TripMonitor m = new TripMonitor(r, Collections.<TripMonitor.Target>emptyList());
        long[] t = {0};
        assertTrue(kinds(drive(m, r, r.totalKm() - 5, r.totalKm(), t)).contains(TripMonitor.Kind.DESTINATION));
    }
}
