package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class PricesTest {
    static Station st(String op, double kw) {
        return new Station("t-" + op + kw, op + " istasyon", op, kw, 2, "CCS", 39.9, 32.8, "t", "t", false, false, false, null);
    }

    @Test public void operatorNamesFromEpdkMatch() {
        Prices pr = Prices.embedded();
        String[] ops = {"Trugo", "zes", "eşarj", "wat mobilite", "EN YAKIT", "Otopriz", "astorşarj", "Otojet", "5 şarj", "ovolt",
                "oncharge", "SHELL", "K-ŞARJ", "D-Charge", "VOLTRUN", "beefull", "AKSA ŞARJ", "otoWATT", "tunçmatik", "POWERŞARJ",
                "NEVA ŞARJ", "LUMİCLE", "VOLTGO", "TESLA", "MİGGO"};
        for (String op : ops) assertTrue("eslesmedi: " + op, pr.find(op) != null);
        assertEquals("ZES", pr.find("zes").name);
        assertEquals("Eşarj", pr.find("eşarj").name);
        assertNull("bilinmeyen isletmeci eslesmemeli", pr.find("Bilinmeyen Enerji A.Ş."));
        assertNull("kisa anahtar kelime icinde eslesmemeli", pr.find("Kesimoglu Petrol"));
    }

    @Test public void highPowerTariffAndOverride() {
        Prices pr = Prices.embedded();
        Station low = st("zes", 120), high = st("zes", 180);
        assertEquals(12.99, pr.priceOf(low), 1e-9);
        assertEquals(16.49, pr.priceOf(high), 1e-9);
        pr.setOverrides(Collections.singletonMap("ZES", 11.0));
        assertEquals(11.0, pr.priceOf(high), 1e-9);
        assertTrue(Double.isNaN(pr.priceOf(st("Bilinmeyen", 100))));
    }

    /** Ucuz modda toplam ucret hizli moddan yuksek olmaz; guvenlik kurallari korunur. */
    @Test public void cheapModeNeverCostsMoreAndKeepsReserves() {
        Route r = DataLoader.defaultRoute();
        List<Station> stations = DataLoader.defaultStations();
        Prices.embedded().annotate(stations);
        for (String id : new String[]{"hyundai-ioniq5-58-rwd", "tesla-model-3-lr-awd"}) {
            Vehicle v = EngineTest.find(id);
            PlanParams fast = new PlanParams();
            PlanParams cheap = fast.copy();
            cheap.costWeightMinPerTl = 0.25;
            List<Site> sites = Site.build(r, stations, new Site.Filter());
            PlanResult a = new Planner(r, sites, v).plan(fast), b = new Planner(r, sites, v).plan(cheap);
            assertTrue(a.feasible && b.feasible);
            EngineTest.assertReservesHeld(b, cheap);
            assertTrue(id + ": ucuz " + b.totalCostTl(v) + " > hizli " + a.totalCostTl(v), b.totalCostTl(v) <= a.totalCostTl(v) + 1e-6);
            assertTrue(b.totalMin >= a.totalMin - 1e-6);
            for (PlanResult.Stop s : a.stops) assertTrue(s.energyKwh(v) > 0);
        }
    }
}
