package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Isletmeci DC liste fiyatlari (TL/kWh). Elle derlenen tablo; istasyonlar isletmeci adina gore eslenir.
 * Kullanici duzeltmesi (isletmeci adi → fiyat) tablonun onune gecer. Fiyat bilinmeyen istasyonda NaN.
 */
public final class Prices {
    /** Sarj kaybi: sarj cihazindan cekilen (faturalanan) enerji / bataryaya giren enerji. Yaklasik. */
    public static final double CHARGE_LOSS = 1.08;

    public static final class Entry {
        public final String name;
        public final List<String> match;
        public final double dc, dcOther, dcHigh, highKw;
        public final String source, note;
        Entry(String name, List<String> match, double dc, double dcOther, double dcHigh, double highKw, String source, String note) {
            this.name = name; this.match = match; this.dc = dc; this.dcOther = dcOther;
            this.dcHigh = dcHigh; this.highKw = highKw; this.source = source; this.note = note;
        }
        /** Guce gore liste fiyati (yuksek guclu soket ayri tarifeliyse). */
        public double priceFor(double kw) { return !Double.isNaN(dcHigh) && kw >= highKw ? dcHigh : dc; }
    }

    public final String updated;
    public final double defaultDc;
    public final List<Entry> entries;
    private final Map<String, Double> overrides = new HashMap<>();

    public Prices(String json) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        updated = MiniJson.str(root, "updated", "?");
        defaultDc = MiniJson.num(root, "defaultDc", 13.0);
        List<Entry> list = new ArrayList<>();
        for (Object o : MiniJson.arr(root.get("operators"))) {
            Map<String, Object> m = MiniJson.obj(o);
            List<String> keys = new ArrayList<>();
            for (Object k : MiniJson.arr(m.get("match"))) keys.add(norm(String.valueOf(k)));
            list.add(new Entry(MiniJson.str(m, "name", "?"), keys, MiniJson.num(m, "dc", Double.NaN),
                    MiniJson.num(m, "dcOther", Double.NaN), MiniJson.num(m, "dcHigh", Double.NaN),
                    MiniJson.num(m, "highKw", 1e9), MiniJson.str(m, "source", ""), MiniJson.str(m, "note", "")));
        }
        entries = Collections.unmodifiableList(list);
    }

    public static Prices embedded() { return new Prices(DataLoader.resource("/tr/evrota/data/prices.json")); }

    /** Kullanici duzeltmeleri: tablo adi (Entry.name) ya da istasyonun isletmeci adi → TL/kWh. */
    public void setOverrides(Map<String, Double> m) {
        overrides.clear();
        for (Map.Entry<String, Double> e : m.entrySet()) overrides.put(norm(e.getKey()), e.getValue());
    }

    /** Tr harflerini sadelestir, kucult, bosluklari tekle. */
    public static String norm(String s) {
        String t = s.toLowerCase(new Locale("tr")).replace('ş', 's').replace('ı', 'i').replace('ç', 'c')
                .replace('ğ', 'g').replace('ö', 'o').replace('ü', 'u').replace('İ', 'i').replace("i̇", "i");
        return t.replaceAll("[^a-z0-9&\\- ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static boolean matches(String op, String k) {
        if (k.isEmpty()) return false;
        if (op.equals(k) || op.startsWith(k + " ") || op.endsWith(" " + k) || op.contains(" " + k + " ")) return true;
        return k.length() >= 5 && op.contains(k);
    }

    public Entry find(String operator) {
        if (operator == null) return null;
        String op = norm(operator);
        for (Entry e : entries) for (String k : e.match) if (matches(op, k)) return e;
        return null;
    }

    /** Istasyonun liste fiyati; kullanici duzeltmesi oncelikli. Bilinmiyorsa NaN. */
    public double priceOf(Station s) {
        Entry e = find(s.operator);
        Double o = overrides.get(norm(s.operator));
        if (o == null && e != null) o = overrides.get(norm(e.name));
        if (o != null) return o;
        return e == null ? Double.NaN : e.priceFor(s.kw);
    }

    /** Istasyonlara fiyat yazar. */
    public void annotate(Collection<Station> stations) {
        for (Station s : stations) {
            s.priceTlKwh = priceOf(s);
            Entry e = find(s.operator);
            s.priceOther = e == null || overrides.containsKey(norm(s.operator)) ? Double.NaN : e.dcOther;
            s.priceName = e == null ? null : e.name;
        }
    }
}
