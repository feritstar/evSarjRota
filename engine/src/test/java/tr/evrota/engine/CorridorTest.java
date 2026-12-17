package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** 0.55: rota koridorundaki tum istasyonlar (gosterim) ve AC/DC soket ayrintisi. */
public class CorridorTest {
    static Route r = DataLoader.defaultRoute();
    static List<Station> all = DataLoader.defaultStations();
    static List<Site> corridor = Site.corridor(r, all, Site.CORRIDOR_KM);
    static List<Site> planning = Site.build(r, all, new Site.Filter());

    @Test public void corridorCoversWholeRouteWithinFiveKm() {
        assertFalse(corridor.isEmpty());
        for (Site s : corridor) {
            assertTrue(s.lateralKm <= Site.CORRIDOR_KM + 1e-9);
            assertTrue(s.routeKm >= 0 && s.routeKm <= r.totalKm() + 1);
        }
        // Rotanin son ceyreginde de istasyon olmali (yalniz baslangic cevresi degil)
        assertTrue(corridor.get(corridor.size() - 1).routeKm > r.totalKm() * 0.75);
    }

    @Test public void corridorIsNotThinnedAndKeepsSlowStations() {
        // Ayni 5 km genislikte: planlama filtresi (guc esigi + seyreltme) koridordan fazlasini tutamaz
        Site.Filter pf = new Site.Filter();
        pf.maxLateralKm = Site.CORRIDOR_KM;
        int corridorStations = 0, planningStations = 0;
        for (Site s : corridor) corridorStations += s.stations.size();
        for (Site s : Site.build(r, all, pf)) planningStations += s.stations.size();
        assertTrue(corridorStations + " >= " + planningStations, corridorStations >= planningStations);
        // Guc filtresi yok: planlama esiginin (50 kW) altindaki istasyon koridorda kalir
        Station slow = null;
        for (Station st : all) if (st.kw < 50 && r.project(st.lat, st.lon).lateralKm < 2) { slow = st; break; }
        if (slow != null) {
            boolean found = false;
            for (Site s : corridor) for (Station st : s.stations) if (st.id.equals(slow.id)) found = true;
            assertTrue("50 kW alti istasyon da gosterilir: " + slow.id, found);
        }
    }

    @Test public void corridorSortedByRouteKm() {
        for (int i = 1; i < corridor.size(); i++) assertTrue(corridor.get(i).routeKm >= corridor.get(i - 1).routeKm);
    }

    @Test public void alongListsAllAheadOnRouteAndDropsPassed() {
        FreeDrive f = new FreeDrive(r, planning, EngineTest.find("hyundai-ioniq5-58-rwd"), new PlanParams(), 80);
        double mid = r.totalKm() / 2;
        double[] ll = r.latLonAt(mid);
        f.update(ll[0], ll[1], 1000, 90, 0);
        List<FreeDrive.Ahead> a = f.along(corridor);
        assertFalse(a.isEmpty());
        int ahead = 0;
        for (Site s : corridor) if (s.routeKm >= mid - 0.3) ahead++;
        assertEquals(ahead, a.size());
        for (FreeDrive.Ahead x : a) { assertFalse(x.approx); assertTrue(x.distKm >= -0.3); }
    }

    @Test public void alongBeforeEnteringRouteUsesApproxDistanceFromCar() {
        FreeDrive f = new FreeDrive(r, planning, EngineTest.find("hyundai-ioniq5-58-rwd"), new PlanParams(), 80);
        double[] s0 = r.latLonAt(0);
        f.update(s0[0] + 0.2, s0[1] + 0.2, 1000, 0, 0);   // rotadan ~25 km uzakta
        List<FreeDrive.Ahead> a = f.along(corridor);
        assertEquals(corridor.size(), a.size());
        for (int i = 1; i < a.size(); i++) assertTrue(a.get(i).distKm >= a.get(i - 1).distKm);
        assertTrue(a.get(0).approx);
    }

    @Test public void parsesAcAndDcSocketDetails() {
        String json = "{\"stations\":[{\"id\":\"x\",\"name\":\"A\",\"operator\":\"zes\",\"kw\":180,\"sockets\":3,"
                + "\"connectors\":\"CCS\",\"lat\":39,\"lon\":32,\"dcKws\":[60,180,180],\"ac\":2,\"acKw\":22},"
                + "{\"id\":\"y\",\"name\":\"B\",\"operator\":\"zes\",\"kw\":60,\"sockets\":1,\"connectors\":\"CCS\",\"lat\":39,\"lon\":32}]}";
        List<Station> l = DataLoader.stations(json);
        assertEquals(2, l.get(0).acSockets);
        assertEquals(22, l.get(0).acKw, 1e-9);
        assertTrue(Arrays.equals(new double[]{180, 180, 60}, l.get(0).dcKws));
        assertEquals(0, l.get(1).acSockets);
        assertTrue(Double.isNaN(l.get(1).acKw));
        assertTrue(l.get(1).dcKws == null);
    }
}
