package tr.evrota.engine;

import java.util.Collection;
import java.util.Set;

/**
 * Planli yolculukta daha iyi istasyon: planda olmayan bir sitede simdi sarj edip kalan yolu yeniden
 * planlamak, mevcut plana gore belirgin sure (≥10 dk) ya da ucret (≥150 TL, en fazla 10 dk kayipla)
 * kazandiriyorsa teklif uretir. Guvenlik kurallari yeni planda da aynen gecerlidir.
 */
public final class Opportunity {
    private Opportunity() {}
    public static final double MIN_SAVED_MIN = 10, MIN_SAVED_TL = 150, MAX_LOSS_MIN_FOR_PRICE = 10;

    public static final class Offer {
        public final Site site;
        public final double siteKm, arriveSocPct, departSocPct, chargeMin, savedMin, savedTl, chargeCostTl;
        public final Replanner.Replan after;
        Offer(Site site, double siteKm, double arriveSocPct, double departSocPct, double chargeMin,
              double savedMin, double savedTl, double chargeCostTl, Replanner.Replan after) {
            this.site = site; this.siteKm = siteKm; this.arriveSocPct = arriveSocPct; this.departSocPct = departSocPct;
            this.chargeMin = chargeMin; this.savedMin = savedMin; this.savedTl = savedTl; this.chargeCostTl = chargeCostTl; this.after = after;
        }
    }

    /** Planin baslangicindan km'ye kadar gecen yaklasik sure (dk). */
    static double elapsedAt(PlanResult base, double km) {
        double t = 0, prevKm = 0;
        PlanParams p = base.paramsUsed;
        for (PlanResult.Stop s : base.stops) {
            if (s.routeKm > km) break;
            t += s.driveMinFromPrev + Math.max(s.chargeMin + p.stopOverheadMin, p.minStopMin);
            prevKm = s.routeKm;
        }
        return t + Math.max(0, km - prevKm) / p.avgSpeedKmh * 60.0;
    }

    /** Planin km'den sonraki duraklarinin yaklasik ucreti (TL). */
    static double costAfter(PlanResult base, double km, Vehicle v) {
        double c = 0;
        for (PlanResult.Stop s : base.stops) if (s.routeKm >= km) c += s.costTl(v, base.paramsUsed.defaultPriceTlKwh);
        return c;
    }

    /**
     * @param base       mevcut plan (alt rota, planOffset'ten baslar)
     * @param cand       aday site (tam rota uzerinde kurulmus; routeKm tam rota km'si)
     * @param arriveSoc  adaya tahmini varis sarji
     */
    public static Offer evaluate(Route full, Collection<Station> stations, Set<String> excluded, Vehicle v, PlanParams p,
                                 PlanResult base, double planOffset, Site cand, double arriveSoc) {
        return evaluate(full, stations, excluded, v, p, base, planOffset, cand, arriveSoc, new Site.Filter());
    }

    public static Offer evaluate(Route full, Collection<Station> stations, Set<String> excluded, Vehicle v, PlanParams p,
                                 PlanResult base, double planOffset, Site cand, double arriveSoc, Site.Filter filter) {
        if (base == null || !base.feasible) return null;
        if (arriveSoc < p.reserveAtStationPct) return null;
        double depart = p.maxChargePct;
        if (arriveSoc >= depart - 5) return null;
        double ch = new EnergyModel.ChargeCurve(v).minutes(arriveSoc, depart, cand.maxKw());
        double stopMin = Math.max(ch + p.stopOverheadMin, p.minStopMin) + cand.detourKm / p.detourSpeedKmh * 60.0;
        Replanner.Replan after = Replanner.planFrom(full, stations, excluded, v, p, cand.routeKm, depart, filter);
        if (!after.result.feasible) return null;
        double kmInPlan = cand.routeKm - planOffset;
        double baseRemaining = base.totalMin - elapsedAt(base, kmInPlan);
        double altMin = stopMin + after.result.totalMin;
        double price = cand.priceTlKwh();
        double chargeTl = (depart - arriveSoc) / 100.0 * v.usableKwh * Prices.CHARGE_LOSS * (Double.isNaN(price) ? p.defaultPriceTlKwh : price);
        double altTl = chargeTl + after.result.totalCostTl(v);
        double baseTl = costAfter(base, kmInPlan, v);
        double savedMin = baseRemaining - altMin, savedTl = baseTl - altTl;
        boolean worth = savedMin >= MIN_SAVED_MIN || (savedTl >= MIN_SAVED_TL && savedMin >= -MAX_LOSS_MIN_FOR_PRICE);
        return worth ? new Offer(cand, cand.routeKm, arriveSoc, depart, ch, savedMin, savedTl, chargeTl, after) : null;
    }
}
