package tr.evrota.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;
import org.junit.Test;

public class RouteSafetyTest {
    private static long utc(int y, int mo, int d, int h, int mi) {
        java.util.Calendar c = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear(); c.set(y, mo - 1, d, h, mi);
        return c.getTimeInMillis();
    }

    @Test public void sunAnkaraDecember() {
        // Ankara, 8 Aralik: gun dogumu ~08:00 TSI (05:00 UTC), gun batimi ~17:20 TSI (14:20 UTC)
        assertFalse(Sun.isDark(39.93, 32.85, utc(2026, 12, 8, 12, 0)));
        assertTrue(Sun.isDark(39.93, 32.85, utc(2026, 12, 8, 15, 0)));
        assertFalse(Sun.isDark(39.93, 32.85, utc(2026, 12, 8, 14, 0)));
        assertTrue(Sun.isDark(39.93, 32.85, utc(2026, 12, 8, 4, 30)));
        assertFalse(Sun.isDark(39.93, 32.85, utc(2026, 12, 8, 5, 30)));
        // Haziran: 19:30 TSI (16:30 UTC) hala aydinlik
        assertFalse(Sun.isDark(39.93, 32.85, utc(2026, 6, 21, 16, 30)));
    }

    @Test public void corridorHasMountainsButPlateauIsNot() {
        Route r = DataLoader.defaultRoute();
        List<Terrain.Segment> m = Terrain.mountainSegments(r);
        StringBuilder b = new StringBuilder();
        for (Terrain.Segment s : m) b.append(String.format("[%.0f-%.0f %.0fm d%.0f] ", s.startKm, s.endKm, s.maxElevM, s.reliefM));
        System.out.println("Daglik kesimler: " + b);
        assertFalse("Torosu gecen rotada daglik kesim olmali", m.isEmpty());
        // Ankara-Polatli ilk 70 km duz plato
        for (Terrain.Segment s : m) assertTrue(b.toString(), s.startKm > 70);
    }

    @Test public void eveningDepartureFlagsDarkMountainAndSuggestsDaytime() {
        Route r = DataLoader.defaultRoute();
        List<Site> sites = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        PlanParams p = new PlanParams();
        p.season = EnergyModel.Season.WINTER;
        PlanResult res = new Planner(r, sites, EngineTest.find("hyundai-ioniq5-84-rwd")).planWithFallback(p);
        assertTrue(res.feasible);
        NightRisk.Timeline tl = NightRisk.timeline(r, res, 90);
        List<Terrain.Segment> m = Terrain.mountainSegments(r);
        long evening = utc(2026, 12, 8, 15, 0); // 18:00 TSI
        NightRisk.Report rep = NightRisk.analyze(r, m, tl, evening);
        assertTrue(rep.hasDark());
        TimeZone ist = TimeZone.getTimeZone("Europe/Istanbul");
        long sug = NightRisk.suggestDeparture(r, m, tl, evening, evening, ist);
        assertTrue("gunduz kalkis onerisi olmali", sug > evening);
        assertFalse(NightRisk.analyze(r, m, tl, sug).hasDark());
        java.util.Calendar c = java.util.Calendar.getInstance(ist);
        c.setTimeInMillis(sug);
        int h = c.get(java.util.Calendar.HOUR_OF_DAY);
        assertTrue("oneri 06:00-17:00 arasinda olmali: " + h, h >= 6 && h <= 17);
        int mi = c.get(java.util.Calendar.MINUTE);
        assertTrue("oneri tam ya da bucuk olmali: " + mi, mi == 0 || mi == 30);
        // Tuhaf dakikali kalkistan da yuvarlak oneri
        long odd = evening + 16 * 60000;
        c.setTimeInMillis(NightRisk.suggestDeparture(r, m0(r), tl, odd, odd, ist));
        assertTrue(c.get(java.util.Calendar.MINUTE) % 30 == 0);
    }

    private static List<Terrain.Segment> m0(Route r) { return Terrain.mountainSegments(r); }

    @Test public void osrmTollKmFromStepClasses() {
        String json = "{\"code\":\"Ok\",\"routes\":[{\"distance\":30000,\"duration\":1200,"
                + "\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[32.8,39.9],[32.9,39.9]]},"
                + "\"legs\":[{\"steps\":["
                + "{\"distance\":10000,\"intersections\":[{\"classes\":[\"motorway\",\"toll\"]}]},"
                + "{\"distance\":15000,\"intersections\":[{\"classes\":[\"motorway\"]}]},"
                + "{\"distance\":5000,\"intersections\":[{}]}]}]},"
                + "{\"distance\":32000,\"duration\":1500,"
                + "\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[32.8,39.9],[32.9,39.9]]}}]}";
        List<RouteBuilder.OsrmRoute> all = RouteBuilder.parseOsrmAll(json);
        assertEquals(2, all.size());
        assertEquals(10.0, all.get(0).tollKm, 1e-9);
        assertEquals(-1.0, all.get(1).tollKm, 1e-9);
    }

    @Test public void valhallaTollAndAlternates() {
        // Google ornek polyline'i 1e6 hassasiyetle cozulunce 1/10 olcekli koordinat verir
        List<double[]> d = RouteBuilder.decodePolyline6("_p~iF~ps|U_ulLnnqC");
        assertEquals(2, d.size());
        assertEquals(3.85, d.get(0)[0], 1e-9);
        assertEquals(-12.02, d.get(0)[1], 1e-9);
        String trip = "{\"legs\":[{\"shape\":\"_p~iF~ps|U_ulLnnqC\",\"maneuvers\":[{\"length\":12.5,\"toll\":true},{\"length\":3}]}],"
                + "\"summary\":{\"length\":15.5,\"time\":900}}";
        List<RouteBuilder.OsrmRoute> all = RouteBuilder.parseValhalla("{\"trip\":" + trip + ",\"alternates\":[{\"trip\":" + trip + "}]}");
        assertEquals(2, all.size());
        assertEquals(12.5, all.get(0).tollKm, 1e-9);
        assertEquals(15.0, all.get(0).durationMin, 1e-9);
        String req = RouteBuilder.valhallaRequest(Arrays.asList(new Route.Point("a", 39.9, 32.8, 0), new Route.Point("b", 41, 29, 0)), 0.0, true);
        assertTrue(req, req.contains("\"use_tolls\":0.0") && req.contains("\"alternates\":1"));
    }

    @Test public void poiAnnotationAndNightPreference() {
        Station a = new Station("a", "A", "op", 120, 2, "CCS", 39.0, 32.0, "t", "", false, false, false, null);
        Station b = new Station("b", "B", "op", 120, 2, "CCS", 39.5, 32.5, "t", "", false, false, false, null);
        PoiIndex idx = new PoiIndex("{\"services\":[[39.001,32.001]],\"fuel\":[],\"cities\":[],\"towns\":[]}");
        idx.annotate(Arrays.asList(a, b));
        assertTrue(a.nearServices);
        assertFalse(b.nearServices);
        assertTrue(b.poiChecked);
    }

    @Test public void catalogHasYearsAndAllIoniq5Batteries() {
        List<Vehicle> all = DataLoader.defaultVehicles();
        assertTrue(all.size() > 150);
        java.util.Set<Double> ioniq5 = new java.util.TreeSet<>();
        for (Vehicle v : all) {
            assertTrue(v.id, v.yearFrom >= 2017 && v.yearTo >= v.yearFrom);
            assertTrue(v.id, v.grossKwh >= v.usableKwh - 0.2);
            if (v.model.equals("IONIQ 5")) ioniq5.add(v.grossKwh);
        }
        assertEquals(new java.util.TreeSet<>(Arrays.asList(58.0, 63.0, 72.6, 77.4, 84.0)), ioniq5);
        Vehicle old = EngineTest.find("hyundai-ioniq5-58-rwd");
        assertTrue(old.soldIn(2022));
        assertFalse(old.soldIn(2026));
        assertEquals(54 * 0.9, old.withHealth(90).usableKwh, 1e-9);
    }
}
