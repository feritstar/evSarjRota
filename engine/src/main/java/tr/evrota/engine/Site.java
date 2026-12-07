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
        for (Station s : stations) if (s.restArea) return true;
        return false;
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
        // 2) filtre + izdusum
        List<Station> pool = new ArrayList<>();
        final java.util.Map<Station, Route.Projection> proj = new java.util.HashMap<>();
        for (Station s : all) {
            if (!s.isCcs() || s.kw < f.minKw) continue;
            if (!f.operators.isEmpty() && !f.operators.contains(s.operator)) continue;
            if (s.lat < minLa - padLa || s.lat > maxLa + padLa || s.lon < minLo - padLo || s.lon > maxLo + padLo) continue;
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
                    if (Geo.distKm(s.lat, s.lon, o.lat, o.lon) <= f.clusterRadiusKm) { target = cl; break; }
                }
            }
            if (target == null) { target = new ArrayList<>(); clusters.add(target); }
            target.add(s);
        }
        List<Site> sites = new ArrayList<>();
        int n = 0;
        for (List<Station> c : clusters) {
            double la = 0, lo = 0;
            for (Station s : c) { la += s.lat; lo += s.lon; }
            Route.Projection p = route.project(la / c.size(), lo / c.size());
            if (p.lateralKm > f.maxLateralKm) continue;
            double lateral = p.lateralKm < 0.3 ? 0 : p.lateralKm;
            sites.add(new Site("site-" + (n++), c, p.km, lateral, 2 * lateral * f.detourRoadFactor));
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
            }
            sites = kept;
        }
        Collections.sort(sites, new Comparator<Site>() {
            @Override public int compare(Site a, Site b) { return Double.compare(a.routeKm, b.routeKm); }
        });
        return sites;
    }

    /** Seyreltme icin kaba kalite puani: guc, soket, operator cesitliligi; sapma ve otel cezali. */
    double quality() {
        double q = Math.min(maxKw(), 300) / 10.0 + Math.min(dcSockets(), 8) * 2 + operators().size() * 3;
        if (isRestArea()) q += 3;
        if (onlyHotels()) q -= 20;
        if (anyKwEstimated()) q -= 5;
        return q - detourKm * 2;
    }

    public static final class Filter {
        public double minKw = 50;
        public double clusterRadiusKm = 0.35;
        public double maxLateralKm = 10;
        public double detourRoadFactor = 1.4;
        /** Seyreltme penceresi (rota km'si) ve pencere basina tutulacak site sayisi. 0 = kapali. */
        public double thinWindowKm = 5;
        public int keepPerWindow = 3;
        /** Bos ise tum operatorler. */
        public Set<String> operators = new LinkedHashSet<>();
    }
}
