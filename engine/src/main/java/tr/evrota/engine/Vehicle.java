package tr.evrota.engine;

import java.util.Collections;
import java.util.List;

/** Arac profili. Tuketim degerleri 110 km/h otoyol icindir (Wh/km). */
public final class Vehicle {
    public final String id;
    public final String brand;
    public final String model;
    public final String variant;
    public final String name;
    public final double usableKwh;
    /** 23 C, klimasiz. */
    public final double whKmMild;
    /** -10 C, isitmali. */
    public final double whKmCold;
    public final double dcMaxKw;
    public final double dcAvgKw10to80;
    public final double massKg;
    public final List<String> estimatedFields;
    public final String source;
    /** Turkiye satis donemi (yaklasik); 0 = bilinmiyor. */
    public int yearFrom;
    public int yearTo;
    /** Uretici brut batarya kapasitesi (kWh); 0 = bilinmiyor. */
    public double grossKwh;
    /** Resmi WLTP karma menzil (km); yalnizca karsilastirma icin, planlamada kullanilmaz. */
    public double wltpKm;
    /** Turkiye'de resmi olarak satilan bir versiyon mu? false ise secim listesinde gosterilmez. */
    public boolean soldTr = true;

    /** Yil filtresi: kayitta yil yoksa her yil icin gecerli sayilir. */
    public boolean soldIn(int year) {
        return yearFrom == 0 || (year >= yearFrom && year <= (yearTo == 0 ? Integer.MAX_VALUE : yearTo));
    }

    /** Ayni arac, kullanilabilir kapasite batarya sagligina gore kucultulmus. */
    public Vehicle withHealth(double healthPct) {
        double f = Math.max(0.5, Math.min(1.0, healthPct / 100.0));
        if (f >= 0.999) return this;
        Vehicle v = new Vehicle(id, brand, model, variant, usableKwh * f, whKmMild, whKmCold, dcMaxKw,
                dcAvgKw10to80, massKg, estimatedFields, source);
        v.yearFrom = yearFrom; v.yearTo = yearTo; v.grossKwh = grossKwh; v.wltpKm = wltpKm; v.soldTr = soldTr;
        return v;
    }

    public Vehicle(String id, String name, double usableKwh, double whKmMild, double whKmCold,
                   double dcMaxKw, double dcAvgKw10to80, double massKg,
                   List<String> estimatedFields, String source) {
        this(id, "", "", name, usableKwh, whKmMild, whKmCold, dcMaxKw, dcAvgKw10to80, massKg, estimatedFields, source);
    }

    public Vehicle(String id, String brand, String model, String variant, double usableKwh, double whKmMild,
                   double whKmCold, double dcMaxKw, double dcAvgKw10to80, double massKg,
                   List<String> estimatedFields, String source) {
        if (usableKwh <= 0 || whKmMild <= 0 || whKmCold < whKmMild || dcAvgKw10to80 <= 0 || dcMaxKw < dcAvgKw10to80) {
            throw new IllegalArgumentException("Gecersiz arac verisi: " + id);
        }
        this.id = id;
        this.brand = brand == null ? "" : brand;
        this.model = model == null ? "" : model;
        this.variant = localizeVariant(variant == null ? "" : variant);
        this.name = (this.brand + " " + this.model + " " + this.variant).trim().replaceAll("\\s+", " ");
        this.usableKwh = usableKwh;
        this.whKmMild = whKmMild;
        this.whKmCold = whKmCold;
        this.dcMaxKw = dcMaxKw;
        this.dcAvgKw10to80 = dcAvgKw10to80;
        this.massKg = massKg;
        this.estimatedFields = estimatedFields == null ? Collections.<String>emptyList() : estimatedFields;
        this.source = source;
    }

    @Override
    public String toString() { return name; }

    /** Katalogdaki Turkce versiyon ifadeleri (Ingilizce arayuzde): "Önden çekiş" -> "FWD", ondalik virgul -> nokta. */
    private static final String[][] VARIANT_EN = {
        {"Makyaj öncesi", "Pre-facelift"}, {"Makyajlı", "Facelift"}, {"(makyajlı)", "(facelift)"},
        {"Önden çekiş", "FWD"}, {"Arkadan itiş", "RWD"}, {"Uzun menzil", "Long Range"}, {"Standart menzil", "Standard Range"},
        {"Yeni nesil", "New generation"}, {"1. nesil", "1st gen"}, {"2. nesil", "2nd gen"}, {"İlk kasa", "First body style"},
        {" koltuk", " seats"},
    };

    static String localizeVariant(String v) {
        if (!I18n.en() || v.isEmpty()) return v;
        String r = v;
        for (String[] p : VARIANT_EN) r = r.replace(p[0], p[1]);
        return r.replaceAll("(\\d),(\\d)", "$1.$2");
    }
}
