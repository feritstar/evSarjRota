package tr.evrota.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Daglik kesim tespiti. Haritada "dag yolu" etiketi olmadigi icin rakimdan cikarilir: bir noktanin
 * cevresindeki pencerede (+-6 km) rakim farki esigi asiyorsa kesim daglik sayilir. Orta Anadolu gibi yuksek
 * ama duz platolar (1000 m civari) bu sayede daglik sayilmaz.
 */
public final class Terrain {
    private Terrain() {}

    public static final double WINDOW_KM = 6;
    public static final double RELIEF_M = 250;
    public static final double MERGE_GAP_KM = 3;
    public static final double MIN_LEN_KM = 4;

    /** Daglik kesim: baslangic/bitis km, en yuksek rakim, pencere ici en buyuk rakim farki. */
    public static final class Segment {
        public final double startKm, endKm, maxElevM, reliefM;
        Segment(double s, double e, double maxElev, double relief) {
            startKm = s; endKm = e; maxElevM = maxElev; reliefM = relief;
        }
        public double lengthKm() { return endKm - startKm; }
    }

    public static List<Segment> mountainSegments(Route r) {
        List<Segment> out = new ArrayList<>();
        double total = r.totalKm();
        if (total <= 0 || !hasElevation(r)) return out;
        int n = (int) Math.floor(total) + 1;
        double[] elev = new double[n];
        for (int i = 0; i < n; i++) elev[i] = r.elevAt(Math.min(i, total));
        int w = (int) WINDOW_KM;
        double segStart = -1, lastHit = -1, maxE = 0, maxRel = 0;
        for (int i = 0; i < n; i++) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (int k = Math.max(0, i - w); k <= Math.min(n - 1, i + w); k++) { lo = Math.min(lo, elev[k]); hi = Math.max(hi, elev[k]); }
            double rel = hi - lo;
            if (rel >= RELIEF_M) {
                if (segStart < 0 || i - lastHit > MERGE_GAP_KM) {
                    flush(out, segStart, lastHit, maxE, maxRel);
                    segStart = i; maxE = 0; maxRel = 0;
                }
                lastHit = i;
                maxE = Math.max(maxE, elev[i]);
                maxRel = Math.max(maxRel, rel);
            }
        }
        flush(out, segStart, lastHit, maxE, maxRel);
        return out;
    }

    private static void flush(List<Segment> out, double s, double e, double maxE, double rel) {
        if (s >= 0 && e - s >= MIN_LEN_KM) out.add(new Segment(s, e, maxE, rel));
    }

    private static boolean hasElevation(Route r) {
        for (Route.Point p : r.vertices) if (Math.abs(p.elevM) > 1) return true;
        return false;
    }
}
