package tr.evrota.engine;

import java.util.Calendar;

/** Sicakliga ve mevsime gore tuketim, arac sarj egrisi. */
public final class EnergyModel {
    private EnergyModel() {}

    public enum Season {
        WINTER("Kış", 2), SPRING_AUTUMN("İlkbahar/Sonbahar", 14), SUMMER("Yaz", 30);
        public final String label;
        /** Koridor icin varsayilan ortalama sicaklik (C) - tahmin. */
        public final double defaultTempC;
        Season(String label, double t) { this.label = label; this.defaultTempC = t; }

        /** Ay (1-12) -> mevsim. Ara-Sub kis, Haz-Eyl yaz, digerleri ara mevsim. */
        public static Season ofMonth(int month) {
            if (month == 12 || month <= 2) return WINTER;
            if (month >= 6 && month <= 9) return SUMMER;
            return SPRING_AUTUMN;
        }

        public static Season now() {
            return ofMonth(Calendar.getInstance().get(Calendar.MONTH) + 1);
        }
    }

    /**
     * Wh/km, 110 km/h otoyol. -10 C ile 23 C arasinda soguk/iliman degerler arasinda dogrusal;
     * 23 C ustunde klima payi: 30 C'de acPenaltyAt30 orani kadar artis (dogrusal, 40 C'de sinirli).
     */
    public static double whPerKm(Vehicle v, double tempC, double acPenaltyAt30) {
        if (tempC <= -10) return v.whKmCold;
        if (tempC <= 23) return v.whKmMild + (v.whKmCold - v.whKmMild) * (23 - tempC) / 33.0;
        double t = Math.min(tempC, 40);
        return v.whKmMild * (1 + acPenaltyAt30 * (t - 23) / 7.0);
    }

    /**
     * Seyir hizinin tuketime etkisi, 110 km/h = 1. Tuketimin ~%62'si hava direnci (hizin karesiyle),
     * kalani yuvarlanma ve yan tuketim kabul edilir. 90 km/h ~0,80; 80 km/h ~0,71. Yaklasik.
     */
    public static double speedFactor(double kmh) {
        double r = Math.max(40, Math.min(140, kmh)) / 110.0;
        return 0.38 + 0.62 * r * r;
    }

    /** Genel DC sarj egrisi bicimi (0..1), SoC yuzdesine gore. */
    static double shape(double soc) {
        if (soc < 10) return 0.8 + 0.02 * soc;
        if (soc <= 50) return 1.0;
        if (soc <= 80) return 1.0 - 0.45 * (soc - 50) / 30.0;
        return 0.55 - 0.43 * (Math.min(soc, 100) - 80) / 20.0;
    }

    /** Arac sarj egrisi: 10-80 ortalamasi araç verisine, tepe degeri dcMaxKw'ye uyacak sekilde olceklenir. */
    public static final class ChargeCurve {
        private final Vehicle v;
        private final double scale;

        public ChargeCurve(Vehicle v) {
            this.v = v;
            double target = v.dcAvgKw10to80;
            double sc = target;
            for (int it = 0; it < 60; it++) {
                double avg = averagePower(sc, 10, 80, Double.MAX_VALUE);
                if (Math.abs(avg - target) < 0.05) break;
                sc *= target / avg;
            }
            this.scale = sc;
        }

        private double averagePower(double sc, double from, double to, double stationKw) {
            // ortalama guc = enerji / sure
            double e = 0, t = 0;
            for (double s = from; s < to; s += 0.5) {
                double p = Math.min(Math.min(v.dcMaxKw, sc * shape(s + 0.25)), stationKw);
                e += 0.5; t += 0.5 / p;
            }
            return e / t;
        }

        public double powerKw(double soc, double stationKw) {
            return Math.min(Math.min(v.dcMaxKw, scale * shape(soc)), stationKw * 0.92);
        }

        /** fromPct'den toPct'ye sarj suresi (dakika). */
        public double minutes(double fromPct, double toPct, double stationKw) {
            if (toPct <= fromPct) return 0;
            double min = 0;
            double step = 0.5;
            for (double s = fromPct; s < toPct; s += step) {
                double ds = Math.min(step, toPct - s);
                double p = powerKw(s + ds / 2, stationKw);
                min += (v.usableKwh * ds / 100.0) / p * 60.0;
            }
            return min;
        }
    }
}
