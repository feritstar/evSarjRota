package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bolumlerden olusan kaba rota. Her bolumun yol km'si bilinir; bolum icindeki ara noktalara
 * km, duz cizgi mesafesine oranla dagitilir. Rakim, noktalar arasinda dogrusal kabul edilir.
 */
public final class Route {

    public static final class Point {
        public final String name;
        public final double lat, lon, elevM;
        public Point(String name, double lat, double lon, double elevM) {
            this.name = name; this.lat = lat; this.lon = lon; this.elevM = elevM;
        }
    }

    public static final class Section {
        public final String name;
        public final double roadKm;
        public final String kmSource;
        public final List<Point> points;
        public Section(String name, double roadKm, String kmSource, List<Point> points) {
            if (points.size() < 2) throw new IllegalArgumentException("Bolumde en az 2 nokta olmali: " + name);
            this.name = name; this.roadKm = roadKm; this.kmSource = kmSource; this.points = points;
        }
    }

    /** Rotanin bir noktaya izdusumu. */
    public static final class Projection {
        public final double km;
        public final double lateralKm;
        /** Gidis yonune gore taraf: +1 sag, -1 sol, 0 cizginin uzerinde (0.57). */
        public final int side;
        Projection(double km, double lateralKm) { this(km, lateralKm, 0); }
        Projection(double km, double lateralKm, int side) { this.km = km; this.lateralKm = lateralKm; this.side = side; }
    }

    public final String id;
    public final String name;
    public final List<Section> sections;
    /** Rota kose noktalari (tekrarsiz). */
    public final List<Point> vertices;
    /** Her kose noktasinin rota basindan yol km'si. */
    public final double[] vertexKm;
    /** Her bolumun ilk kose noktasinin vertices icindeki indeksi. */
    private final int[] sectionStartIdx;
    /** Basindan itibaren kumulatif tirmanis ve inis (m), kose noktalarinda. */
    private final double[] cumUp, cumDown;
    /** Izdusum icin onceden hesaplanmis segment enlem kosinuslari. */
    private final double[] segCos;

    public Route(String id, String name, List<Section> sections) {
        this.id = id;
        this.name = name;
        this.sections = Collections.unmodifiableList(new ArrayList<>(sections));
        List<Point> v = new ArrayList<>();
        List<Double> km = new ArrayList<>();
        double cum = 0;
        this.sectionStartIdx = new int[sections.size()];
        for (int s = 0; s < sections.size(); s++) {
            Section sec = sections.get(s);
            sectionStartIdx[s] = Math.max(0, v.size() - 1);
            double straight = 0;
            for (int i = 1; i < sec.points.size(); i++) straight += Geo.distKm(sec.points.get(i - 1), sec.points.get(i));
            double scale = straight > 0 ? sec.roadKm / straight : 1;
            if (v.isEmpty()) { v.add(sec.points.get(0)); km.add(0.0); }
            for (int i = 1; i < sec.points.size(); i++) {
                cum += Geo.distKm(sec.points.get(i - 1), sec.points.get(i)) * scale;
                v.add(sec.points.get(i));
                km.add(cum);
            }
        }
        this.vertices = Collections.unmodifiableList(v);
        this.vertexKm = new double[km.size()];
        for (int i = 0; i < km.size(); i++) vertexKm[i] = km.get(i);
        this.cumUp = new double[v.size()];
        this.cumDown = new double[v.size()];
        for (int i = 1; i < v.size(); i++) {
            double dh = v.get(i).elevM - v.get(i - 1).elevM;
            cumUp[i] = cumUp[i - 1] + Math.max(0, dh);
            cumDown[i] = cumDown[i - 1] + Math.max(0, -dh);
        }
        this.segCos = new double[Math.max(0, v.size() - 1)];
        for (int i = 1; i < v.size(); i++) segCos[i - 1] = Math.cos(Math.toRadians((v.get(i - 1).lat + v.get(i).lat) / 2));
    }

    /** km'nin bulundugu segmentin baslangic koşe indeksi (ikili arama). */
    private int segmentIndex(double km) {
        int lo = 0, hi = vertexKm.length - 1;
        if (km <= vertexKm[0]) return 0;
        if (km >= vertexKm[hi]) return Math.max(0, hi - 1);
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (vertexKm[mid] <= km) lo = mid; else hi = mid;
        }
        return lo;
    }

    private double cumAt(double[] c, double km) {
        int i = segmentIndex(km);
        if (i >= vertexKm.length - 1) return c[c.length - 1];
        double seg = vertexKm[i + 1] - vertexKm[i];
        double t = seg <= 0 ? 0 : Math.max(0, Math.min(1, (km - vertexKm[i]) / seg));
        return c[i] + t * (c[i + 1] - c[i]);
    }

    public double totalKm() { return vertexKm[vertexKm.length - 1]; }

    /**
     * fromKm'den baslayan kalan rota. Bolum yapisi (ve bolum basina km olcegi) korunur;
     * baslangic noktasi fromKm'de enterpolasyonla uretilir.
     */
    public Route subRoute(double fromKm, String startName) {
        if (fromKm <= 1e-6) return this;
        if (fromKm >= totalKm() - 0.05) throw new IllegalArgumentException("Rota sonuna cok yakin: " + fromKm);
        double[] ll = latLonAt(fromKm);
        Point start = new Point(startName, ll[0], ll[1], elevAt(fromKm));
        List<Section> out = new ArrayList<>();
        for (int s = 0; s < sections.size(); s++) {
            Section sec = sections.get(s);
            int first = sectionStartIdx[s];
            int last = first + sec.points.size() - 1;
            double secStart = vertexKm[first], secEnd = vertexKm[last];
            if (secEnd <= fromKm + 1e-6) continue;
            if (secStart >= fromKm - 1e-6) { out.add(sec); continue; }
            List<Point> pts = new ArrayList<>();
            pts.add(start);
            for (int j = 1; j < sec.points.size(); j++) {
                if (vertexKm[first + j] > fromKm + 1e-6) pts.add(sec.points.get(j));
            }
            out.add(new Section(sec.name, secEnd - fromKm, sec.kmSource, pts));
        }
        return new Route(id + "@" + Math.round(fromKm), name, out);
    }

    public Point start() { return vertices.get(0); }

    public Point end() { return vertices.get(vertices.size() - 1); }

    /**
     * Noktanin rotaya en yakin izdusumu: rota km'si ve rotadan yanal uzaklik (duz cizgi).
     * Segmentler yerel duzlemde karsilastirilir; gercek mesafe (haversine) yalnizca en yakin nokta icin hesaplanir.
     */
    public Projection project(double lat, double lon) {
        double bestD2 = Double.MAX_VALUE, bestKm = 0, bestLat = lat, bestLon = lon, bestCross = 0;
        for (int i = 1; i < vertices.size(); i++) {
            Point a = vertices.get(i - 1), b = vertices.get(i);
            double c = segCos[i - 1];
            double ax = a.lon * c, ay = a.lat, bx = b.lon * c, by = b.lat;
            double px = lon * c, py = lat;
            double dx = bx - ax, dy = by - ay;
            double len2 = dx * dx + dy * dy;
            double t = len2 == 0 ? 0 : ((px - ax) * dx + (py - ay) * dy) / len2;
            if (t < 0) t = 0; else if (t > 1) t = 1;
            double qx = ax + t * dx, qy = ay + t * dy;
            double d2 = (px - qx) * (px - qx) + (py - qy) * (py - qy);
            if (d2 < bestD2) {
                bestD2 = d2;
                bestKm = vertexKm[i - 1] + t * (vertexKm[i] - vertexKm[i - 1]);
                bestLat = qy;
                bestLon = qx / c;
                // x dogu, y kuzey: capraz carpim > 0 nokta gidis yonunun solunda
                bestCross = dx * (py - ay) - dy * (px - ax);
            }
        }
        double lat0 = Geo.distKm(lat, lon, bestLat, bestLon);
        // 20 m icindekiler yolun ustunde sayilir: taraf belirsiz (sehir ici, koordinat hatasi)
        return new Projection(bestKm, lat0, lat0 < 0.02 ? 0 : (bestCross > 0 ? -1 : 1));
    }

    /** Verilen km'deki rakim (m). */
    public double elevAt(double km) {
        if (km <= 0) return vertices.get(0).elevM;
        for (int i = 1; i < vertexKm.length; i++) {
            if (km <= vertexKm[i]) {
                double seg = vertexKm[i] - vertexKm[i - 1];
                double t = seg <= 0 ? 0 : (km - vertexKm[i - 1]) / seg;
                return vertices.get(i - 1).elevM + t * (vertices.get(i).elevM - vertices.get(i - 1).elevM);
            }
        }
        return end().elevM;
    }

    /** Verilen km'deki koordinat. */
    public double[] latLonAt(double km) {
        if (km <= 0) return new double[]{start().lat, start().lon};
        for (int i = 1; i < vertexKm.length; i++) {
            if (km <= vertexKm[i]) {
                double seg = vertexKm[i] - vertexKm[i - 1];
                double t = seg <= 0 ? 0 : (km - vertexKm[i - 1]) / seg;
                Point a = vertices.get(i - 1), b = vertices.get(i);
                return new double[]{a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon)};
            }
        }
        return new double[]{end().lat, end().lon};
    }

    /**
     * km a'dan b'ye (a < b) rakim degisiminin enerji etkisi (kWh). Yokus: m*g*dh / 0.90 (motor verimi);
     * inis: m*g*dh * 0.60 geri kazanim (negatif). Ara kose noktalarinda kirilarak hesaplanir.
     */
    public double elevationEnergyKwh(double a, double b, double massKg) {
        if (b <= a) return 0;
        double up = cumAt(cumUp, b) - cumAt(cumUp, a);
        double down = cumAt(cumDown, b) - cumAt(cumDown, a);
        double j = massKg * 9.81 * (up / 0.90 - down * 0.60);
        return j / 3.6e6;
    }
}
