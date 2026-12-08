package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenStreetMap noktalari (dinlenme tesisi, akaryakit istasyonu, il/ilce merkezi) ile istasyonlarin
 * cevresini etiketler. Veri: data/osm/poi_tr.json (ODbL, (c) OpenStreetMap katkicilari).
 */
public final class PoiIndex {
    public static final double SERVICES_M = 400, FUEL_M = 150, CITY_KM = 5, TOWN_KM = 2.5;

    private final Grid services = new Grid(0.01), fuel = new Grid(0.01), cities = new Grid(0.1), towns = new Grid(0.05);
    public final int count;

    public PoiIndex(String json) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        count = load(root, "services", services) + load(root, "fuel", fuel) + load(root, "cities", cities) + load(root, "towns", towns);
    }

    private static int load(Map<String, Object> root, String key, Grid g) {
        Object a = root.get(key);
        if (a == null) return 0;
        int n = 0;
        for (Object o : MiniJson.arr(a)) {
            List<Object> p = MiniJson.arr(o);
            g.add(((Number) p.get(0)).doubleValue(), ((Number) p.get(1)).doubleValue());
            n++;
        }
        return n;
    }

    public void annotate(Collection<Station> stations) {
        for (Station s : stations) {
            s.nearServices = services.within(s.lat, s.lon, SERVICES_M / 1000);
            s.nearFuel = fuel.within(s.lat, s.lon, FUEL_M / 1000);
            s.nearTown = cities.within(s.lat, s.lon, CITY_KM) || towns.within(s.lat, s.lon, TOWN_KM);
            s.poiChecked = true;
        }
    }

    private static final class Grid {
        final double cell;
        final Map<Long, List<double[]>> m = new HashMap<>();
        Grid(double cell) { this.cell = cell; }
        long key(long a, long b) { return a * 100000L + b; }
        void add(double lat, double lon) {
            long k = key((long) Math.floor(lat / cell), (long) Math.floor(lon / cell));
            List<double[]> l = m.get(k);
            if (l == null) { l = new ArrayList<>(); m.put(k, l); }
            l.add(new double[]{lat, lon});
        }
        boolean within(double lat, double lon, double km) {
            long a = (long) Math.floor(lat / cell), b = (long) Math.floor(lon / cell);
            int r = (int) Math.ceil(km / (cell * 80)) ; // hucre ~ cell*111 km (boylamda cos ile ~cell*85)
            for (long i = a - r; i <= a + r; i++)
                for (long j = b - r; j <= b + r; j++) {
                    List<double[]> l = m.get(key(i, j));
                    if (l == null) continue;
                    for (double[] p : l) if (Geo.distKm(lat, lon, p[0], p[1]) <= km) return true;
                }
            return false;
        }
    }
}
