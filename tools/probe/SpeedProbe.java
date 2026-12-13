import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.regex.*;

/** Valhalla: hiz siniri kapsami. Yerel bicim rota -> shape -> trace_attributes(edge.speed_limit, edge.length). */
public class SpeedProbe {
    static HttpClient c = HttpClient.newHttpClient();
    static String post(String url, String body) throws Exception {
        HttpResponse<String> r = c.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) System.out.println("HTTP " + r.statusCode() + " " + r.body().substring(0, Math.min(300, r.body().length())));
        return r.body();
    }
    public static void main(String[] a) throws Exception {
        String[][] trips = {
            {"Ankara Kazan->Baydigin", "39.97,32.63", "40.22,35.162"},
            {"Istanbul sehir ici", "41.04,28.98", "40.98,29.06"},
            {"Ankara sehir ici", "39.92,32.85", "39.87,32.75"},
            {"Ankara->Antalya", "39.92,32.85", "36.88,30.70"},
            {"Izmir->Bodrum", "38.42,27.14", "37.03,27.43"},
            {"Adana->Gaziantep", "37.00,35.32", "37.07,37.38"},
            {"Kayseri koy yolu", "38.72,35.48", "38.60,35.90"},
        };
        for (String[] t : trips) {
            String[] p0 = t[1].split(","), p1 = t[2].split(",");
            String body = "{\"locations\":[{\"lat\":" + p0[0] + ",\"lon\":" + p0[1] + "},{\"lat\":" + p1[0] + ",\"lon\":" + p1[1] + "}],\"costing\":\"auto\",\"units\":\"kilometers\",\"directions_type\":\"none\"}";
            String s = post("https://valhalla1.openstreetmap.de/route", body);
            System.out.println("== " + t[0] + " native len=" + s.length() + " speed_limit in route: " + s.contains("speed_limit"));
            int si = s.indexOf("\"shape\":\"");
            if (si < 0) { System.out.println("shape yok"); continue; }
            si += 9; StringBuilder sb = new StringBuilder();
            for (int k = si; k < s.length(); k++) { char ch = s.charAt(k); if (ch == '\\') { sb.append(ch).append(s.charAt(++k)); continue; } if (ch == '"') break; sb.append(ch); }
            String shape = sb.toString();
            String tb = "{\"encoded_polyline\":\"" + shape + "\",\"costing\":\"auto\",\"shape_match\":\"edge_walk\",\"filters\":{\"attributes\":[\"edge.speed_limit\",\"edge.length\",\"edge.road_class\"],\"action\":\"include\"}}";
            Thread.sleep(1200);
            long t0 = System.currentTimeMillis();
            String r = post("https://valhalla1.openstreetmap.de/trace_attributes", tb);
            long ms = System.currentTimeMillis() - t0;
            Matcher e = Pattern.compile("\\{[^{}]*\"length\":([0-9.]+)[^{}]*\\}").matcher(r);
            double tot = 0, known = 0; Map<String, Double> byLim = new TreeMap<>(); Map<String, double[]> byClass = new TreeMap<>();
            while (e.find()) {
                String g = e.group(); double len = Double.parseDouble(e.group(1)); tot += len;
                Matcher sl = Pattern.compile("\"speed_limit\":\"?(\\w+)\"?").matcher(g);
                Matcher rc = Pattern.compile("\"road_class\":\"(\\w+)\"").matcher(g);
                String cls = rc.find() ? rc.group(1) : "?";
                double[] cc = byClass.computeIfAbsent(cls, k -> new double[2]); cc[0] += len;
                if (sl.find() && !sl.group(1).equals("0") && !sl.group(1).equals("unlimited")) { known += len; byLim.merge(sl.group(1), len, Double::sum); cc[1] += len; }
            }
            System.out.printf(Locale.US, "trace %d ms len=%d  toplam %.1f km, hiz siniri bilinen %.1f km (%%%.0f)%n", ms, r.length(), tot, known, tot > 0 ? known / tot * 100 : 0);
            for (Map.Entry<String, double[]> x : byClass.entrySet())
                System.out.printf(Locale.US, "   %s: %.1f km, bilinen %%%.0f%n", x.getKey(), x.getValue()[0], x.getValue()[0] > 0 ? x.getValue()[1] / x.getValue()[0] * 100 : 0);
            System.out.println("   siniralar(km): " + byLim);
            if (tot == 0) System.out.println(r.substring(0, Math.min(400, r.length())));
            Thread.sleep(1200);
        }
    }
}
