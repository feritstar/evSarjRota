package tr.evrota.engine;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Baska uygulamadan paylasilan konum metni (Google Haritalar "Paylas", geo: baglantisi, koordinat).
 * Koordinat bulunursa dogrudan; kisa baglanti (maps.app.goo.gl) ise uygulama yonlendirmeyi izleyip tekrar cagirir;
 * yalniz adres metni varsa {@link #query} ile adres aramasi yapilir.
 */
public final class SharedLink {
    public final double lat, lon;
    /** Yer adi (biliniyorsa) */
    public final String name;
    /** Koordinat yoksa: cozulmesi gereken kisa baglanti */
    public final String shortUrl;
    /** Koordinat yoksa: adres/yer metni */
    public final String query;

    private SharedLink(double lat, double lon, String name, String shortUrl, String query) {
        this.lat = lat; this.lon = lon; this.name = name; this.shortUrl = shortUrl; this.query = query;
    }

    public boolean hasCoords() { return !Double.isNaN(lat); }

    private static final Pattern URL = Pattern.compile("(https?://\\S+|geo:\\S+)");
    private static final String NUM = "(-?\\d{1,3}\\.\\d+)";
    private static final Pattern[] COORDS = {
        Pattern.compile("!3d" + NUM + "!4d" + NUM),                                   // yerin kendi konumu
        Pattern.compile("[?&](?:q|query|ll|daddr|destination|center|sll)=" + NUM + ",\\s*\\+?" + NUM),
        Pattern.compile("geo:" + NUM + ",\\s*" + NUM),
        Pattern.compile("/@" + NUM + "," + NUM),
        Pattern.compile("(?<![\\d.])" + NUM + ",\\s*" + NUM + "(?![\\d.])"),       // duz "39.9, 32.8"
    };
    private static final Pattern PLACE = Pattern.compile("/maps/place/([^/@?]+)");
    private static final Pattern GEO_LABEL = Pattern.compile("geo:[^?]*\\?q=[^()]*\\(([^)]+)\\)");
    private static final Pattern Q = Pattern.compile("[?&](?:q|query|daddr|destination)=([^&]+)");

    static String decode(String s) {
        try { return URLDecoder.decode(s.replace("+", "%2B").replace("%2B", "+"), StandardCharsets.UTF_8.name()); }
        catch (Exception e) { return s; }
    }

    private static boolean inTurkeyish(double la, double lo) {
        return la >= -90 && la <= 90 && lo >= -180 && lo <= 180 && !(la == 0 && lo == 0);
    }

    /** null: hicbir sey cikarilamadi. */
    public static SharedLink parse(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty()) return null;
        String url = null;
        Matcher um = URL.matcher(t);
        if (um.find()) url = um.group(1);
        // ad: baglantidan onceki ilk dolu satir (Google Haritalar paylasim metni: "Ad\nAdres\nbaglanti")
        String name = null;
        for (String line : t.split("\\R")) {
            String l = line.trim();
            if (l.isEmpty() || (url != null && l.contains(url))) continue;
            if (URL.matcher(l).find()) continue;
            name = l; break;
        }
        String hay = decode(url != null ? url : t);
        // decode iki kez: onay sayfasi (consent.google.com?continue=...) icinde kodlu baglanti
        String hay2 = decode(hay);
        if (name == null) {
            Matcher pm = PLACE.matcher(hay2);
            if (pm.find()) name = pm.group(1).replace('+', ' ').trim();
            Matcher gl = GEO_LABEL.matcher(hay2);
            if (name == null && gl.find()) name = gl.group(1).trim();
        }
        for (Pattern p : COORDS) {
            Matcher m = p.matcher(hay2);
            if (m.find()) {
                double la = Double.parseDouble(m.group(1)), lo = Double.parseDouble(m.group(2));
                if (inTurkeyish(la, lo)) {
                    // ad koordinatin kendisiyse at
                    if (name != null && COORDS[4].matcher(name).matches()) name = null;
                    return new SharedLink(la, lo, name, null, null);
                }
            }
        }
        if (url != null && (url.contains("goo.gl/") || url.contains("g.co/") || url.contains("maps.app"))) 
            return new SharedLink(Double.NaN, Double.NaN, name, url, null);
        Matcher qm = Q.matcher(hay2);
        if (qm.find()) {
            String q = qm.group(1).replace('+', ' ').trim();
            if (!q.isEmpty()) return new SharedLink(Double.NaN, Double.NaN, name, null, q);
        }
        if (url == null) return new SharedLink(Double.NaN, Double.NaN, null, null, t.length() > 120 ? t.substring(0, 120) : t);
        return null;
    }
}
