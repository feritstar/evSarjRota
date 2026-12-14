import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import tr.evrota.engine.*;

/** Gercek Valhalla rotalarinda sesli yol tarifi benzetimi: her rotayi saniyede bir konumla surer, anonslari yazar. */
public class NavSim {
    static final HttpClient H = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
    static String post(String b) throws Exception {
        return H.send(HttpRequest.newBuilder(URI.create("https://valhalla1.openstreetmap.de/route")).timeout(Duration.ofSeconds(120))
                .header("User-Agent", "Rota2Go-navsim/1.0 (github.com/feritstar/evSarjRota)").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(b)).build(), HttpResponse.BodyHandlers.ofString()).body();
    }
    static double[] ll(double a, double b) { return new double[]{a, b}; }

    public static void main(String[] a) throws Exception {
        Object[][] R = {
            {"Ankara Bağlıca → Kahramankazan (çevreyolu)", 90.0, new double[][]{ll(39.9070, 32.5850), ll(40.2070, 32.6830)}},
            {"Ankara Kızılay → Esenboğa", 70.0, new double[][]{ll(39.9208, 32.8541), ll(40.1244, 32.9992)}},
            {"Ankara Kazan → Kızılay", 80.0, new double[][]{ll(40.2317, 32.6833), ll(39.9208, 32.8541)}},
            {"İstanbul Kadıköy → Beşiktaş", 45.0, new double[][]{ll(40.9909, 29.0303), ll(41.0422, 29.0083)}},
            {"İzmir Konak → Bornova", 45.0, new double[][]{ll(38.4189, 27.1287), ll(38.4697, 27.2211)}},
            {"Bursa Osmangazi → Mudanya", 60.0, new double[][]{ll(40.1950, 29.0600), ll(40.3756, 28.8828)}},
            {"Ankara → Eskişehir (ara duraklı)", 100.0, new double[][]{ll(39.9208, 32.8541), ll(39.8200, 31.5800), ll(39.7767, 30.5206)}},
            {"Antalya Lara → Kaleiçi", 45.0, new double[][]{ll(36.8530, 30.7930), ll(36.8841, 30.7056)}},
            {"Konya Meram → Selçuklu", 45.0, new double[][]{ll(37.8580, 32.4500), ll(37.9500, 32.5000)}},
        };
        Random rnd = new Random(7);
        int problems = 0;
        for (Object[] r : R) {
            String name = (String) r[0]; double v = (Double) r[1]; double[][] wps = (double[][]) r[2];
            Guidance g;
            try { g = Guidance.parse(post(Guidance.request(Arrays.asList(wps), Double.NaN, null, null, null))); }
            catch (Exception e) { System.out.println("\n### " + name + "\nHATA: " + e); problems++; continue; }
            System.out.printf(Locale.US, "%n### %s  (%.1f km, %d manevra, %.0f km/h)%n", name, g.totalKm, g.maneuvers.size(), v);
            Navigator nav = new Navigator(g);
            double step = v / 3.6 / 1000;
            int lines = 0; boolean arrived = false, off = false;
            Set<Integer> near = new HashSet<>();
            for (double km = 0; km <= g.totalKm + 0.1; km += step) {
                double[] p = at(g, km);
                double nlat = rnd.nextGaussian() * 6 / 111195.0, nlon = rnd.nextGaussian() * 6 / 85000.0;
                Navigator.State st = nav.update(p[0] + nlat, p[1] + nlon, 10, v);
                if (st.offRoute && !off) System.out.printf(Locale.US, "  ! rota disi: km %.2f yanal %.0f m%n", km, st.lateralM);
                off |= st.offRoute; arrived |= st.arrived;
                for (String s : st.speak) { System.out.printf(Locale.US, "  km %6.2f  %s%n", km, s); lines++; }
                if (st.next >= 0 && st.distToNextM < 120) near.add(st.next);
            }
            int spoken = 0, missing = 0;
            for (int i = 0; i < g.maneuvers.size(); i++) {
                Guidance.Maneuver m = g.maneuvers.get(i);
                if (m.silent()) continue;
                spoken++;
                double gap = 1e9;
                for (int k = i - 1; k >= 0; k--) if (!g.maneuvers.get(k).silent()) { gap = (m.km - g.maneuvers.get(k).km) * 1000; break; }
                // Onceki manevraya 250 m'den yakinsa "ardından ..." ile birlikte soylenmistir
                if (!near.contains(i) && gap >= 250) { missing++; System.out.printf(Locale.US, "  ! manevra yakindan gorulmedi: km %.2f (oncekine %.0f m) %s%n", m.km, gap, Guidance.phrase(m)); }
            }
            long withLanes = g.maneuvers.stream().filter(x -> !x.silent() && Guidance.lanesUseful(x.lanes)).count();
            System.out.println("  -> serit bilgili sesli manevra: " + withLanes);
            System.out.println("  -> " + lines + " anons, " + spoken + " sesli manevra, rota disi=" + off + ", varis=" + arrived);
            if (off || !arrived || missing > 0) problems++;
            // Rotadan cikis: ortada 300 m yana sapma
            Navigator n2 = new Navigator(g);
            double mid = g.totalKm / 2; boolean det = false; int wrong = 0;
            for (double km = 0; km < mid + 1; km += step) {
                double[] p = at(g, km);
                double side = km > mid ? (km - mid) * 0.003 : 0;
                Navigator.State st = n2.update(p[0] + side, p[1], 10, v);
                if (st.offRoute) det = true; else if (km > mid + 0.3 && !st.speak.isEmpty()) wrong++;
            }
            System.out.println("  -> sapma testi: rota disi algilandi=" + det + ", sapmadan sonra yanlis anons=" + wrong);
            if (!det) problems++;
            Thread.sleep(1500);
        }
        System.out.println("\nSORUN: " + problems);
    }

    static double[] at(Guidance g, double km) {
        for (int i = 1; i < g.pts.size(); i++) if (g.cum[i] >= km) {
            double t = (km - g.cum[i - 1]) / Math.max(1e-9, g.cum[i] - g.cum[i - 1]);
            double[] p = g.pts.get(i - 1), q = g.pts.get(i);
            return new double[]{p[0] + t * (q[0] - p[0]), p[1] + t * (q[1] - p[1])};
        }
        return g.pts.get(g.pts.size() - 1);
    }
}
