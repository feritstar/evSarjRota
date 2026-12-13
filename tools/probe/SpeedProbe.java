import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.regex.*;

/** Valhalla OSRM bicimi: hiz siniri (annotation.maxspeed) kapsamini olcer. */
public class SpeedProbe {
    public static void main(String[] a) throws Exception {
        double[][][] trips = {
            {{39.97, 32.63}, {40.22, 35.162}},   // Ankara Kazan -> Baydigin
            {{41.04, 28.98}, {40.98, 29.06}},    // Istanbul sehir ici
            {{39.92, 32.85}, {36.88, 30.70}},    // Ankara -> Antalya
            {{38.42, 27.14}, {37.03, 27.43}},    // Izmir -> Bodrum
            {{37.00, 35.32}, {37.07, 37.38}},    // Adana -> Gaziantep
        };
        HttpClient c = HttpClient.newHttpClient();
        for (double[][] t : trips) {
            for (String extra : new String[]{"", ",\"annotations\":[\"maxspeed\"]"}) {
                String body = String.format(Locale.US,
                    "{\"locations\":[{\"lat\":%f,\"lon\":%f},{\"lat\":%f,\"lon\":%f}],\"costing\":\"auto\",\"units\":\"kilometers\",\"format\":\"osrm\",\"language\":\"tr-TR\"%s}",
                    t[0][0], t[0][1], t[1][0], t[1][1], extra);
                HttpResponse<String> r = c.send(HttpRequest.newBuilder(URI.create("https://valhalla1.openstreetmap.de/route"))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString());
                String s = r.body();
                int i = s.indexOf("\"maxspeed\"");
                System.out.println("== " + Arrays.deepToString(t) + " extra=" + !extra.isEmpty() + " http=" + r.statusCode() + " len=" + s.length() + " maxspeedAt=" + i);
                if (i >= 0) {
                    System.out.println(s.substring(i, Math.min(s.length(), i + 400)));
                    // say: bilinen / bilinmeyen
                    Matcher m = Pattern.compile("\\{\"speed\":(\\d+)[^}]*\\}|\\{\"unknown\":true\\}|\\{\"none\":true\\}").matcher(s.substring(i));
                    int known = 0, unk = 0, none = 0; Map<String,Integer> h = new TreeMap<>();
                    while (m.find()) { if (m.group(1) != null) { known++; h.merge(m.group(1), 1, Integer::sum); } else if (m.group().contains("unknown")) unk++; else none++; }
                    System.out.println("known=" + known + " unknown=" + unk + " none=" + none + " hist=" + h);
                    // mesafe agirlikli: annotation.distance
                }
                int j = s.indexOf("\"annotation\"");
                if (j >= 0 && i < 0) System.out.println(s.substring(j, Math.min(s.length(), j + 300)));
                Thread.sleep(1500);
            }
        }
    }
}
