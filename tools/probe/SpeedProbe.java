import java.net.URI;
import java.net.http.*;
import java.util.*;
import tr.evrota.engine.*;

/** Uctan uca: Guidance istegi -> SpeedLimits istegi -> kapsam (uygulamanin yaptigi gibi). */
public class SpeedProbe {
    static HttpClient c = HttpClient.newHttpClient();
    static String post(String url, String body) throws Exception {
        HttpResponse<String> r = c.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new RuntimeException("HTTP " + r.statusCode() + " " + r.body().substring(0, Math.min(300, r.body().length())));
        return r.body();
    }
    public static void main(String[] a) throws Exception {
        double[][][] trips = { {{39.97, 32.63}, {40.22, 35.162}}, {{41.04, 28.98}, {40.98, 29.06}}, {{39.92, 32.85}, {36.88, 30.70}} };
        for (double[][] t : trips) {
            Guidance g = Guidance.parse(post("https://valhalla1.openstreetmap.de/route", Guidance.request(Arrays.asList(t[0], t[1]), Double.NaN, null, null, null)));
            long t0 = System.currentTimeMillis();
            SpeedLimits s = SpeedLimits.parse(post("https://valhalla1.openstreetmap.de/trace_attributes", SpeedLimits.request(g.pts)), g.totalKm);
            long ms = System.currentTimeMillis() - t0;
            int known = 0, n = 0; StringBuilder sample = new StringBuilder();
            for (double km = 0; km < g.totalKm; km += 0.1) { n++; int v = s.at(km); if (v > 0) known++; }
            for (double km = 0; km < g.totalKm; km += g.totalKm / 12) sample.append(String.format(Locale.US, "%.0fkm:%d ", km, s.at(km)));
            System.out.printf(Locale.US, "== %s %.0f km, pts=%d, %d ms, kesit=%d, bilinen %%%.0f%n   %s%n", Arrays.deepToString(t), g.totalKm, g.pts.size(), ms, s.segments(), 100.0 * known / n, sample);
            Thread.sleep(1500);
        }
    }
}
