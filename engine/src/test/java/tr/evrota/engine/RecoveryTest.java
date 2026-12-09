package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class RecoveryTest {

    @Test public void slowerCruiseUsesLessEnergy() {
        assertEquals(1.0, EnergyModel.speedFactor(110), 1e-9);
        double f90 = EnergyModel.speedFactor(90), f80 = EnergyModel.speedFactor(80);
        assertTrue("90 km/h ~%20 az: " + f90, f90 > 0.75 && f90 < 0.85);
        assertTrue(f80 < f90);
    }

    /** Ikinci durak kacirildi: secenekler uretilir, her plan kendi kurallarina uyar. */
    @Test public void missedSecondStopGivesSafeOptions() {
        Route r = DataLoader.defaultRoute();
        Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");
        PlanParams p = new PlanParams();
        PlanResult base = Replanner.planFrom(r, DataLoader.defaultStations(), null, v, p, 0, 90, new Site.Filter()).result;
        assertTrue(base.feasible && base.stops.size() >= 2);
        PlanResult.Stop s2 = base.stops.get(1);
        double here = s2.routeKm + 4;
        double soc = Replanner.predictedSocAt(base, s2.routeKm) - 1.5;
        List<Recovery.Option> opts = Recovery.options(r, DataLoader.defaultStations(), null, v, p, here, soc,
                new Site.Filter(), s2.routeKm, s2.site.lateralKm);
        assertFalse(opts.isEmpty());
        for (Recovery.Option o : opts) check(o, here);
    }

    /** Cok dusuk sarj: normal plan yok; yavaslama ya da acil secenek ya da acik "yok" cevabi. */
    @Test public void lowChargeFallsBackToSlowOrEmergency() {
        Route r = DataLoader.defaultRoute();
        Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");
        PlanParams p = new PlanParams();
        double here = 300;
        boolean sawFallback = false;
        for (double soc = 30; soc >= 6; soc -= 2) {
            List<Recovery.Option> opts = Recovery.options(r, DataLoader.defaultStations(), null, v, p, here, soc,
                    new Site.Filter(), Double.NaN, 0);
            assertFalse(opts.isEmpty());
            for (Recovery.Option o : opts) {
                check(o, here);
                if (o.kind == Recovery.Kind.SLOW_DOWN || o.kind == Recovery.Kind.EMERGENCY) {
                    sawFallback = true;
                    assertTrue(o.cruiseKmh < 110);
                    assertEquals(o.cruiseKmh, o.replan.result.paramsUsed.cruiseKmh, 1e-9);
                }
                if (o.kind == Recovery.Kind.NONE) assertEquals(1, opts.size());
            }
        }
        assertTrue("dusuk sarjda yavaslama/acil secenegi beklenirdi", sawFallback);
    }

    static void check(Recovery.Option o, double here) {
        switch (o.kind) {
            case AHEAD: case SLOW_DOWN: case EMERGENCY:
                EngineTest.assertReservesHeld(o.replan.result, o.replan.result.paramsUsed);
                assertEquals(here, o.replan.fromKm, 1e-9);
                break;
            case GO_BACK:
                assertTrue(o.arriveSocPct >= 5);
                assertTrue(o.backKm > 0 && o.extraMin > 0);
                break;
            case NONE:
                assertFalse(o.replan.result.feasible);
                break;
        }
    }
}
