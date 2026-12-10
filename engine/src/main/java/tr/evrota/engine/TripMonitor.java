package tr.evrota.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Yolculuk izleme: GPS konumlarini rotaya oturtur; sarj duragina yaklasma (15 km / 3 km / 800 m),
 * duragda durma (varis) ve duragi gecip gitme (kacirma) olaylarini uretir. Platformdan bagimsizdir.
 */
public final class TripMonitor {
    /** Kademeli uyari mesafeleri (km). */
    public static final double FAR_KM = 15, NEAR_KM = 3, EXIT_KM = 0.8;
    /** Durak bu kadar geride kaldiysa ve durulmadiysa kacirilmis sayilir (km). */
    public static final double MISSED_AFTER_KM = 1.5;
    /** Varis: duraga bu mesafede (km), bu hizin altinda (km/h), bu sure (ms) beklemek. */
    public static final double ARRIVE_RADIUS_KM = 0.4, ARRIVE_SPEED_KMH = 8;
    public static final long ARRIVE_DWELL_MS = 120_000;
    /** Rotaya bu yanal uzakliktan fazlasi "rota disi" (km). */
    public static final double OFF_ROUTE_KM = 2.5;

    public enum Kind { APPROACH_FAR, APPROACH_NEAR, APPROACH_EXIT, ARRIVED, LEFT_STOP, MISSED, OFF_ROUTE, BACK_ON_ROUTE, DESTINATION }
    /** Varistan sonra bu mesafeden uzaklasinca "duraktan ayrildi" (km). */
    public static final double LEAVE_KM = 0.6;

    public static final class Target {
        public final String name;
        public final double km, lat, lon;
        public Target(String name, double km, double lat, double lon) { this.name = name; this.km = km; this.lat = lat; this.lon = lon; }
    }

    public static final class Event {
        public final Kind kind;
        public final int stop;      // -1: durakla ilgisiz
        public final double distKm; // duraga kalan rota mesafesi
        Event(Kind kind, int stop, double distKm) { this.kind = kind; this.stop = stop; this.distKm = distKm; }
        @Override public String toString() { return kind + "#" + stop; }
    }

    private enum St { PENDING, ARRIVED, MISSED, BEHIND_AT_START, REARMED }

    private final Route route;
    private final List<Target> stops;
    private final St[] st;
    private final boolean[][] said; // [durak][far, near, exit]
    private final long[] dwellStart;
    private final boolean[] leftSaid;
    private double km = Double.NaN;
    private double lateral = 0;
    private boolean offRoute = false;
    private boolean arrivedDest = false;
    private int beyondCount = 0;

    public TripMonitor(Route route, List<Target> stops) {
        this.route = route;
        this.stops = new ArrayList<>(stops);
        int n = stops.size();
        st = new St[n];
        said = new boolean[n][3];
        dwellStart = new long[n];
        leftSaid = new boolean[n];
        for (int i = 0; i < n; i++) st[i] = St.PENDING;
    }

    public double km() { return km; }
    public double lateralKm() { return lateral; }
    public boolean isOffRoute() { return offRoute; }
    public List<Target> stops() { return stops; }
    public boolean arrived(int i) { return st[i] == St.ARRIVED; }
    public boolean missed(int i) { return st[i] == St.MISSED; }

    /** Sirada bekleyen ilk durak (yoksa -1). */
    public int nextStop() {
        for (int i = 0; i < st.length; i++) if (st[i] == St.PENDING || st[i] == St.REARMED) return i;
        return -1;
    }

    /** Kullanici kacan duraga geri donuyor: kacirma tekrar bildirilmez, varis yine algilanir. */
    public void rearm(int i) { if (st[i] == St.MISSED) st[i] = St.REARMED; }

    /** @param speedKmh bilinmiyorsa NaN */
    public List<Event> update(double lat, double lon, long timeMs, double speedKmh) {
        List<Event> out = new ArrayList<>();
        Route.Projection pr = route.project(lat, lon);
        lateral = pr.lateralKm;
        boolean first = Double.isNaN(km);

        // Rota disi: duraga sapma olabilir; yalnizca durum bildirilir, km guncellenmez
        if (pr.lateralKm > OFF_ROUTE_KM) {
            if (!offRoute) { offRoute = true; out.add(new Event(Kind.OFF_ROUTE, -1, 0)); }
        } else {
            if (offRoute) { offRoute = false; out.add(new Event(Kind.BACK_ON_ROUTE, -1, 0)); }
            km = pr.km;
        }

        if (first && !Double.isNaN(km)) {
            // Izleme yolun ortasinda basladiysa geride kalan duraklar icin uyari uretilmez
            for (int i = 0; i < st.length; i++) if (stops.get(i).km < km - 0.5) st[i] = St.BEHIND_AT_START;
        }

        // Varis (durakta durma): konuma gore, km'den bagimsiz
        for (int i = 0; i < st.length; i++) {
            if (st[i] != St.PENDING && st[i] != St.REARMED) continue;
            Target t = stops.get(i);
            boolean near = Geo.distKm(lat, lon, t.lat, t.lon) <= ARRIVE_RADIUS_KM;
            boolean slow = Double.isNaN(speedKmh) || speedKmh < ARRIVE_SPEED_KMH;
            if (near && slow) {
                if (dwellStart[i] == 0) dwellStart[i] = timeMs;
                if (timeMs - dwellStart[i] >= ARRIVE_DWELL_MS) { st[i] = St.ARRIVED; out.add(new Event(Kind.ARRIVED, i, 0)); }
            } else dwellStart[i] = 0;
        }

        // Duraktan ayrilma: sarj bitti, yeni sarj degeri sorulabilir
        for (int i = 0; i < st.length; i++) {
            if (st[i] != St.ARRIVED || leftSaid[i]) continue;
            Target t = stops.get(i);
            if (Geo.distKm(lat, lon, t.lat, t.lon) > LEAVE_KM) { leftSaid[i] = true; out.add(new Event(Kind.LEFT_STOP, i, 0)); }
        }

        if (Double.isNaN(km)) return out;

        int next = nextStop();
        if (next >= 0) {
            Target t = stops.get(next);
            double d = t.km - km;
            if (st[next] == St.PENDING) {
                if (d <= FAR_KM && d > NEAR_KM && !said[next][0]) { said[next][0] = true; out.add(new Event(Kind.APPROACH_FAR, next, d)); }
                else if (d <= NEAR_KM && d > EXIT_KM && !said[next][1]) { said[next][0] = said[next][1] = true; out.add(new Event(Kind.APPROACH_NEAR, next, d)); }
                else if (d <= EXIT_KM && d > -0.3 && !said[next][2]) { said[next][0] = said[next][1] = said[next][2] = true; out.add(new Event(Kind.APPROACH_EXIT, next, d)); }
                // Kacirma: iki ardisik konum durak + 1,5 km otesinde (GPS sicramasina karsi)
                if (d < -MISSED_AFTER_KM && !offRoute) {
                    if (++beyondCount >= 2) { st[next] = St.MISSED; beyondCount = 0; out.add(new Event(Kind.MISSED, next, d)); }
                } else beyondCount = 0;
            }
        }
        if (!arrivedDest && km >= route.totalKm() - 0.3) { arrivedDest = true; out.add(new Event(Kind.DESTINATION, -1, 0)); }
        return out;
    }
}
