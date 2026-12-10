package tr.evrota.engine;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class PreferencesTest {
    static Route r = DataLoader.defaultRoute();
    static List<Station> st = DataLoader.defaultStations();
    static { Prices.embedded().annotate(st); }
    static Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");

    static PlanResult plan(PlanParams p, Site.Filter f) { return new Planner(r, Site.build(r, st, f), v).plan(p); }

    @Test public void higherConsumptionNeverNeedsLessEnergy() {
        PlanParams a = new PlanParams(), b = new PlanParams();
        b.consumptionAdjustPct = 15;
        assertTrue(b.whPerKm(v) > a.whPerKm(v) * 1.14);
        PlanResult ra = plan(a, new Site.Filter()), rb = plan(b, new Site.Filter());
        assertTrue(ra.feasible);
        if (rb.feasible) {
            EngineTest.assertReservesHeld(rb, b);
            assertTrue(rb.stops.size() >= ra.stops.size());
        }
    }

    @Test public void fewerStopsPreferenceNeverAddsStops() {
        PlanParams a = new PlanParams(), b = new PlanParams();
        a.maxDriveMin = 0; b.maxDriveMin = 0;
        b.extraStopPenaltyMin = 45;
        PlanResult ra = plan(a, new Site.Filter()), rb = plan(b, new Site.Filter());
        assertTrue(ra.feasible && rb.feasible);
        EngineTest.assertReservesHeld(rb, b);
        assertTrue(rb.stops.size() <= ra.stops.size());
    }

    @Test public void socketAndOperatorFilters() {
        Site.Filter f = new Site.Filter();
        f.minSockets = 4;
        for (Site s : Site.build(r, st, f)) assertTrue(s.dcSockets() >= 4);
        List<Site> all = Site.build(r, st, new Site.Filter());
        String op = all.get(0).stations.get(0).operator;
        Site.Filter g = new Site.Filter();
        g.excludeOperators.add(Prices.norm(op));
        for (Site s : Site.build(r, st, g)) for (Station x : s.stations) assertFalse(Prices.norm(x.operator).equals(Prices.norm(op)));
    }

    @Test public void preferredOperatorIsChosenWhenPossible() {
        PlanParams p = new PlanParams();
        PlanResult base = plan(p, new Site.Filter());
        String op = base.stops.get(0).site.stations.get(0).operator;
        PlanParams q = p.copy();
        q.preferredOperators = Collections.singleton(Prices.norm(op));
        q.nonPreferredPenaltyMin = 60;
        PlanResult res = plan(q, new Site.Filter());
        assertTrue(res.feasible);
        EngineTest.assertReservesHeld(res, q);
        int pref = 0;
        for (PlanResult.Stop s : res.stops) if (s.site.hasOperator(q.preferredOperators)) pref++;
        assertTrue(pref >= 1);
    }
}
