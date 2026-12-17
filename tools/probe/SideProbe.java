import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import tr.evrota.engine.*;

/**
 * Istasyon tarafi (gidis yonu) dogrulamasi: gercek Valhalla rotalarinda, rotaya 0,6 km'den yakin istasyonlarin
 * sag/sol tarafini hesaplar. Iki kontrol: (1) A→B'de sagda olan B→A'da solda mi (simetri), (2) adinda yon
 * yazan istasyonlar ("Ankara yönü" gibi) hesapla uyusuyor mu.
 */
public class SideProbe {
    static final HttpClient H = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
    static String post(String b) throws Exception {
        return H.send(HttpRequest.newBuilder(URI.create("https://valhalla1.openstreetmap.de/route")).timeout(Duration.ofSeconds(120))
                .header("User-Agent", "Rota2Go-sideprobe/1.0 (github.com/feritstar/evSarjRota)").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(b)).build(), HttpResponse.BodyHandlers.ofString()).body();
    }
    static Route route(String name, double[] a, double[] b) throws Exception {
        List<Route.Point> w = Arrays.asList(new Route.Point("A", a[0], a[1], 0), new Route.Point("B", b[0], b[1], 0));
        RouteBuilder.OsrmRoute o = RouteBuilder.parseValhalla(post(RouteBuilder.valhallaRequest(w, null, false))).get(0);
        Thread.sleep(1500);
        return RouteBuilder.build(name, name, "A", "B", o, null);
    }
    static String low(String s) { return s.toLowerCase(new Locale("tr")); }

    public static void main(String[] x) throws Exception {
        List<Station> all = DataLoader.stations(new String(Files.readAllBytes(Paths.get("data/epdk/stations_dc.json")), "UTF-8"));
        Object[][] pairs = {
            {"Ankara-İzmir", new double[]{39.92, 32.85}, new double[]{38.42, 27.14}, "izmir", "ankara"},
            {"Ankara-İstanbul", new double[]{39.92, 32.85}, new double[]{41.01, 28.98}, "istanbul", "ankara"},
            {"İstanbul-Bursa", new double[]{41.01, 28.98}, new double[]{40.19, 29.06}, "bursa", "istanbul"},
            {"Ankara-Adana", new double[]{39.92, 32.85}, new double[]{37.00, 35.32}, "adana", "ankara"},
            {"İzmir-Aydın", new double[]{38.42, 27.14}, new double[]{37.84, 27.84}, "aydın", "izmir"},
        };
        int symOk = 0, symBad = 0, nameOk = 0, nameBad = 0;
        for (Object[] p : pairs) {
            String nm = (String) p[0];
            Route ab = route(nm, (double[]) p[1], (double[]) p[2]);
            Route ba = route(nm + " (dönüş)", (double[]) p[2], (double[]) p[1]);
            String toB = (String) p[3], toA = (String) p[4];
            int s1 = 0, b1 = 0;
            List<String> bad = new ArrayList<>();
            for (Station st : all) {
                Route.Projection pa = ab.project(st.lat, st.lon);
                if (pa.lateralKm > Site.SIDE_KM || pa.side == 0) continue;
                Route.Projection pb = ba.project(st.lat, st.lon);
                if (pb.lateralKm > Site.SIDE_KM || pb.side == 0) continue;
                // ayni yol uzerinde mi (iki yonde de yakin): simetri beklenir
                if (Math.abs(pa.lateralKm - pb.lateralKm) > 0.25) continue;
                if (pa.side == -pb.side) s1++; else { b1++; if (bad.size() < 6) bad.add(String.format(Locale.US, "    %.2f/%.2f km  %s", pa.lateralKm, pb.lateralKm, st.name)); }
                String n = low(st.name);
                boolean saysB = n.contains(toB + " yön") || n.contains(toB + " istikamet") || n.contains(toB + " yon");
                boolean saysA = n.contains(toA + " yön") || n.contains(toA + " istikamet") || n.contains(toA + " yon");
                if (saysB ^ saysA) {
                    boolean ok = saysB ? pa.side > 0 : pa.side < 0;
                    if (ok) nameOk++; else nameBad++;
                    System.out.printf(Locale.US, "  %s ad: %-45s A→B tarafi %s, yanal %.2f km%n", ok ? "UYUYOR " : "UYMUYOR", st.name, pa.side > 0 ? "sag" : "sol", pa.lateralKm);
                }
            }
            symOk += s1; symBad += b1;
            System.out.printf(Locale.US, "### %s: %.0f km, %d nokta; iki yonde yakin istasyon %d, simetrik %d, simetrik degil %d%n",
                    nm, ab.totalKm(), ab.vertices.size(), s1 + b1, s1, b1);
            for (String b : bad) System.out.println(b);
        }
        System.out.printf(Locale.US, "%nTOPLAM simetri %d/%d (%.0f%%), ad uyumu %d/%d%n", symOk, symOk + symBad,
                100.0 * symOk / Math.max(1, symOk + symBad), nameOk, nameOk + nameBad);
    }
}
