package tr.evrota.engine;

import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class OpportunityTest {

    /** Teklifler gercek kazanc gosterir ve yeni plan guvenlik kurallarina uyar; plan duraklarinda teklif uretilmez. */
    @Test public void offersAreSafeAndBeneficial() {
        Route r = DataLoader.defaultRoute();
        List<Station> stations = DataLoader.defaultStations();
        Prices.embedded().annotate(stations);
        Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");
        PlanParams p = new PlanParams();
        List<Site> sites = Site.build(r, stations, new Site.Filter());
        PlanResult base = new Planner(r, sites, v).plan(p);
        assertTrue(base.feasible);
        Set<String> planned = new HashSet<>();
        for (PlanResult.Stop s : base.stops) planned.add(s.site.id);
        int offers = 0;
        for (Site s : sites) {
            if (planned.contains(s.id)) continue;
            double arrive = Replanner.predictedSocAt(base, s.routeKm);
            if (Double.isNaN(arrive)) continue;
            Opportunity.Offer o = Opportunity.evaluate(r, stations, null, v, p, base, 0, s, arrive);
            if (o == null) continue;
            offers++;
            assertTrue(o.savedMin >= Opportunity.MIN_SAVED_MIN || o.savedTl >= Opportunity.MIN_SAVED_TL);
            EngineTest.assertReservesHeld(o.after.result, o.after.result.paramsUsed);
            assertTrue(o.chargeCostTl > 0 && o.chargeMin > 0);
        }
        // Optimal planda bariz sure kazanci olmamali; ucret kazanci olabilir. Sayi sinirli kalmali.
        assertTrue("cok fazla teklif: " + offers, offers <= sites.size() / 2);
    }
}
