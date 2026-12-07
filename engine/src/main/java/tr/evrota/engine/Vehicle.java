package tr.evrota.engine;

import java.util.Collections;
import java.util.List;

/** Arac profili. Tuketim degerleri 110 km/h otoyol icindir (Wh/km). */
public final class Vehicle {
    public final String id;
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

    public Vehicle(String id, String name, double usableKwh, double whKmMild, double whKmCold,
                   double dcMaxKw, double dcAvgKw10to80, double massKg,
                   List<String> estimatedFields, String source) {
        if (usableKwh <= 0 || whKmMild <= 0 || whKmCold < whKmMild || dcAvgKw10to80 <= 0 || dcMaxKw < dcAvgKw10to80) {
            throw new IllegalArgumentException("Gecersiz arac verisi: " + id);
        }
        this.id = id;
        this.name = name;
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
}
