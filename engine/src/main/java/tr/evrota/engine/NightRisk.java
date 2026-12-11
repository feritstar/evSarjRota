package tr.evrota.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Karanlikta daglik kesim analizi. Kural kalkis saatine degil, kesime VARIS saatine baglidir:
 * plan duraklari (surus + sarj suresi) ile her km'nin saati hesaplanir, kesimin basinda veya sonunda
 * gunes batmissa kesim "karanlikta" sayilir.
 */
public final class NightRisk {
    private NightRisk() {}

    public static final class Segment {
        public final Terrain.Segment terrain;
        public final long etaStartMs, etaEndMs;
        public final boolean dark;
        Segment(Terrain.Segment t, long s, long e, boolean dark) { terrain = t; etaStartMs = s; etaEndMs = e; this.dark = dark; }
    }

    public static final class Report {
        public final List<Segment> segments;
        public final double darkKm;
        Report(List<Segment> segments, double darkKm) { this.segments = segments; this.darkKm = darkKm; }
        public boolean hasDark() { return darkKm > 0; }
    }

    /** Yol boyunca km -> yolculuk baslangicindan dakika. Durak sureleri plan parametrelerinden. */
    public static final class Timeline {
        private final double[] km, min;
        Timeline(double[] km, double[] min) { this.km = km; this.min = min; }
        public double minutesAt(double x) {
            if (x <= km[0]) return min[0];
            for (int i = 1; i < km.length; i++) {
                if (x <= km[i]) {
                    double span = km[i] - km[i - 1];
                    double t = span <= 0 ? 0 : (x - km[i - 1]) / span;
                    return min[i - 1] + t * (min[i] - min[i - 1]);
                }
            }
            return min[min.length - 1];
        }
    }

    public static Timeline timeline(Route route, PlanResult plan, double avgSpeedKmh) {
        List<Double> k = new ArrayList<>(), m = new ArrayList<>();
        k.add(0.0); m.add(0.0);
        double t = 0, prevKm = 0;
        if (plan != null && plan.feasible) {
            PlanParams p = plan.paramsUsed;
            for (PlanResult.Stop s : plan.stops) {
                t += s.driveMinFromPrev;
                k.add(s.routeKm); m.add(t);                       // varis
                t += Math.max(s.chargeMin + p.stopOverheadMin, p.minStopMin) + s.waitMin;
                k.add(s.routeKm + 1e-6); m.add(t);                // ayrilis
                prevKm = s.routeKm;
            }
            t += plan.lastLegDriveMin;
        } else {
            t += (route.totalKm() - prevKm) / avgSpeedKmh * 60;
        }
        k.add(route.totalKm()); m.add(t);
        double[] ka = new double[k.size()], ma = new double[m.size()];
        for (int i = 0; i < ka.length; i++) { ka[i] = k.get(i); ma[i] = m.get(i); }
        return new Timeline(ka, ma);
    }

    public static Report analyze(Route route, List<Terrain.Segment> mountains, Timeline tl, long departMs) {
        List<Segment> out = new ArrayList<>();
        double darkKm = 0;
        for (Terrain.Segment s : mountains) {
            long a = departMs + (long) (tl.minutesAt(s.startKm) * 60000);
            long b = departMs + (long) (tl.minutesAt(s.endKm) * 60000);
            double[] pa = route.latLonAt(s.startKm), pb = route.latLonAt(s.endKm);
            double[] pm = route.latLonAt((s.startKm + s.endKm) / 2);
            long mid = (a + b) / 2;
            boolean dark = Sun.isDark(pa[0], pa[1], a) || Sun.isDark(pb[0], pb[1], b) || Sun.isDark(pm[0], pm[1], mid);
            if (dark) darkKm += s.lengthKm();
            out.add(new Segment(s, a, b, dark));
        }
        return new Report(out, darkKm);
    }

    /** Kullanici kurali: aksam 17:00'den sonra ya da sabah 06:00'dan once yola cikilmaz. */
    public static final int EARLIEST_HOUR = 6, LATEST_HOUR = 17;

    /**
     * Daglik kesimlerin tamamini gunduz gecen, yerel saatle 06:00-17:00 arasindaki en yakin kalkis
     * (30 dk adim, -12/+48 saat, simdiden once olmayan). Bulunamazsa -1: yolculuk gunduze sigmiyor.
     */
    public static long suggestDeparture(Route route, List<Terrain.Segment> mountains, Timeline tl, long departMs, long nowMs,
                                        java.util.TimeZone zone) {
        long best = -1, bestGap = Long.MAX_VALUE;
        java.util.Calendar c = java.util.Calendar.getInstance(zone);
        // Oneriler yerel saatle tam ya da bucuk (06:16 degil 06:30)
        c.setTimeInMillis(departMs);
        c.set(java.util.Calendar.MINUTE, c.get(java.util.Calendar.MINUTE) < 30 ? 0 : 30);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        long base = c.getTimeInMillis();
        for (int step = -24; step <= 96; step++) {
            long d = base + step * 30L * 60000;
            if (d < nowMs - 60000) continue;
            c.setTimeInMillis(d);
            int minOfDay = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
            if (minOfDay < EARLIEST_HOUR * 60 || minOfDay > LATEST_HOUR * 60) continue;
            if (analyze(route, mountains, tl, d).hasDark()) continue;
            long gap = Math.abs(d - departMs);
            if (gap < bestGap) { bestGap = gap; best = d; }
        }
        return best;
    }
}
