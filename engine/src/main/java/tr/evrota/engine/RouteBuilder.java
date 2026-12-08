package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gercek yol geometrisinden rota uretir.
 * <ul>
 *   <li>Yol: OSRM /route/v1/driving yaniti (GeoJSON geometri, metre/saniye).</li>
 *   <li>Rakim: Open-Meteo /v1/elevation yaniti (en fazla 100 nokta).</li>
 * </ul>
 * Ag erisimi burada yoktur; uygulama yanitlari indirir, bu sinif yalnizca ayristirir ve birlestirir.
 */
public final class RouteBuilder {
    private RouteBuilder() {}

    public static final int ELEVATION_SAMPLES = 100;
    /** Geometri seyreltme araligi (km). Izdusum hassasiyeti icin yeterli, hesap icin hafif. */
    public static final double SIMPLIFY_KM = 0.25;

    /** OSRM yanitinin ihtiyac duyulan kismi. */
    public static final class OsrmRoute {
        public final List<double[]> latLon;
        public final double distanceKm;
        public final double durationMin;
        /** Ucretli (OSM toll=yes) yol uzunlugu, km. Yanitta adim bilgisi yoksa -1 (bilinmiyor). */
        public final double tollKm;
        OsrmRoute(List<double[]> latLon, double distanceKm, double durationMin) {
            this(latLon, distanceKm, durationMin, -1);
        }
        OsrmRoute(List<double[]> latLon, double distanceKm, double durationMin, double tollKm) {
            this.latLon = latLon; this.distanceKm = distanceKm; this.durationMin = durationMin; this.tollKm = tollKm;
        }
        /** Ortalama hiz (km/h), guvenli aralikta sinirlanmis. */
        public double avgSpeedKmh() {
            if (durationMin <= 0) return 90;
            return Math.max(60, Math.min(110, distanceKm / (durationMin / 60.0)));
        }
    }

    /** Ara noktalardan OSRM istek yolu: "lon,lat;lon,lat;..." */
    public static String osrmCoordinates(List<Route.Point> waypoints) {
        StringBuilder b = new StringBuilder();
        for (Route.Point p : waypoints) {
            if (b.length() > 0) b.append(';');
            b.append(String.format(Locale.US, "%.5f,%.5f", p.lon, p.lat));
        }
        return b.toString();
    }

    /** Gomulu rotanin bolum baslangiclari + son nokta: OSRM'ye gonderilecek ara noktalar. */
    public static List<Route.Point> waypointsOf(Route route) {
        List<Route.Point> w = new ArrayList<>();
        for (Route.Section s : route.sections) w.add(s.points.get(0));
        Route.Section last = route.sections.get(route.sections.size() - 1);
        w.add(last.points.get(last.points.size() - 1));
        return w;
    }

    public static OsrmRoute parseOsrm(String json) {
        return parseOsrmAll(json).get(0);
    }

    /** Yanittaki tum rotalar (alternatifler dahil). steps=true ile istenmisse ucretli km hesaplanir. */
    public static List<OsrmRoute> parseOsrmAll(String json) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        String code = MiniJson.str(root, "code", "");
        if (!"Ok".equals(code)) throw new IllegalArgumentException("OSRM hatasi: " + code + " " + MiniJson.str(root, "message", ""));
        List<Object> routes = MiniJson.arr(root.get("routes"));
        if (routes.isEmpty()) throw new IllegalArgumentException("OSRM rota dondurmedi");
        List<OsrmRoute> out = new ArrayList<>();
        for (Object ro : routes) {
            Map<String, Object> r = MiniJson.obj(ro);
            Map<String, Object> geom = MiniJson.obj(r.get("geometry"));
            List<double[]> pts = new ArrayList<>();
            for (Object c : MiniJson.arr(geom.get("coordinates"))) {
                List<Object> xy = MiniJson.arr(c);
                pts.add(new double[]{((Number) xy.get(1)).doubleValue(), ((Number) xy.get(0)).doubleValue()});
            }
            if (pts.size() < 2) throw new IllegalArgumentException("OSRM geometrisi bos");
            out.add(new OsrmRoute(pts, MiniJson.num(r, "distance", 0) / 1000.0, MiniJson.num(r, "duration", 0) / 60.0, tollKm(r)));
        }
        return out;
    }

    /** Adimlarin ilk kavsak siniflarinda "toll" olanlarin toplam uzunlugu. Adim yoksa -1. */
    static double tollKm(Map<String, Object> route) {
        Object legs = route.get("legs");
        if (legs == null) return -1;
        double m = 0;
        boolean anySteps = false;
        for (Object lo : MiniJson.arr(legs)) {
            Object steps = MiniJson.obj(lo).get("steps");
            if (steps == null) continue;
            for (Object so : MiniJson.arr(steps)) {
                anySteps = true;
                Map<String, Object> st = MiniJson.obj(so);
                Object ints = st.get("intersections");
                if (ints == null) continue;
                List<Object> il = MiniJson.arr(ints);
                if (il.isEmpty()) continue;
                Object cl = MiniJson.obj(il.get(0)).get("classes");
                if (cl != null && MiniJson.arr(cl).contains("toll")) m += MiniJson.num(st, "distance", 0);
            }
        }
        return anySteps ? m / 1000.0 : -1;
    }

    /** Geometri boyunca esit aralikli n nokta (rakim sorgusu icin). */
    public static List<double[]> samplePoints(OsrmRoute r, int n) {
        double[] cum = cumulative(r.latLon);
        double total = cum[cum.length - 1];
        List<double[]> out = new ArrayList<>();
        for (int k = 0; k < n; k++) out.add(pointAt(r.latLon, cum, total * k / (n - 1)));
        return out;
    }

    /** Open-Meteo rakim sorgusu parametreleri: "latitude=..&longitude=..". */
    public static String openMeteoQuery(List<double[]> pts) {
        StringBuilder la = new StringBuilder(), lo = new StringBuilder();
        for (double[] p : pts) {
            if (la.length() > 0) { la.append(','); lo.append(','); }
            la.append(String.format(Locale.US, "%.5f", p[0]));
            lo.append(String.format(Locale.US, "%.5f", p[1]));
        }
        return "latitude=" + la + "&longitude=" + lo;
    }

    public static double[] parseOpenMeteoElevation(String json) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        Object e = root.get("elevation");
        if (e == null) throw new IllegalArgumentException("Open-Meteo yanitinda 'elevation' yok");
        List<Object> l = MiniJson.arr(e);
        double[] out = new double[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.get(i) == null ? Double.NaN : (Double) l.get(i);
        return out;
    }

    /**
     * Gercek yol rotasi: geometri ~250 m'de bir seyreltilir, mesafe OSRM toplamina olceklenir,
     * rakim (verildiyse) ornek noktalardan km'ye gore dogrusal aktarilir.
     *
     * @param elevations samplePoints(osrm, elevations.length) noktalarinin rakimlari; null ise rakim 0 (duz) kabul edilir.
     */
    public static Route build(String id, String name, String startName, String endName,
                              OsrmRoute osrm, double[] elevations) {
        double[] cum = cumulative(osrm.latLon);
        double total = cum[cum.length - 1];
        List<Route.Point> pts = new ArrayList<>();
        double lastKm = -1;
        for (int i = 0; i < osrm.latLon.size(); i++) {
            boolean last = i == osrm.latLon.size() - 1;
            if (i == 0 || last || cum[i] - lastKm >= SIMPLIFY_KM) {
                double[] p = osrm.latLon.get(i);
                double elev = elevations == null ? 0 : elevAt(elevations, total <= 0 ? 0 : cum[i] / total);
                String nm = i == 0 ? startName : last ? endName : "";
                pts.add(new Route.Point(nm, p[0], p[1], elev));
                lastKm = cum[i];
            }
        }
        double roadKm = osrm.distanceKm > 0 ? osrm.distanceKm : total;
        return new Route(id, name, Collections.singletonList(new Route.Section(name, roadKm, "OSRM", pts)));
    }

    // ---- yardimcilar ----
    private static double[] cumulative(List<double[]> pts) {
        double[] cum = new double[pts.size()];
        for (int i = 1; i < pts.size(); i++) {
            double[] a = pts.get(i - 1), b = pts.get(i);
            cum[i] = cum[i - 1] + Geo.distKm(a[0], a[1], b[0], b[1]);
        }
        return cum;
    }

    private static double[] pointAt(List<double[]> pts, double[] cum, double km) {
        for (int i = 1; i < pts.size(); i++) {
            if (km <= cum[i]) {
                double seg = cum[i] - cum[i - 1];
                double t = seg <= 0 ? 0 : (km - cum[i - 1]) / seg;
                double[] a = pts.get(i - 1), b = pts.get(i);
                return new double[]{a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])};
            }
        }
        return pts.get(pts.size() - 1).clone();
    }

    /** f = 0..1 konumundaki rakim; NaN ornekler en yakin gecerli degerle doldurulur. */
    private static double elevAt(double[] e, double f) {
        double x = f * (e.length - 1);
        int i = (int) Math.floor(x);
        if (i >= e.length - 1) return valid(e, e.length - 1);
        double t = x - i;
        return valid(e, i) * (1 - t) + valid(e, i + 1) * t;
    }

    private static double valid(double[] e, int i) {
        if (!Double.isNaN(e[i])) return e[i];
        for (int d = 1; d < e.length; d++) {
            if (i - d >= 0 && !Double.isNaN(e[i - d])) return e[i - d];
            if (i + d < e.length && !Double.isNaN(e[i + d])) return e[i + d];
        }
        return 0;
    }
}
