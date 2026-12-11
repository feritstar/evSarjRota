package tr.evrota.engine;

import java.util.ArrayList;
import java.util.List;

public final class PlanResult {

    public static final class Stop {
        public final Site site;
        public final double routeKm;
        public final double legKm;
        public final double driveMinFromPrev;
        public final double arriveSocPct;
        public final double departSocPct;
        public final double chargeMin;
        /** Bu istasyon calismazsa gidilecek sonraki site (null: varis noktasi). */
        public final Site backup;
        /** Bu durak atlanirsa yedege (veya varisa) varis sarji, %. Negatifse mahsur kalma riski. */
        public final double backupArriveSocPct;
        /** Tahmini soket bekleme suresi (dk): takvim/saat yogunlugu + kullanici bildirimleri. */
        public double waitMin;
        /** Varis anindaki yogunluk duzeyi ve donem adi (null: normal gun). */
        public Busy.Level busyLevel = Busy.Level.LOW;
        public String busyPeriod;
        /** Tahmini varis zamani (epoch ms; kalkis bilinmiyorsa 0). */
        public long etaMs;

        Stop(Site site, double routeKm, double legKm, double driveMinFromPrev, double arriveSocPct,
             double departSocPct, double chargeMin, Site backup, double backupArriveSocPct) {
            this.site = site; this.routeKm = routeKm; this.legKm = legKm; this.driveMinFromPrev = driveMinFromPrev;
            this.arriveSocPct = arriveSocPct; this.departSocPct = departSocPct; this.chargeMin = chargeMin;
            this.backup = backup; this.backupArriveSocPct = backupArriveSocPct;
        }

        public boolean critical(double floorPct) { return backupArriveSocPct < floorPct; }

        /** Bu durakta faturalanacak yaklasik enerji (kWh, sarj kaybi dahil). */
        public double energyKwh(Vehicle v) { return Math.max(0, departSocPct - arriveSocPct) / 100.0 * v.usableKwh * Prices.CHARGE_LOSS; }
        /** Liste fiyati (TL/kWh) ya da NaN. */
        public double priceTlKwh() { return site.priceTlKwh(); }
        /** Yaklasik durak ucreti (TL); fiyat bilinmiyorsa varsayilanla. */
        public double costTl(Vehicle v, double defaultPrice) {
            double p = priceTlKwh();
            return energyKwh(v) * (Double.isNaN(p) ? defaultPrice : p);
        }
    }

    /** Yolculugun yaklasik toplam sarj ucreti (TL). */
    public double totalCostTl(Vehicle v) {
        double c = 0;
        for (Stop s : stops) c += s.costTl(v, paramsUsed.defaultPriceTlKwh);
        return c;
    }

    /** Fiyati bilinmeyen durak var mi. */
    public boolean anyUnknownPrice() {
        for (Stop s : stops) if (Double.isNaN(s.priceTlKwh())) return true;
        return false;
    }

    /** Toplam tahmini bekleme (dk); totalMin'e dahildir. */
    public double waitMin;

    public final boolean feasible;
    public final List<Stop> stops;
    public final double totalKm;
    public final double driveMin;
    public final double chargeMin;
    public final double totalMin;
    public final double arriveDestSocPct;
    public final double lastLegKm;
    public final double lastLegDriveMin;
    public final double whPerKmUsed;
    public final List<String> warnings;
    public final PlanParams paramsUsed;

    PlanResult(boolean feasible, List<Stop> stops, double totalKm, double driveMin, double chargeMin, double totalMin,
               double arriveDestSocPct, double lastLegKm, double lastLegDriveMin, double whPerKmUsed,
               List<String> warnings, PlanParams paramsUsed) {
        this.feasible = feasible; this.stops = stops; this.totalKm = totalKm; this.driveMin = driveMin;
        this.chargeMin = chargeMin; this.totalMin = totalMin; this.arriveDestSocPct = arriveDestSocPct;
        this.lastLegKm = lastLegKm; this.lastLegDriveMin = lastLegDriveMin; this.whPerKmUsed = whPerKmUsed;
        this.warnings = warnings; this.paramsUsed = paramsUsed;
    }

    static PlanResult infeasible(double totalKm, double whKm, List<String> warnings, PlanParams p) {
        return new PlanResult(false, new ArrayList<Stop>(), totalKm, 0, 0, 0, 0, 0, 0, whKm, warnings, p);
    }

    /** Duz metin ozet (test ve hata ayiklama icin). */
    public String describe() {
        StringBuilder b = new StringBuilder();
        if (!feasible) {
            b.append("PLAN YOK\n");
            for (String w : warnings) b.append("  ! ").append(w).append('\n');
            return b.toString();
        }
        b.append(String.format("Toplam %.0f km, %s (surus %s, sarj %s), tuketim %.0f Wh/km%n",
                totalKm, hm(totalMin), hm(driveMin), hm(chargeMin), whPerKmUsed));
        for (Stop s : stops) {
            b.append(String.format("  km %5.0f  %-48s %3.0f%% -> %3.0f%%  %4.0f dk  (%.0f kW, %d soket, %s) yedek: %s %.0f%%%n",
                    s.routeKm, trunc(s.site.name, 48), s.arriveSocPct, s.departSocPct, s.chargeMin,
                    s.site.maxKw(), s.site.dcSockets(), s.site.operators(),
                    s.backup == null ? "varis" : trunc(s.backup.name, 30), s.backupArriveSocPct));
        }
        b.append(String.format("  Varis: %%%.0f%n", arriveDestSocPct));
        for (String w : warnings) b.append("  ! ").append(w).append('\n');
        return b.toString();
    }

    public static String hm(double min) {
        int m = (int) Math.round(min);
        return (m / 60) + " sa " + (m % 60) + " dk";
    }

    private static String trunc(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
