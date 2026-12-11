package tr.evrota.engine;

import static org.junit.Assert.*;

import java.time.ZonedDateTime;
import java.util.List;
import org.junit.Test;

/** Yogunluk tahmini: takvim, saat, soket sayisi ve planlayiciya etkisi. */
public class BusyTest {
    static long at(int y, int mo, int d, int h) {
        return ZonedDateTime.of(y, mo, d, h, 0, 0, 0, Busy.TR).toInstant().toEpochMilli();
    }

    @Test public void calendar() {
        // 2027 Kurban Bayrami arifesi 15 Mayis: tepe gidis
        Busy.Demand eve = Busy.demand(at(2027, 5, 15, 12));
        assertEquals(1.0, eve.value, 1e-9);
        assertTrue(eve.period.contains("Kurban Bayramı arifesi"));
        // Son gunun ertesi: donus tepe
        assertEquals(1.0, Busy.demand(at(2027, 5, 20, 15)).value, 1e-9);
        // Siradan bir Kasim Carsamba ogleni: dusuk
        assertTrue(Busy.demand(at(2026, 11, 18, 12)).value < 0.12);
        // Gece talep duser
        assertTrue(Busy.demand(at(2027, 5, 15, 3)).value < 0.3);
        // Yaz Pazar donusu orta
        double sun = Busy.demand(at(2027, 7, 25, 16)).value;
        assertTrue(sun > 0.4 && sun < 0.6);
    }

    @Test public void moreSocketsLessWait() {
        Route r = DataLoader.defaultRoute();
        List<Site> sites = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        Site few = null, many = null;
        for (Site s : sites) {
            if (s.dcSockets() <= 2 && few == null) few = s;
            if (s.dcSockets() >= 8 && many == null) many = s;
        }
        assertNotNull(few); assertNotNull(many);
        long peak = at(2027, 5, 15, 12);
        assertTrue(Busy.expectedWaitMin(few, peak) > Busy.expectedWaitMin(many, peak) * 2.5);
        assertTrue(Busy.expectedWaitMin(few, peak) <= 45);
        assertEquals(0, Busy.expectedWaitMin(few, at(2026, 11, 18, 12)), 1e-9);
    }

    @Test public void plannerAddsWaitAndAvoidsSmallSitesOnPeak() {
        Route r = DataLoader.defaultRoute();
        List<Site> sites = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");
        PlanParams p = new PlanParams();
        p.departureEpochMs = at(2027, 5, 15, 9);
        PlanResult peak = new Planner(r, sites, v).plan(p);
        assertTrue(peak.feasible);
        double sum = 0;
        for (PlanResult.Stop s : peak.stops) { sum += s.waitMin; assertTrue(s.etaMs > p.departureEpochMs); }
        assertEquals(sum, peak.waitMin, 1e-6);
        assertEquals(peak.driveMin + peak.chargeMin + peak.waitMin, peak.totalMin, 1e-6);
        assertTrue(peak.waitMin > 0);
        // Ayni plani yogunluksuz hesapla: bekleme bilinciyle secilen duraklarin toplam beklemesi daha az olmali
        PlanParams q = p.copy(); q.busyAware = false;
        PlanResult blind = new Planner(r, sites, v).plan(q);
        assertEquals(0, blind.waitMin, 1e-9);
        double blindWait = 0;
        for (PlanResult.Stop s : blind.stops) blindWait += Busy.expectedWaitMin(s.site, s.etaMs);
        assertTrue(peak.waitMin <= blindWait + 1e-6);
    }

    @Test public void userReportsAddWait() {
        Route r = DataLoader.defaultRoute();
        List<Site> sites = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");
        PlanParams p = new PlanParams();
        PlanResult a = new Planner(r, sites, v).plan(p);
        PlanParams q = p.copy();
        for (Station st : a.stops.get(0).site.stations) q.reportWaitMin.put(st.id, 40.0);
        PlanResult b = new Planner(r, sites, v).plan(q);
        assertNotEquals(a.stops.get(0).site.id, b.stops.get(0).site.id);
    }
}
