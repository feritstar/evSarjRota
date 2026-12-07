package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.Test;

public class RouteBuilderTest {

    /** Ekvator boyunca doguya giden, km basina 10 noktali sentetik OSRM yaniti. */
    static String fakeOsrm(double km, double durationMin) {
        StringBuilder c = new StringBuilder();
        int n = (int) (km * 10);
        for (int i = 0; i <= n; i++) {
            if (i > 0) c.append(',');
            c.append(String.format(Locale.US, "[%.6f,0.0]", (km / 111.195) * i / n));
        }
        return "{\"code\":\"Ok\",\"routes\":[{\"distance\":" + (km * 1000 * 1.02) + ",\"duration\":" + (durationMin * 60)
                + ",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[" + c + "]}}],\"waypoints\":[]}";
    }

    static String fakeElevation(int n, double from, double to) {
        StringBuilder b = new StringBuilder("{\"elevation\":[");
        for (int i = 0; i < n; i++) {
            if (i > 0) b.append(',');
            b.append(String.format(Locale.US, "%.1f", from + (to - from) * i / (n - 1)));
        }
        return b.append("]}").toString();
    }

    @Test public void parsesOsrmAndScalesToReportedDistance() {
        RouteBuilder.OsrmRoute o = RouteBuilder.parseOsrm(fakeOsrm(200, 150));
        assertEquals(204, o.distanceKm, 1e-6);       // %2 daha uzun yol mesafesi
        assertEquals(81.6, o.avgSpeedKmh(), 0.1);    // 204 km / 2.5 sa
        Route r = RouteBuilder.build("t", "Test", "A", "B", o, null);
        assertEquals(204, r.totalKm(), 1e-6);
        // ~250 m seyreltme: 2001 nokta -> ~800
        assertTrue(r.vertices.size() < 1000 && r.vertices.size() > 600);
        assertEquals("A", r.start().name);
        assertEquals("B", r.end().name);
    }

    @Test public void elevationIsInterpolatedAlongRoute() {
        RouteBuilder.OsrmRoute o = RouteBuilder.parseOsrm(fakeOsrm(100, 70));
        List<double[]> s = RouteBuilder.samplePoints(o, RouteBuilder.ELEVATION_SAMPLES);
        assertEquals(100, s.size());
        String q = RouteBuilder.openMeteoQuery(s);
        assertTrue(q.startsWith("latitude=") && q.contains("&longitude="));
        double[] e = RouteBuilder.parseOpenMeteoElevation(fakeElevation(100, 1000, 0));
        Route r = RouteBuilder.build("t", "Test", "A", "B", o, e);
        assertEquals(1000, r.start().elevM, 1e-6);
        assertEquals(0, r.end().elevM, 1e-6);
        assertEquals(500, r.elevAt(r.totalKm() / 2), 15);
        assertTrue(r.elevationEnergyKwh(0, r.totalKm(), 2000) < 0); // inis
    }

    @Test public void nanElevationsAreFilled() {
        double[] e = RouteBuilder.parseOpenMeteoElevation("{\"elevation\":[100.0,null,300.0]}");
        assertTrue(Double.isNaN(e[1]));
        RouteBuilder.OsrmRoute o = RouteBuilder.parseOsrm(fakeOsrm(10, 8));
        Route r = RouteBuilder.build("t", "Test", "A", "B", o, e);
        for (Route.Point p : r.vertices) assertTrue(!Double.isNaN(p.elevM));
    }

    @Test public void osrmErrorIsReported() {
        try {
            RouteBuilder.parseOsrm("{\"code\":\"NoRoute\",\"message\":\"Impossible route\"}");
            fail();
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage().contains("NoRoute"));
        }
    }

    @Test public void waypointsFromEmbeddedRoute() {
        Route r = DataLoader.defaultRoute();
        List<Route.Point> w = RouteBuilder.waypointsOf(r);
        assertEquals(r.sections.size() + 1, w.size());
        assertEquals("Ankara (Kızılay)", w.get(0).name);
        assertEquals("Alanya Avsallar", w.get(w.size() - 1).name);
        String c = RouteBuilder.osrmCoordinates(w);
        assertTrue(c.startsWith("32.85410,39.92080;"));
    }

    @Test public void plannerWorksOnBuiltRoute() {
        // 500 km gercek-yol benzeri rota, 100 km'de bir istasyon
        RouteBuilder.OsrmRoute o = RouteBuilder.parseOsrm(fakeOsrm(490, 330));
        Route r = RouteBuilder.build("t", "Test", "A", "B", o, RouteBuilder.parseOpenMeteoElevation(fakeElevation(100, 900, 0)));
        List<Station> st = new ArrayList<>();
        for (int k = 1; k <= 4; k++)
            st.add(new Station("s" + k, "s" + k, "Op" + k, 150, 2, "CCS", 0, (k * 100) / 111.195, "t", "", false, false, false, null));
        PlanParams p = new PlanParams();
        p.avgSpeedKmh = o.avgSpeedKmh();
        PlanResult res = new Planner(r, Site.build(r, st, new Site.Filter()), EngineTest.testCar()).planWithFallback(p);
        EngineTest.assertReservesHeld(res, res.paramsUsed);
    }
}
