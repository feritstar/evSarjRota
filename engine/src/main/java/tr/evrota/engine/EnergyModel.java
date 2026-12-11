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
     * Iklimlendirme ve konfor yukleri (klima, kabin isitma, koltuk ve direksiyon isitma), kW.
     * Bu yukler zamana bagli oldugu icin km basina etkileri ortalama hizla bolunerek bulunur:
     * 2 kW isitma 100 km/h'de 20 Wh/km, 60 km/h'de 33 Wh/km ekler. Katsayilar yayinlanmis olcum
     * araliklarina gore secilmis yaklasik degerlerdir (Tahmin): kabin isi kaybi ~0,085 kW/K,
     * gunes yuku ~1 kW (yazin), klima COP ~2,2, isi pompasi COP -10 C'de ~1,9, 10 C'de ~3,3,
     * koltuk isitma ~60 W/koltuk (surekli), direksiyon ~80 W, fan ve elektronik ~150 W.
     */
    public static final class Climate {
        /** Kabin iklimlendirme: 0 kapali, 1 eko (kis 19,5 C / yaz 25 C), 2 normal (21 C / 22 C). */
        public int cabin = 2;
        /** Isitmali koltuk sayisi (0-2), yalnizca 15 C alti. */
        public int seatHeaters = 1;
        /** Direksiyon isitma, yalnizca 15 C alti. */
        public boolean steeringHeater = false;
        /** Isi pompasi: 0 bilinmiyor, 1 var, 2 yok. */
        public int heatPump = 0;

        public Climate copy() {
            Climate c = new Climate();
            c.cabin = cabin; c.seatHeaters = seatHeaters; c.steeringHeater = steeringHeater; c.heatPump = heatPump;
            return c;
        }

        public static double heatPumpCop(double t) { return Math.max(1.3, Math.min(3.5, 2.6 + 0.07 * t)); }

        /** Kabin isitma/sogutma (fan dahil), kW. */
        public double cabinKw(double t) {
            if (cabin == 0) return 0;
            double kw = 0.15;
            double heatSet = cabin == 1 ? 19.5 : 21, coolSet = cabin == 1 ? 25 : 22;
            if (t < heatSet - 2) {
                double q = 0.085 * (heatSet - t);
                double cop = heatPumpCop(t);
                double inv = heatPump == 1 ? 1 / cop : heatPump == 2 ? 1 : 0.5 + 0.5 / cop;
                kw += q * inv;
            } else if (t > coolSet) {
                double sun = Math.max(0, Math.min(1, (t - 20) / 10.0));
                kw += (0.08 * (t - coolSet) + sun) / 2.2;
            }
            return kw;
        }

        /** Koltuk ve direksiyon isitma, kW. */
        public double extrasKw(double t) {
            if (t >= 15) return 0;
            return Math.max(0, Math.min(2, seatHeaters)) * 0.06 + (steeringHeater ? 0.08 : 0);
        }

        public double totalKw(double t) { return cabinKw(t) + extrasKw(t); }

        /** Katalogdaki "soguk" (-10 C, isitma acik, 110 km/h) degerinin icerdigi varsayilan isitma. */
        public static final Climate REFERENCE = reference();
        private static Climate reference() { Climate c = new Climate(); c.seatHeaters = 0; return c; }
    }

    /** Katalog soguk degerinden iklimlendirme payi cikarilinca kalan soguk etkisi (batarya, hava yogunlugu, lastik), Wh/km. */
    static double coldNonHvacWhKm(Vehicle v) {
        double refHvac = Climate.REFERENCE.totalKw(-10) * 1000 / 110.0;
        return Math.max(0, v.whKmCold - v.whKmMild - refHvac);
    }

    /** 110 km/h, iklimlendirme haric surus tuketimi (Wh/km): ilimanda katalog degeri, sogukta batarya/hava etkisi eklenir. */
    public static double baseWhPerKm(Vehicle v, double tempC) {
        double f = Math.max(0, Math.min(1, (23 - tempC) / 33.0));
        return v.whKmMild + coldNonHvacWhKm(v) * f;
    }

    /** Iklimlendirme payi (Wh/km) verilen ortalama hizda. */
    public static double hvacWhPerKm(Climate c, double tempC, double avgKmh) {
        return c.totalKw(tempC) * 1000.0 / Math.max(30, avgKmh);
    }

    /** Toplam tuketim (Wh/km): surus (seyir hizina gore) + iklimlendirme (ortalama hiza gore). */
    public static double whPerKm(Vehicle v, double tempC, Climate c, double cruiseKmh, double avgKmh) {
        return baseWhPerKm(v, tempC) * speedFactor(cruiseKmh) + hvacWhPerKm(c, tempC, avgKmh);
    }

    /** Gosterim icin: varsayilan konfor ayari, 110 km/h seyir, 95 km/h ortalama. */
    public static double whPerKm(Vehicle v, double tempC) {
        return whPerKm(v, tempC, new Climate(), 110, 95);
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
