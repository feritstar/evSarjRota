package tr.evrota.engine;

/** Tek bir sarj cihazi/kaydi. */
public final class Station {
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
