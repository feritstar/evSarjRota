package tr.evrota.engine;

import java.util.List;

/**
 * Varis noktasi cevresinde hizli sarj az mi? Azsa varis sarjini, varistan en yakin hizli istasyona
 * (istasyona varis alt siniriyla) gidebilecek duzeye yukseltmeyi onerir. Sabit %80 yerine gereken kadar:
 * son durakta %80 ustune cikmak yavastir ve yolu uzatir.
 * Not: veri yalnizca DC istasyonlari icerir; evde/otelde AC sarj bilinemez, bu yuzden yalnizca oneridir.
 */
public final class DestinationCheck {
    private DestinationCheck() {}

    /** Hizli sayilan alt sinir (kW). */
    public static final double FAST_KW = 50;
    /** Kus ucusu mesafeden yol mesafesine kaba carpan (kirsal yollar dolambacli). */
    public static final double ROAD_FACTOR = 1.35;
    /** Onerilen varis sarji ust siniri: daha fazlasi son durakta %80 ustu yavas sarj demek. */
    public static final double CAP_PCT = 60;
    /** Bu kadar uzakta bile hizli istasyon yoksa "cok uzak" sayilir (kus ucusu km). */
    public static final double SEARCH_KM = 150;

    public static final class Suggestion {
        /** Onerilen varis sarji (%; 5'in katina yuvarli, en cok CAP_PCT). */
        public final double pct;
        /** En yakin hizli istasyon (yoksa null), tahmini yol km'si ve gucu. */
        public final Station nearestFast;
        public final double fastRoadKm;
        /** Varisin 10 km cevresindeki dusuk guclu (<50 kW) DC istasyon sayisi ve en yuksek gucu. */
        public final int slowNearby;
        public final double slowMaxKw;
        /** Yedek istasyon sarti acikken hesaba giren ikinci en yakin hizli istasyon (yoksa null) ve yol km'si. */
        public Station backupFast;
        public double backupRoadKm = Double.NaN;
        /** Gereken hesap ust sinira takildi mi (hizli istasyon cok uzak). */
        public final boolean capped;

        Suggestion(double pct, Station nearestFast, double fastRoadKm, int slowNearby, double slowMaxKw, boolean capped) {
            this.pct = pct; this.nearestFast = nearestFast; this.fastRoadKm = fastRoadKm;
            this.slowNearby = slowNearby; this.slowMaxKw = slowMaxKw; this.capped = capped;
        }
    }

    /**
     * @param whPerKm       sehir ici/kirsal tuketim (Wh/km)
     * @param usableKwh     kullanilabilir kapasite
     * @param bufferPct     tuketim guven payi (%)
     * @param stationReservePct istasyona varis alt siniri (%)
     * @param destReservePct    kullanicinin varis ayari (%)
     * @return oneri; varis ayari zaten yetiyorsa null
     */
    public static Suggestion check(double lat, double lon, List<Station> stations, double whPerKm, double usableKwh,
                                   double bufferPct, double stationReservePct, double destReservePct) {
        return check(lat, lon, stations, whPerKm, usableKwh, bufferPct, stationReservePct, destReservePct, false);
    }

    /**
     * @param requireBackup yedek istasyon sarti: en yakin hizli istasyon calismazsa ikincisine yetecek sarj aranir
     *                      (planlayici ara duraklarda da ayni kurali uygular). Ayni yerdeki istasyonlar (1 km) tek sayilir.
     */
    public static Suggestion check(double lat, double lon, List<Station> stations, double whPerKm, double usableKwh,
                                   double bufferPct, double stationReservePct, double destReservePct, boolean requireBackup) {
        Station fast = null; double fastKm = Double.MAX_VALUE;
        int slow = 0; double slowMax = 0;
        for (Station s : stations) {
            if (!s.isCcs()) continue;
            double d = Geo.distKm(lat, lon, s.lat, s.lon);
            if (s.kw >= FAST_KW) {
                if (d < fastKm) { fastKm = d; fast = s; }
            } else if (d <= 10) { slow++; slowMax = Math.max(slowMax, s.kw); }
        }
        Station backup = null; double backupKm = Double.MAX_VALUE;
        if (requireBackup && fast != null) {
            for (Station s : stations) {
                if (!s.isCcs() || s.kw < FAST_KW || s == fast) continue;
                if (Geo.distKm(fast.lat, fast.lon, s.lat, s.lon) < 1.0) continue;
                double d = Geo.distKm(lat, lon, s.lat, s.lon);
                if (d < backupKm) { backupKm = d; backup = s; }
            }
        }
        double need;
        boolean capped;
        double roadKm;
        if (fast == null || fastKm > SEARCH_KM) {
            roadKm = fast == null ? Double.NaN : fastKm * ROAD_FACTOR;
            need = CAP_PCT; capped = true;
        } else {
            roadKm = fastKm * ROAD_FACTOR;
            double target = (backup != null && backupKm <= SEARCH_KM) ? backupKm * ROAD_FACTOR : roadKm;
            double kwh = target * whPerKm * (1 + bufferPct / 100.0) / 1000.0;
            need = stationReservePct + kwh / Math.max(1, usableKwh) * 100.0;
            capped = need > CAP_PCT;
        }
        double pct = Math.min(CAP_PCT, Math.ceil(need / 5.0) * 5.0);
        // Kucuk farklar icin rahatsiz etme: ayar en az 5 puan dusukse oner
        if (pct < destReservePct + 5) return null;
        Suggestion r = new Suggestion(pct, fast, roadKm, slow, slowMax, capped);
        if (backup != null && backupKm <= SEARCH_KM) { r.backupFast = backup; r.backupRoadKm = backupKm * ROAD_FACTOR; }
        return r;
    }
}
