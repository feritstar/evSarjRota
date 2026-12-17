package tr.evrota.engine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Gomulu JSON verisini (arac, istasyon, rota) okur. Ayni kod hem testlerde hem Android'de calisir. */
public final class DataLoader {
    private DataLoader() {}

    public static final String VEHICLES = "/tr/evrota/data/vehicles.json";
    public static final String STATIONS = "/tr/evrota/data/stations_corridor.json";
    public static final String ROUTE = "/tr/evrota/data/route_ankara_avsallar.json";

    public static String resource(String path) {
        try (InputStream in = DataLoader.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("Kaynak bulunamadi: " + path);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<Vehicle> vehicles(String json) {
        List<Vehicle> out = new ArrayList<>();
        for (Object o : MiniJson.arr(MiniJson.obj(MiniJson.parse(json)).get("vehicles"))) {
            Map<String, Object> m = MiniJson.obj(o);
            List<String> est = new ArrayList<>();
            Object e = m.get("estimated");
            if (e != null) for (Object x : MiniJson.arr(e)) est.add((String) x);
            String brand = MiniJson.str(m, "brand", "");
            String model = MiniJson.str(m, "model", "");
            String variant = MiniJson.str(m, "variant", MiniJson.str(m, "name", ""));
            Vehicle v = new Vehicle(
                    MiniJson.str(m, "id", ""), brand, model, variant,
                    MiniJson.num(m, "usableKwh", 0), MiniJson.num(m, "whKmMild", 0), MiniJson.num(m, "whKmCold", 0),
                    MiniJson.num(m, "dcMaxKw", 0), MiniJson.num(m, "dcAvgKw10to80", 0), MiniJson.num(m, "massKg", 2200),
                    est, MiniJson.str(m, "source", ""));
            v.yearFrom = (int) MiniJson.num(m, "yearFrom", 0);
            v.yearTo = (int) MiniJson.num(m, "yearTo", 0);
            v.grossKwh = MiniJson.num(m, "grossKwh", 0);
            v.wltpKm = MiniJson.num(m, "wltpKm", 0);
            v.soldTr = !m.containsKey("tr") || MiniJson.bool(m, "tr");
            out.add(v);
        }
        return out;
    }

    public static List<Station> stations(String json) {
        List<Station> out = new ArrayList<>();
        for (Object o : MiniJson.arr(MiniJson.obj(MiniJson.parse(json)).get("stations"))) {
            Map<String, Object> m = MiniJson.obj(o);
            boolean kwEst = false;
            Object e = m.get("estimated");
            if (e != null) kwEst = MiniJson.arr(e).contains("kw");
            double kw = MiniJson.num(m, "kw", -1);
            if (kw <= 0) { kw = Station.UNKNOWN_KW_ASSUMED; kwEst = true; }
            out.add(new Station(
                    MiniJson.str(m, "id", ""), MiniJson.str(m, "name", ""), MiniJson.str(m, "operator", "?"),
                    kw, (int) MiniJson.num(m, "sockets", 1), MiniJson.str(m, "connectors", ""),
                    MiniJson.num(m, "lat", 0), MiniJson.num(m, "lon", 0),
                    MiniJson.str(m, "src", ""), MiniJson.str(m, "retrieved", ""),
                    MiniJson.bool(m, "restArea"), MiniJson.bool(m, "hotel"), kwEst, MiniJson.str(m, "note", null)));
            Station st = out.get(out.size() - 1);
            st.acSockets = (int) MiniJson.num(m, "ac", 0);
            st.acKw = MiniJson.num(m, "acKw", Double.NaN);
            Object dk = m.get("dcKws");
            if (dk instanceof List) {
                List<Object> l = MiniJson.arr(dk);
                double[] a = new double[l.size()];
                for (int i = 0; i < a.length; i++) a[i] = ((Number) l.get(i)).doubleValue();
                java.util.Arrays.sort(a);
                for (int i = 0; i < a.length / 2; i++) { double t = a[i]; a[i] = a[a.length - 1 - i]; a[a.length - 1 - i] = t; }
                st.dcKws = a;
            }
        }
        return out;
    }

    public static Route route(String json) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        List<Route.Section> secs = new ArrayList<>();
        for (Object o : MiniJson.arr(root.get("sections"))) {
            Map<String, Object> m = MiniJson.obj(o);
            List<Route.Point> pts = new ArrayList<>();
            for (Object po : MiniJson.arr(m.get("points"))) {
                Map<String, Object> pm = MiniJson.obj(po);
                pts.add(new Route.Point(MiniJson.str(pm, "name", ""), MiniJson.num(pm, "lat", 0),
                        MiniJson.num(pm, "lon", 0), MiniJson.num(pm, "elev", 0)));
            }
            secs.add(new Route.Section(MiniJson.str(m, "name", ""), MiniJson.num(m, "roadKm", 0),
                    MiniJson.str(m, "kmSource", ""), pts));
        }
        return new Route(MiniJson.str(root, "id", ""), MiniJson.str(root, "name", ""), secs);
    }

    public static List<Vehicle> defaultVehicles() { return vehicles(resource(VEHICLES)); }

    public static List<Station> defaultStations() { return stations(resource(STATIONS)); }

    public static Route defaultRoute() { return route(resource(ROUTE)); }
}
