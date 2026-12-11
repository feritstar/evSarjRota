package tr.evrota.engine;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

/** Varsayilan: istasyona en az %10 ile gir (0.19), %80 ile cik (son durak yalnizca gereken kadar). */
public class DefaultsTest {
    private final Route r = DataLoader.defaultRoute();
    private final List<Site> s = Site.build(r, DataLoader.defaultStations(), new Site.Filter());

    @Test public void defaultsAre10And80() {
        PlanParams p = new PlanParams();
        assertEquals(10, p.reserveAtStationPct, 0);
        assertEquals(80, p.maxChargePct, 0);
        assertFalse(p.chargeToMax);
        p.chargeToMax = true;
        assertTrue(p.copy().chargeToMax);
    }

    @Test public void intermediateStopsLeaveAt80AndArriveAboveReserve() {
        for (String id : new String[]{"hyundai-ioniq5-58-rwd", "togg-t10x-sr-rwd", "kia-ev3-sr", "tesla-model-y-rwd-2023"}) {
            Vehicle v = EngineTest.find(id);
            PlanParams p = new PlanParams();
            p.startSocPct = 90;
            p.chargeToMax = true;
            PlanResult res = new Planner(r, s, v).plan(p);
            if (!res.feasible) continue;
            for (int i = 0; i < res.stops.size(); i++) {
                PlanResult.Stop st = res.stops.get(i);
                assertTrue(id + " varis " + st.arriveSocPct, st.arriveSocPct >= p.reserveAtStationPct - 1e-9);
                if (i < res.stops.size() - 1) assertEquals(id + " ara durak", 80, st.departSocPct, 1e-9);
                else assertTrue(st.departSocPct <= 80 + 1e-9);
            }
            assertTrue(res.arriveDestSocPct >= p.reserveAtDestinationPct - 1e-9);
        }
    }

    @Test public void defaultArrivesNearReserve() {
        // Gerektigi kadar sarj: ara duraklara varis alt sinira yakin (ortalama %20'nin altinda)
        Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");
        PlanResult res = new Planner(r, s, v).plan(new PlanParams());
        assertTrue(res.feasible);
        double sum = 0;
        for (PlanResult.Stop st : res.stops) sum += st.arriveSocPct;
        assertTrue(String.valueOf(sum / res.stops.size()), sum / res.stops.size() < 20);
    }

    @Test public void optimalModeNeverSlowerThanFixed80() {
        Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");
        PlanParams fixed = new PlanParams(); fixed.chargeToMax = true;
        PlanParams opt = new PlanParams(); opt.chargeToMax = false;
        PlanResult a = new Planner(r, s, v).plan(fixed), b = new Planner(r, s, v).plan(opt);
        assertTrue(a.feasible && b.feasible);
        assertTrue(b.totalMin <= a.totalMin + 1e-6);
    }
}
