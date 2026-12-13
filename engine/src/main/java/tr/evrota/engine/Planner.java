package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Sarj duragi planlayici. Durum uzayi (dugum, varis SoC %) uzerinde ileri yonlu dinamik programlama:
 * her dugumde (rota basi, siteler, varis) varis sarji tamsayi % olarak tutulur, her sitede
 * ayrilis sarji 1% adimlarla denenir. Kisitlar: varis rezervleri, azami surus suresi, yedek istasyon.
 * Amac: toplam sure (surus + sarj + durak sabit suresi) + site tercih cezasi.
 */
public final class Planner {

    private final Route route;
    private final List<Site> sites;
    private final Vehicle vehicle;

    public Planner(Route route, List<Site> sites, Vehicle vehicle) {
        this.route = route;
        this.sites = new ArrayList<>(sites);
        this.vehicle = vehicle;
    }

    /** Kisitlari sirayla gevseterek plan dener; gevsetilen her kisit uyari olarak raporlanir. */
    public PlanResult planWithFallback(PlanParams params) {
        PlanResult r = plan(params);
        if (r.feasible) return r;
        PlanParams p = params.copy();
        List<String> relaxed = new ArrayList<>();
        // Istasyon boslugu en genis pencereyi (%10 -> %100) bile asiyorsa gevsetmek ise yaramaz
        if (worstGapPct(params) > 100 - Math.min(params.reserveAtStationPct, 10)) {
            List<String> w = new ArrayList<>();
            w.add(diagnoseInfeasible(params));
            return PlanResult.infeasible(route.totalKm(), whKm(params), w, params);
        }
        if (p.maxDriveMin > 0) {
            p.maxDriveMin = 0;
            relaxed.add(String.format(I18n.locale(), I18n.t("%.0f dakikada bir mola kuralı bu rotada sağlanamadı; daha uzun bacaklar var."), params.maxDriveMin));
            r = plan(p);
            if (r.feasible) return withExtraWarnings(r, relaxed);
        }
        if (p.chargeToMax) {
            p.chargeToMax = false;
            relaxed.add(String.format(I18n.locale(), I18n.t("Bazı duraklarda %%%.0f'e kadar şarj etmek yerine gereken kadar şarj edilecek."), params.maxChargePct));
            r = plan(p);
            if (r.feasible) return withExtraWarnings(r, relaxed);
        }
        if (p.reserveAtStationPct > 15) {
            p.reserveAtStationPct = 15;
            relaxed.add(String.format(I18n.locale(), I18n.t("DİKKAT: İstasyonlar seyrek; istasyona varış alt sınırı %%%.0f yerine %%15 alındı."), params.reserveAtStationPct));
            r = plan(p);
            if (r.feasible) return withExtraWarnings(r, relaxed);
        }
        if (p.maxChargePct < 90) {
            p.maxChargePct = 90;
            relaxed.add(I18n.t("DİKKAT: Uzun istasyon boşluğu nedeniyle bazı duraklarda %90'a kadar şarj gerekiyor (%80 üstü şarj yavaştır)."));
            r = plan(p);
            if (r.feasible) return withExtraWarnings(r, relaxed);
        }
        if (p.requireBackup) {
            p.requireBackup = false;
            relaxed.add(I18n.t("DİKKAT: Yedek istasyon şartı sağlanamadı. 'KRİTİK' işaretli durak çalışmazsa bir sonraki istasyona yetmeyebilir."));
            r = plan(p);
            if (r.feasible) return withExtraWarnings(r, relaxed);
        }
        if (p.reserveAtStationPct > 10 || p.maxChargePct < 100) {
            p.reserveAtStationPct = Math.min(p.reserveAtStationPct, 10);
            p.maxChargePct = 100;
            relaxed.add(I18n.t("DİKKAT: Plan ancak istasyona %10 ile girip %100'e kadar şarj ederek mümkün. Yavaş gidin, istasyonları önceden arayın."));
            r = plan(p);
            if (r.feasible) return withExtraWarnings(r, relaxed);
        }
        if (!p.forcedStationIds.isEmpty()) {
            p.forcedStationIds = new java.util.HashSet<>();
            relaxed.add(I18n.t("Seçtiğin zorunlu şarj durağıyla güvenli plan çıkmadı; durak serbest bırakıldı."));
            r = plan(p);
            if (r.feasible) return withExtraWarnings(r, relaxed);
        }
        List<String> w = new ArrayList<>(relaxed);
        w.add(diagnoseInfeasible(params));
        return PlanResult.infeasible(route.totalKm(), whKm(params), w, params);
    }

    private PlanResult withExtraWarnings(PlanResult r, List<String> extra) {
        List<String> w = new ArrayList<>(extra);
        w.addAll(r.warnings);
        return new PlanResult(r.feasible, r.stops, r.totalKm, r.driveMin, r.chargeMin, r.totalMin, r.arriveDestSocPct,
                r.lastLegKm, r.lastLegDriveMin, r.whPerKmUsed, w, r.paramsUsed);
    }

    double whKm(PlanParams p) {
        return p.whPerKm(vehicle);
    }

    // ---- dugum yardimcilari: 0 = baslangic, 1..n = siteler, n+1 = varis ----
    private int n() { return sites.size(); }

    /** j calismazsa gidilecek dugum: j'den sonraki, yalnizca otellerden olusmayan ilk site; yoksa varis. */
    int backupNode(int j) {
        for (int k = j + 1; k <= n(); k++) if (!sites.get(k - 1).onlyHotels()) return k;
        return n() + 1;
    }
    private double nodeKm(int i) { return i == 0 ? 0 : i == n() + 1 ? route.totalKm() : sites.get(i - 1).routeKm; }
    private double nodeDetour(int i) { return (i == 0 || i == n() + 1) ? 0 : sites.get(i - 1).detourKm; }

    /** i'den j'ye (i<j) enerji, batarya yuzdesi olarak. */
    double legPct(int i, int j, PlanParams p) {
        double buf = 1 + p.consumptionBufferPct / 100.0;
        double whKm = whKm(p);
        double flatKm = Math.max(0, nodeKm(j) - nodeKm(i)) + (nodeDetour(i) + nodeDetour(j)) / 2;
        double flat = flatKm * whKm / 1000.0 * buf;
        double elev = route.elevationEnergyKwh(nodeKm(i), nodeKm(j), vehicle.massKg);
        elev = elev > 0 ? elev * buf : elev * (1 - p.consumptionBufferPct / 100.0);
        double kwh = Math.max(0, flat + elev) + climateExtraKwh(i, j, p) * buf;
        return kwh / vehicle.usableKwh * 100.0;
    }

    /**
     * Iklimlendirme isinma evresi: yola cikista (dugum 0) ilk ~30 dk'lik mesafeye yayilan fazladan enerji,
     * sarj duragindan (site) cikista kisa yeniden isinma. Bacak bu bolgeyle ortustugu kadar pay alir.
     */
    double climateExtraKwh(int i, int j, PlanParams p) {
        double from = nodeKm(i), to = nodeKm(j);
        if (i == 0) {
            double e = p.warmupExtraKwh(), zone = p.warmupKm();
            if (e <= 0 || zone <= 0) return 0;
            return e * Math.max(0, Math.min(to, zone) - from) / zone;
        }
        double e = p.restartExtraKwh(), zone = p.restartKm();
        if (e <= 0 || zone <= 0) return 0;
        return e * Math.min(1, Math.max(0, to - from) / zone);
    }

    double driveMin(int i, int j, PlanParams p) {
        double main = Math.max(0, nodeKm(j) - nodeKm(i)) / p.avgSpeedKmh * 60.0;
        double det = (nodeDetour(i) + nodeDetour(j)) / 2 / p.detourSpeedKmh * 60.0;
        return main + det;
    }

    public PlanResult plan(PlanParams p) {
        int n = n();
        int nodes = n + 2;
        double whKm = whKm(p);
        int maxC = (int) Math.floor(p.maxChargePct);
        int start = (int) Math.floor(p.startSocPct);

        // Ucret: 1% sarj kac TL (fiyat bilinmiyorsa varsayilan), dakikaya cevrilmis agirlikla
        double[] tlPerPct = new double[n];
        for (int s = 0; s < n; s++) {
            double pr = sites.get(s).priceTlKwh();
            tlPerPct[s] = vehicle.usableKwh / 100.0 * Prices.CHARGE_LOSS * (Double.isNaN(pr) ? p.defaultPriceTlKwh : pr);
        }
        // Her site icin 0..100% kumulatif sarj suresi tablosu (dk)
        double[][] cum = new double[n][101];
        EnergyModel.ChargeCurve curve = new EnergyModel.ChargeCurve(vehicle);
        for (int s = 0; s < n; s++) {
            double kw = sites.get(s).maxKw();
            for (int q = 1; q <= 100; q++) cum[s][q] = cum[s][q - 1] + curve.minutes(q - 1, q, kw);
        }
        // Bacak enerji/sure tablolari
        double[][] e = new double[nodes][nodes];
        double[][] t = new double[nodes][nodes];
        for (int i = 0; i < nodes; i++)
            for (int j = i + 1; j < nodes; j++) { e[i][j] = legPct(i, j, p); t[i][j] = driveMin(i, j, p); }

        // Zorunlu duraklar: bir bacak, siradaki zorunlu dugumu atlayamaz
        boolean[] forcedNode = new boolean[nodes];
        for (int s = 0; s < n; s++) forcedNode[s + 1] = sites.get(s).containsStation(p.forcedStationIds);
        int[] nextForced = new int[nodes];
        int nf = nodes - 1;
        for (int k = nodes - 1; k >= 0; k--) { nextForced[k] = nf; if (forcedNode[k]) nf = k; }

        double inf = Double.MAX_VALUE / 4;
        double[][] best = new double[nodes][101];
        // Gercek gecen sure (dk; cezalar haric): varis saati tahmini (karanlik, yogunluk) icin
        double[][] realT = new double[nodes][101];
        boolean busy = p.busyAware && p.departureEpochMs > 0;
        int[][] pNode = new int[nodes][101], pArr = new int[nodes][101], pDep = new int[nodes][101];
        for (double[] row : best) Arrays.fill(row, inf);
        best[0][start] = 0;

        // Erisim siniri: %100 sarjla bile gidilemeyecek mesafe (inis payi %30) ve mola kurali disindaki duraklar denenmez
        double maxReachKm = vehicle.usableKwh * 1000.0 / (whKm * (1 + p.consumptionBufferPct / 100.0)) * 1.3;
        if (p.maxDriveMin > 0) maxReachKm = Math.min(maxReachKm, p.maxDriveMin / 60.0 * p.avgSpeedKmh + 1);

        for (int i = 0; i <= n; i++) {
            // Baskin durum budamasi: daha yuksek sarjla daha ucuza ulasilan bir durum varsa bu durum genisletilmez.
            boolean[] keep = new boolean[101];
            double minHigher = inf;
            for (int a = 100; a >= 0; a--) {
                if (best[i][a] >= inf) continue;
                boolean expandable = i == 0 || a < maxC || forcedNode[i];
                if (expandable && best[i][a] < minHigher - 1e-9) { keep[a] = true; minHigher = best[i][a]; }
            }
            for (int a = 0; a <= 100; a++) {
                if (!keep[a]) continue;
                int dFrom, dTo;
                if (i == 0) { dFrom = a; dTo = a; }
                else if (forcedNode[i]) { dFrom = a; dTo = Math.max(a, maxC); }
                else { if (a >= maxC) continue; dFrom = a + 1; dTo = maxC; }
                double waitHere = 0;
                if (i > 0) {
                    Site si0 = sites.get(i - 1);
                    if (busy) waitHere = Busy.expectedWaitMin(si0, p.departureEpochMs + (long) (realT[i][a] * 60000));
                    waitHere += reportWait(si0, p);
                }
                for (int d = dFrom; d <= dTo; d++) {
                    double stopCost = 0, stopReal = 0;
                    if (i > 0) {
                        Site si = sites.get(i - 1);
                        stopReal = Math.max(cum[i - 1][d] - cum[i - 1][a] + p.stopOverheadMin, p.minStopMin) + waitHere;
                        stopCost = stopReal
                                + si.preferencePenaltyMin()
                                + p.extraStopPenaltyMin
                                + (p.preferredOperators.isEmpty() || si.hasOperator(p.preferredOperators) ? 0 : p.nonPreferredPenaltyMin)
                                + si.placePenaltyMin(p.departureEpochMs > 0
                                    && Sun.isDark(si.lat, si.lon, p.departureEpochMs + (long) (realT[i][a] * 60000)))
                                + p.costWeightMinPerTl * tlPerPct[i - 1] * (d - a)
                                - 0.01 * (d - a); // esitlikte daha fazla sarji tercih et (guvenlik)
                    }
                    for (int j = i + 1; j <= n + 1; j++) {
                        if (j > nextForced[i]) break;
                        if (nodeKm(j) - nodeKm(i) > maxReachKm) break;
                        boolean dest = j == n + 1;
                        // "%80 ile cik": ara duraklarda ust sinira kadar sarj; son durakta yalnizca gereken kadar
                        if (p.chargeToMax && i > 0 && !dest && d < maxC) continue;
                        double arrive = d - e[i][j];
                        double reserve = dest ? p.reserveAtDestinationPct : p.reserveAtStationPct;
                        if (arrive < reserve) continue;
                        if (p.maxDriveMin > 0 && t[i][j] > p.maxDriveMin) continue;
                        if (p.requireBackup && !dest) {
                            int k = backupNode(j);
                            if (d - e[i][k] < p.backupFloorPct) continue;
                        }
                        int ai = (int) Math.floor(arrive);
                        double c = best[i][a] + stopCost + t[i][j];
                        if (c < best[j][ai]) {
                            best[j][ai] = c; pNode[j][ai] = i; pArr[j][ai] = a; pDep[j][ai] = d;
                            realT[j][ai] = realT[i][a] + stopReal + t[i][j];
                        }
                    }
                }
            }
        }

        int bestA = -1; double bestC = inf;
        for (int a = 0; a <= 100; a++) if (best[n + 1][a] < bestC) { bestC = best[n + 1][a]; bestA = a; }
        if (bestA < 0) {
            List<String> w = new ArrayList<>();
            w.add(diagnoseInfeasible(p));
            return PlanResult.infeasible(route.totalKm(), whKm, w, p);
        }

        // Geriye dogru iz surme: (dugum, varis, ayrilis)
        List<int[]> chain = new ArrayList<>();
        int node = n + 1, arr = bestA;
        while (node != 0) {
            int pi = pNode[node][arr], pa = pArr[node][arr], pd = pDep[node][arr];
            chain.add(new int[]{pi, pa, pd, node});
            node = pi; arr = pa;
        }
        Collections.reverse(chain);

        List<PlanResult.Stop> stops = new ArrayList<>();
        double drive = 0, charge = 0, waitTotal = 0;
        double prevDepart = start;
        int prevNode = 0;
        for (int idx = 0; idx < chain.size(); idx++) {
            int[] c = chain.get(idx);
            int from = c[0], to = c[3];
            double legDrive = t[from][to];
            drive += legDrive;
            if (to == n + 1) break;
            // to = site; ayrilis bir sonraki zincir elemaninda
            int depart = chain.get(idx + 1)[2];
            int arriveInt = chain.get(idx + 1)[1];
            Site s = sites.get(to - 1);
            double chMin = cum[to - 1][depart] - cum[to - 1][arriveInt];
            charge += Math.max(chMin + p.stopOverheadMin, p.minStopMin);
            long eta = p.departureEpochMs > 0 ? p.departureEpochMs + (long) ((drive + charge - Math.max(chMin + p.stopOverheadMin, p.minStopMin) + waitTotal) * 60000) : 0;
            double wait = (busy ? Busy.expectedWaitMin(s, eta) : 0) + reportWait(s, p);
            waitTotal += wait;
            int k = backupNode(to);
            double backupArrive = prevDepart - e[prevNode][k];
            Site backup = k <= n ? sites.get(k - 1) : null;
            PlanResult.Stop stop = new PlanResult.Stop(s, s.routeKm, s.routeKm - nodeKm(from), legDrive,
                    prevDepart - e[from][to], depart, chMin, backup, backupArrive);
            stop.waitMin = wait; stop.etaMs = eta;
            stop.busyLevel = Busy.level(wait);
            if (eta > 0) stop.busyPeriod = Busy.demand(eta).period;
            stops.add(stop);
            prevDepart = depart;
            prevNode = to;
        }
        int[] last = chain.get(chain.size() - 1);
        double lastLegKm = route.totalKm() - nodeKm(last[0]);
        double arriveDest = last[2] - e[last[0]][n + 1];

        List<String> w = new ArrayList<>();
        for (PlanResult.Stop s : stops) {
            if (s.site.dcSockets() <= 1) w.add(I18n.t("{0}: tek DC soket görünüyor; doluysa/arızalıysa yedek durağa geç.", s.site.name));
            if (s.site.onlyHotels()) w.add(I18n.t("{0}: otel istasyonu; misafir dışına kapalı olabilir, önceden ara.", s.site.name));
            if (s.site.anyKwEstimated()) w.add(String.format(I18n.locale(), I18n.t("%s: kW bilgisi kaynakta yok; en düşük DC gücü (%.0f kW) varsayıldı. Gerçek güç daha yüksekse şarj daha kısa sürer."), s.site.name, Station.UNKNOWN_KW_ASSUMED));
            if (s.site.lateralKm > 0) w.add(String.format(I18n.locale(), I18n.t("%s: rotadan yaklaşık %.1f km sapma."), s.site.name, s.site.lateralKm));
            if (!p.requireBackup && s.critical(0)) w.add(I18n.t("KRİTİK: {0} çalışmazsa sonraki istasyona yetmeyebilir.", s.site.name));
        }
        String period = null;
        for (PlanResult.Stop s : stops) {
            if (s.waitMin >= 10) w.add(String.format(I18n.locale(), I18n.t("%s: yoğunluk %s, ~%.0f dk bekleme olabilir (tahmin%s). Yedek: %s."),
                    s.site.name, s.busyLevel.label.toLowerCase(java.util.Locale.ROOT), s.waitMin,
                    s.busyPeriod != null ? ", " + s.busyPeriod : "", s.backup != null ? s.backup.name : I18n.t("varış noktası")));
            if (period == null && s.busyPeriod != null && s.waitMin >= 3) period = s.busyPeriod;
        }
        if (period != null) w.add(0, I18n.t("Yoğun dönem: {0}. Plan, beklemesi düşük (çok soketli) istasyonları tercih etti; beklemeler toplam süreye eklendi.", period));
        if (!vehicle.estimatedFields.isEmpty())
            w.add(I18n.t("Araç verisinde tahmini alanlar: {0}.", vehicle.estimatedFields));
        PlanResult res = new PlanResult(true, stops, route.totalKm(), drive, charge, drive + charge + waitTotal, arriveDest,
                lastLegKm, t[last[0]][n + 1], whKm, w, p);
        res.waitMin = waitTotal;
        return res;
    }

    /** Kullanici bildirimlerinden ek bekleme: sitedeki istasyonlarin en buyugu. */
    static double reportWait(Site s, PlanParams p) {
        if (p.reportWaitMin.isEmpty()) return 0;
        double m = 0;
        for (Station st : s.stations) { Double x = p.reportWaitMin.get(st.id); if (x != null) m = Math.max(m, x); }
        return m;
    }

    /** Ardisik iki durak noktasi (ya da son site ile varis) arasindaki en buyuk enerji ihtiyaci (%). */
    double worstGapPct(PlanParams p) {
        double worst = 0;
        for (int i = 1; i <= n(); i++) worst = Math.max(worst, legPct(i, i + 1, p));
        return worst;
    }

    /** Plan bulunamadiginda en buyuk enerji boslugunu raporlar. */
    String diagnoseInfeasible(PlanParams p) {
        int n = n();
        double window = p.maxChargePct - p.reserveAtStationPct;
        double firstLeg = legPct(0, Math.min(1, n + 1), p);
        if (p.startSocPct - firstLeg < p.reserveAtStationPct && n > 0)
            return String.format(I18n.locale(), I18n.t("Başlangıç şarjı (%%%.0f) ilk istasyona (%s, km %.0f) rezervle yetmiyor. Yola çıkmadan şarj et."),
                    p.startSocPct, sites.get(0).name, sites.get(0).routeKm);
        double worst = 0; int wi = 0;
        for (int i = 1; i <= n; i++) {
            double g = legPct(i, i + 1, p);
            if (g > worst) { worst = g; wi = i; }
        }
        if (worst > window) {
            String a = sites.get(wi - 1).name;
            String b = wi + 1 <= n ? sites.get(wi).name : I18n.t("varış noktası");
            return String.format(I18n.locale(), I18n.t("%s → %s arası batarya penceresini aşıyor (gereken %%%.0f, kullanılabilir %%%.0f). Rezervi düşür, şarj üst sınırını yükselt ya da bu aralığa istasyon ekle."),
                    a, b, worst, window);
        }
        return I18n.t("Verilen kısıtlarla güvenli plan bulunamadı.");
    }

    public List<Site> sites() { return Collections.unmodifiableList(sites); }

    public Route route() { return route; }

    public Vehicle vehicle() { return vehicle; }
}
