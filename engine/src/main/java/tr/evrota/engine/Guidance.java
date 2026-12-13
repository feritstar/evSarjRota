package tr.evrota.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Adim adim yol tarifi verisi: Valhalla manevralari + tam cozunurluklu yol cizgisi.
 * Valhalla Turkce anlatim metni uretmiyor (instruction bos gelir), bu yuzden cumleler burada
 * manevra turu, sokak adi, cikis numarasi ve yon tabelasindan kurulur.
 */
public final class Guidance {

    /** Valhalla manevra turleri (directions_type=maneuvers). */
    public static final int START = 1, START_RIGHT = 2, START_LEFT = 3,
        DESTINATION = 4, DESTINATION_RIGHT = 5, DESTINATION_LEFT = 6,
        BECOMES = 7, CONTINUE = 8, SLIGHT_RIGHT = 9, RIGHT = 10, SHARP_RIGHT = 11,
        UTURN_RIGHT = 12, UTURN_LEFT = 13, SHARP_LEFT = 14, LEFT = 15, SLIGHT_LEFT = 16,
        RAMP_STRAIGHT = 17, RAMP_RIGHT = 18, RAMP_LEFT = 19, EXIT_RIGHT = 20, EXIT_LEFT = 21,
        STAY_STRAIGHT = 22, STAY_RIGHT = 23, STAY_LEFT = 24, MERGE = 25,
        ROUNDABOUT_ENTER = 26, ROUNDABOUT_EXIT = 27, FERRY_ENTER = 28, FERRY_EXIT = 29,
        MERGE_RIGHT = 37, MERGE_LEFT = 38;

    public static final class Maneuver {
        public final int type;
        /** Gidilecek yolun adi (yoksa bos). */
        public final String street;
        /** Tabeladaki yon ("Eskişehir"), yoksa bos. */
        public final String toward;
        /** Cikis numarasi, yoksa bos. */
        public final String exitNo;
        /** Donel kavsakta kacinci cikis (0 = bilinmiyor). */
        public final int roundaboutExit;
        /** Manevranin yol cizgisi uzerindeki konumu (km, rotanin basindan). */
        public final double km;
        /** Bu manevradan sonra ayni yolda gidilecek uzunluk (km). */
        public final double lengthKm;
        public final double lat, lon;
        /** Hangi bacakta (0'dan): bacak sonlari ara duraklar / varis. */
        public final int leg;
        /** Son bacagin varisi mi (ara durak varisi degil). */
        public final boolean finalArrival;

        /** Serit bilgisi (soldan saga); yoksa bos. */
        public final List<Lane> lanes;

        public Maneuver(int type, String street, String toward, String exitNo, int roundaboutExit,
                        double km, double lengthKm, double lat, double lon, int leg, boolean finalArrival) {
            this(type, street, toward, exitNo, roundaboutExit, km, lengthKm, lat, lon, leg, finalArrival, Collections.emptyList());
        }

        public Maneuver(int type, String street, String toward, String exitNo, int roundaboutExit,
                        double km, double lengthKm, double lat, double lon, int leg, boolean finalArrival, List<Lane> lanes) {
            this.lanes = lanes == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(lanes));
            this.type = type; this.street = street == null ? "" : street; this.toward = toward == null ? "" : toward;
            this.exitNo = exitNo == null ? "" : exitNo; this.roundaboutExit = roundaboutExit;
            this.km = km; this.lengthKm = lengthKm; this.lat = lat; this.lon = lon; this.leg = leg; this.finalArrival = finalArrival;
        }

        public boolean isArrival() { return type == DESTINATION || type == DESTINATION_RIGHT || type == DESTINATION_LEFT; }
        public boolean isStart() { return type == START || type == START_RIGHT || type == START_LEFT; }
        /** Sesli anons gerektirmeyen manevralar (ad degisimi, kavsaktan cikis, yola cikis / bacak baslangici). */
        public boolean silent() {
            // "Duz devam" yalnizca serit bilgisi anlamliysa soylenir (yoksa her kavsakta gereksiz konusur)
            return type == BECOMES || type == ROUNDABOUT_EXIT || type == 0 || isStart() || (type == CONTINUE && !lanesUseful(lanes));
        }
    }

    /** Bir serit: oklari ("left", "straight", "slight right" ...) ve bu manevra icin uygun olup olmadigi. */
    public static final class Lane {
        public final List<String> indications;
        public final boolean valid;
        public Lane(List<String> indications, boolean valid) {
            this.indications = Collections.unmodifiableList(new ArrayList<>(indications)); this.valid = valid;
        }
    }

    /** Serit bilgisi anlamli mi: en az iki serit ve en az biri uygun degil (hepsi uygunsa soylemeye gerek yok). */
    public static boolean lanesUseful(List<Lane> l) {
        if (l.size() < 2) return false;
        boolean any = false, none = false;
        for (Lane x : l) { if (x.valid) any = true; else none = true; }
        return any && none;
    }

    private static final String[] NUM = {"", "tek", "iki", "üç", "dört", "beş", "altı"};

    /** "Sağdaki iki şeridi kullanın", "Sol şeride geçin", "Ortadaki şeritleri kullanın"; anlamsizsa bos. */
    public static String lanePhrase(List<Lane> l) {
        if (!lanesUseful(l)) return "";
        if (I18n.en()) return lanePhraseEn(l);
        int n = l.size(), first = -1, last = -1, count = 0;
        for (int i = 0; i < n; i++) if (l.get(i).valid) { if (first < 0) first = i; last = i; count++; }
        boolean contiguous = last - first + 1 == count;
        if (!contiguous) return "Uygun şeritleri kullanın";
        String side = last == n - 1 ? "sağ" : first == 0 ? "sol" : "orta";
        if (count == 1) return side.equals("orta") ? "Ortadaki şeride geçin" : cap(side) + " şeride geçin";
        String c = count < NUM.length ? NUM[count] : String.valueOf(count);
        return side.equals("orta") ? "Ortadaki şeritleri kullanın" : cap(side) + "daki " + c + " şeridi kullanın";
    }

    private static final String[] NUM_EN = {"", "one", "two", "three", "four", "five", "six"};

    private static String lanePhraseEn(List<Lane> l) {
        int n = l.size(), first = -1, last = -1, count = 0;
        for (int i = 0; i < n; i++) if (l.get(i).valid) { if (first < 0) first = i; last = i; count++; }
        if (last - first + 1 != count) return "Use the indicated lanes";
        String side = last == n - 1 ? "right" : first == 0 ? "left" : "middle";
        if (count == 1) return "Use the " + side + " lane";
        String c = count < NUM_EN.length ? NUM_EN[count] : String.valueOf(count);
        return side.equals("middle") ? "Use the middle lanes" : "Use the " + c + " " + side + " lanes";
    }

    /** Yol cizgisi [enlem, boylam]. */
    public final List<double[]> pts;
    /** Her noktanin rota basindan km'si. */
    public final double[] cum;
    public final List<Maneuver> maneuvers;
    public final double totalKm;
    public final double durationMin;

    public Guidance(List<double[]> pts, List<Maneuver> maneuvers, double durationMin) {
        this.pts = Collections.unmodifiableList(new ArrayList<>(pts));
        this.cum = cumulative(pts);
        this.maneuvers = Collections.unmodifiableList(new ArrayList<>(maneuvers));
        this.totalKm = cum.length == 0 ? 0 : cum[cum.length - 1];
        this.durationMin = durationMin;
    }

    static double[] cumulative(List<double[]> pts) {
        double[] c = new double[pts.size()];
        for (int i = 1; i < pts.size(); i++) c[i] = c[i - 1] + Geo.distKm(pts.get(i - 1)[0], pts.get(i - 1)[1], pts.get(i)[0], pts.get(i)[1]);
        return c;
    }

    /** Valhalla yanitindan (tripIndex 0 = ana rota, 1.. = alternatifler). */
    public static Guidance fromValhalla(String json, int tripIndex) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        Map<String, Object> trip;
        if (tripIndex == 0) trip = MiniJson.obj(root.get("trip"));
        else trip = MiniJson.obj(MiniJson.obj(MiniJson.arr(root.get("alternates")).get(tripIndex - 1)).get("trip"));
        if (trip == null) throw new IllegalArgumentException("Valhalla yanitinda rota yok");
        List<double[]> all = new ArrayList<>();
        List<Object[]> raw = new ArrayList<>(); // [Map maneuver, globalIndex, leg]
        List<Object> legs = MiniJson.arr(trip.get("legs"));
        for (int li = 0; li < legs.size(); li++) {
            Map<String, Object> leg = MiniJson.obj(legs.get(li));
            List<double[]> lp = RouteBuilder.decodePolyline6(MiniJson.str(leg, "shape", ""));
            int offset = all.size();
            if (!all.isEmpty() && !lp.isEmpty()) { lp.remove(0); offset -= 1; } // bacak sinirindaki tekrar eden nokta
            all.addAll(lp);
            Object mans = leg.get("maneuvers");
            if (mans != null) for (Object mo : MiniJson.arr(mans)) {
                Map<String, Object> m = MiniJson.obj(mo);
                int bi = (int) MiniJson.num(m, "begin_shape_index", 0);
                raw.add(new Object[]{m, Math.max(0, offset + bi), li});
            }
        }
        if (all.size() < 2) throw new IllegalArgumentException("Valhalla geometrisi bos");
        double[] cum = cumulative(all);
        List<Maneuver> out = new ArrayList<>();
        int lastLeg = legs.size() - 1;
        for (Object[] r : raw) {
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) r[0];
            int gi = Math.min((Integer) r[1], all.size() - 1);
            int leg = (Integer) r[2];
            int type = (int) MiniJson.num(m, "type", 0);
            String street = streetName(m.get("street_names"));
            if (street.isEmpty()) street = streetName(m.get("begin_street_names"));
            String toward = "", exitNo = "";
            Object sign = m.get("sign");
            if (sign != null) {
                Map<String, Object> s = MiniJson.obj(sign);
                exitNo = elemText(s.get("exit_number_elements"));
                toward = elemText(s.get("exit_toward_elements"));
                if (toward.isEmpty()) toward = elemText(s.get("exit_branch_elements"));
                if (toward.isEmpty()) toward = elemText(s.get("exit_name_elements"));
            }
            int rx = (int) MiniJson.num(m, "roundabout_exit_count", 0);
            double[] p = all.get(gi);
            boolean arrival = type == DESTINATION || type == DESTINATION_RIGHT || type == DESTINATION_LEFT;
            out.add(new Maneuver(type, street, toward, exitNo, rx, cum[gi], MiniJson.num(m, "length", 0), p[0], p[1], leg,
                arrival && leg == lastLeg));
        }
        Map<String, Object> sum = MiniJson.obj(trip.get("summary"));
        return new Guidance(all, out, sum == null ? 0 : MiniJson.num(sum, "time", 0) / 60.0);
    }

    /** Yanit bicimine gore: OSRM bicimi ("routes") ya da Valhalla'nin kendi bicimi ("trip"). */
    public static Guidance parse(String json) {
        Map<String, Object> root = MiniJson.obj(MiniJson.parse(json));
        return root.containsKey("routes") ? fromOsrm(root) : fromValhalla(json, 0);
    }

    /** Valhalla'nin OSRM bicimli yaniti: manevralar tur + yon (modifier), seritler kavsak bilgisinde. */
    static Guidance fromOsrm(Map<String, Object> root) {
        List<Object> routes = MiniJson.arr(root.get("routes"));
        if (routes.isEmpty()) throw new IllegalArgumentException("Rota yok");
        Map<String, Object> route = MiniJson.obj(routes.get(0));
        List<double[]> all = new ArrayList<>();
        List<Object[]> raw = new ArrayList<>(); // [step, globalIndex, leg, isLastStepOfLeg]
        List<Object> legs = MiniJson.arr(route.get("legs"));
        String prevMode = "driving";
        for (int li = 0; li < legs.size(); li++) {
            List<Object> steps = MiniJson.arr(MiniJson.obj(legs.get(li)).get("steps"));
            for (int si = 0; si < steps.size(); si++) {
                Map<String, Object> st = MiniJson.obj(steps.get(si));
                List<double[]> sp = RouteBuilder.decodePolyline6(MiniJson.str(st, "geometry", ""));
                int idx = all.size();
                if (!all.isEmpty() && !sp.isEmpty()) {
                    double[] a = all.get(all.size() - 1), b = sp.get(0);
                    if (Math.abs(a[0] - b[0]) < 1e-7 && Math.abs(a[1] - b[1]) < 1e-7) { sp.remove(0); idx -= 1; }
                }
                all.addAll(sp);
                String mode = MiniJson.str(st, "mode", "driving");
                raw.add(new Object[]{st, Math.max(0, idx), li, mode, prevMode});
                prevMode = mode;
            }
        }
        if (all.size() < 2) throw new IllegalArgumentException("Rota geometrisi bos");
        double[] cum = cumulative(all);
        List<Maneuver> out = new ArrayList<>();
        int lastLeg = legs.size() - 1;
        for (Object[] r : raw) {
            @SuppressWarnings("unchecked") Map<String, Object> st = (Map<String, Object>) r[0];
            int gi = Math.min((Integer) r[1], all.size() - 1);
            int leg = (Integer) r[2];
            String mode = (String) r[3], prev = (String) r[4];
            Map<String, Object> m = MiniJson.obj(st.get("maneuver"));
            String type = MiniJson.str(m, "type", "");
            String mod = MiniJson.str(m, "modifier", "");
            int t = osrmType(type, mod);
            if (mode.equals("ferry") && !prev.equals("ferry")) t = FERRY_ENTER;
            else if (!mode.equals("ferry") && prev.equals("ferry")) t = FERRY_EXIT;
            String name = MiniJson.str(st, "name", "");
            if (name.matches("[0-9 .\\-/]+")) name = "";
            if (name.isEmpty()) { String ref = MiniJson.str(st, "ref", ""); if (!ref.matches("[0-9 .\\-/]*")) name = ref; }
            String toward = firstPart(MiniJson.str(st, "destinations", ""));
            String exitNo = firstPart(MiniJson.str(st, "exits", ""));
            int rx = (int) MiniJson.num(m, "exit", 0);
            double[] p = all.get(gi);
            // Seritler: once manevra kavsagindaki; anlamli degilse onceki adimin manevraya 400 m'ye kadar yakin kavsaklari
            // (serit secimi kavsaktan once yapilir; OSM'de serit etiketi cogu zaman yaklasma kesiminde)
            List<Lane> lanes = lanesAt(st, 0);
            int ri = raw.indexOf(r);
            if (!lanesUseful(lanes) && ri > 0) {
                @SuppressWarnings("unchecked") Map<String, Object> prevSt = (Map<String, Object>) raw.get(ri - 1)[0];
                Object pi = prevSt.get("intersections");
                if (pi != null) {
                    List<Object> il = MiniJson.arr(pi);
                    for (int k = il.size() - 1; k >= 0; k--) {
                        List<Object> loc = MiniJson.arr(MiniJson.obj(il.get(k)).get("location"));
                        if (loc == null || loc.size() < 2) continue;
                        double d = Geo.distKm(p[0], p[1], ((Number) loc.get(1)).doubleValue(), ((Number) loc.get(0)).doubleValue());
                        if (d > 0.4) break;
                        List<Lane> c = lanesAt(prevSt, k);
                        if (lanesUseful(c)) { lanes = c; break; }
                    }
                }
            }
            boolean arrival = t == DESTINATION || t == DESTINATION_LEFT || t == DESTINATION_RIGHT;
            out.add(new Maneuver(t, name, toward, exitNo, rx, cum[gi], MiniJson.num(st, "distance", 0) / 1000.0, p[0], p[1], leg,
                arrival && leg == lastLeg, lanes));
        }
        return new Guidance(all, out, MiniJson.num(route, "duration", 0) / 60.0);
    }

    private static List<Lane> lanesAt(Map<String, Object> step, int idx) {
        List<Lane> lanes = new ArrayList<>();
        Object ints = step.get("intersections");
        if (ints == null) return lanes;
        List<Object> il = MiniJson.arr(ints);
        if (idx >= il.size()) return lanes;
        Object lo = MiniJson.obj(il.get(idx)).get("lanes");
        if (lo != null) for (Object x : MiniJson.arr(lo)) {
            Map<String, Object> lm = MiniJson.obj(x);
            List<String> ind = new ArrayList<>();
            Object io = lm.get("indications");
            if (io != null) for (Object y : MiniJson.arr(io)) ind.add(String.valueOf(y));
            lanes.add(new Lane(ind, Boolean.TRUE.equals(lm.get("valid"))));
        }
        return lanes;
    }

    private static String firstPart(String s) {
        if (s == null || s.isEmpty()) return "";
        String[] parts = s.split("[,;]");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.length && i < 2; i++) { String x = parts[i].trim(); if (x.isEmpty()) continue; if (b.length() > 0) b.append(" / "); b.append(x); }
        return b.toString();
    }

    /** OSRM manevra turu + yonu -> Valhalla tur sabitleri (cumleler ve simgeler bunlarla kurulur). */
    static int osrmType(String type, String mod) {
        switch (type) {
            case "depart": return mod.equals("right") ? START_RIGHT : mod.equals("left") ? START_LEFT : START;
            case "arrive": return mod.contains("right") ? DESTINATION_RIGHT : mod.contains("left") ? DESTINATION_LEFT : DESTINATION;
            case "new name": return BECOMES;
            case "merge": return mod.contains("right") ? MERGE_RIGHT : mod.contains("left") ? MERGE_LEFT : MERGE;
            case "on ramp": return mod.contains("right") ? RAMP_RIGHT : mod.contains("left") ? RAMP_LEFT : RAMP_STRAIGHT;
            case "off ramp": return mod.contains("left") ? EXIT_LEFT : EXIT_RIGHT;
            case "fork": return mod.contains("right") ? STAY_RIGHT : mod.contains("left") ? STAY_LEFT : STAY_STRAIGHT;
            case "roundabout": case "rotary": return ROUNDABOUT_ENTER;
            case "exit roundabout": case "exit rotary": return ROUNDABOUT_EXIT;
            case "notification": case "use lane": return mod.isEmpty() || mod.equals("straight") ? STAY_STRAIGHT : turn(mod);
            case "continue": return mod.isEmpty() || mod.equals("straight") ? CONTINUE : turn(mod);
            default: return turn(mod); // turn, end of road, roundabout turn
        }
    }

    private static int turn(String mod) {
        switch (mod) {
            case "uturn": return UTURN_LEFT;
            case "sharp right": return SHARP_RIGHT;
            case "right": return RIGHT;
            case "slight right": return SLIGHT_RIGHT;
            case "sharp left": return SHARP_LEFT;
            case "left": return LEFT;
            case "slight left": return SLIGHT_LEFT;
            default: return CONTINUE;
        }
    }

    private static String firstText(Object arr) {
        if (arr == null) return "";
        List<Object> a = MiniJson.arr(arr);
        return a.isEmpty() ? "" : String.valueOf(a.get(0));
    }

    /** Okunabilir ilk yol adi; "26-27" gibi yalnizca rakamdan olusan il yolu kodlari atlanir (sesli okununca anlamsiz). */
    private static String streetName(Object arr) {
        if (arr == null) return "";
        for (Object o : MiniJson.arr(arr)) {
            String s = String.valueOf(o).trim();
            if (!s.isEmpty() && !s.matches("[0-9 .\\-/]+")) return s;
        }
        return "";
    }

    private static String elemText(Object arr) {
        if (arr == null) return "";
        List<Object> a = MiniJson.arr(arr);
        List<String> t = new ArrayList<>();
        for (int i = 0; i < a.size() && t.size() < 2; i++) {
            String s = MiniJson.str(MiniJson.obj(a.get(i)), "text", "");
            if (!s.isEmpty()) t.add(s);
        }
        return String.join(" / ", t);
    }

    // ---------------- Turkce cumleler ----------------

    private static final String[] ORD = {"", "birinci", "ikinci", "üçüncü", "dördüncü", "beşinci", "altıncı", "yedinci", "sekizinci", "dokuzuncu", "onuncu"};

    /** Eylem: "Sağa dönün", "Sağdan çıkın", "Dönel kavşaktan ikinci çıkıştan çıkın" ... */
    public static String action(Maneuver m) {
        if (I18n.en()) return actionEn(m);
        switch (m.type) {
            case START: case START_RIGHT: case START_LEFT: return "Yola çıkın";
            case DESTINATION: return m.finalArrival ? "Varış noktanıza ulaşıyorsunuz" : "Ara durağınıza ulaşıyorsunuz";
            case DESTINATION_RIGHT: return m.finalArrival ? "Varış noktanız sağınızda" : "Ara durağınız sağınızda";
            case DESTINATION_LEFT: return m.finalArrival ? "Varış noktanız solunuzda" : "Ara durağınız solunuzda";
            case BECOMES: case CONTINUE: case STAY_STRAIGHT: return "Düz devam edin";
            case SLIGHT_RIGHT: return "Hafif sağa dönün";
            case RIGHT: return "Sağa dönün";
            case SHARP_RIGHT: return "Keskin sağa dönün";
            case UTURN_RIGHT: case UTURN_LEFT: return "U dönüşü yapın";
            case SHARP_LEFT: return "Keskin sola dönün";
            case LEFT: return "Sola dönün";
            case SLIGHT_LEFT: return "Hafif sola dönün";
            case RAMP_STRAIGHT: return "Bağlantı yoluna düz girin";
            case RAMP_RIGHT: return "Sağdaki bağlantı yoluna girin";
            case RAMP_LEFT: return "Soldaki bağlantı yoluna girin";
            case EXIT_RIGHT: return (m.exitNo.isEmpty() ? "" : m.exitNo + " numaralı çıkıştan ") + "sağdan çıkın";
            case EXIT_LEFT: return (m.exitNo.isEmpty() ? "" : m.exitNo + " numaralı çıkıştan ") + "soldan çıkın";
            case STAY_RIGHT: return "Sağdan devam edin";
            case STAY_LEFT: return "Soldan devam edin";
            case MERGE: case MERGE_RIGHT: case MERGE_LEFT: return "Yola katılın";
            case ROUNDABOUT_ENTER:
                return m.roundaboutExit > 0 && m.roundaboutExit < ORD.length
                    ? "Dönel kavşaktan " + ORD[m.roundaboutExit] + " çıkıştan çıkın" : "Dönel kavşağa girin";
            case ROUNDABOUT_EXIT: return "Dönel kavşaktan çıkın";
            case FERRY_ENTER: return "Feribota binin";
            case FERRY_EXIT: return "Feribottan inin";
            default: return "Devam edin";
        }
    }

    /** Ekranda gosterilecek tam cumle: eylem + yon/sokak. */
    public static String phrase(Maneuver m) {
        if (I18n.en()) {
            String a = cap(actionEn(m));
            if (m.isArrival()) return a;
            if (!m.toward.isEmpty()) return a + " towards " + m.toward;
            return m.street.isEmpty() ? a : a + " onto " + m.street;
        }
        String a = cap(action(m));
        if (m.isArrival()) return a;
        String where = !m.toward.isEmpty() ? m.toward + " yönüne" : m.street;
        return where.isEmpty() ? a : a + ", " + where;
    }

    /** "300 metre sonra", "1 buçuk kilometre sonra", "2 kilometre sonra". */
    public static String distPhrase(double meters) {
        if (I18n.en()) {
            if (meters < 1000) {
                long r = meters >= 200 ? Math.round(meters / 50.0) * 50 : Math.max(10, Math.round(meters / 10.0) * 10);
                return r >= 1000 ? "In 1 kilometer" : "In " + r + " meters";
            }
            double h = Math.round(meters / 500.0) / 2.0;
            long w = (long) Math.floor(h);
            boolean half = h - w > 0.25;
            if (w == 0) return "In half a kilometer";
            return "In " + w + (half ? ".5" : "") + (w == 1 && !half ? " kilometer" : " kilometers");
        }
        if (meters < 1000) {
            long r = meters >= 200 ? Math.round(meters / 50.0) * 50 : Math.max(10, Math.round(meters / 10.0) * 10);
            if (r >= 1000) return "1 kilometre sonra";
            return r + " metre sonra";
        }
        double halves = Math.round(meters / 500.0) / 2.0;
        long whole = (long) Math.floor(halves);
        boolean half = halves - whole > 0.25;
        if (whole == 0) return "yarım kilometre sonra";
        return whole + (half ? " buçuk" : "") + " kilometre sonra";
    }

    /** Ekranda kisa mesafe: "300 m", "1,5 km", "12 km". */
    public static String distShort(double meters) {
        if (meters < 1000) return (meters >= 200 ? Math.round(meters / 50.0) * 50 : Math.round(meters / 10.0) * 10) + " m";
        double km = meters / 1000.0;
        return km < 10 ? String.format(I18n.locale(), "%.1f km", km) : Math.round(km) + " km";
    }

    private static final String[] ORD_EN = {"", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth"};

    static String actionEn(Maneuver m) {
        switch (m.type) {
            case START: case START_RIGHT: case START_LEFT: return "Head out";
            case DESTINATION: return m.finalArrival ? "You are approaching your destination" : "You are approaching your stop";
            case DESTINATION_RIGHT: return m.finalArrival ? "Your destination is on the right" : "Your stop is on the right";
            case DESTINATION_LEFT: return m.finalArrival ? "Your destination is on the left" : "Your stop is on the left";
            case BECOMES: case CONTINUE: case STAY_STRAIGHT: return "Continue straight";
            case SLIGHT_RIGHT: return "Bear right";
            case RIGHT: return "Turn right";
            case SHARP_RIGHT: return "Make a sharp right";
            case UTURN_RIGHT: case UTURN_LEFT: return "Make a U-turn";
            case SHARP_LEFT: return "Make a sharp left";
            case LEFT: return "Turn left";
            case SLIGHT_LEFT: return "Bear left";
            case RAMP_STRAIGHT: return "Take the ramp straight ahead";
            case RAMP_RIGHT: return "Take the ramp on the right";
            case RAMP_LEFT: return "Take the ramp on the left";
            case EXIT_RIGHT: return m.exitNo.isEmpty() ? "Take the exit on the right" : "Take exit " + m.exitNo + " on the right";
            case EXIT_LEFT: return m.exitNo.isEmpty() ? "Take the exit on the left" : "Take exit " + m.exitNo + " on the left";
            case STAY_RIGHT: return "Keep right";
            case STAY_LEFT: return "Keep left";
            case MERGE: case MERGE_RIGHT: case MERGE_LEFT: return "Merge";
            case ROUNDABOUT_ENTER:
                return m.roundaboutExit > 0 && m.roundaboutExit < ORD_EN.length
                    ? "At the roundabout, take the " + ORD_EN[m.roundaboutExit] + " exit" : "Enter the roundabout";
            case ROUNDABOUT_EXIT: return "Exit the roundabout";
            case FERRY_ENTER: return "Board the ferry";
            case FERRY_EXIT: return "Leave the ferry";
            default: return "Continue";
        }
    }

    static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    /** Bas harfi kucultur (bir cumlenin devami olarak soylemek icin): "Sağa dönün" -> "sağa dönün". */
    static String lower(String s) {
        // "K-15 numaralı çıkıştan" gibi kod ile baslayan cumleler oldugu gibi kalir
        String first = s.split(" ", 2)[0];
        if (s.isEmpty() || first.matches(".*\\d.*")) return s;
        if (I18n.en()) return s.substring(0, 1).toLowerCase(java.util.Locale.ENGLISH) + s.substring(1);
        return s.substring(0, 1).toLowerCase(new Locale("tr", "TR")) + s.substring(1);
    }

    /** Navigasyon icin Valhalla istegi: ilk nokta aracin konumu (yonuyle), digerleri sirayla. */
    public static String request(List<double[]> latLon, double headingDeg, Double useTolls, Double useHighways, Double useFerry) {
        StringBuilder b = new StringBuilder("{\"locations\":[");
        for (int k = 0; k < latLon.size(); k++) {
            double[] p = latLon.get(k);
            if (k > 0) b.append(',');
            b.append(String.format(Locale.US, "{\"lat\":%.6f,\"lon\":%.6f,\"type\":\"break\"", p[0], p[1]));
            if (k == 0 && !Double.isNaN(headingDeg)) b.append(String.format(Locale.US, ",\"heading\":%.0f,\"heading_tolerance\":60", headingDeg));
            b.append('}');
        }
        b.append("],\"costing\":\"auto\"");
        List<String> opts = new ArrayList<>();
        if (useTolls != null) opts.add(String.format(Locale.US, "\"use_tolls\":%.1f", useTolls));
        if (useHighways != null) opts.add(String.format(Locale.US, "\"use_highways\":%.1f", useHighways));
        if (useFerry != null) opts.add(String.format(Locale.US, "\"use_ferry\":%.1f", useFerry));
        if (!opts.isEmpty()) b.append(",\"costing_options\":{\"auto\":{").append(String.join(",", opts)).append("}}");
        // OSRM bicimi: serit bilgisi (intersections.lanes) yalniz bu bicimde geliyor
        b.append(",\"units\":\"kilometers\",\"format\":\"osrm\",\"language\":\"tr-TR\"}");
        return b.toString();
    }
}
