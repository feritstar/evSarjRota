package tr.evrota.engine;

/** Tek bir sarj cihazi/kaydi. */
public final class Station {
    /**
     * Kaynakta kW bilgisi olmayan istasyon icin varsayilan guc: planlamaya alinan en dusuk DC gucu.
     * Iyimser bir deger (ornegin 120 kW) sarj suresini kisa gosterip plani gercekte uzatabilir; en kotu durumu varsayariz.
     */
    public static final double UNKNOWN_KW_ASSUMED = 50;

    public final String id;
    public final String name;
    public final String operator;
    public final double kw;
    public final int sockets;
    public final String connectors;
    public final double lat;
    public final double lon;
    public final String source;
    public final String retrieved;
    public final boolean restArea;
    public final boolean hotel;
    public final boolean kwEstimated;
    public final String note;
    /** OSM cevre etiketleri (PoiIndex doldurur). */
    public boolean nearServices, nearFuel, nearTown, poiChecked;
    /** Liste fiyati TL/kWh (Prices doldurur; bilinmiyorsa NaN), diger kaynagin farkli degeri, tablo adi. */
    public double priceTlKwh = Double.NaN, priceOther = Double.NaN;
    /** AC soketleri (EPDK; 0.55 oncesi veride yok: 0 ve NaN). Planlama kullanmaz, yalniz gosterim. */
    public int acSockets = 0;
    public double acKw = Double.NaN;
    /** DC soket gucleri buyukten kucuge (veride yoksa null: hepsi kw kabul edilir). */
    public double[] dcKws;
    public String priceName;

    public Station(String id, String name, String operator, double kw, int sockets, String connectors,
                   double lat, double lon, String source, String retrieved,
                   boolean restArea, boolean hotel, boolean kwEstimated, String note) {
        this.id = id;
        this.name = name;
        this.operator = operator;
        this.kw = kw;
        this.sockets = Math.max(1, sockets);
        this.connectors = connectors == null ? "" : connectors;
        this.lat = lat;
        this.lon = lon;
        this.source = source;
        this.retrieved = retrieved;
        this.restArea = restArea;
        this.hotel = hotel;
        this.kwEstimated = kwEstimated;
        this.note = note;
    }

    public boolean isCcs() { return connectors.toUpperCase().contains("CCS"); }
}
