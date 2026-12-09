package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Durak kacirildiginda kurtarma secenekleri, guvenliden riskliye:
 * (a) ileride menzil icindeki bir istasyon, (b) kacan duraga geri donmek,
 * (c) yavaslayarak devam (90/80 km/h), (d) acil: dusuk rezerv ve yedek sartsiz. Hicbiri yoksa NONE.
 */
public final class Recovery {
    private Recovery() {}

    public enum Kind { AHEAD, GO_BACK, SLOW_DOWN, EMERGENCY, NONE }

    public static final class Option {
        public final Kind kind;
        /** AHEAD/SLOW_DOWN/EMERGENCY: kalan yol plani. */
        public final Replanner.Replan replan;
        /** SLOW_DOWN/EMERGENCY: onerilen azami hiz. */
        public final double cruiseKmh;
        /** GO_BACK: geri donus mesafesi (km), duraga varis sarji, ek sure (dk). */
        public final double backKm, arriveSocPct, extraMin;
        Option(Kind kind, Replanner.Replan replan, double cruiseKmh, double backKm, double arriveSocPct, double extraMin) {
            this.kind = kind; this.replan = replan; this.cruiseKmh = cruiseKmh;
            this.backKm = backKm; this.arriveSocPct = arriveSocPct; this.extraMin = extraMin;
        }
        /** Ilk sarj duragi (plan varsa). */
        public PlanResult.Stop firstStop() {
            return replan != null && !replan.result.stops.isEmpty() ? replan.result.stops.get(0) : null;
        }
    }

    /**
     * @param fromKm     mevcut konum (tam rota km)
     * @param missedKm   kacan duragin tam rota km'si (yoksa NaN)
     * @param missedLateralKm kacan duragin rotaya uzakligi (km)
     */
    public static List<Option> options(Route full, Collection<Station> stations, Set<String> excluded, Vehicle v, PlanParams p,
                                       double fromKm, double socNow, Site.Filter filter, double missedKm, double missedLateralKm) {
        List<Option> out = new ArrayList<>();
        Replanner.Replan ahead = Replanner.planFrom(full, stations, excluded, v, p, fromKm, socNow, filter);
        if (ahead.result.feasible) out.add(new Option(Kind.AHEAD, ahead, p.cruiseKmh, 0, 0, 0));

        // Geri donus: karsi yonden kavsaga gidip donmek dahil yaklasik +2 km; tesise karsi yonden giris olmayabilir
        if (!Double.isNaN(missedKm) && fromKm > missedKm) {
            double d = fromKm - missedKm;
            double toStation = d + 2 + missedLateralKm;
            double wh = EnergyModel.whPerKm(v, p.tempC(), p.acPenaltyAt30) * EnergyModel.speedFactor(p.cruiseKmh)
                    * (1 + p.consumptionBufferPct / 100.0);
            double arrive = socNow - toStation * wh / (v.usableKwh * 10.0);
            if (arrive >= Math.max(5, p.reserveAtStationPct / 2)) {
                double extraKm = 2 * d + 4;
                out.add(new Option(Kind.GO_BACK, null, p.cruiseKmh, toStation, arrive, extraKm / p.avgSpeedKmh * 60.0));
            }
        }

        // Yavaslama: normal plan yoksa en yuksek uygun hiz
        if (!ahead.result.feasible) {
            for (double kmh : new double[]{100, 90, 80}) {
                if (kmh >= p.cruiseKmh) continue;
                PlanParams q = p.copy();
                q.cruiseKmh = kmh;
                q.avgSpeedKmh = Math.min(p.avgSpeedKmh, kmh * 0.9);
                Replanner.Replan rp = Replanner.planFrom(full, stations, excluded, v, q, fromKm, socNow, filter);
                if (rp.result.feasible) { out.add(new Option(Kind.SLOW_DOWN, rp, kmh, 0, 0, 0)); break; }
            }
            boolean slowOk = false;
            for (Option o : out) if (o.kind == Kind.SLOW_DOWN) slowOk = true;
            if (!slowOk) {
                // Acil: 80 km/h, istasyon rezervi %5, yedek sarti yok, mola sinirlari kapali
                PlanParams q = p.copy();
                q.cruiseKmh = Math.min(p.cruiseKmh, 80);
                q.avgSpeedKmh = Math.min(p.avgSpeedKmh, 72);
                q.reserveAtStationPct = Math.min(p.reserveAtStationPct, 5);
                q.reserveAtDestinationPct = Math.min(p.reserveAtDestinationPct, 5);
                q.consumptionBufferPct = Math.min(p.consumptionBufferPct, 5);
                q.requireBackup = false;
                q.maxDriveMin = 0;
                q.maxChargePct = Math.max(p.maxChargePct, 90);
                Replanner.Replan rp = Replanner.planFrom(full, stations, excluded, v, q, fromKm, socNow, filter);
                if (rp.result.feasible) out.add(new Option(Kind.EMERGENCY, rp, q.cruiseKmh, 0, 0, 0));
            }
        }
        if (out.isEmpty()) out.add(new Option(Kind.NONE, ahead, p.cruiseKmh, 0, 0, 0));
        return out;
    }
}
