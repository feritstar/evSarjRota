package tr.evrota.engine;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Basit dil destegi (gettext usulu): anahtar Turkce kaynak metnin kendisi, ceviri en.tsv tablosunda.
 * Yer tutucular {0}, {1} ... ; ceviri yoksa Turkce metin kullanilir (eksik ceviri uygulamayi bozmaz).
 * Tablo bicimi: her satirda "Turkce<TAB>English"; "\n" iki karakteri satir sonu yerine gecer.
 */
public final class I18n {
    private I18n() {}

    private static volatile String lang = "tr";
    private static volatile Map<String, String> en;

    /** "tr" ya da "en". */
    public static void setLang(String l) { lang = "en".equals(l) ? "en" : "tr"; }
    public static String lang() { return lang; }
    public static boolean en() { return "en".equals(lang); }
    public static Locale locale() { return en() ? Locale.US : new Locale("tr", "TR"); }

    private static Map<String, String> table() {
        Map<String, String> t = en;
        if (t != null) return t;
        synchronized (I18n.class) {
            if (en != null) return en;
            Map<String, String> m = new HashMap<>();
            try (InputStream in = I18n.class.getResourceAsStream("/tr/evrota/i18n/en.tsv")) {
                if (in != null) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (line.isEmpty() || line.startsWith("#")) continue;
                        int tab = line.indexOf('\t');
                        if (tab <= 0) continue;
                        m.put(unesc(line.substring(0, tab)), unesc(line.substring(tab + 1)));
                    }
                }
            } catch (Exception ignored) { }
            en = m;
            return m;
        }
    }

    private static String unesc(String s) { return s.replace("\\n", "\n").replace("\\t", "\t"); }

    /** Ceviri tablosundaki kalip sayisi (denetim icin). */
    public static int size() { return table().size(); }
    public static boolean has(String src) { return table().containsKey(src); }

    /** Metni secili dile cevirir ve {0}, {1} ... yerlerine argumanlari koyar. */
    public static String t(String src, Object... args) {
        String s = src;
        if (en()) { String x = table().get(src); if (x != null) s = x; }
        if (args == null || args.length == 0) return s;
        StringBuilder b = new StringBuilder(s.length() + 16);
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '{' && i + 2 < n) {
                int j = s.indexOf('}', i);
                if (j > i + 1 && j - i <= 3) {
                    String num = s.substring(i + 1, j);
                    boolean digits = true;
                    for (int k = 0; k < num.length(); k++) if (!Character.isDigit(num.charAt(k))) digits = false;
                    if (digits) {
                        int idx = Integer.parseInt(num);
                        b.append(idx < args.length ? String.valueOf(args[idx]) : "");
                        i = j + 1;
                        continue;
                    }
                }
            }
            b.append(c);
            i++;
        }
        return b.toString();
    }
}
