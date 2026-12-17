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
}
