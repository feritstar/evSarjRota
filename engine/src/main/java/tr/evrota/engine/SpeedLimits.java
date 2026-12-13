package tr.evrota.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Yol tarifi cizgisi boyunca hiz siniri (OSM maxspeed, Valhalla trace_attributes ile).
 * Bilinmeyen yerde 0 doner; ekran tahmin gostermez. Olculen kapsam (2026-12): otoyol ~%100,
 * bolunmus yol %0-99, il/koy yollari dusuk.
 */
public final class SpeedLimits {
    private final double[] from, to;
    private final int[] limit;

    private SpeedLimits(double[] from, double[] to, int[] limit) { this.from = from; this.to = to; this.limit = limit; }

    public static final SpeedLimits EMPTY = new SpeedLimits(new double[0], new double[0], new int[0]);

    /** Cizginin Valhalla'da ayni kenarlar uzerinden yurunmesi (edge_walk): cizgi Valhalla rotasindan gelir. */
    public static String request(List<double[]> pts) {
        return "{\"encoded_polyline\":\"" + jsonEscape(encodePolyline6(pts)) + "\",\"costing\":\"auto\",\"shape_match\":\"edge_walk\","
            + "\"filters\":{\"attributes\":[\"edge.speed_limit\",\"edge.length\"],\"action\":\"include\"}}";
    }

    /** Ekranda gosterilecek gecerli deger mi: 10'un kati, 20..140 (ör. mil donusumu 82 gibi supheli degerler elenir). */
    static boolean plausible(int v) { return v >= 20 && v <= 140 && v % 10 == 0; }

    /** @param totalKm cizginin kendi uzunlugu; kenar uzunluklari buna olceklenir (kucuk farklar). */
    public static SpeedLimits parse(String json, double totalKm) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        Object e = root.get("edges");
        if (e == null) return EMPTY;
        List<Object> edges = MiniJson.arr(e);
        double sum = 0;
        for (Object o : edges) sum += MiniJson.num(MiniJson.obj(o), "length", 0);
        if (sum <= 0) return EMPTY;
        double scale = totalKm > 0 ? totalKm / sum : 1;
        List<double[]> seg = new ArrayList<>();
        double at = 0;
        for (Object o : edges) {
            Map<String, Object> m = MiniJson.obj(o);
            double len = MiniJson.num(m, "length", 0) * scale;
            Object sl = m.get("speed_limit");
            int v = sl instanceof Number ? (int) Math.round(((Number) sl).doubleValue()) : 0;
            if (plausible(v)) {
                double[] last = seg.isEmpty() ? null : seg.get(seg.size() - 1);
                if (last != null && last[2] == v && Math.abs(last[1] - at) < 1e-6) last[1] = at + len;
                else seg.add(new double[]{at, at + len, v});
            }
            at += len;
        }
        double[] f = new double[seg.size()], t = new double[seg.size()]; int[] l = new int[seg.size()];
        for (int i = 0; i < seg.size(); i++) { f[i] = seg.get(i)[0]; t[i] = seg.get(i)[1]; l[i] = (int) seg.get(i)[2]; }
        return new SpeedLimits(f, t, l);
    }

    /** Cizgi uzerinde km'deki sinir; bilinmiyorsa 0. */
    public int at(double km) {
        if (Double.isNaN(km)) return 0;
        int lo = 0, hi = from.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (km < from[mid]) hi = mid - 1;
            else if (km > to[mid]) lo = mid + 1;
            else return limit[mid];
        }
        return 0;
    }

    public int segments() { return limit.length; }

    static String encodePolyline6(List<double[]> pts) {
        StringBuilder b = new StringBuilder();
        long pl = 0, pn = 0;
        for (double[] p : pts) {
            long la = Math.round(p[0] * 1e6), lo = Math.round(p[1] * 1e6);
            enc(la - pl, b); enc(lo - pn, b);
            pl = la; pn = lo;
        }
        return b.toString();
    }

    private static void enc(long v, StringBuilder b) {
        v = v < 0 ? ~(v << 1) : (v << 1);
        while (v >= 0x20) { b.append((char) ((0x20 | (v & 0x1f)) + 63)); v >>= 5; }
        b.append((char) (v + 63));
    }

    private static String jsonEscape(String s) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) { if (c == '"' || c == '\\') b.append('\\'); b.append(c); }
        return b.toString();
    }

    @Override public String toString() { return String.format(Locale.ROOT, "SpeedLimits[%d]", limit.length); }
}
