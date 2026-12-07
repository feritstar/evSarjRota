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

    /** Istasyonlari site olarak kumeleyip rotaya izdusurur. */
    public static List<Site> build(Route route, Collection<Station> all, Filter f) {
        List<Station> pool = new ArrayList<>();
        for (Station s : all) {
            if (!s.isCcs() || s.kw < f.minKw) continue;
            if (!f.operators.isEmpty() && !f.operators.contains(s.operator)) continue;
            pool.add(s);
        }
        List<List<Station>> clusters = new ArrayList<>();
        for (Station s : pool) {
            List<Station> target = null;
            for (List<Station> c : clusters) {
                for (Station o : c) {
                    if (Geo.distKm(s.lat, s.lon, o.lat, o.lon) <= f.clusterRadiusKm) { target = c; break; }
                }
                if (target != null) break;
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
            double detour = 2 * lateral * f.detourRoadFactor;
            sites.add(new Site("site-" + (n++), c, p.km, lateral, detour));
        }
        Collections.sort(sites, new Comparator<Site>() {
            @Override public int compare(Site a, Site b) { return Double.compare(a.routeKm, b.routeKm); }
        });
        return sites;
    }

    public static final class Filter {
        public double minKw = 50;
        public double clusterRadiusKm = 0.35;
        public double maxLateralKm = 10;
        public double detourRoadFactor = 1.4;
        /** Bos ise tum operatorler. */
        public Set<String> operators = new LinkedHashSet<>();
    }
}
