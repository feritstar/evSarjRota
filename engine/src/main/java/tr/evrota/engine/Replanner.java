package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Yolda yeniden planlama: rotadaki mevcut konum + gercek sarj + (varsa) arizali istasyonlar ile kalan yolu planlar.
 * Ayrica onceki plana gore tuketim sapmasini olcup guven payini ayarlar (kalibrasyon).
 */
public final class Replanner {
    private Replanner() {}

    /** Arkada kalan istasyonlarin tolerans payi (km). */
    static final double BEHIND_TOLERANCE_KM = 0.5;
    /** Kalibrasyon icin en az bu kadar planli tuketim (% puan) gerekir; altinda olcum gurultudur. */
    public static final double MIN_USED_FOR_CALIBRATION = 4;
    /** Kalibrasyonla ulasilabilecek en yuksek guven payi (%). */
    public static final double MAX_BUFFER_PCT = 60;

    public static final class Replan {
        public final Route route;
        public final double fromKm;
        public final PlanResult result;
        Replan(Route route, double fromKm, PlanResult result) {
            this.route = route; this.fromKm = fromKm; this.result = result;
        }
    }

    /**
     * @param full      tam rota (km koordinatlari bu rotaya gore)
     * @param fromKm    mevcut konumun tam rota uzerindeki km'si
     * @param socNow    mevcut sarj (%)
     * @param excluded  calismadigi bildirilen istasyon kimlikleri
     */
    public static Replan planFrom(Route full, Collection<Station> stations, Set<String> excluded, Vehicle v,
                                  PlanParams p, double fromKm, double socNow, Site.Filter filter) {
        Route sub = full.subRoute(fromKm, I18n.t("Mevcut konum"));
        List<Station> pool = new ArrayList<>();
        for (Station s : stations) {
            if (excluded != null && excluded.contains(s.id)) continue;
            if (fromKm > 0 && full.project(s.lat, s.lon).km < fromKm - BEHIND_TOLERANCE_KM) continue;
            pool.add(s);
        }
        PlanParams q = p.copy();
        q.startSocPct = socNow;
        PlanResult r = new Planner(sub, Site.build(sub, pool, filter), v).planWithFallback(q);
        return new Replan(sub, fromKm, r);
    }

    /**
     * Planin km noktasinda ongordugu sarj (%). Duraklar arasinda dogrusal kabul edilir (rakim etkisi dagitilmaz);
     * bir duragin tam uzerinde varis degeri doner.
     */
    public static double predictedSocAt(PlanResult r, double km) {
        double prevKm = 0, prevSoc = r.paramsUsed.startSocPct;
        for (PlanResult.Stop s : r.stops) {
            if (km <= s.routeKm + 1e-9) return interp(prevKm, prevSoc, s.routeKm, s.arriveSocPct, km);
            prevKm = s.routeKm;
            prevSoc = s.departSocPct;
        }
        return interp(prevKm, prevSoc, r.totalKm, r.arriveDestSocPct, km);
    }

    /** km noktasinin icinde bulundugu bacagin baslangic sarji (son ayrilis ya da yola cikis). */
    static double legStartSoc(PlanResult r, double km) {
        double soc = r.paramsUsed.startSocPct;
        for (PlanResult.Stop s : r.stops) {
            if (km <= s.routeKm + 1e-9) return soc;
            soc = s.departSocPct;
        }
        return soc;
    }

    private static double interp(double k0, double s0, double k1, double s1, double k) {
        if (k1 - k0 <= 1e-9) return s1;
        double t = Math.max(0, Math.min(1, (k - k0) / (k1 - k0)));
        return s0 + t * (s1 - s0);
    }

    public static final class Calibration {
        public final double predictedSoc;
        public final double plannedUsed;
        public final double actualUsed;
        /** gercek / planli tuketim; olcum yetersizse null. */
        public final Double ratio;
        /** Kalan yol icin onerilen guven payi (%). */
        public final double bufferPct;
        public final String message;
        Calibration(double predictedSoc, double plannedUsed, double actualUsed, Double ratio, double bufferPct, String message) {
            this.predictedSoc = predictedSoc; this.plannedUsed = plannedUsed; this.actualUsed = actualUsed;
            this.ratio = ratio; this.bufferPct = bufferPct; this.message = message;
        }
    }

    /**
     * Gercek sarji planla karsilastirir. Tuketim plandan yuksekse kalan yolun guven payini ayni oranda artirir;
     * dusukse kullanicinin kendi guven payinin altina inmez (temkinli).
     *
     * @param planKm          konumun aktif plan koordinatindaki km'si
     * @param userBufferPct   kullanicinin ayarladigi guven payi (alt sinir)
     */
    public static Calibration calibrate(PlanResult plan, double planKm, double actualSoc, double userBufferPct) {
        double predicted = predictedSocAt(plan, planKm);
        double legStart = legStartSoc(plan, planKm);
        double plannedUsed = legStart - predicted;
        double actualUsed = legStart - actualSoc;
        double planBuf = plan.paramsUsed.consumptionBufferPct;
        if (plannedUsed < MIN_USED_FOR_CALIBRATION) {
            return new Calibration(predicted, plannedUsed, actualUsed, null, Math.max(userBufferPct, planBuf),
                    I18n.t("Son duraktan beri tüketim ölçmek için çok az yol gidildi; güven payı değiştirilmedi."));
        }
        double ratio = actualUsed / plannedUsed;
        double buf = ((1 + planBuf / 100.0) * ratio - 1) * 100.0;
        buf = Math.max(userBufferPct, Math.min(MAX_BUFFER_PCT, buf));
        String msg;
        if (ratio > 1.03) {
            msg = String.format(I18n.locale(), I18n.t("Tüketim plandakinden %%%.0f fazla. Kalan yol %%%.0f güven payıyla planlandı."), (ratio - 1) * 100, buf);
        } else if (ratio < 0.97) {
            msg = String.format(I18n.locale(), I18n.t("Tüketim plandakinden %%%.0f az. Temkin için güven payı %%%.0f'in altına indirilmedi."), (1 - ratio) * 100, buf);
        } else {
            msg = I18n.t("Tüketim planla uyumlu.");
        }
        return new Calibration(predicted, plannedUsed, actualUsed, ratio, buf, msg);
    }
}
