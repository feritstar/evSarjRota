package tr.evrota.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class GuidanceTest {

    static String enc(List<double[]> pts) {
        StringBuilder b = new StringBuilder();
        long plat = 0, plon = 0;
        for (double[] p : pts) {
            long la = Math.round(p[0] * 1e6), lo = Math.round(p[1] * 1e6);
            encOne(b, la - plat); encOne(b, lo - plon);
            plat = la; plon = lo;
        }
        return b.toString();
    }

    static void encOne(StringBuilder b, long v) {
        v = v < 0 ? ~(v << 1) : (v << 1);
        while (v >= 0x20) { b.append((char) ((0x20 | (v & 0x1f)) + 63)); v >>= 5; }
        b.append((char) (v + 63));
    }

    /** Dogu yonunde 12 km, saga (guneye) 1 km, varis. Noktalar ~100 m arayla. */
    static String json() {
        List<double[]> pts = new ArrayList<>();
        double lat = 39.9, lon = 32.0;
        double dLon = 0.1 / (111.195 * Math.cos(Math.toRadians(lat)));
        for (int i = 0; i <= 120; i++) pts.add(new double[]{lat, lon + i * dLon});
        double eLon = lon + 120 * dLon;
        for (int i = 1; i <= 10; i++) pts.add(new double[]{lat - i * 0.1 / 111.195, eLon});
        int last = pts.size() - 1;
        return "{\"trip\":{\"language\":\"tr-TR\",\"summary\":{\"length\":13.0,\"time\":600},\"legs\":[{\"shape\":\"" + enc(pts).replace("\\", "\\\\") + "\",\"maneuvers\":["
            + "{\"type\":2,\"instruction\":\"\",\"street_names\":[\"Eskişehir Yolu\"],\"length\":12.0,\"begin_shape_index\":0},"
            + "{\"type\":10,\"instruction\":\"\",\"street_names\":[\"Atatürk Bulvarı\"],\"length\":1.0,\"begin_shape_index\":120},"
            + "{\"type\":5,\"instruction\":\"\",\"length\":0,\"begin_shape_index\":" + last + "}"
            + "]}]}}";
    }

    @Test public void parsesManeuversAndKm() {
        Guidance g = Guidance.fromValhalla(json(), 0);
        assertEquals(3, g.maneuvers.size());
        assertEquals(12.0, g.maneuvers.get(1).km, 0.05);
        assertEquals("Atatürk Bulvarı", g.maneuvers.get(1).street);
        assertTrue(g.maneuvers.get(2).finalArrival);
        assertEquals(13.0, g.totalKm, 0.05);
    }

    @Test public void phrases() {
        Guidance.Maneuver exit = new Guidance.Maneuver(Guidance.EXIT_RIGHT, "O-4", "Eskişehir", "12", 0, 1, 1, 0, 0, 0, false);
        assertEquals("12 numaralı çıkıştan sağdan çıkın, Eskişehir yönüne", Guidance.phrase(exit));
        Guidance.Maneuver rb = new Guidance.Maneuver(Guidance.ROUNDABOUT_ENTER, "", "", "", 2, 1, 1, 0, 0, 0, false);
        assertEquals("Dönel kavşaktan ikinci çıkıştan çıkın", Guidance.phrase(rb));
        assertEquals("300 metre sonra", Guidance.distPhrase(310));
        assertEquals("1 buçuk kilometre sonra", Guidance.distPhrase(1480));
        assertEquals("2 kilometre sonra", Guidance.distPhrase(2010));
        assertEquals("80 metre sonra", Guidance.distPhrase(77));
        assertEquals("K-15 numaralı çıkıştan sağdan çıkın", Guidance.lower("K-15 numaralı çıkıştan sağdan çıkın"));
        assertEquals("sağa dönün", Guidance.lower("Sağa dönün"));
    }

    /** 90 km/h, saniyede bir konum: uzak, orta, yakin anonslari sirayla ve birer kez. */
    @Test public void announcesInOrderOnce() {
        Guidance g = Guidance.fromValhalla(json(), 0);
        Navigator nav = new Navigator(g);
        List<String> said = new ArrayList<>();
        double step = 90 / 3.6 / 1000; // km/s
        boolean arrived = false;
        for (double km = 0; km <= g.totalKm + 0.05; km += step) {
            double[] p = at(g, km);
            Navigator.State st = nav.update(p[0] + 0.00005, p[1], 8, 90); // ~5 m yanal sapma
            said.addAll(st.speak);
            assertFalse(st.offRoute);
            arrived |= st.arrived;
        }
        String all = String.join(" | ", said);
        assertTrue(all, all.contains("12 kilometre boyunca düz devam edin, sonra sağa dönün."));
        assertTrue(all, all.contains("2 kilometre sonra, sağa dönün, Atatürk Bulvarı."));
        assertTrue(all, all.contains("800 metre sonra, sağa dönün, Atatürk Bulvarı."));
        assertTrue(all, all.contains("Sağa dönün, Atatürk Bulvarı."));
        assertTrue(all, all.contains("Varış noktanız sağınızda."));
        assertEquals(all, 1, count(said, "Sağa dönün, Atatürk Bulvarı."));
        assertTrue(arrived);
    }

    @Test public void detectsOffRoute() {
        Guidance g = Guidance.fromValhalla(json(), 0);
        Navigator nav = new Navigator(g);
        double[] p = at(g, 3);
        nav.update(p[0], p[1], 8, 60);
        boolean off = false;
        for (int i = 0; i < 4; i++) off = nav.update(p[0] + 0.002, p[1], 8, 60).offRoute; // ~220 m kuzeyde
        assertTrue(off);
        assertFalse(nav.update(p[0], p[1], 8, 60).offRoute);
    }

    /** OSRM bicimi: dogu 12 km, saga don (serit bilgili), 1 km, varis. */
    static String osrmJson() {
        List<double[]> a = new ArrayList<>(), b = new ArrayList<>();
        double lat = 39.9, lon = 32.0;
        double dLon = 0.1 / (111.195 * Math.cos(Math.toRadians(lat)));
        for (int i = 0; i <= 120; i++) a.add(new double[]{lat, lon + i * dLon});
        double eLon = lon + 120 * dLon;
        for (int i = 0; i <= 10; i++) b.add(new double[]{lat - i * 0.1 / 111.195, eLon});
        List<double[]> c = new ArrayList<>(); c.add(b.get(b.size() - 1)); c.add(b.get(b.size() - 1));
        String lanes = "[{\"indications\":[\"straight\"],\"valid\":false},{\"indications\":[\"straight\"],\"valid\":false},{\"indications\":[\"right\"],\"valid\":true}]";
        return "{\"routes\":[{\"duration\":600,\"distance\":13000,\"legs\":[{\"steps\":["
            + "{\"name\":\"Eskişehir Yolu\",\"mode\":\"driving\",\"distance\":12000,\"geometry\":\"" + enc(a).replace("\\", "\\\\") + "\",\"maneuver\":{\"type\":\"depart\"},\"intersections\":[]},"
            + "{\"name\":\"Atatürk Bulvarı\",\"mode\":\"driving\",\"distance\":1000,\"geometry\":\"" + enc(b).replace("\\", "\\\\") + "\",\"maneuver\":{\"type\":\"turn\",\"modifier\":\"right\"},\"intersections\":[{\"lanes\":" + lanes + "}]},"
            + "{\"name\":\"\",\"mode\":\"driving\",\"distance\":0,\"geometry\":\"" + enc(c).replace("\\", "\\\\") + "\",\"maneuver\":{\"type\":\"arrive\",\"modifier\":\"right\"}}"
            + "]}]}]}";
    }

    @Test public void parsesOsrmWithLanes() {
        Guidance g = Guidance.parse(osrmJson());
        assertEquals(3, g.maneuvers.size());
        Guidance.Maneuver m = g.maneuvers.get(1);
        assertEquals(Guidance.RIGHT, m.type);
        assertEquals(12.0, m.km, 0.05);
        assertEquals(3, m.lanes.size());
        assertEquals("Sağ şeride geçin", Guidance.lanePhrase(m.lanes));
        assertEquals(Guidance.DESTINATION_RIGHT, g.maneuvers.get(2).type);
        assertTrue(g.maneuvers.get(2).finalArrival);
        Navigator nav = new Navigator(g);
        List<String> said = new ArrayList<>();
        for (double km = 0; km <= g.totalKm + 0.05; km += 0.025) { double[] p = at(g, km); said.addAll(nav.update(p[0], p[1], 8, 90).speak); }
        String all = String.join(" | ", said);
        assertTrue(all, all.contains("800 metre sonra, sağa dönün, Atatürk Bulvarı. Sağ şeride geçin."));
    }

    @Test public void lanePhrases() {
        List<Guidance.Lane> l = new ArrayList<>();
        l.add(new Guidance.Lane(java.util.Arrays.asList("left"), true));
        l.add(new Guidance.Lane(java.util.Arrays.asList("left", "straight"), true));
        l.add(new Guidance.Lane(java.util.Arrays.asList("straight"), false));
        assertEquals("Soldaki iki şeridi kullanın", Guidance.lanePhrase(l));
        l.set(2, new Guidance.Lane(java.util.Arrays.asList("straight"), true));
        assertEquals("", Guidance.lanePhrase(l)); // hepsi uygun: soylenmez
    }

    @Test public void englishGuidance() {
        I18n.setLang("en");
        try {
            Guidance.Maneuver exit = new Guidance.Maneuver(Guidance.EXIT_RIGHT, "O-4", "Eskişehir", "12", 0, 1, 1, 0, 0, 0, false);
            assertEquals("Take exit 12 on the right towards Eskişehir", Guidance.phrase(exit));
            assertEquals("In 300 meters", Guidance.distPhrase(310));
            assertEquals("In 1.5 kilometers", Guidance.distPhrase(1480));
            assertEquals("1.5 km", Guidance.distShort(1480));
            Guidance g = Guidance.parse(osrmJson());
            Navigator nav = new Navigator(g);
            List<String> said = new ArrayList<>();
            for (double km = 0; km <= g.totalKm + 0.05; km += 0.025) { double[] p = at(g, km); said.addAll(nav.update(p[0], p[1], 8, 90).speak); }
            String all = String.join(" | ", said);
            assertTrue(all, all.contains("In 800 meters, turn right onto Atatürk Bulvarı. Use the right lane."));
            assertTrue(all, all.contains("Continue straight for 12 kilometers, then turn right."));
            assertTrue(all, all.contains("Your destination is on the right."));
        } finally { I18n.setLang("tr"); }
    }

    static int count(List<String> l, String s) { int c = 0; for (String x : l) if (x.equals(s)) c++; return c; }

    static double[] at(Guidance g, double km) {
        for (int i = 1; i < g.pts.size(); i++) if (g.cum[i] >= km) {
            double t = (km - g.cum[i - 1]) / Math.max(1e-9, g.cum[i] - g.cum[i - 1]);
            double[] a = g.pts.get(i - 1), b = g.pts.get(i);
            return new double[]{a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])};
        }
        return g.pts.get(g.pts.size() - 1);
    }
}
