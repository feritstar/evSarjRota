package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ayni lokasyondaki (birbirine ~300 m) DC istasyonlarin toplami. Planlayici durak olarak siteleri secer;
 * kullanici site icindeki istasyonlar arasindan kW/operator tercihi yapar.
 */
public final class Site {
    public final String id;
    public final String name;
    public final double lat, lon;
    /** kW'a gore azalan sirali. */
    public final List<Station> stations;
    public final double routeKm;
    public final double lateralKm;
    /** Rotadan cikip geri donme mesafesi (gidis-donus, yol km tahmini). */
    public final double detourKm;

    Site(String id, List<Station> stations, double routeKm, double lateralKm, double detourKm) {
        List<Station> sorted = new ArrayList<>(stations);
        Collections.sort(sorted, new Comparator<Station>() {
            @Override public int compare(Station a, Station b) { return Double.compare(b.kw, a.kw); }
        });
        this.id = id;
        this.stations = Collections.unmodifiableList(sorted);
        Station best = sorted.get(0);
        this.name = best.name;
        double la = 0, lo = 0;
        for (Station s : sorted) { la += s.lat; lo += s.lon; }
        this.lat = la / sorted.size();
        this.lon = lo / sorted.size();
        this.routeKm = routeKm;
        this.lateralKm = lateralKm;
        this.detourKm = detourKm;
    }

    public double maxKw() { return stations.get(0).kw; }

    /**
     * 0.57: rotaya bu kadar yakin (km) istasyonlarda taraf anlamlidir: Turkiye'de sagdan gidilir, otoyolda
     * soldaki tesise (karsi yon) cogu zaman gecilemez. Daha uzaktakiler zaten yoldan cikip gidilen yerlerdir.
     */
    public static final double SIDE_KM = 0.6;

    /** Gidis yonune gore taraf: +1 sag, -1 sol, 0 cizgi uzerinde (build doldurur). */
    public int sideSign = 0;

    public enum Side { SAME, OPPOSITE, OFF }

    /** Karsi yakadaki tesis icin planlama cezasi (dk esdegeri): yalnizca baska care yoksa durak olur. */
    public static final double OPPOSITE_PENALTY_MIN = 60;

    /**
     * SAME: gidilen yon tarafinda (sag), OPPOSITE: karsi tarafta (sol), OFF: yoldan uzak ya da yolun ustunde (belirsiz).
     * Gercek Valhalla rotalarinda adinda yon yazan 92 istasyonun 86'si (%93) hesapla uyustu (tools/probe/SideProbe).
     */
    public Side side() {
        if (lateralKm > SIDE_KM || sideSign == 0) return Side.OFF;
        return sideSign < 0 ? Side.OPPOSITE : Side.SAME;
    }

    /** Sitedeki en uygun bilinen DC liste fiyati (TL/kWh); hicbiri bilinmiyorsa NaN. */
    public double priceTlKwh() {
        // Tesla istasyonlari baska markalara her yerde acik olmayabilir: baska secenek varsa fiyat hesabina katilmaz
        double best = Double.NaN, tesla = Double.NaN;
        for (Station s : stations) {
            if (Double.isNaN(s.priceTlKwh)) continue;
            if (s.operator != null && s.operator.toLowerCase(java.util.Locale.ROOT).contains("tesla")) {
                if (Double.isNaN(tesla) || s.priceTlKwh < tesla) tesla = s.priceTlKwh;
            } else if (Double.isNaN(best) || s.priceTlKwh < best) best = s.priceTlKwh;
        }
        return Double.isNaN(best) ? tesla : best;
    }

    /** Sitede verilen isletmecilerden (Prices.norm bicimi) biri var mi. */
    public boolean hasOperator(java.util.Set<String> normNames) {
        for (Station s : stations) if (s.operator != null && normNames.contains(Prices.norm(s.operator))) return true;
        for (Station s : stations) if (s.priceName != null && normNames.contains(Prices.norm(s.priceName))) return true;
        return false;
    }

    public boolean containsStation(java.util.Set<String> ids) {
        if (ids == null || ids.isEmpty()) return false;
        for (Station s : stations) if (ids.contains(s.id)) return true;
        return false;
    }

    public int dcSockets() {
        int n = 0;
        for (Station s : stations) n += s.sockets;
        return n;
    }

    public Set<String> operators() {
        Set<String> o = new LinkedHashSet<>();
        for (Station s : stations) o.add(s.operator);
        return o;
    }

    public boolean isRestArea() {
        for (Station s : stations) if (s.restArea || s.nearServices) return true;
        return false;
    }

    public boolean isFuelStation() {
        for (Station s : stations) if (s.nearFuel) return true;
        return false;
    }

    public boolean isTownCenter() {
        for (Station s : stations) if (s.nearTown) return true;
        return false;
    }

    /** OSM cevre bilgisi islenmis mi (islenmediyse tercih cezasi uygulanmaz). */
    public boolean poiChecked() {
        for (Station s : stations) if (s.poiChecked) return true;
        return false;
    }

    /** Yogun kullanilan, acik ve aydinlik yer: dinlenme tesisi, akaryakit istasyonu ya da il/ilce merkezi. */
    public boolean isBusyPlace() { return isRestArea() || isFuelStation() || isTownCenter(); }

    /**
     * Konum tercihi cezasi (dk esdegeri). Gunduz hafif, karanlikta guclu: issiz bir noktada gece sarj
     * beklemek yerine biraz sapip dinlenme tesisi/sehir merkezi tercih edilir.
     */
    public double placePenaltyMin(boolean dark) {
        if (!poiChecked() || isBusyPlace()) return 0;
        return dark ? 25 : 4;
    }

    /** Kullaniciya gosterilen konum turu. Ad tabanli bayrak akaryakit/tesis ayrimi yapmadigi icin OSM once gelir. */
    public String placeKind() {
        boolean services = false, fuel = false;
        for (Station s : stations) {
            String n = s.name.toLowerCase(java.util.Locale.ROOT);
            if (s.nearServices || n.contains("dinlenme") || n.contains("mola") || n.contains("tesis")) services = true;
            if (s.nearFuel || s.restArea) fuel = true;
        }
        if (services) return I18n.t("dinlenme tesisi");
        if (fuel) return I18n.t("akaryakıt istasyonu");
        if (isTownCenter()) return onlyHotels() ? I18n.t("şehir merkezi, otel") : I18n.t("şehir merkezi");
        if (onlyHotels()) return I18n.t("otel");
        return poiChecked() ? I18n.t("tenha konum") : "";
    }

    /** Tum istasyonlar otel ise erisim kisitli olabilir. */
    public boolean onlyHotels() {
        for (Station s : stations) if (!s.hotel) return false;
        return true;
    }

    public boolean anyKwEstimated() {
        for (Station s : stations) if (s.kwEstimated) return true;
        return false;
    }

    /** Planlayicinin tercih cezasi (dakika cinsinden sanal maliyet). */
    public double preferencePenaltyMin() {
        double p = 0;
        if (dcSockets() <= 1) p += 8;          // tek soket: ariza/dolulukta yedek yok
        if (operators().size() >= 2) p -= 3;   // farkli operatorler: tesis capinda kesintiye karsi daha saglam
        if (isRestArea()) p -= 2;              // mola icin uygun
        if (onlyHotels()) p += 10;             // misafir disina kapali olabilir
        if (anyKwEstimated()) p += 3;
        // 0.58: yolun karsi yakasi (otoyolda cogu zaman gecilemez): baska secenek varsa secilmez
        if (side() == Side.OPPOSITE) p += OPPOSITE_PENALTY_MIN;
        return p;
    }

    /**
     * Istasyonlari rotaya izdusurur, ayni yerdekileri site olarak kumeler ve sehir ici yogunlugu seyreltir.
     * Sira onemli: once ucuz kutu elemesi, sonra izdusum, en son kumeleme (8 bin istasyonda saniyeler fark eder).
     */
    public static List<Site> build(Route route, Collection<Station> all, Filter f) {
        // 1) rota cevresindeki kutu
        double minLa = 90, maxLa = -90, minLo = 180, maxLo = -180;
        for (Route.Point p : route.vertices) {
            minLa = Math.min(minLa, p.lat); maxLa = Math.max(maxLa, p.lat);
            minLo = Math.min(minLo, p.lon); maxLo = Math.max(maxLo, p.lon);
        }
        double padLa = f.maxLateralKm / 110.0 + 0.01;
        double padLo = f.maxLateralKm / (110.0 * Math.cos(Math.toRadians((minLa + maxLa) / 2))) + 0.01;
        // 1b) koridor izgarasi: rotanin gectigi 0.1 derecelik hucreler + yanal pay kadar komsular
        java.util.Set<Long> cells = corridorCells(route, f.maxLateralKm);
        // 2) filtre + izdusum
        List<Station> pool = new ArrayList<>();
        final java.util.Map<Station, Route.Projection> proj = new java.util.HashMap<>();
        for (Station s : all) {
            if ((f.ccsOnly && !s.isCcs()) || s.kw < f.minKw) continue;
            if (!f.operators.isEmpty() && !f.operators.contains(s.operator)) continue;
            if (!f.excludeOperators.isEmpty() && s.operator != null && (f.excludeOperators.contains(Prices.norm(s.operator))
                    || (s.priceName != null && f.excludeOperators.contains(Prices.norm(s.priceName))))) continue;
            if (s.lat < minLa - padLa || s.lat > maxLa + padLa || s.lon < minLo - padLo || s.lon > maxLo + padLo) continue;
            if (!cells.contains(cellKey(s.lat, s.lon))) continue;
            Route.Projection p = route.project(s.lat, s.lon);
            if (p.lateralKm > f.maxLateralKm) continue;
            proj.put(s, p);
            pool.add(s);
        }
        // 3) rota km'sine gore sirali kumeleme
        Collections.sort(pool, new Comparator<Station>() {
            @Override public int compare(Station a, Station b) { return Double.compare(proj.get(a).km, proj.get(b).km); }
        });
        List<List<Station>> clusters = new ArrayList<>();
        for (Station s : pool) {
            List<Station> target = null;
            double km = proj.get(s).km;
            for (int c = clusters.size() - 1; c >= 0 && target == null; c--) {
                List<Station> cl = clusters.get(c);
                if (km - proj.get(cl.get(0)).km > f.clusterRadiusKm * 4 + 2) break;
                for (Station o : cl) {
                    if (Geo.distKm(s.lat, s.lon, o.lat, o.lon) > f.clusterRadiusKm) continue;
                    // Yolun iki yakasindaki tesisler (karsilikli dinlenme tesisleri) ayri site kalir
                    Route.Projection ps = proj.get(s), po = proj.get(o);
                    if (ps.lateralKm <= SIDE_KM && po.lateralKm <= SIDE_KM && ps.side != 0 && po.side != 0 && ps.side != po.side) continue;
                    target = cl; break;
                }
            }
            if (target == null) { target = new ArrayList<>(); clusters.add(target); }
            target.add(s);
        }
        List<Site> sites = new ArrayList<>();
        int n = 0;
        for (List<Station> c : clusters) {
            boolean forced = false;
            for (Station st : c) if (f.keepStationIds.contains(st.id)) forced = true;
            if (f.minSockets > 1 && !forced) {
                int so = 0;
                for (Station st : c) so += st.sockets;
                if (so < f.minSockets) continue;
            }
            double la = 0, lo = 0;
            for (Station s : c) { la += s.lat; lo += s.lon; }
            Route.Projection p = route.project(la / c.size(), lo / c.size());
            if (p.lateralKm > f.maxLateralKm) continue;
            double lateral = p.lateralKm < 0.3 ? 0 : p.lateralKm;
            Site site = new Site("site-" + (n++), c, p.km, lateral, 2 * lateral * f.detourRoadFactor);
            site.sideSign = p.side;
            sites.add(site);
        }
        // 4) seyreltme: her pencerede en iyi birkac site
        if (f.thinWindowKm > 0 && f.keepPerWindow > 0) {
            java.util.Map<Long, List<Site>> win = new java.util.TreeMap<>();
            for (Site s : sites) {
                long k = (long) Math.floor(s.routeKm / f.thinWindowKm);
                List<Site> l = win.get(k);
                if (l == null) { l = new ArrayList<>(); win.put(k, l); }
                l.add(s);
            }
            List<Site> kept = new ArrayList<>();
            for (List<Site> l : win.values()) {
                Collections.sort(l, new Comparator<Site>() {
                    @Override public int compare(Site a, Site b) { return Double.compare(b.quality(), a.quality()); }
                });
                kept.addAll(l.subList(0, Math.min(f.keepPerWindow, l.size())));
                for (Site s : l.subList(Math.min(f.keepPerWindow, l.size()), l.size()))
                    if (s.containsStation(f.keepStationIds)) kept.add(s);
            }
            sites = kept;
        }
        Collections.sort(sites, new Comparator<Site>() {
            @Override public int compare(Site a, Site b) { return Double.compare(a.routeKm, b.routeKm); }
        });
        return sites;
    }

    private static final double CELL_DEG = 0.1;

    private static long cellKey(double lat, double lon) {
        long a = (long) Math.floor(lat / CELL_DEG), b = (long) Math.floor(lon / CELL_DEG);
        return (a << 32) ^ (b & 0xffffffffL);
    }

    /** Rota boyunca (segmentler orneklenerek) gecilen hucreler, yanal pay kadar genisletilmis. */
    static java.util.Set<Long> corridorCells(Route route, double lateralKm) {
        java.util.Set<Long> core = new java.util.HashSet<>();
        List<Route.Point> v = route.vertices;
        for (int i = 0; i < v.size(); i++) {
            Route.Point a = v.get(i);
            core.add(cellKey(a.lat, a.lon));
            if (i == 0) continue;
            Route.Point p = v.get(i - 1);
            int steps = (int) Math.ceil(Math.max(Math.abs(a.lat - p.lat), Math.abs(a.lon - p.lon)) / (CELL_DEG / 2));
            for (int k = 1; k < steps; k++) {
                double t = (double) k / steps;
                core.add(cellKey(p.lat + t * (a.lat - p.lat), p.lon + t * (a.lon - p.lon)));
            }
        }
        // en dar boylam hucresi ~8.5 km (Turkiye kuzeyi); guvenli taraf icin +1 hucre
        int r = (int) Math.ceil(lateralKm / 8.0) + 1;
        java.util.Set<Long> out = new java.util.HashSet<>();
        for (long c : core) {
            long a = c >> 32, b = (int) (c & 0xffffffffL);
            for (int da = -r; da <= r; da++)
                for (int db = -r; db <= r; db++)
                    out.add(((a + da) << 32) ^ ((b + db) & 0xffffffffL));
        }
        return out;
    }

    /** Seyreltme icin kaba kalite puani: guc, soket, operator cesitliligi; sapma ve otel cezali. */
    double quality() {
        double q = Math.min(maxKw(), 300) / 10.0 + Math.min(dcSockets(), 8) * 2 + operators().size() * 3;
        if (isRestArea()) q += 3;
        if (onlyHotels()) q -= 20;
        if (anyKwEstimated()) q -= 5;
        if (side() == Side.OPPOSITE) q -= 30;   // seyreltmede bizim yakadaki tesisler kalsin
        return q - detourKm * 2;
    }

    /** Haritada ve listede gosterilen rota koridoru: rotaya en fazla bu kadar uzak (km) tum istasyonlar. */
    public static final double CORRIDOR_KM = 5;

    /**
     * Gosterim koridoru: rotaya lateralKm icindeki TUM halka acik DC istasyonlar (CHAdeMO dahil, guc ve
     * isletmeci filtresi yok, seyreltme yok). Planlama bunu kullanmaz; kullanicinin yol boyunca ne oldugunu gormesi icin.
     */
    public static List<Site> corridor(Route route, Collection<Station> all, double lateralKm) {
        Filter f = new Filter();
        f.ccsOnly = false;
        f.minKw = 0;
        f.maxLateralKm = lateralKm;
        f.thinWindowKm = 0;
        f.keepPerWindow = 0;
        f.minSockets = 1;
        return build(route, all, f);
    }

    public static final class Filter {
        /** false: CHAdeMO'lu istasyonlar da (yalniz gosterim koridoru). */
        public boolean ccsOnly = true;
        public double minKw = 50;
        public double clusterRadiusKm = 0.35;
        public double maxLateralKm = 10;
        public double detourRoadFactor = 1.4;
        /** Seyreltme penceresi (rota km'si) ve pencere basina tutulacak site sayisi. 0 = kapali. */
        public double thinWindowKm = 5;
        public int keepPerWindow = 3;
        /** Bos ise tum operatorler. */
        public Set<String> operators = new LinkedHashSet<>();
        /** Haric tutulan isletmeciler (Prices.norm bicimi; istasyon adi ya da fiyat tablosu adi). */
        public Set<String> excludeOperators = new java.util.HashSet<>();
        /** Bir sitede en az bu kadar DC soket (tek soketli noktalari ele). */
        public int minSockets = 1;
        /** Bu istasyonlari iceren siteler filtre ve seyreltmeden etkilenmez (zorunlu duraklar). */
        public Set<String> keepStationIds = new java.util.HashSet<>();
    }
}
