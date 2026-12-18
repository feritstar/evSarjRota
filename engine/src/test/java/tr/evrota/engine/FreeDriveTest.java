package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class FreeDriveTest {
    static Route r = DataLoader.defaultRoute();
    static List<Site> sites = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
    static Vehicle v = EngineTest.find("hyundai-ioniq5-58-rwd");

    static List<FreeDrive.Event> drive(FreeDrive f, double from, double to, long[] t, double periodic) {
        List<FreeDrive.Event> ev = new ArrayList<>();
        for (double km = from; km <= to + 1e-9; km += 0.5) {
            double[] ll = r.latLonAt(Math.min(km, r.totalKm()));
            t[0] += 18_000;
            ev.addAll(f.update(ll[0], ll[1], t[0], 100, periodic));
        }
        return ev;
    }

    static int count(List<FreeDrive.Event> ev, FreeDrive.Kind k) {
        int c = 0; for (FreeDrive.Event e : ev) if (e.kind == k) c++; return c;
    }

    @Test public void sitesAreSortedByKm() {
        for (int i = 1; i < sites.size(); i++) assertTrue(sites.get(i).routeKm >= sites.get(i - 1).routeKm);
    }

    /** Hic durmadan surus: uygun bolge bir kez, son guvenli istasyon 15/3 km uyarilari, gecince alarm. */
    @Test public void warnsBeforeLastSafeStationAndAlarmsAfterPassing() {
        PlanParams pp = new PlanParams();
        pp.reserveAtStationPct = 12; // senaryo eski %12 rezerviyle kurgulandi
        FreeDrive f = new FreeDrive(r, sites, v, pp, 90);
        long[] t = {0};
        List<FreeDrive.Event> ev = drive(f, 0, Math.min(r.totalKm(), 420), t, 0);
        assertEquals(ev.toString(), 1, count(ev, FreeDrive.Kind.COMFORT_ZONE));
        assertEquals(ev.toString(), 1, count(ev, FreeDrive.Kind.LAST_SAFE_FAR));
        assertEquals(ev.toString(), 1, count(ev, FreeDrive.Kind.LAST_SAFE_NEAR));
        assertEquals(ev.toString(), 1, count(ev, FreeDrive.Kind.PASSED_LAST_SAFE));
        // sira: uygun bolge → son istasyon uyarilari → gecildi alarmi
        int iC = -1, iF = -1, iN = -1, iP = -1;
        for (int i = 0; i < ev.size(); i++) switch (ev.get(i).kind) {
            case COMFORT_ZONE: iC = i; break; case LAST_SAFE_FAR: iF = i; break;
            case LAST_SAFE_NEAR: iN = i; break; case PASSED_LAST_SAFE: iP = i; break; default:
        }
        assertTrue(iC < iF && iF < iN && iN < iP);
        // son guvenli istasyona varis sarji rezerv + pay ustunde
        for (FreeDrive.Event e : ev) if (e.kind == FreeDrive.Kind.LAST_SAFE_NEAR)
            assertTrue(e.socAtSite >= pp.reserveAtStationPct + FreeDrive.SAFETY_MARGIN_PCT - 1e-9);
    }

    @Test public void chargingResetsEstimateAndWarnings() {
        FreeDrive f = new FreeDrive(r, sites, v, new PlanParams(), 90);
        long[] t = {0};
        drive(f, 0, 150, t, 0);
        double before = f.socNow();
        f.confirmSoc(80);
        assertTrue(f.socNow() > before);
        assertEquals(80, f.socNow(), 1e-6);
        Site ls = f.lastSafe();
        if (ls != null) assertTrue(ls.routeKm > 150);
    }

    @Test public void carSocSyncIsSilentAndMovesEstimate() {
        FreeDrive f = new FreeDrive(r, sites, v, new PlanParams(), 90);
        long[] t = {0};
        drive(f, 0, 100, t, 0);
        double est = f.socNow();
        f.syncSoc(est - 3);                 // arac biraz daha dusuk diyor
        assertEquals(est - 3, f.socNow(), 1e-6);
        f.syncSoc(Double.NaN);              // gecersiz deger yok sayilir
        assertEquals(est - 3, f.socNow(), 1e-6);
        f.syncSoc(est + 20);                // belirgin artis: sarj edilmis, confirmSoc gibi
        assertEquals(est + 20, f.socNow(), 1e-6);
    }

    @Test public void reachableDestinationStaysQuiet() {
        Vehicle big = EngineTest.find("tesla-model-3-lr-awd");
        Route shortRoute = r.subRoute(r.totalKm() - 120, "test");
        List<Site> ss = Site.build(shortRoute, DataLoader.defaultStations(), new Site.Filter());
        FreeDrive f = new FreeDrive(shortRoute, ss, big, new PlanParams(), 90);
        long[] t = {0};
        List<FreeDrive.Event> ev = new ArrayList<>();
        for (double km = 0; km <= shortRoute.totalKm(); km += 0.5) {
            double[] ll = shortRoute.latLonAt(km); t[0] += 18_000; ev.addAll(f.update(ll[0], ll[1], t[0], 100, 0));
        }
        assertEquals(1, count(ev, FreeDrive.Kind.DESTINATION_REACHABLE));
        assertEquals(0, count(ev, FreeDrive.Kind.LAST_SAFE_FAR) + count(ev, FreeDrive.Kind.COMFORT_ZONE) + count(ev, FreeDrive.Kind.PASSED_LAST_SAFE));
        assertNull(f.lastSafe());
    }

    @Test public void periodicAnnouncementsOnlyWhenEnabled() {
        FreeDrive a = new FreeDrive(r, sites, v, new PlanParams(), 90), b = new FreeDrive(r, sites, v, new PlanParams(), 90);
        long[] t1 = {0}, t2 = {0};
        assertEquals(0, count(drive(a, 0, 100, t1, 0), FreeDrive.Kind.PERIODIC));
        int n = count(drive(b, 0, 100, t2, 15), FreeDrive.Kind.PERIODIC);
        assertTrue("15 km aralikla ~6 anons: " + n, n >= 5 && n <= 7);
    }

    @Test public void stopAtStationAsksForCharge() {
        FreeDrive f = new FreeDrive(r, sites, v, new PlanParams(), 90);
        Site s = sites.get(Math.min(3, sites.size() - 1));
        long[] t = {0};
        drive(f, 0, s.routeKm - 1, t, 0);
        List<FreeDrive.Event> ev = new ArrayList<>();
        for (int i = 0; i < 12; i++) { t[0] += 15_000; ev.addAll(f.update(s.lat, s.lon, t[0], 0, 0)); }
        assertEquals(1, count(ev, FreeDrive.Kind.STOPPED_AT_STATION));
        assertFalse(f.ahead(10).isEmpty());
        assertNotNull(f.ahead(1).get(0).site);
    }

    /** Rota disinda: liste arac konumuna gore yakin istasyonlar; araba yaklastikca mesafe azalir, yol tuketimi sayilir. */
    @Test public void offRouteListsNearbyByCarPosition() {
        FreeDrive f = new FreeDrive(r, sites, v, new PlanParams(), 80);
        Site target = sites.get(sites.size() / 2);
        // Hedef istasyonun 40 km kuzeyinden ona dogru (rotadan uzak) yaklas
        double[] prev = null; double lastDist = Double.MAX_VALUE; double lastSoc = 81;
        long t = 0;
        for (int i = 0; i <= 8; i++) {
            double lat = target.lat + 0.36 * (1 - i / 10.0) + 0.0, lon = target.lon + 0.30;
            t += 60_000;
            f.update(lat, lon, t, 90, 0);
            List<FreeDrive.Ahead> a = f.ahead(12);
            assertFalse(a.isEmpty());
            assertTrue(a.get(0).approx);
            FreeDrive.Ahead tgt = null;
            for (FreeDrive.Ahead x : a) if (x.site.id.equals(target.id)) tgt = x;
            if (tgt != null) { assertTrue("mesafe azalmali", tgt.distKm < lastDist + 1e-9); lastDist = tgt.distKm; }
            for (int k = 1; k < a.size(); k++) assertTrue(a.get(k).distKm >= a.get(k - 1).distKm);
            assertTrue(f.socNow() <= lastSoc + 1e-9);
            lastSoc = f.socNow();
        }
        assertTrue(f.isOffRoute());
        assertTrue("rota disinda gidilen yol sarji dusurmeli", f.socNow() < 80);
        f.confirmSoc(70);
        assertEquals(70, f.socNow(), 1e-9);
    }

    /** Rota uzerinde ilerledikce istasyon mesafeleri azalir. */
    @Test public void onRouteDistancesShrinkAsCarMoves() {
        FreeDrive f = new FreeDrive(r, sites, v, new PlanParams(), 90);
        long[] t = {0};
        drive(f, 0, 30, t, 0);
        FreeDrive.Ahead a1 = f.ahead(5).get(0);
        drive(f, 30, 45, t, 0);
        FreeDrive.Ahead a2 = null;
        for (FreeDrive.Ahead x : f.ahead(12)) if (x.site.id.equals(a1.site.id)) a2 = x;
        if (a2 != null) assertTrue(a2.distKm < a1.distKm);
        assertFalse(f.ahead(5).get(0).approx);
    }
}
