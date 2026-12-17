import java.io.PrintWriter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import tr.evrota.engine.*;

/**
 * Yayin oncesi senaryo testi: gercek rota (Valhalla) + rakim (Open-Meteo) + EPDK istasyonlari ile
 * Turkiye'nin tatil/bayram ve batidan doguya rotalarinda plan uretir ve mantik kontrolleri yapar.
 * Herhangi bir kontrol basarisizsa cikis kodu 1 olur. Rapor: scenarios.md
 */
public class Scenarios {
    static final HttpClient H = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
    static String get(String u) throws Exception {
        return H.send(HttpRequest.newBuilder(URI.create(u)).timeout(Duration.ofSeconds(90)).header("User-Agent", "Rota2Go-scenarios/1.0 (github.com/feritstar/evSarjRota)").build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }
    static String post(String u, String b) throws Exception {
        return H.send(HttpRequest.newBuilder(URI.create(u)).timeout(Duration.ofSeconds(120)).header("User-Agent", "Rota2Go-scenarios/1.0 (github.com/feritstar/evSarjRota)")
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(b)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    static final class Sc {
        final String name, vehicleId; final double[] a, b; final double expectKm; final EnergyModel.Season season; final double startSoc;
        long departMs = 0; Double tempC = null; double[] via = null; Double maxCharge = null; boolean diag = false;
        Sc(String name, double[] a, double[] b, double expectKm, String vehicleId, EnergyModel.Season season, double startSoc) {
            this.name = name; this.a = a; this.b = b; this.expectKm = expectKm; this.vehicleId = vehicleId; this.season = season; this.startSoc = startSoc;
        }
        Sc at(long ms) { departMs = ms; return this; }
        Sc temp(double t) { tempC = t; return this; }
        Sc via(double[] v) { via = v; return this; }
        Sc max(double m) { maxCharge = m; return this; }
        Sc diag() { diag = true; return this; }
    }
    static double[] ll(double la, double lo) { return new double[]{la, lo}; }

    static final EnergyModel.Season S = EnergyModel.Season.SUMMER, W = EnergyModel.Season.WINTER;
    static final double[] ANK = ll(39.920, 32.850), AFYON = ll(38.757, 30.538), KONYA = ll(37.871, 32.485), ADANA = ll(37.000, 35.321);
    static final List<Sc> SC = Arrays.asList(
        new Sc("Ankara → İstanbul (Anadolu, Kadıköy)", ANK, ll(40.990, 29.029), 450, "togg-t10x-lr-rwd", W, 90),
        new Sc("Ankara → İstanbul (Avrupa, Bakırköy)", ANK, ll(40.980, 28.870), 470, "tesla-model-y-rwd-2025", S, 90),
        new Sc("Ankara → Bursa", ANK, ll(40.190, 29.060), 385, "mg-mg4-51", W, 90),
        new Sc("Ankara → Afyon → Antalya", ANK, ll(36.887, 30.703), 545, "hyundai-ioniq5-58-rwd", S, 90).via(AFYON),
        new Sc("Ankara → Konya → Antalya", ANK, ll(36.887, 30.703), 560, "togg-t10x-sr-rwd", S, 90).via(KONYA),
        new Sc("Ankara → Afyon → Fethiye", ANK, ll(36.622, 29.116), 580, "byd-atto3", S, 90).via(AFYON),
        new Sc("Ankara → Afyon → Bodrum", ANK, ll(37.035, 27.430), 690, "kia-ev3-lr", S, 90).via(AFYON),
        new Sc("İstanbul → Bodrum", ll(40.980, 28.870), ll(37.035, 27.430), 690, "tesla-model-y-lr-rwd-2025", S, 90),
        new Sc("Ankara → İzmir", ANK, ll(38.423, 27.143), 580, "renault-megane-ev60", W, 90),
        new Sc("Ankara → Kars (Togg T10X SR, -2 °C, %85 üst sınır)", ANK, ll(40.601, 43.097), 1100, "togg-t10x-sr-rwd", W, 100).temp(-2).max(85).diag(),
        new Sc("Ankara → Erzurum", ANK, ll(39.904, 41.268), 880, "hyundai-ioniq5-63-rwd", W, 100).temp(-5),
        new Sc("Ankara → Sivas", ANK, ll(39.750, 37.016), 445, "hyundai-kona-48", W, 90),
        new Sc("Ankara → Gaziantep", ANK, ll(37.066, 37.383), 690, "togg-t10f-lr-rwd", S, 90),
        new Sc("Ankara → Adana → Mersin", ANK, ll(36.800, 34.633), 560, "fiat-500e-42", S, 100).via(ADANA),
        new Sc("Ankara Kazan → İstanbul Kadıköy (kullanıcı rotası)", ll(40.205, 32.683), ll(40.990, 29.029), 430, "togg-t10f-lr-rwd", S, 90),
        new Sc("İstanbul → Antalya, Kurban Bayramı arifesi 09:00", ll(40.980, 28.870), ll(36.887, 30.703), 700, "tesla-model-y-rwd-2023", S, 90)
                .at(java.time.ZonedDateTime.of(2027, 5, 15, 9, 0, 0, 0, Busy.TR).toInstant().toEpochMilli()),
        // ---- Ek 24 rota: farkli illerden farkli illere, en az 400 km (beklenen km: kus ucusu x 1,3, %35 tolerans) ----
        new Sc("İzmir → Antalya", ll(38.423, 27.143), ll(36.887, 30.703), 0, "mg-mg4-64", S, 90),
        new Sc("İstanbul → Samsun", ll(40.990, 29.029), ll(41.287, 36.330), 0, "togg-t10x-lr-awd", W, 90),
        new Sc("Bursa → Konya", ll(40.190, 29.060), ll(37.871, 32.485), 0, "renault-r5-52", S, 90),
        new Sc("Eskişehir → Trabzon", ll(39.776, 30.520), ll(41.002, 39.717), 0, "kia-ev3-sr", S, 90),
        new Sc("Antalya → Gaziantep", ll(36.887, 30.703), ll(37.066, 37.383), 0, "byd-seal-614-rwd", S, 90),
        new Sc("İzmir → Konya", ll(38.423, 27.143), ll(37.871, 32.485), 0, "skoda-elroq-60", W, 90),
        new Sc("Adana → Samsun", ll(37.000, 35.321), ll(41.287, 36.330), 0, "vw-id4-52", W, 90),
        new Sc("Kayseri → İstanbul", ll(38.722, 35.487), ll(40.980, 28.870), 0, "volvo-ex30-er", S, 90),
        new Sc("Trabzon → Van", ll(41.002, 39.717), ll(38.501, 43.373), 0, "togg-t10f-lr-awd", W, 100).temp(-6),
        new Sc("Diyarbakır → Ankara", ll(37.910, 40.220), ll(39.920, 32.850), 0, "tesla-model-y-std-2025", S, 90),
        new Sc("Marmaris → İstanbul", ll(36.855, 28.274), ll(40.990, 29.029), 0, "byd-dolphin-604", S, 90),
        new Sc("Edirne → Ankara", ll(41.677, 26.556), ll(39.920, 32.850), 0, "peugeot-e2008-54", W, 90),
        new Sc("Çanakkale → Antalya", ll(40.155, 26.414), ll(36.887, 30.703), 0, "opel-frontera-54", S, 90),
        new Sc("Zonguldak → Antalya", ll(41.456, 31.799), ll(36.887, 30.703), 0, "hyundai-kona-64", S, 90),
        new Sc("Malatya → İstanbul", ll(38.355, 38.309), ll(40.990, 29.029), 0, "kia-ev6-63-rwd", W, 90),
        new Sc("Şanlıurfa → Mersin", ll(37.159, 38.796), ll(36.800, 34.633), 0, "citroen-ec3-aircross-54", S, 100),
        new Sc("Antakya → Kayseri", ll(36.202, 36.160), ll(38.722, 35.487), 0, "togg-t10f-sr-rwd", S, 90),
        new Sc("Denizli → Kayseri", ll(37.783, 29.094), ll(38.722, 35.487), 0, "bmw-ix1-edrive20", S, 90),
        new Sc("Kastamonu → İzmir", ll(41.376, 33.776), ll(38.423, 27.143), 0, "cupra-born-77", W, 90),
        new Sc("Rize → Ankara", ll(41.025, 40.517), ll(39.920, 32.850), 0, "byd-sealion7-718-rwd", W, 90),
        new Sc("Van → Gaziantep", ll(38.501, 43.373), ll(37.066, 37.383), 0, "mg-zs-726", S, 90),
        new Sc("İzmit → Isparta", ll(40.765, 29.940), ll(37.764, 30.556), 0, "peugeot-e208-54", S, 100),
        new Sc("Aydın → Sivas", ll(37.845, 27.840), ll(39.750, 37.016), 0, "tesla-model-y-lr-awd-2025", W, 90),
        new Sc("Ordu → Konya", ll(40.986, 37.879), ll(37.871, 32.485), 0, "togg-t10x-sr-rwd", W, 90)
    );

    static double gcKm(double[] a, double[] b) {
        double r = Math.PI / 180, dLa = (b[0] - a[0]) * r, dLo = (b[1] - a[1]) * r;
        double h = Math.sin(dLa / 2) * Math.sin(dLa / 2) + Math.cos(a[0] * r) * Math.cos(b[0] * r) * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return 2 * 6371 * Math.asin(Math.sqrt(h));
    }

    static int fails = 0, routeErrors = 0;
    static StringBuilder md = new StringBuilder();
    static void out(String f, Object... a) { String s = String.format(f, a); System.out.println(s); md.append(s).append('\n'); }
    static void check(boolean ok, String what) { if (!ok) { fails++; out("  - ❌ KONTROL: %s", what); } }

    /** Neden istasyona %10'un cok ustunde variliyor: yedek sarti, istasyon araligi, ust sinir. */
    static void diagnose(Route r, List<Site> sites, Vehicle v, PlanParams u, PlanResult res) {
        out("  **Tanı (varış neden %%%.0f'un üstünde?)**", u.reserveAtStationPct);
        for (PlanResult.Stop s : res.stops) {
            // Sonraki site (bu durak atlansa gidilecek) ne kadar uzakta?
            Site next = null;
            for (Site x : sites) if (x.routeKm > s.routeKm + 0.5) { next = x; break; }
            out("  - km %.0f %s: varış %%%.0f · yedek %s (km %.0f) bu duraksız varış %%%.0f",
                    s.routeKm, s.site.name, s.arriveSocPct, s.backup != null ? s.backup.name : "varış",
                    s.backup != null ? s.backup.routeKm : r.totalKm(), s.backupArriveSocPct);
        }
        PlanParams nd = u.copy(); nd.chargeToMax = false;
        PlanResult c = new Planner(r, sites, v).plan(nd);
        StringBuilder sc0 = new StringBuilder();
        for (PlanResult.Stop s : c.stops) sc0.append(String.format(" km%.0f:%%%.0f→%%%.0f", s.routeKm, s.arriveSocPct, s.departSocPct));
        out("  Yedek AÇIK + gerektiği kadar şarj: %d durak, %s;%s", c.stops.size(), PlanResult.hm(c.totalMin), sc0);
        PlanParams nb = u.copy(); nb.requireBackup = false;
        PlanResult a = new Planner(r, sites, v).plan(nb);
        StringBuilder sb = new StringBuilder();
        for (PlanResult.Stop s : a.stops) sb.append(String.format(" km%.0f:%%%.0f→%%%.0f", s.routeKm, s.arriveSocPct, s.departSocPct));
        out("  Yedek şartı KAPALI: %d durak, %s;%s", a.stops.size(), PlanResult.hm(a.totalMin), sb);
        PlanParams nc = nb.copy(); nc.chargeToMax = false;
        PlanResult b = new Planner(r, sites, v).plan(nc);
        sb = new StringBuilder();
        for (PlanResult.Stop s : b.stops) sb.append(String.format(" km%.0f:%%%.0f→%%%.0f", s.routeKm, s.arriveSocPct, s.departSocPct));
        out("  Yedek KAPALI + gerektiği kadar şarj: %d durak, %s;%s", b.stops.size(), PlanResult.hm(b.totalMin), sb);
        // Istasyon araliklari: rota boyunca en buyuk 5 bosluk
        java.util.List<double[]> gaps = new java.util.ArrayList<>();
        double prev = 0;
        for (Site x : sites) { gaps.add(new double[]{x.routeKm - prev, prev}); prev = x.routeKm; }
        gaps.add(new double[]{r.totalKm() - prev, prev});
        gaps.sort((g1, g2) -> Double.compare(g2[0], g1[0]));
        sb = new StringBuilder();
        for (int i = 0; i < Math.min(6, gaps.size()); i++) sb.append(String.format(" km%.0f+%.0f", gaps.get(i)[1], gaps.get(i)[0]));
        out("  En büyük istasyon boşlukları (km başlangıç+uzunluk):%s · %%1 ≈ %.1f km", sb,
                v.usableKwh * 10 / (res.whPerKmUsed * (1 + u.consumptionBufferPct / 100)));
    }

    /** Rakim onbellegi (CI'da actions/cache ile kalici): ayni ornek noktalar icin servis tekrar cagrilmaz. */
    static final java.io.File ELEV_DIR = new java.io.File(System.getenv().getOrDefault("ELEV_CACHE", "/tmp/elev-cache"));
    static int elevHits = 0, elevFetched = 0, elevMissing = 0;

    static double[] elevation(String query) throws InterruptedException {
        String key;
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(query.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(); for (byte b : h) sb.append(String.format("%02x", b)); key = sb.toString();
        } catch (Exception e) { key = Integer.toHexString(query.hashCode()); }
        java.io.File f = new java.io.File(ELEV_DIR, key + ".json");
        if (f.exists()) {
            try { double[] e = RouteBuilder.parseOpenMeteoElevation(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8)); elevHits++; return e; }
            catch (Exception ignored) { }
        }
        for (int t = 0; t < 4; t++) {
            try {
                Thread.sleep(1500);
                String body = get("https://api.open-meteo.com/v1/elevation?" + query);
                double[] e = RouteBuilder.parseOpenMeteoElevation(body);
                ELEV_DIR.mkdirs();
                java.nio.file.Files.write(f.toPath(), body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                elevFetched++;
                return e;
            } catch (Exception e) {
                if (t == 3) { out("  (rakım alınamadı: %s)", e.getMessage()); elevMissing++; return null; }
                Thread.sleep(20000L * (t + 1));
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        String raw = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/";
        List<Station> st = DataLoader.stations(get(raw + "epdk/stations_dc.json"));
        try { new PoiIndex(get(raw + "osm/poi_tr.json")).annotate(st); } catch (Exception e) { out("POI yok: %s", e); }
        List<Vehicle> vs = DataLoader.defaultVehicles();
        PlanParams d0 = new PlanParams();
        out("# Rota2Go senaryo testi%n%nİstasyon: %d DC. Varsayılan: istasyona ≥%%%.0f, gerektiği kadar şarj (en çok %%%.0f), varış ≥%%%.0f, klima/ısıtma normal + sürücü koltuğu.%n",
                st.size(), d0.reserveAtStationPct, d0.maxChargePct, d0.reserveAtDestinationPct);
        int n = 0;
        for (Sc sc : SC) {
            n++;
            Vehicle v = null;
            for (Vehicle x : vs) if (x.id.equals(sc.vehicleId)) v = x;
            out("## %d) %s — %s %s (%s)", n, sc.name, v.brand, v.model, v.variant);
            Route r; RouteBuilder.OsrmRoute o;
            try {
                List<Route.Point> wps = sc.via == null
                        ? Arrays.asList(new Route.Point("A", sc.a[0], sc.a[1], 0), new Route.Point("B", sc.b[0], sc.b[1], 0))
                        : Arrays.asList(new Route.Point("A", sc.a[0], sc.a[1], 0), new Route.Point("V", sc.via[0], sc.via[1], 0), new Route.Point("B", sc.b[0], sc.b[1], 0));
                RouteBuilder.OsrmRoute oo = null;
                for (int t = 0; t < 4 && oo == null; t++) {
                    try { oo = RouteBuilder.parseValhalla(post("https://valhalla1.openstreetmap.de/route", RouteBuilder.valhallaRequest(wps, null, false))).get(0); }
                    catch (Exception e) { if (t == 3) throw e; Thread.sleep(10000L * (t + 1)); }
                }
                o = oo;
                Thread.sleep(1500);
                double[] elev = elevation(RouteBuilder.openMeteoQuery(RouteBuilder.samplePoints(o, RouteBuilder.ELEVATION_SAMPLES)));
                r = RouteBuilder.build("s" + n, sc.name, "A", "B", o, elev);
            } catch (Exception e) {
                routeErrors++; out("  ⚠️ rota servisi hatası: %s (kontrol dışı)%n", e); continue;
            }
            if (sc.expectKm > 0) check(Math.abs(r.totalKm() - sc.expectKm) / sc.expectKm < 0.2,
                    String.format("rota uzunluğu %.0f km, beklenen ~%.0f km", r.totalKm(), sc.expectKm));
            else {
                double exp = gcKm(sc.a, sc.b) * 1.3;
                check(Math.abs(r.totalKm() - exp) / exp < 0.35, String.format("rota uzunluğu %.0f km, beklenen ~%.0f km", r.totalKm(), exp));
                check(r.totalKm() >= 400, String.format("ek test rotası en az 400 km olmalı (%.0f km)", r.totalKm()));
            }
            List<Site> sites = Site.build(r, st, new Site.Filter());
            PlanParams p = new PlanParams();
            p.season = sc.season; p.startSocPct = sc.startSoc; p.avgSpeedKmh = o.avgSpeedKmh();
            p.departureEpochMs = sc.departMs; p.tempOverrideC = sc.tempC;
            if (sc.maxCharge != null) p.maxChargePct = sc.maxCharge;
            PlanResult res = new Planner(r, sites, v).planWithFallback(p);
            PlanParams old = p.copy(); old.reserveAtStationPct = 12; old.reserveAtDestinationPct = 12; old.consumptionBufferPct = 7; old.chargeToMax = false; old.extraStopPenaltyMin = 0;
            PlanResult resOld = new Planner(r, sites, v).planWithFallback(old);
            double wh = res.whPerKmUsed;
            out("  Rota %.0f km, %d site, %s (%.0f °C), başlangıç %%%.0f, tüketim %.0f Wh/km (bunun %.0f'i klima/ısıtma; güven payı hariç)",
                    r.totalKm(), sites.size(), sc.season == W ? "kış" : "yaz", p.tempC(), sc.startSoc, wh, p.hvacWhPerKm());
            check(p.hvacWhPerKm() > 0 && p.hvacWhPerKm() < 60, "klima/ısıtma payı makul aralıkta olmalı");
            out("  Yola çıkış yüksek kademe (ilk 30-40 dk): +%.2f kWh · her mola sonrası yeniden ısınma/soğutma: +%.2f kWh",
                    p.warmupExtraKwh(), p.restartExtraKwh());
            check(p.warmupExtraKwh() >= 0 && p.warmupExtraKwh() < 1.5, "ısınma evresi enerjisi makul aralıkta olmalı");
            if (!res.feasible) {
                out("  **Plan yok**: %s", res.warnings);
                check(res.warnings.size() > 0, "planın neden çıkmadığı açıklanmalı");
                out(""); continue;
            }
            PlanParams u = res.paramsUsed;
            out("  **%d durak**, toplam %s (sürüş %s, şarj %s), varış %%%.0f · eski ayarla (%%12, gerektiği kadar, süre öncelikli): %s",
                    res.stops.size(), PlanResult.hm(res.totalMin), PlanResult.hm(res.driveMin), PlanResult.hm(res.chargeMin), res.arriveDestSocPct,
                    resOld.feasible ? resOld.stops.size() + " durak, " + PlanResult.hm(resOld.totalMin) : "plan yok");
            double prevKm = 0, prevDep = sc.startSoc;
            for (int i = 0; i < res.stops.size(); i++) {
                PlanResult.Stop s = res.stops.get(i);
                out("  - km %.0f %s (%.0f kW, %d soket): %%%.0f → %%%.0f, %.0f dk%s", s.routeKm, s.site.name, s.site.maxKw(), s.site.dcSockets(),
                        s.arriveSocPct, s.departSocPct, s.chargeMin, s.waitMin >= 1 ? String.format(" + ~%.0f dk bekleme (%s)", s.waitMin, s.busyPeriod) : "");
                check(s.routeKm >= prevKm - 1e-6 && s.routeKm <= r.totalKm(), "durak km sırası");
                check(s.arriveSocPct >= u.reserveAtStationPct - 1e-6, String.format("istasyona varış %%%.0f < %%%.0f", s.arriveSocPct, u.reserveAtStationPct));
                if (u.chargeToMax && i < res.stops.size() - 1)
                    check(Math.abs(s.departSocPct - u.maxChargePct) < 1e-6, String.format("ara durakta çıkış %%%.0f ≠ %%%.0f", s.departSocPct, u.maxChargePct));
                check(s.departSocPct <= u.maxChargePct + 1e-6, "çıkış üst sınırı aşıyor");
                // Bagimsiz enerji kontrolu: harcanan % duz yol tahmininin makul katinda mi
                double spent = prevDep - s.arriveSocPct, flat = (s.routeKm - prevKm) * wh / 10.0 / v.usableKwh;
                check(spent > 0 && spent / flat > 0.55 && spent / flat < 1.8, String.format("bacak enerjisi tutarsız: harcanan %%%.1f, düz tahmin %%%.1f", spent, flat));
                prevKm = s.routeKm; prevDep = s.departSocPct;
            }
            check(res.arriveDestSocPct >= u.reserveAtDestinationPct - 1e-6, "varış rezervi");
            if (!res.stops.isEmpty()) {
                double avg = 0; for (PlanResult.Stop s : res.stops) avg += s.arriveSocPct;
                out("  İstasyona ortalama varış %%%.0f", avg / res.stops.size());
            }
            double spent = prevDep - res.arriveDestSocPct, flat = (r.totalKm() - prevKm) * wh / 10.0 / v.usableKwh;
            check(flat < 1 || (spent / flat > 0.55 && spent / flat < 1.8), String.format("son bacak enerjisi tutarsız: %%%.1f / %%%.1f", spent, flat));
            // Durak sayisi alt sinira yakin mi (asiri durak yok)
            double need = r.totalKm() * wh * (1 + u.consumptionBufferPct / 100) / 10.0 / v.usableKwh;
            int lb = (int) Math.max(0, Math.ceil((need - (sc.startSoc - u.reserveAtDestinationPct)) / (u.maxChargePct - u.reserveAtStationPct) - 0.15));
            // Algoritma kontrolu yedek istasyon sarti olmadan yapilir: seyrek bolgede yedek sarti bilerek durak ekler.
            PlanParams nd = u.copy(); nd.chargeToMax = false;
        PlanResult c = new Planner(r, sites, v).plan(nd);
        StringBuilder sc0 = new StringBuilder();
        for (PlanResult.Stop s : c.stops) sc0.append(String.format(" km%.0f:%%%.0f→%%%.0f", s.routeKm, s.arriveSocPct, s.departSocPct));
        out("  Yedek AÇIK + gerektiği kadar şarj: %d durak, %s;%s", c.stops.size(), PlanResult.hm(c.totalMin), sc0);
        PlanParams nb = u.copy(); nb.requireBackup = false;
            PlanResult resNb = new Planner(r, sites, v).plan(nb);
            int nbStops = resNb.feasible ? resNb.stops.size() : -1;
            out("  Durak alt sınırı (düz yol, ideal istasyon): %d · yedek istasyon şartı olmadan: %d durak", lb, nbStops);
            check(res.stops.size() >= Math.max(0, lb - 1), String.format("durak sayısı %d alt sınırın altında (%d): enerji hesabı şüpheli", res.stops.size(), lb));
            check(nbStops >= 0 && nbStops <= res.stops.size(), "yedek şartı kaldırılınca durak artmamalı");
            // En az durak mi? Durak cezasi cok buyukken (saf "en az durak") ayni sayida durak cikmali
            PlanParams mn = u.copy(); mn.extraStopPenaltyMin = 100000;
            PlanResult resMin = new Planner(r, sites, v).plan(mn);
            out("  Saf 'en az durak' çözümü: %d durak", resMin.feasible ? resMin.stops.size() : -1);
            // 0.58: karsi yakadaki tesis (otoyolda gecilemez) ancak baska care yoksa durak olur; en az duraklisi onu
            // kullaniyorsa bir fazla durak beklenen sonuctur
            StringBuilder opp = new StringBuilder();
            if (resMin.feasible) for (PlanResult.Stop s : resMin.stops)
                if (s.site.side() == Site.Side.OPPOSITE) opp.append(String.format(" km%.0f %s;", s.routeKm, s.site.name));
            if (opp.length() > 0) out("  En az duraklı çözüm karşı yakadaki tesisi kullanıyor:%s", opp);
            int oppDefault = 0;
            for (PlanResult.Stop s : res.stops) if (s.site.side() == Site.Side.OPPOSITE) oppDefault++;
            if (oppDefault > 0) out("  ! Varsayılan planda karşı yakada %d durak", oppDefault);
            if (resMin.feasible && resMin.stops.size() < res.stops.size()) {
                StringBuilder ms = new StringBuilder();
                for (PlanResult.Stop s : resMin.stops) ms.append(String.format(" km%.0f %s (%s);", s.routeKm, s.site.name, s.site.side()));
                out("  En az duraklı çözüm: %s, durak:%s", PlanResult.hm(resMin.totalMin), ms);
            }
            // Bir fazla durak kabul: en az duraklisi karsi yakayi kullaniyor ya da daha uzun suruyor (karsi yaka
            // tesisinden kacinilinca kalan en az durakli secenek yavas istasyonlara dusebilir)
            boolean oneMoreOk = res.stops.size() == resMin.stops.size() + 1 && (opp.length() > 0 || resMin.totalMin > res.totalMin);
            check(resMin.feasible && (resMin.stops.size() == res.stops.size() || oneMoreOk),
                String.format("varsayılan %d durak, mümkün en az %d", res.stops.size(), resMin.stops.size()));
            if (sc.departMs > 0) {
                PlanParams nbz = u.copy(); nbz.busyAware = false;
                PlanResult blind = new Planner(r, sites, v).plan(nbz);
                double blindWait = 0; int bs = 0, ps = 0;
                for (PlanResult.Stop s : blind.stops) { blindWait += Busy.expectedWaitMin(s.site, s.etaMs); bs += s.site.dcSockets(); }
                for (PlanResult.Stop s : res.stops) ps += s.site.dcSockets();
                out("  Yoğunluk: tahmini bekleme %.0f dk; yoğunluğu bilmeyen plan aynı saatte %.0f dk bekleyecekti. Soket ort.: %.1f (bilmeyen %.1f)",
                        res.waitMin, blindWait, ps / (double) Math.max(1, res.stops.size()), bs / (double) Math.max(1, blind.stops.size()));
                check(res.waitMin > 0, "bayram arifesinde bekleme tahmini 0 olmamalı");
                check(res.waitMin <= blindWait + 1e-6, "yoğunluk bilinciyle bekleme artmamalı");
                check(Math.abs(res.totalMin - (res.driveMin + res.chargeMin + res.waitMin)) < 1e-6, "bekleme toplam süreye dahil olmalı");
            }
            if (sc.diag) diagnose(r, sites, v, u, res);
            for (String w : res.warnings) out("  > %s", w);
            out("");
        }
        out("%nSonuç: %d senaryo, %d kontrol hatası, %d rota servisi hatası.", SC.size(), fails, routeErrors);
        out("Rakım: %d önbellekten, %d servisten, %d alınamadı.", elevHits, elevFetched, elevMissing);
        if (routeErrors > 0) fails++;
        try (PrintWriter pw = new PrintWriter("scenarios.md", "UTF-8")) { pw.print(md); }
        if (fails > 0) System.exit(1);
    }
}
