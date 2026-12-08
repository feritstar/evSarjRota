package tr.evrota.engine;

/** Gunes yuksekligi (NOAA yaklasimi, ~1 dk hassasiyet). Karanlik = gunes ufkun altinda (gun batimi/dogumu esigi). */
public final class Sun {
    private Sun() {}

    /** Gunes merkezinin ufka gore yuksekligi (derece). */
    public static double altitudeDeg(double lat, double lon, long epochMs) {
        double n = epochMs / 86400000.0 + 2440587.5 - 2451545.0;
        double L = mod(280.460 + 0.9856474 * n, 360);
        double g = Math.toRadians(mod(357.528 + 0.9856003 * n, 360));
        double lambda = Math.toRadians(L + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g));
        double eps = Math.toRadians(23.439 - 0.0000004 * n);
        double ra = Math.atan2(Math.cos(eps) * Math.sin(lambda), Math.cos(lambda));
        double dec = Math.asin(Math.sin(eps) * Math.sin(lambda));
        double gmstH = mod(18.697374558 + 24.06570982441908 * n, 24);
        double ha = Math.toRadians(gmstH * 15 + lon) - ra;
        double la = Math.toRadians(lat);
        return Math.toDegrees(Math.asin(Math.sin(la) * Math.sin(dec) + Math.cos(la) * Math.cos(dec) * Math.cos(ha)));
    }

    /** Gun batimi ile gun dogumu arasi (gunes ust kenari ufkun altinda). */
    public static boolean isDark(double lat, double lon, long epochMs) {
        return altitudeDeg(lat, lon, epochMs) < -0.833;
    }

    private static double mod(double a, double m) { double r = a % m; return r < 0 ? r + m : r; }
}
