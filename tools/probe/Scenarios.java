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
        long departMs = 0; Double tempC = null;
        Sc(String name, double[] a, double[] b, double expectKm, String vehicleId, EnergyModel.Season season, double startSoc) {
            this.name = name; this.a = a; this.b = b; this.expectKm = expectKm; this.vehicleId = vehicleId; this.season = season; this.startSoc = startSoc;
        }
        Sc at(long ms) { departMs = ms; return this; }
        Sc temp(double t) { tempC = t; return this; }
    }
    static double[] ll(double la, double lo) { return new double[]{la, lo}; }

    static final EnergyModel.Season S = EnergyModel.Season.SUMMER, W = EnergyModel.Season.WINTER;
    static final List<Sc> SC = Arrays.asList(
        new Sc("Ankara Kazan → İstanbul Kadıköy", ll(40.205, 32.683), ll(40.990, 29.029), 430, "togg-t10f-lr-rwd", S, 90),
        new Sc("Ankara Kazan → İstanbul Kadıköy (kış, %100)", ll(40.205, 32.683), ll(40.990, 29.029), 430, "togg-t10f-lr-rwd", W, 100),
        new Sc("İstanbul Bakırköy → Antalya (yaz tatili)", ll(40.980, 28.870), ll(36.887, 30.703), 700, "tesla-model-y-rwd-2023", S, 90),
        new Sc("İstanbul → İzmir (bayram)", ll(40.980, 28.870), ll(38.423, 27.143), 480, "mg-mg4-51", S, 90),
        new Sc("Ankara → Bodrum (yaz tatili)", ll(39.920, 32.850), ll(37.035, 27.430), 690, "hyundai-ioniq5-58-rwd", S, 90),
        new Sc("İstanbul → Trabzon (Karadeniz)", ll(40.980, 28.870), ll(41.002, 39.717), 1060, "kia-ev6-774-awd", S, 90),
        new Sc("Ankara → Van (batı→doğu, kış)", ll(39.920, 32.850), ll(38.501, 43.373), 1220, "togg-t10x-sr-rwd", W, 90),
        new Sc("İzmir → Diyarbakır (batı→doğu)", ll(38.423, 27.143), ll(37.910, 40.220), 1350, "byd-atto3", S, 90),
        new Sc("Bursa → Erzurum (batı→doğu, kış)", ll(40.190, 29.060), ll(39.904, 41.268), 1250, "renault-megane-ev60", W, 90),
        new Sc("Ankara → Kars (küçük batarya)", ll(39.920, 32.850), ll(40.601, 43.097), 1100, "fiat-500e-42", S, 100),
        new Sc("İstanbul → Antakya (bayram)", ll(40.980, 28.870), ll(36.202, 36.160), 1150, "tesla-model-y-lr-awd-2025", S, 90),
        new Sc("Konya → Samsun", ll(37.871, 32.485), ll(41.287, 36.330), 640, "hyundai-kona-48", S, 90),
        new Sc("İstanbul → Edirne (kısa)", ll(40.980, 28.870), ll(41.677, 26.556), 230, "dacia-spring", S, 100),
        new Sc("İstanbul → Antalya, Kurban Bayramı arifesi 09:00", ll(40.980, 28.870), ll(36.887, 30.703), 700, "tesla-model-y-rwd-2023", S, 90)
                .at(java.time.ZonedDateTime.of(2027, 5, 15, 9, 0, 0, 0, Busy.TR).toInstant().toEpochMilli()),
        new Sc("Ankara → Erzurum, kış -5 °C, ısıtma açık", ll(39.920, 32.850), ll(39.904, 41.268), 880, "hyundai-ioniq5-63-rwd", W, 100).temp(-5)
    );

    static int fails = 0;
    static StringBuilder md = new StringBuilder();
    static void out(String f, Object... a) { String s = String.format(f, a); System.out.println(s); md.append(s).append('\n'); }
    static void check(boolean ok, String what) { if (!ok) { fails++; out("  - ❌ KONTROL: %s", what); } }

    public static void main(String[] args) throws Exception {
        String raw = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/";
        List<Station> st = DataLoader.stations(get(raw + "epdk/stations_dc.json"));
        try { new PoiIndex(get(raw + "osm/poi_tr.json")).annotate(st); } catch (Exception e) { out("POI yok: %s", e); }
        List<Vehicle> vs = DataLoader.defaultVehicles();
        PlanParams d0 = new PlanParams();
        out("# Rota2Go senaryo testi%n%nİstasyon: %d DC. Varsayılan: istasyona ≥%%%.0f, %%%.0f ile çık, varış ≥%%%.0f, klima/ısıtma normal + sürücü koltuğu.%n",
                st.size(), d0.reserveAtStationPct, d0.maxChargePct, d0.reserveAtDestinationPct);
        int n = 0;
        for (Sc sc : SC) {
            n++;
            Vehicle v = null;
            for (Vehicle x : vs) if (x.id.equals(sc.vehicleId)) v = x;
            out("## %d) %s — %s %s (%s)", n, sc.name, v.brand, v.model, v.variant);
            Route r; RouteBuilder.OsrmRoute o;
            try {
                List<Route.Point> wps = Arrays.asList(new Route.Point("A", sc.a[0], sc.a[1], 0), new Route.Point("B", sc.b[0], sc.b[1], 0));
                o = RouteBuilder.parseValhalla(post("https://valhalla1.openstreetmap.de/route", RouteBuilder.valhallaRequest(wps, null, false))).get(0);
                Thread.sleep(1500);
                double[] elev = null;
                for (int t = 0; t < 4 && elev == null; t++) {
                    try {
                        elev = RouteBuilder.parseOpenMeteoElevation(get("https://api.open-meteo.com/v1/elevation?" +
                                RouteBuilder.openMeteoQuery(RouteBuilder.samplePoints(o, RouteBuilder.ELEVATION_SAMPLES))));
                    } catch (Exception e) { if (t == 3) out("  (rakım alınamadı: %s)", e.getMessage()); else Thread.sleep(15000L * (t + 1)); }
                }
                r = RouteBuilder.build("s" + n, sc.name, "A", "B", o, elev);
            } catch (Exception e) {
                out("  ⚠️ rota servisi hatası: %s (kontrol dışı)%n", e); continue;
            }
            check(Math.abs(r.totalKm() - sc.expectKm) / sc.expectKm < 0.2,
                    String.format("rota uzunluğu %.0f km, beklenen ~%.0f km", r.totalKm(), sc.expectKm));
            List<Site> sites = Site.build(r, st, new Site.Filter());
            PlanParams p = new PlanParams();
            p.season = sc.season; p.startSocPct = sc.startSoc; p.avgSpeedKmh = o.avgSpeedKmh();
            p.departureEpochMs = sc.departMs; p.tempOverrideC = sc.tempC;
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
            double spent = prevDep - res.arriveDestSocPct, flat = (r.totalKm() - prevKm) * wh / 10.0 / v.usableKwh;
            check(flat < 1 || (spent / flat > 0.55 && spent / flat < 1.8), String.format("son bacak enerjisi tutarsız: %%%.1f / %%%.1f", spent, flat));
            // Durak sayisi alt sinira yakin mi (asiri durak yok)
            double need = r.totalKm() * wh * (1 + u.consumptionBufferPct / 100) / 10.0 / v.usableKwh;
            int lb = (int) Math.max(0, Math.ceil((need - (sc.startSoc - u.reserveAtDestinationPct)) / (u.maxChargePct - u.reserveAtStationPct) - 0.15));
            // Algoritma kontrolu yedek istasyon sarti olmadan yapilir: seyrek bolgede yedek sarti bilerek durak ekler.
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
            check(resMin.feasible && resMin.stops.size() == res.stops.size(), String.format("varsayılan %d durak, mümkün en az %d", res.stops.size(), resMin.stops.size()));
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
            for (String w : res.warnings) out("  > %s", w);
            out("");
        }
        out("%nSonuç: %d senaryo, %d kontrol hatası.", SC.size(), fails);
        try (PrintWriter pw = new PrintWriter("scenarios.md", "UTF-8")) { pw.print(md); }
        if (fails > 0) System.exit(1);
    }
}
