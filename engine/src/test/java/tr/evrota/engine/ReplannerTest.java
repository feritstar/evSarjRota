package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class ReplannerTest {

    static Route full() { return DataLoader.defaultRoute(); }

    @Test public void subRouteKeepsRemainingDistanceAndElevation() {
        Route r = full();
        for (double km : new double[]{10, 142, 300.5, 600}) {
            Route sub = r.subRoute(km, "Mevcut konum");
            assertEquals("km " + km, r.totalKm() - km, sub.totalKm(), 0.01);
            assertEquals(r.elevAt(km), sub.start().elevM, 1e-6);
            assertEquals(r.end().name, sub.end().name);
            // ayni noktanin konumu iki rotada tutarli
            double[] a = r.latLonAt(km + 20), b = sub.latLonAt(20);
            assertTrue(Geo.distKm(a[0], a[1], b[0], b[1]) < 0.05);
            // kalan rakim enerjisi ayni
            assertEquals(r.elevationEnergyKwh(km, r.totalKm(), 2000), sub.elevationEnergyKwh(0, sub.totalKm(), 2000), 0.01);
        }
        assertTrue(r.subRoute(0, "x") == r);
    }

    @Test public void replanFromMiddleIgnoresStationsBehind() {
        Route r = full();
        Vehicle v = EngineTest.find("hyundai-ioniq5-84-rwd");
        PlanParams p = new PlanParams();
        Replanner.Replan rp = Replanner.planFrom(r, DataLoader.defaultStations(), null, v, p, 300, 35, new Site.Filter());
        EngineTest.assertReservesHeld(rp.result, rp.result.paramsUsed);
        assertEquals(r.totalKm() - 300, rp.result.totalKm, 0.01);
        for (PlanResult.Stop s : rp.result.stops) {
            assertTrue(s.routeKm >= 0);
            // Sivrihisar / Afyon istasyonlari arkada kaldi
            assertFalse(s.site.name.contains("Sivrihisar"));
            assertFalse(s.site.name.contains("Afyon"));
        }
    }

    @Test public void excludedStationIsNotUsed() {
        Route r = full();
        Vehicle v = EngineTest.find("hyundai-ioniq5-84-rwd");
        PlanParams p = new PlanParams();
        PlanResult base = Replanner.planFrom(r, DataLoader.defaultStations(), null, v, p, 0, 90, new Site.Filter()).result;
        PlanResult.Stop first = base.stops.get(0);
        Set<String> ex = new HashSet<>();
        for (Station s : first.site.stations) ex.add(s.id);
        PlanResult again = Replanner.planFrom(r, DataLoader.defaultStations(), ex, v, p, 0, 90, new Site.Filter()).result;
        EngineTest.assertReservesHeld(again, again.paramsUsed);
        for (PlanResult.Stop s : again.stops)
            for (Station st : s.site.stations) assertFalse(ex.contains(st.id));
    }

    @Test public void brokenStationAtCurrentStopFallsBackToNeighbour() {
        // Sivrihisar'da (km ~142) Astor calismiyor: ayni tesisteki diger operatorler ya da yakin tesis kullanilmali
        Route r = full();
        Vehicle v = EngineTest.find("hyundai-ioniq5-84-rwd");
        Set<String> ex = new HashSet<>(Collections.singletonList("astor-sivrihisar-ank-esk"));
        Replanner.Replan rp = Replanner.planFrom(r, DataLoader.defaultStations(), ex, v, new PlanParams(), 142, 30, new Site.Filter());
        EngineTest.assertReservesHeld(rp.result, rp.result.paramsUsed);
        assertTrue(rp.result.stops.get(0).routeKm < 5); // hemen burada sarj
    }

    @Test public void predictedSocFollowsPlan() {
        Route r = full();
        PlanResult res = new Planner(r, Site.build(r, DataLoader.defaultStations(), new Site.Filter()),
                EngineTest.find("hyundai-ioniq5-84-rwd")).planWithFallback(new PlanParams());
        assertEquals(res.paramsUsed.startSocPct, Replanner.predictedSocAt(res, 0), 1e-9);
        PlanResult.Stop s0 = res.stops.get(0);
        assertEquals(s0.arriveSocPct, Replanner.predictedSocAt(res, s0.routeKm), 1e-9);
        double mid = Replanner.predictedSocAt(res, s0.routeKm / 2);
        assertTrue(mid < res.paramsUsed.startSocPct && mid > s0.arriveSocPct);
        assertEquals(res.arriveDestSocPct, Replanner.predictedSocAt(res, res.totalKm), 1e-9);
    }

    @Test public void calibrationRaisesBufferWhenConsumptionHigher() {
        Route r = full();
        PlanResult res = new Planner(r, Site.build(r, DataLoader.defaultStations(), new Site.Filter()),
                EngineTest.find("hyundai-ioniq5-84-rwd")).planWithFallback(new PlanParams());
        PlanResult.Stop s0 = res.stops.get(0);
        double start = res.paramsUsed.startSocPct;
        double plannedUsed = start - s0.arriveSocPct;
        // %20 daha fazla tuketim
        Replanner.Calibration c = Replanner.calibrate(res, s0.routeKm, start - plannedUsed * 1.2, 10);
        assertEquals(1.2, c.ratio, 1e-6);
        assertEquals(((1.10 * 1.2) - 1) * 100, c.bufferPct, 1e-6); // %32
        // daha az tuketim: kullanicinin %10'unun altina inmez
        Replanner.Calibration low = Replanner.calibrate(res, s0.routeKm, start - plannedUsed * 0.8, 10);
        assertEquals(10, low.bufferPct, 1e-9);
        // cok kisa mesafe: olcum yok
        Replanner.Calibration none = Replanner.calibrate(res, 2, start - 1, 10);
        assertNull(none.ratio);
        // ust sinir
        Replanner.Calibration huge = Replanner.calibrate(res, s0.routeKm, start - plannedUsed * 3, 10);
        assertEquals(Replanner.MAX_BUFFER_PCT, huge.bufferPct, 1e-9);
    }

    @Test public void calibratedReplanStillSafe() {
        Route r = full();
        Vehicle v = EngineTest.find("togg-t10f-lr-rwd");
        PlanParams p = new PlanParams();
        p.season = EnergyModel.Season.WINTER;
        p.consumptionBufferPct = 32;
        Replanner.Replan rp = Replanner.planFrom(r, DataLoader.defaultStations(), null, v, p, 142, 40, new Site.Filter());
        if (rp.result.feasible) EngineTest.assertReservesHeld(rp.result, rp.result.paramsUsed);
        List<String> w = rp.result.warnings;
        assertTrue(rp.result.feasible || !w.isEmpty());
    }
}
