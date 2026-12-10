package tr.evrota.engine;

import java.util.List;

/**
 * Gercek tuketim olcumu: surucunun girdigi iki sarj degeri arasindaki dusus, modelin ayni kesim icin
 * tahminiyle (guven payi haric) karsilastirilir. Birden cok kesimden km agirlikli oran cikar ve
 * "tuketim duzeltmesi" onerisi uretilir.
 */
public final class Calibrator {
    private Calibrator() {}

    /** En kisa olculebilir kesim (km) ve en az dusus (%): kisa kesimlerde yuvarlama hatasi buyuk. */
    public static final double MIN_KM = 25, MIN_DROP_PCT = 4;

    public static final class Segment {
        public final double fromKm, toKm, socFrom, socTo, modelPct;
        public Segment(double fromKm, double toKm, double socFrom, double socTo, double modelPct) {
            this.fromKm = fromKm; this.toKm = toKm; this.socFrom = socFrom; this.socTo = socTo; this.modelPct = modelPct;
        }
        public double km() { return toKm - fromKm; }
        public double actualPct() { return socFrom - socTo; }
        public double ratio() { return actualPct() / modelPct; }
    }

    /** Modelin a→b icin batarya yuzdesi tahmini (rakim dahil, guven payi haric). */
    public static double modelPct(Route route, Vehicle v, PlanParams p, double a, double b) {
        if (b <= a) return 0;
        double flat = (b - a) * p.whPerKm(v) / 1000.0;
        double elev = route.elevationEnergyKwh(a, b, v.massKg);
        return Math.max(0, flat + elev) / v.usableKwh * 100.0;
    }

    /** Kesim olcume uygun mu (yeterince uzun, sarj dusmus, arada sarj yok). */
    public static Segment segment(Route route, Vehicle v, PlanParams p, double fromKm, double socFrom, double toKm, double socTo) {
        if (toKm - fromKm < MIN_KM || socFrom - socTo < MIN_DROP_PCT) return null;
        double m = modelPct(route, v, p, fromKm, toKm);
        if (m < 1) return null;
        double r = (socFrom - socTo) / m;
        if (r < 0.5 || r > 2.0) return null; // olcum/giris hatasi
        return new Segment(fromKm, toKm, socFrom, socTo, m);
    }

    /** km agirlikli gercek/tahmin orani; kesim yoksa NaN. */
    public static double ratio(List<Segment> segs) {
        double a = 0, m = 0;
        for (Segment s : segs) { a += s.actualPct(); m += s.modelPct; }
        return m > 0 ? a / m : Double.NaN;
    }

    /** Onerilen tuketim duzeltmesi (%), mevcut duzeltme ve olculen oranla; -20..+30 arasi. */
    public static double suggestedAdjustPct(double currentAdjustPct, double ratio) {
        double v = ((1 + currentAdjustPct / 100.0) * ratio - 1) * 100.0;
        return Math.max(-20, Math.min(30, Math.round(v)));
    }
}
