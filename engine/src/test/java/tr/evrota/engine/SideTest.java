package tr.evrota.engine;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** 0.57: istasyonun gidis yonune gore tarafi ve karsilikli tesislerin ayri kalmasi. */
public class SideTest {
    // Batidan doguya duz yol (enlem 39.9): kuzey sol, guney sag
    static Route eastbound = route(32.0, 32.5);
    static Route westbound = route(32.5, 32.0);

    static Route route(double lon1, double lon2) {
        List<Route.Point> pts = Arrays.asList(new Route.Point("A", 39.9, lon1, 0), new Route.Point("", 39.9, (lon1 + lon2) / 2, 0),
                new Route.Point("B", 39.9, lon2, 0));
        return new Route("t", "t", Collections.singletonList(new Route.Section("t", 43, "test", pts)));
    }

    static Station st(String id, double lat, double lon) {
        return new Station(id, "Tesis " + id, "zes", 180, 2, "CCS", lat, lon, "t", "", true, false, false, null);
    }

    @Test public void rightSideIsSameDirectionLeftIsOpposite() {
        Station south = st("s", 39.899, 32.25);   // ~110 m guney
        Station north = st("n", 39.901, 32.25);   // ~110 m kuzey
        assertEquals(1, eastbound.project(south.lat, south.lon).side);
        assertEquals(-1, eastbound.project(north.lat, north.lon).side);
        assertEquals(-1, westbound.project(south.lat, south.lon).side);
        assertEquals(1, westbound.project(north.lat, north.lon).side);
    }

    @Test public void facingRestAreasStaySeparateSites() {
        List<Site> sites = Site.corridor(eastbound, Arrays.asList(st("s", 39.899, 32.25), st("n", 39.901, 32.25)), Site.CORRIDOR_KM);
        assertEquals(2, sites.size());
        for (Site s : sites) {
            Site.Side expect = s.stations.get(0).id.equals("s") ? Site.Side.SAME : Site.Side.OPPOSITE;
            assertEquals(expect, s.side());
        }
    }

    @Test public void onTheLineOrFarAwayHasNoSide() {
        List<Site> sites = Site.corridor(eastbound, Arrays.asList(st("on", 39.9, 32.1), st("far", 39.92, 32.4)), Site.CORRIDOR_KM);
        for (Site s : sites) assertEquals(Site.Side.OFF, s.side());
    }

    /** Planlayici: ayni km'de karsilikli iki tesis varsa bizim yakadakini secer. */
    @Test public void plannerPrefersOwnSideOverOppositeRestArea() {
        // 250 km dogu yonlu yol, ortada karsilikli iki tesis (yalnizca bunlar), dusuk baslangic sarji: durak gerekir
        List<Route.Point> pts = new java.util.ArrayList<>();
        for (int i = 0; i <= 20; i++) pts.add(new Route.Point(i == 0 ? "A" : i == 20 ? "B" : "", 39.9, 30.0 + i * 0.146, 0));
        Route r = new Route("t", "t", Collections.singletonList(new Route.Section("t", 250, "test", pts)));
        Station mine = st("mine", 39.899, 31.46), other = st("other", 39.901, 31.46);
        List<Site> sites = Site.build(r, Arrays.asList(mine, other), new Site.Filter());
        assertEquals(2, sites.size());
        PlanParams pp = new PlanParams();
        pp.startSocPct = 70;
        PlanResult res = new Planner(r, sites, EngineTest.find("hyundai-ioniq5-58-rwd")).plan(pp);
        org.junit.Assert.assertTrue(res.feasible);
        assertEquals(1, res.stops.size());
        assertEquals("mine", res.stops.get(0).site.stations.get(0).id);
    }

    /** Serbest surus: karsi yakadaki tesis "son guvenli istasyon" sayilmaz. */
    @Test public void freeDriveLastSafeSkipsOppositeSide() {
        Site opp = Site.corridor(eastbound, Arrays.asList(st("n", 39.901, 32.25)), Site.CORRIDOR_KM).get(0);
        assertEquals(Site.Side.OPPOSITE, opp.side());
        org.junit.Assert.assertFalse(FreeDrive.good(opp));
    }
}
