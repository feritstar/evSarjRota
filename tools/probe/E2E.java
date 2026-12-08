import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import tr.evrota.engine.*;

/** Uctan uca deneme: gercek servislerle Ankara -> Antalya, aksam kalkisi, Ioniq 5 58 kWh, kis. */
public class E2E {
    static final HttpClient H = HttpClient.newHttpClient();
    static String get(String u) throws Exception {
        return H.send(HttpRequest.newBuilder(URI.create(u)).header("User-Agent", "Rota2Go-probe/1.0").build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }
    static String post(String u, String b) throws Exception {
        return H.send(HttpRequest.newBuilder(URI.create(u)).header("User-Agent", "Rota2Go-probe/1.0")
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(b)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    public static void main(String[] a) throws Exception {
        List<Route.Point> wps = Arrays.asList(new Route.Point("Ankara", 39.92, 32.85, 0), new Route.Point("Antalya", 36.89, 30.71, 0));
        String raw = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/";
        List<Station> st = DataLoader.stations(get(raw + "epdk/stations_dc.json"));
        new PoiIndex(get(raw + "osm/poi_tr.json")).annotate(st);
        Vehicle v = null;
        for (Vehicle x : DataLoader.defaultVehicles()) if (x.id.equals("hyundai-ioniq5-58-rwd")) v = x;
        long depart = ZonedDateTime.of(2026, 12, 10, 17, 30, 0, 0, ZoneId.of("Europe/Istanbul")).toInstant().toEpochMilli();
        for (Double tolls : new Double[]{null, 0.0}) {
            List<RouteBuilder.OsrmRoute> rs = RouteBuilder.parseValhalla(post("https://valhalla1.openstreetmap.de/route",
                    RouteBuilder.valhallaRequest(wps, tolls, true)));
            for (int i = 0; i < rs.size(); i++) {
                RouteBuilder.OsrmRoute o = rs.get(i);
                String q = RouteBuilder.openMeteoQuery(RouteBuilder.samplePoints(o, RouteBuilder.ELEVATION_SAMPLES));
                double[] elev = RouteBuilder.parseOpenMeteoElevation(get("https://api.open-meteo.com/v1/elevation?" + q));
                Route r = RouteBuilder.build("t", "Ankara-Antalya", "Ankara", "Antalya", o, elev);
                PlanParams p = new PlanParams();
                p.season = EnergyModel.Season.WINTER;
                p.avgSpeedKmh = o.avgSpeedKmh();
                p.departureEpochMs = depart;
                PlanResult res = new Planner(r, Site.build(r, st, new Site.Filter()), v).planWithFallback(p);
                List<Terrain.Segment> m = Terrain.mountainSegments(r);
                NightRisk.Timeline tl = NightRisk.timeline(r, res, p.avgSpeedKmh);
                NightRisk.Report rep = NightRisk.analyze(r, m, tl, depart);
                long sug = NightRisk.suggestDeparture(r, m, tl, depart, depart - 86400000L, java.util.TimeZone.getTimeZone("Europe/Istanbul"));
                System.out.printf("%n== use_tolls=%s rota %d: %.0f km, %.0f dk surus, ucretli %.0f km, plan=%s toplam %s%n",
                        tolls, i, o.distanceKm, o.durationMin, o.tollKm, res.feasible, PlanResult.hm(res.totalMin));
                for (Terrain.Segment s : m) System.out.printf("   dag km %.0f-%.0f max %.0f m fark %.0f m%n", s.startKm, s.endKm, s.maxElevM, s.reliefM);
                for (NightRisk.Segment s : rep.segments) System.out.printf("   %s %s%n", ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(s.etaStartMs), ZoneId.of("Europe/Istanbul")).toLocalTime(), s.dark ? "KARANLIK" : "gunduz");
                System.out.printf("   karanlik dag km %.0f, oneri %s%n", rep.darkKm,
                        sug > 0 ? ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(sug), ZoneId.of("Europe/Istanbul")) : "yok");
                for (PlanResult.Stop s : res.stops) System.out.printf("   durak km %.0f %s [%s] %.0f dk sarj%n", s.routeKm, s.site.name, s.site.placeKind(), s.chargeMin);
            }
        }
    }
}
