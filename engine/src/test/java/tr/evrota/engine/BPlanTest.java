package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class BPlanTest {
    static Route r = DataLoader.defaultRoute();
    static List<Station> st = DataLoader.defaultStations();
    static Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");

    /** Secilen istasyon planda zorunlu durak olur; kurallar korunur. */
    @Test public void forcedStationBecomesAStop() {
        PlanParams p = new PlanParams();
        Site.Filter f0 = new Site.Filter();
        List<Site> sites = Site.build(r, st, f0);
        PlanResult base = new Planner(r, sites, v).plan(p);
        // planda olmayan, 100-300 km arasindaki bir site sec
        Station pick = null;
        for (Site s : sites) {
            boolean used = false;
            for (PlanResult.Stop x : base.stops) if (x.site == s) used = true;
            if (!used && s.routeKm > 100 && s.routeKm < 300) { pick = s.stations.get(0); break; }
        }
        assertNotNull(pick);
        PlanParams q = p.copy();
        q.forcedStationIds = Collections.singleton(pick.id);
        Site.Filter f = new Site.Filter();
        f.keepStationIds = q.forcedStationIds;
        PlanResult res = new Planner(r, Site.build(r, st, f), v).plan(q);
        assertTrue(res.feasible);
        EngineTest.assertReservesHeld(res, q);
        boolean hit = false;
        for (PlanResult.Stop x : res.stops) if (x.site.containsStation(q.forcedStationIds)) hit = true;
        assertTrue("zorunlu durak planda olmali", hit);
    }

    @Test public void leavingAStopIsReported() {
        double[] ll = r.latLonAt(100);
        TripMonitor m = new TripMonitor(r, Collections.singletonList(new TripMonitor.Target("A", 100, ll[0], ll[1])));
        long t = 0;
        List<TripMonitor.Kind> k = new ArrayList<>();
        for (double km = 90; km < 100; km += 0.5) { double[] p = r.latLonAt(km); t += 18000; for (TripMonitor.Event e : m.update(p[0], p[1], t, 100)) k.add(e.kind); }
        for (int i = 0; i < 12; i++) { t += 15000; for (TripMonitor.Event e : m.update(ll[0], ll[1], t, 0)) k.add(e.kind); }
        for (double km = 100.5; km < 104; km += 0.5) { double[] p = r.latLonAt(km); t += 18000; for (TripMonitor.Event e : m.update(p[0], p[1], t, 100)) k.add(e.kind); }
        assertTrue(k.toString(), k.contains(TripMonitor.Kind.ARRIVED) && k.contains(TripMonitor.Kind.LEFT_STOP));
        assertTrue(k.indexOf(TripMonitor.Kind.ARRIVED) < k.indexOf(TripMonitor.Kind.LEFT_STOP));
    }

    @Test public void calibrationRatioAndSuggestion() {
        PlanParams p = new PlanParams();
        double m = Calibrator.modelPct(r, v, p, 50, 150);
        assertTrue(m > 5);
        // %10 fazla tuketen surucu
        Calibrator.Segment s = Calibrator.segment(r, v, p, 50, 80, 150, 80 - m * 1.10);
        assertNotNull(s);
        assertEquals(1.10, Calibrator.ratio(Arrays.asList(s)), 1e-6);
        assertEquals(10, Calibrator.suggestedAdjustPct(0, 1.10), 1e-9);
        assertEquals(21, Calibrator.suggestedAdjustPct(10, 1.10), 1e-9);
        // kisa kesim ve sarj artisi olculmez
        assertNull(Calibrator.segment(r, v, p, 50, 80, 60, 75));
        assertNull(Calibrator.segment(r, v, p, 50, 60, 150, 70));
        // tuketim duzeltmesi model tahminini olcekler
        PlanParams q = p.copy(); q.consumptionAdjustPct = 10;
        assertTrue(Calibrator.modelPct(r, v, q, 50, 150) > m);
    }
}
