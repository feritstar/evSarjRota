package tr.evrota.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Adim adim yol tarifi izleyicisi: GPS konumunu yol cizgisine oturtur, siradaki manevraya kalan mesafeyi
 * hesaplar, uygun anlarda Turkce sesli komut uretir ve rotadan cikisi bildirir (yeniden hesaplama uygulamada).
 *
 * Anons sirasi (her manevra icin her biri en fazla bir kez):
 *  - uzak: otoyol hizinda ~2 km kala ("2 kilometre sonra, sağdan çıkın, Eskişehir yönüne")
 *  - orta: hiza gore 800 / 400 / 250 m kala
 *  - yakin: ~7 saniye kala ("Sağa dönün, Atatürk Bulvarı"; hemen ardindan baska manevra varsa "ardından ...")
 */
public final class Navigator {
    /** Rotadan cikis esigi (m); GPS dogrulugu kotuyse buyutulur. */
    public static final double OFF_ROUTE_M = 60;
    /** Ust uste kac konum rota disinda olursa rotadan cikilmis sayilir. */
    public static final int OFF_ROUTE_FIXES = 3;
    /** Bu mesafeden uzun duz yolda "... boyunca düz devam edin" denir (m). */
    public static final double LONG_STRAIGHT_M = 5000;

    public static final class State {
        public double alongKm = Double.NaN;
        public double lateralM = Double.NaN;
        /** Siradaki (sesli) manevranin indeksi; -1: kalmadi. */
        public int next = -1;
        public double distToNextM = Double.NaN;
        public double remainingKm = Double.NaN;
        public double remainingMin = Double.NaN;
        public boolean offRoute;
        public boolean arrived;
        public final List<String> speak = new ArrayList<>();
    }

    private final Guidance g;
    private int seg = -1;
    private double along = Double.NaN;
    /** Ulasilan en ileri nokta: geri kayma (donus yolunda gidis seridine oturma) bununla engellenir. */
    private double maxAlong = Double.NaN;
    private int offCount = 0;
    private boolean offRoute = false;
    private final boolean[] saidFar, saidMid, saidNear;
    private int straightSaidFor = -2;
    private boolean arrived = false;

    public Navigator(Guidance g) {
        this.g = g;
        int n = g.maneuvers.size();
        saidFar = new boolean[n]; saidMid = new boolean[n]; saidNear = new boolean[n];
    }

    public Guidance guidance() { return g; }
    public boolean isOffRoute() { return offRoute; }
    public double alongKm() { return along; }

    /** accuracyM ve speedKmh bilinmiyorsa NaN. */
    public State update(double lat, double lon, double accuracyM, double speedKmh) {
        State st = new State();
        double[] best = project(lat, lon, seg >= 0);
        // Pencerede iyi eslesme yoksa (tunel cikisi, uzun GPS boslugu) tum rota taranir
        if (best == null || (seg >= 0 && best[1] > OFF_ROUTE_M)) {
            double[] full = project(lat, lon, false);
            if (full != null && (best == null || full[1] < best[1] - 20)) best = full;
        }
        if (best == null) return st;
        double lateral = best[1];
        double limit = OFF_ROUTE_M;
        if (!Double.isNaN(accuracyM)) limit = Math.max(limit, Math.min(150, accuracyM * 1.5));
        if (lateral > limit) {
            offCount++;
            if (offCount >= OFF_ROUTE_FIXES) offRoute = true;
        } else {
            offCount = 0;
            if (lateral < limit * 0.6) offRoute = false;
        }
        // Rota disindayken konum ilerletilmez (yanlis manevra anonsu olmasin)
        if (!offRoute) {
            seg = (int) best[2]; along = best[0];
            maxAlong = Double.isNaN(maxAlong) ? along : Math.max(maxAlong, along);
        }
        st.alongKm = along;
        st.lateralM = lateral;
        st.offRoute = offRoute;
        if (Double.isNaN(along)) return st;
        st.remainingKm = Math.max(0, g.totalKm - along);
        st.remainingMin = g.totalKm > 0 ? g.durationMin * st.remainingKm / g.totalKm : Double.NaN;
        if (!arrived && st.remainingKm < 0.03) arrived = true;
        st.arrived = arrived;
        int next = nextSpoken(along);
        st.next = next;
        if (next < 0 || offRoute) return st;
        Guidance.Maneuver m = g.maneuvers.get(next);
        double d = Math.max(0, (m.km - along) * 1000);
        st.distToNextM = d;

        double v = Double.isNaN(speedKmh) || speedKmh < 25 ? 40 : speedKmh;
        double nearD = Math.max(50, v / 3.6 * 7);
        double midD = v >= 80 ? 800 : v >= 50 ? 400 : 250;
        double farD = 2000;
        // Onceki manevradan bu yana uzun duz yol: bir kez "... boyunca düz devam edin"
        if (straightSaidFor != next && d > LONG_STRAIGHT_M && !saidFar[next] && !saidMid[next]) {
            straightSaidFor = next;
            st.speak.add(straight(d, m));
        }
        if (!saidFar[next] && v >= 80 && d <= farD && d > midD + 400) {
            saidFar[next] = true;
            st.speak.add(Guidance.distPhrase(d) + ", " + Guidance.lower(Guidance.phrase(m)) + ".");
        } else if (!saidMid[next] && d <= midD && d > nearD + 60) {
            saidMid[next] = saidFar[next] = true;
            st.speak.add(Guidance.distPhrase(d) + ", " + Guidance.lower(Guidance.phrase(m)) + "." + lanes(m));
        } else if (!saidNear[next] && d <= nearD) {
            saidNear[next] = saidMid[next] = saidFar[next] = true;
            String s = Guidance.phrase(m);
            int after = nextSpokenAfter(next);
            if (after >= 0 && !m.isArrival()) {
                Guidance.Maneuver m2 = g.maneuvers.get(after);
                if ((m2.km - m.km) * 1000 < 250) {
                    s += (I18n.en() ? ", then " : ", ardından ") + Guidance.lower(Guidance.action(m2));
                    saidMid[after] = saidFar[after] = true; // ayrica orta mesafe anonsu yapilmaz
                }
            }
            st.speak.add(s + "." + lanes(m));
        }
        return st;
    }

    private static String lanes(Guidance.Maneuver m) {
        String l = Guidance.lanePhrase(m.lanes);
        return l.isEmpty() ? "" : " " + l + ".";
    }

    private String straight(double d, Guidance.Maneuver m) {
        long km = d >= 20000 ? Math.round(d / 5000.0) * 5 : Math.round(d / 1000.0);
        if (I18n.en()) return "Continue straight for " + km + " kilometers" + (m.isArrival() ? "." : ", then " + Guidance.lower(Guidance.action(m)) + ".");
        return km + " kilometre boyunca düz devam edin" + (m.isArrival() ? "." : ", sonra " + Guidance.lower(Guidance.action(m)) + ".");
    }

    /** Konumdan sonraki ilk sesli manevra. */
    private int nextSpoken(double alongKm) {
        for (int i = 0; i < g.maneuvers.size(); i++) {
            Guidance.Maneuver m = g.maneuvers.get(i);
            if (m.silent()) continue;
            if (m.km > alongKm - 0.015) return i;
        }
        return -1;
    }

    private int nextSpokenAfter(int i) {
        for (int k = i + 1; k < g.maneuvers.size(); k++) if (!g.maneuvers.get(k).silent()) return k;
        return -1;
    }

    /**
     * Yol cizgisine izdusum: {km, yanal m, segment}. windowed: son segmentin biraz gerisinden ileriye dogru arar
     * (bolunmus yolda karsi seride oturmayi engeller).
     */
    private double[] project(double lat, double lon, boolean windowed) {
        List<double[]> p = g.pts;
        int n = p.size();
        if (n < 2) return null;
        int from = 0, to = n - 2;
        if (windowed) { from = Math.max(0, seg - 30); to = Math.min(n - 2, seg + 400); }
        // Yonca kavsak / kendine yakin gecen yol: ileriye buyuk sicrama ancak belirgin sekilde daha yakinsa kabul
        double prev = along;
        double cos = Math.cos(Math.toRadians(lat));
        double bestD2 = Double.MAX_VALUE, bestKm = 0; int bestSeg = -1;
        for (int i = from; i <= to; i++) {
            double[] a = p.get(i), b = p.get(i + 1);
            double ax = (a[1] - lon) * cos, ay = a[0] - lat;
            double bx = (b[1] - lon) * cos, by = b[0] - lat;
            double dx = bx - ax, dy = by - ay;
            double len2 = dx * dx + dy * dy;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
            double px = ax + t * dx, py = ay + t * dy;
            double d2 = px * px + py * py;
            if (windowed && !Double.isNaN(prev)) {
                double kmHere = g.cum[i] + t * (g.cum[i + 1] - g.cum[i]);
                // 300 m'den fazla ileri ya da ulasilan en ileri noktanin 30 m'den fazla gerisi: 40 m ceza
                if (kmHere - prev > 0.3 || kmHere < maxAlong - 0.03) {
                    double pen = Math.sqrt(d2) + 40 / 111_195.0;
                    d2 = pen * pen;
                }
            }
            if (d2 < bestD2 - 1e-14) {
                bestD2 = d2; bestSeg = i;
                bestKm = g.cum[i] + t * (g.cum[i + 1] - g.cum[i]);
            }
        }
        if (bestSeg < 0) return null;
        double[] a = p.get(bestSeg), b = p.get(bestSeg + 1);
        double tt = (g.cum[bestSeg + 1] - g.cum[bestSeg]) <= 0 ? 0 : (bestKm - g.cum[bestSeg]) / (g.cum[bestSeg + 1] - g.cum[bestSeg]);
        double plat = a[0] + tt * (b[0] - a[0]), plon = a[1] + tt * (b[1] - a[1]);
        double meters = Math.hypot((plon - lon) * cos, plat - lat) * 111_195.0;
        return new double[]{bestKm, meters, bestSeg};
    }
}
