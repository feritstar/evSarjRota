package tr.evrota.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Serbest surus: durak planlanmaz; surucu istasyonu yolda secer. Telefon gercek sarji bilmedigi icin sarj,
 * son onaylanan degerden tuketim modeliyle tahmin edilir. Uygulama yalnizca karar anlarinda konusur:
 * sarj ~%50'ye inince (bir kez), sonra hizli/tesis istasyonlarinda 5 km kala; menzildeki son istasyona
 * 15 km ve 3 km kala (zorunlu); son istasyon gecilirse alarm. Istege bagli duzenli anons.
 */
public final class FreeDrive {
    public static final double COMFORT_PCT = 50, FAST_KW = 100, ANNOUNCE_AHEAD_KM = 5;
    public static final double LAST_FAR_KM = 15, LAST_NEAR_KM = 3, PASSED_KM = 1.5;
    /** Son guvenli istasyon hesabinda rezervin ustune eklenen pay (%): tahmin hatasina karsi erken uyar. */
    public static final double SAFETY_MARGIN_PCT = 3;
    public static final double COMFORT_SCAN_KM = 60;

    public enum Kind { DESTINATION_REACHABLE, COMFORT_ZONE, GOOD_STATION_AHEAD, LAST_SAFE_FAR, LAST_SAFE_NEAR,
        PASSED_LAST_SAFE, PERIODIC, STOPPED_AT_STATION, LEFT_STATION, OFF_ROUTE, BACK_ON_ROUTE, DESTINATION }

    public static final class Event {
        public final Kind kind;
        public final Site site;
        public final double distKm, socAtSite;
        public final int count; // COMFORT_ZONE: ileride hizli istasyon sayisi
        Event(Kind kind, Site site, double distKm, double socAtSite, int count) {
            this.kind = kind; this.site = site; this.distKm = distKm; this.socAtSite = socAtSite; this.count = count;
        }
        @Override public String toString() { return kind + (site != null ? "@" + site.name : ""); }
    }

    public static final class Ahead {
        public final Site site;
        public final double distKm, arriveSocPct;
        public final boolean reachable, lastSafe;
        /** true: rota disinda; mesafe arac konumundan kus ucusu x yol katsayisi (yaklasik). */
        public final boolean approx;
        Ahead(Site site, double distKm, double arriveSocPct, boolean reachable, boolean lastSafe) {
            this(site, distKm, arriveSocPct, reachable, lastSafe, false);
        }
        Ahead(Site site, double distKm, double arriveSocPct, boolean reachable, boolean lastSafe, boolean approx) {
            this.site = site; this.distKm = distKm; this.arriveSocPct = arriveSocPct; this.reachable = reachable; this.lastSafe = lastSafe;
            this.approx = approx;
        }
    }

    private final Route route;
    private final List<Site> sites;
    private final Vehicle v;
    private final PlanParams p;
    private final double whKm, buf;
    private double socRef, kmRef;
    private boolean refSet = false;
    private double km = Double.NaN;
    private boolean offRoute = false, destDone = false, saidDestReach = false, comfortSaid = false;
    private final Set<String> announced = new HashSet<>(), lastFar = new HashSet<>(), lastNear = new HashSet<>(),
            passed = new HashSet<>(), stopped = new HashSet<>();
    private Site lastSafeSeen;
    private double lastPeriodicKm = Double.NaN;
    private String dwellSite;
    private Site stoppedAt;
    private long dwellStart;
    /** Son arac konumu (NaN: henuz konum yok) ve rota disinda katedilen yol (km). */
    private double carLat = Double.NaN, carLon = Double.NaN, offKm = 0;
    /** Rota disinda yol mesafesi tahmini: kus ucusu x bu katsayi. */
    public static final double ROAD_FACTOR = 1.25;
    /** Rota disindayken listelenecek en uzak istasyon (km). */
    public static final double NEARBY_MAX_KM = 150;

    public FreeDrive(Route route, List<Site> sites, Vehicle v, PlanParams p, double startSoc) {
        this.route = route;
        this.sites = new ArrayList<>(sites);
        this.v = v;
        this.p = p;
        this.whKm = p.whPerKm(v);
        this.buf = 1 + p.consumptionBufferPct / 100.0;
        this.socRef = startSoc;
        this.kmRef = 0;
    }

    public double km() { return km; }
    public double carLat() { return carLat; }
    public double carLon() { return carLon; }
    /** Km basina batarya yuzdesi (duz yol, guven payi dahil). */
    double perKmPct() { return whKm / 1000.0 * buf / v.usableKwh * 100.0; }
    public boolean isOffRoute() { return offRoute; }

    /** a'dan b'ye (rota km) enerji, batarya yuzdesi (Planner ile ayni model). */
    double pctBetween(double a, double b) {
        if (b <= a) return 0;
        double flat = (b - a) * whKm / 1000.0 * buf;
        double elev = route.elevationEnergyKwh(a, b, v.massKg);
        elev = elev > 0 ? elev * buf : elev * (1 - p.consumptionBufferPct / 100.0);
        return Math.max(0, flat + elev) / v.usableKwh * 100.0;
    }

    /** Tahmini sarj (%) verilen rota km'sinde. */
    public double socAt(double atKm) { return socRef - pctBetween(kmRef, atKm) - offKm * perKmPct(); }

    /** Anlik tahmini sarj (rota disinda gidilen yol dahil). */
    public double socNow() { return Double.isNaN(km) ? socRef - offKm * perKmPct() : socAt(km); }

    /** Surucu gercek sarji girdi (sarj sonrasi ya da arac ekranindan). */
    public void confirmSoc(double soc) {
        socRef = soc;
        offKm = 0;
        if (!Double.isNaN(km)) kmRef = km;
        refSet = true;
        if (soc > COMFORT_PCT + 10) { comfortSaid = false; announced.clear(); }
        lastFar.clear(); lastNear.clear(); passed.clear(); lastSafeSeen = null; saidDestReach = false;
    }

    /**
     * Aractan okunan sarj (Android Auto, 0.63): referans sessizce guncellenir. confirmSoc'tan farki:
     * anons durumu sifirlanmaz, ayni uyari tekrar tekrar soylenmez. Sarj belirgin artmissa (istasyondan cikis) sifirlanir.
     */
    public void syncSoc(double soc) {
        if (Double.isNaN(soc)) return;
        if (soc > socNow() + 5) { confirmSoc(soc); return; }
        socRef = soc;
        offKm = 0;
        if (!Double.isNaN(km)) kmRef = km;
        refSet = true;
    }

    private double siteArrive(Site s) { return socAt(s.routeKm) - pctBetween(0, s.detourKm / 2); }

    public boolean destinationReachable() { return socAt(route.totalKm()) >= p.reserveAtDestinationPct; }

    /** Rezerve kadar gidilebilecek yaklasik km. */
    public double rangeKm() {
        return Math.max(0, (socNow() - p.reserveAtStationPct) / perKmPct());
    }

    /** Menzildeki son istasyon (guvenlik payiyla); varisa yetiyorsa null. */
    public Site lastSafe() {
        if (destinationReachable()) return null;
        double from = Double.isNaN(km) ? 0 : km;
        Site best = null;
        for (Site s : sites) {
            if (s.routeKm < from - 0.3) continue;
            // Karsi yakadaki tesis "son guvenli" sayilmaz (otoyolda ulasilamayabilir)
            if (s.side() == Site.Side.OPPOSITE) continue;
            if (siteArrive(s) >= p.reserveAtStationPct + SAFETY_MARGIN_PCT) best = s;
        }
        return best;
    }

    /** Aracin konumuna gore yakin istasyonlar (rota disinda): kus ucusu x ROAD_FACTOR, yakindan uzaga. */
    public List<Ahead> nearby(int max) {
        List<Ahead> out = new ArrayList<>();
        double soc = socNow(), per = perKmPct();
        for (Site s : sites) {
            double d = Geo.distKm(carLat, carLon, s.lat, s.lon) * ROAD_FACTOR;
            if (d > NEARBY_MAX_KM) continue;
            double a = soc - d * per;
            out.add(new Ahead(s, d, a, a >= p.reserveAtStationPct, false, true));
        }
        out.sort((x, y) -> Double.compare(x.distKm, y.distKm));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /**
     * Gosterim koridorundaki (Site.corridor) istasyonlarin hepsi, yakindan uzaga; gecilenler haric.
     * Rota uzerindeyken mesafe rota km farki, rotaya girilmeden/disindayken kus ucusu x ROAD_FACTOR (yaklasik).
     */
    public List<Ahead> along(List<Site> display) {
        List<Ahead> out = new ArrayList<>();
        boolean approx = (offRoute || Double.isNaN(km)) && !Double.isNaN(carLat);
        double from = Double.isNaN(km) ? 0 : km, soc = socNow(), per = perKmPct();
        for (Site s : display) {
            if (approx) {
                double d = Geo.distKm(carLat, carLon, s.lat, s.lon) * ROAD_FACTOR;
                double a = soc - d * per;
                out.add(new Ahead(s, d, a, a >= p.reserveAtStationPct, false, true));
            } else {
                if (s.routeKm < from - 0.3) continue;
                double a = siteArrive(s);
                out.add(new Ahead(s, s.routeKm - from, a, a >= p.reserveAtStationPct, false));
            }
        }
        if (approx) out.sort((x, y) -> Double.compare(x.distKm, y.distKm));
        return out;
    }

    /** Ilerideki istasyonlar (en fazla max), yakindan uzaga. */
    public List<Ahead> ahead(int max) {
        // Rota disinda (ya da rotaya hic girilmediyse): aracin konumuna en yakin istasyonlar, yaklasik yol mesafesiyle
        if ((offRoute || Double.isNaN(km)) && !Double.isNaN(carLat)) return nearby(max);
        double from = Double.isNaN(km) ? 0 : km;
        Site ls = lastSafe();
        List<Ahead> out = new ArrayList<>();
        for (Site s : sites) {
            if (s.routeKm < from - 0.3) continue;
            double a = siteArrive(s);
            out.add(new Ahead(s, s.routeKm - from, a, a >= p.reserveAtStationPct, s == ls));
            if (out.size() >= max) break;
        }
        return out;
    }

    /**
     * @param periodicKm duzenli anons araligi (0 = kapali)
     * @param speedKmh bilinmiyorsa NaN
     */
    public List<Event> update(double lat, double lon, long timeMs, double speedKmh, double periodicKm) {
        List<Event> out = new ArrayList<>();
        Route.Projection pr = route.project(lat, lon);
        // Rota disinda gidilen yol: ardisik konumlar arasi (sicramalari ele)
        if (!Double.isNaN(carLat) && (offRoute || pr.lateralKm > TripMonitor.OFF_ROUTE_KM)) {
            double step = Geo.distKm(carLat, carLon, lat, lon);
            if (step < 5) offKm += step;
        }
        carLat = lat; carLon = lon;
        if (pr.lateralKm > TripMonitor.OFF_ROUTE_KM) {
            if (!offRoute) { offRoute = true; out.add(new Event(Kind.OFF_ROUTE, null, 0, 0, 0)); }
        } else {
            if (offRoute) {
                offRoute = false; out.add(new Event(Kind.BACK_ON_ROUTE, null, 0, 0, 0));
                // Rotaya donuldu: rota uzerinde ilerlenen kisim zaten km farkiyla sayilacak, cifte sayma
                if (!Double.isNaN(km) && pr.km > km) offKm = Math.max(0, offKm - (pr.km - km));
            }
            km = pr.km;
        }
        // Girilen sarj "simdi"dir: ilk konumda referans km buraya alinir
        if (!refSet && !Double.isNaN(km)) { kmRef = km; refSet = true; }

        // Istasyonda durma (sarj olasiligi): yeni sarj degeri sorulur
        boolean slow = Double.isNaN(speedKmh) || speedKmh < TripMonitor.ARRIVE_SPEED_KMH;
        Site near = null;
        for (Site s : sites) if (Geo.distKm(lat, lon, s.lat, s.lon) <= TripMonitor.ARRIVE_RADIUS_KM) { near = s; break; }
        if (near != null && slow) {
            if (!near.id.equals(dwellSite)) { dwellSite = near.id; dwellStart = timeMs; }
            else if (timeMs - dwellStart >= TripMonitor.ARRIVE_DWELL_MS && stopped.add(near.id)) {
                stoppedAt = near;
                out.add(new Event(Kind.STOPPED_AT_STATION, near, 0, socNow(), 0));
            }
        } else dwellSite = null;
        if (stoppedAt != null && Geo.distKm(lat, lon, stoppedAt.lat, stoppedAt.lon) > TripMonitor.LEAVE_KM) {
            out.add(new Event(Kind.LEFT_STATION, stoppedAt, 0, socNow(), 0));
            stoppedAt = null;
        }

        if (Double.isNaN(km)) return out;
        double soc = socNow();

        if (!destDone && km >= route.totalKm() - 0.3) { destDone = true; out.add(new Event(Kind.DESTINATION, null, 0, soc, 0)); return out; }

        if (destinationReachable()) {
            if (!saidDestReach) { saidDestReach = true; out.add(new Event(Kind.DESTINATION_REACHABLE, null, route.totalKm() - km, socAt(route.totalKm()), 0)); }
        } else {
            // 1) Sarj icin uygun bolge: bir kez ozet
            if (!comfortSaid && soc <= COMFORT_PCT) {
                comfortSaid = true;
                Site first = null; int count = 0;
                for (Site s : sites) {
                    double d = s.routeKm - km;
                    if (d < 0.5 || d > COMFORT_SCAN_KM) continue;
                    if (!good(s) || siteArrive(s) < p.reserveAtStationPct) continue;
                    count++;
                    if (first == null) first = s;
                }
                out.add(new Event(Kind.COMFORT_ZONE, first, first == null ? 0 : first.routeKm - km, soc, count));
            }
            // 2) Uygun bolgede hizli / tesis istasyonlari, 5 km kala
            if (comfortSaid) for (Site s : sites) {
                double d = s.routeKm - km;
                if (d > ANNOUNCE_AHEAD_KM) break;
                if (d <= 0.8 || !good(s) || announced.contains(s.id)) continue;
                double a = siteArrive(s);
                if (a < p.reserveAtStationPct) continue;
                announced.add(s.id);
                out.add(new Event(Kind.GOOD_STATION_AHEAD, s, d, a, 0));
            }
            // 3) Son guvenli istasyon
            Site ls = lastSafe();
            if (ls != null) {
                lastSafeSeen = ls;
                double d = ls.routeKm - km;
                if (d <= LAST_FAR_KM && d > LAST_NEAR_KM && lastFar.add(ls.id)) out.add(new Event(Kind.LAST_SAFE_FAR, ls, d, siteArrive(ls), 0));
                else if (d <= LAST_NEAR_KM && d > -0.3 && lastNear.add(ls.id)) { lastFar.add(ls.id); out.add(new Event(Kind.LAST_SAFE_NEAR, ls, d, siteArrive(ls), 0)); }
            }
            // 4) Son guvenli istasyon gecildi ve onunde ulasilabilir istasyon yok
            Site seen = lastSafeSeen;
            if (seen != null && km > seen.routeKm + PASSED_KM && !stopped.contains(seen.id) && passed.add(seen.id)) {
                boolean anyAhead = false;
                for (Site s : sites) if (s.routeKm > km && s.side() != Site.Side.OPPOSITE && siteArrive(s) >= p.reserveAtStationPct) { anyAhead = true; break; }
                if (!anyAhead) out.add(new Event(Kind.PASSED_LAST_SAFE, seen, km - seen.routeKm, soc, 0));
            }
        }
        // 5) Istege bagli duzenli anons
        if (periodicKm > 0) {
            if (Double.isNaN(lastPeriodicKm)) lastPeriodicKm = km;
            else if (km - lastPeriodicKm >= periodicKm) {
                lastPeriodicKm = km;
                for (Site s : sites) {
                    if (s.routeKm < km + 0.5) continue;
                    double a = siteArrive(s);
                    if (a >= p.reserveAtStationPct) { out.add(new Event(Kind.PERIODIC, s, s.routeKm - km, a, 0)); break; }
                }
            }
        }
        return out;
    }

    /** Anons edilmeye deger istasyon: hizli ya da dinlenme tesisi / akaryakit; karsi yakadaki tesis degil (0.58). */
    static boolean good(Site s) { return s.side() != Site.Side.OPPOSITE && (s.maxKw() >= FAST_KW || s.isRestArea() || s.isFuelStation()); }
}
