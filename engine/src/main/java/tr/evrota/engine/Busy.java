package tr.evrota.engine;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Sarj istasyonu yogunluk tahmini (anlik veri yokken). Turkiye'de yogunluk bayram/arife gunleri, resmi tatiller,
 * yaz hafta sonlari ve gunun saatine gore belirgin degisir. Talep (0..1) takvim ve saatten, beklenen bekleme
 * suresi talep ve sitedeki DC soket sayisindan hesaplanir. Katsayilar Tahmin'dir; kullanici bildirimleri ve
 * olculen beklemelerle zamanla duzeltilmelidir.
 */
public final class Busy {
    private Busy() {}

    public static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    /** Dini bayramlar (Diyanet takvimi): arife, ilk gun, son gun. */
    static final String[][] BAYRAM = {
            {"2025-03-29", "2025-03-30", "2025-04-01", "Ramazan Bayramı"},
            {"2025-06-05", "2025-06-06", "2025-06-09", "Kurban Bayramı"},
            {"2026-03-19", "2026-03-20", "2026-03-22", "Ramazan Bayramı"},
            {"2026-05-26", "2026-05-27", "2026-05-30", "Kurban Bayramı"},
            {"2027-03-08", "2027-03-09", "2027-03-11", "Ramazan Bayramı"},
            {"2027-05-15", "2027-05-16", "2027-05-19", "Kurban Bayramı"},
    };
    /** Sabit resmi tatiller (ay, gun). 29 Ekim'in arifesi (28 Ekim ogleden sonra) ayrica sayilir. */
    static final int[][] FIXED = {{1, 1}, {4, 23}, {5, 1}, {5, 19}, {7, 15}, {8, 30}, {10, 29}};

    public enum Level {
        LOW("Düşük"), MEDIUM("Orta"), HIGH("Yüksek"), PEAK("Çok yüksek");
        public final String label;
        Level(String l) { label = I18n.t(l); }
    }

    /** Talep ve donem adi. */
    public static final class Demand {
        public final double value;
        public final String period;
        Demand(double v, String p) { value = v; period = p; }
    }

    static boolean fixedHoliday(LocalDate d) {
        for (int[] f : FIXED) if (d.getMonthValue() == f[0] && d.getDayOfMonth() == f[1]) return true;
        return false;
    }

    /** Gun bazli talep (saat etkisi haric). */
    static Demand dayDemand(LocalDate d) {
        for (String[] b : BAYRAM) {
            LocalDate eve = LocalDate.parse(b[0]), first = LocalDate.parse(b[1]), last = LocalDate.parse(b[2]);
            if (d.isBefore(eve.minusDays(3)) || d.isAfter(last.plusDays(2))) continue;
            String n = I18n.t(b[3]);
            if (d.equals(eve)) return new Demand(1.0, I18n.t("{0} arifesi (gidiş yoğunluğu)", n));
            if (d.isBefore(eve)) {
                long k = eve.toEpochDay() - d.toEpochDay();
                return new Demand(k == 1 ? 0.85 : k == 2 ? 0.7 : 0.5, I18n.t("{0} öncesi (gidiş yoğunluğu)", n));
            }
            if (d.equals(first)) return new Demand(0.6, I18n.t("{0} 1. gün", n));
            if (d.equals(last)) return new Demand(0.9, I18n.t("{0} son günü (dönüş yoğunluğu)", n));
            if (d.isAfter(last)) {
                long k = d.toEpochDay() - last.toEpochDay();
                return new Demand(k == 1 ? 1.0 : 0.6, I18n.t("{0} sonrası (dönüş yoğunluğu)", n));
            }
            return new Demand(0.45, n);
        }
        DayOfWeek w = d.getDayOfWeek();
        boolean summer = (d.getMonthValue() == 6 && d.getDayOfMonth() >= 15) || d.getMonthValue() == 7 || d.getMonthValue() == 8
                || (d.getMonthValue() == 9 && d.getDayOfMonth() <= 15);
        if (fixedHoliday(d) || (d.getMonthValue() == 10 && d.getDayOfMonth() == 28))
            return new Demand(summer ? 0.6 : 0.45, I18n.t("Resmî tatil"));
        // Uzun hafta sonu: Cuma/Pazartesi resmi tatil ise bitisik hafta sonu
        if ((w == DayOfWeek.SATURDAY || w == DayOfWeek.SUNDAY)
                && (fixedHoliday(d.minusDays(w == DayOfWeek.SATURDAY ? 1 : 2)) || fixedHoliday(d.plusDays(w == DayOfWeek.SUNDAY ? 1 : 2))))
            return new Demand(summer ? 0.65 : 0.5, I18n.t("Uzun hafta sonu"));
        if (summer) {
            if (w == DayOfWeek.FRIDAY) return new Demand(0.45, I18n.t("Yaz tatili, Cuma"));
            if (w == DayOfWeek.SATURDAY) return new Demand(0.45, I18n.t("Yaz tatili, hafta sonu"));
            if (w == DayOfWeek.SUNDAY) return new Demand(0.5, I18n.t("Yaz tatili, Pazar dönüşü"));
            return new Demand(0.25, I18n.t("Yaz tatili"));
        }
        if (w == DayOfWeek.FRIDAY) return new Demand(0.2, I18n.t("Cuma"));
        if (w == DayOfWeek.SATURDAY) return new Demand(0.2, I18n.t("Hafta sonu"));
        if (w == DayOfWeek.SUNDAY) return new Demand(0.25, I18n.t("Pazar dönüşü"));
        return new Demand(0.08, null);
    }

    static double hourFactor(int h) {
        if (h < 6) return 0.25;
        if (h < 8) return 0.55;
        if (h < 10) return 0.85;
        if (h < 19) return 1.0;
        if (h < 22) return 0.75;
        return 0.45;
    }

    /** Verilen anda talep (0..1) ve donem adi. */
    public static Demand demand(long epochMs) {
        ZonedDateTime t = Instant.ofEpochMilli(epochMs).atZone(TR);
        Demand d = dayDemand(t.toLocalDate());
        return new Demand(Math.min(1, d.value * hourFactor(t.getHour())), d.period);
    }

    /**
     * Beklenen bekleme (dk): talep^2 x 30 dk, soket sayisina gore olceklenir (2 ve alti soket 2x, 4 soket 1x,
     * 8 soket 0,5x); otoyol dinlenme tesisleri bayramda daha yogun (1,2x). En fazla 45 dk.
     */
    public static double expectedWaitMin(Site s, long etaMs) {
        double d = demand(etaMs).value;
        if (d < 0.12) return 0;
        double cap = Math.min(2.0, 4.0 / Math.max(1, s.dcSockets()));
        double place = s.isRestArea() ? 1.2 : 1.0;
        return Math.min(45, 30 * d * d * cap * place);
    }

    public static Level level(double waitMin) {
        if (waitMin < 3) return Level.LOW;
        if (waitMin < 10) return Level.MEDIUM;
        if (waitMin < 25) return Level.HIGH;
        return Level.PEAK;
    }
}
