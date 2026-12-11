package tr.evrota.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class EngineTest {

    // ---------- yardimcilar ----------
    static Vehicle testCar() {
        // 60 kWh, 200 Wh/km iliman, 260 Wh/km soguk, ortalama 100 kW sarj
        return new Vehicle("t", "Test", 60, 200, 260, 150, 100, 2000, Collections.<String>emptyList(), "");
    }

    /** Duz (rakimsiz), dogu yonlu, tek bolum rota. */
    static Route flatRoute(double km) {
        // ekvator yakininda 1 derece boylam ~111 km; km'yi bolum roadKm ile kesin veriyoruz
        List<Route.Point> pts = Arrays.asList(
                new Route.Point("A", 0, 0, 0), new Route.Point("B", 0, km / 111.0, 0));
        return new Route("flat", "flat", Collections.singletonList(new Route.Section("A-B", km, "test", pts)));
    }

    static Station st(String id, double km, double kw, int sockets) {
        return new Station(id, id, "Op-" + id, kw, sockets, "CCS", 0, km / 111.0, "test", "", false, false, false, null);
    }

    static PlanParams mild() {
        PlanParams p = new PlanParams();
        p.tempOverrideC = 23.0;
        p.consumptionBufferPct = 0;
        p.maxDriveMin = 0;
        p.startSocPct = 90;
        p.reserveAtStationPct = 10;
        p.reserveAtDestinationPct = 10;
        return p;
    }

    static List<Site> sites(Route r, Station... s) {
        return Site.build(r, Arrays.asList(s), new Site.Filter());
    }

    static void assertReservesHeld(PlanResult r, PlanParams p) {
        assertTrue("plan olmali", r.feasible);
        for (PlanResult.Stop s : r.stops) {
            assertTrue("istasyona varis rezervin altinda: " + s.arriveSocPct, s.arriveSocPct >= p.reserveAtStationPct - 1e-9);
            assertTrue("ayrilis ust sinir ustunde", s.departSocPct <= p.maxChargePct + 1e-9);
            assertTrue("sarj artmali", s.departSocPct > s.arriveSocPct);
            assertTrue("yedek otel olmamali", s.backup == null || !s.backup.onlyHotels());
        }
        assertTrue("varis rezervin altinda: " + r.arriveDestSocPct, r.arriveDestSocPct >= p.reserveAtDestinationPct - 1e-9);
    }

    // ---------- enerji modeli ----------
    @Test public void consumptionInterpolatesByTemperature() {
        Vehicle v = testCar();
        EnergyModel.Climate ref = EnergyModel.Climate.REFERENCE;
        // Katalog soguk degeri (-10 C, isitma acik, 110 km/h) iklimlendirme ayrildiktan sonra aynen geri bulunur
        assertEquals(260, EnergyModel.whPerKm(v, -10, ref, 110, 110), 1e-6);
        // Ilimanda (23 C) yalnizca fan/elektronik eklenir
        EnergyModel.Climate off = new EnergyModel.Climate(); off.cabin = 0; off.seatHeaters = 0;
        assertEquals(200, EnergyModel.whPerKm(v, 23, off, 110, 110), 1e-6);
        double w2 = EnergyModel.whPerKm(v, 2);
        assertTrue(w2 > 200 && w2 < 280);
    }

    @Test public void climateLoadsAreTimeBased() {
        EnergyModel.Climate c = new EnergyModel.Climate();
        // Kis: isitma yazin klimadan fazla; ikisi de kapaliyken sifir
        assertTrue(c.totalKw(-5) > c.totalKw(32));
        assertTrue(c.totalKw(32) > c.totalKw(22));
        EnergyModel.Climate off = new EnergyModel.Climate(); off.cabin = 0; off.seatHeaters = 0;
        assertEquals(0, off.totalKw(-5), 1e-9);
        // Koltuk/direksiyon isitma kabin isitmadan cok daha az harcar
        EnergyModel.Climate seats = off.copy(); seats.seatHeaters = 2; seats.steeringHeater = true;
        assertEquals(0.1, seats.totalKw(0), 1e-9);          // 40 dk sonra: koltuk ~40 W x2, direksiyon ~20 W
        assertEquals(0.26, seats.extrasStartKw(0), 1e-9);   // ilk 40 dk: koltuk ~90 W x2, direksiyon ~80 W
        assertEquals(0, seats.totalKw(25), 1e-9);
        // Isi pompasi kista daha az harcar
        EnergyModel.Climate hp = c.copy(); hp.heatPump = 1;
        EnergyModel.Climate res = c.copy(); res.heatPump = 2;
        assertTrue(hp.totalKw(0) < c.totalKw(0) && c.totalKw(0) < res.totalKw(0));
        // Yavas giderken km basina iklimlendirme payi artar
        assertTrue(EnergyModel.hvacWhPerKm(c, 0, 60) > EnergyModel.hvacWhPerKm(c, 0, 100) * 1.6);
        // Gercekci aralik: -5 C normal kabin + surucu koltugu, 90 km/h: 15-40 Wh/km
        double h = EnergyModel.hvacWhPerKm(c, -5, 90);
        assertTrue(String.valueOf(h), h > 15 && h < 40);
        // 32 C normal kabin, 90 km/h: 5-20 Wh/km
        double s = EnergyModel.hvacWhPerKm(c, 32, 90);
        assertTrue(String.valueOf(s), s > 5 && s < 20);
    }

    @Test public void warmupPhaseAddsEnergyAtStartOnly() {
        EnergyModel.Climate c = new EnergyModel.Climate();
        double winter = c.warmupExtraKwh(-5), summer = c.warmupExtraKwh(32), mild = c.warmupExtraKwh(20);
        // Kis isinmasi: ~0,4-1,2 kWh; yaz sogutmasi daha az; iliman havada yok denecek kadar
        assertTrue(String.valueOf(winter), winter > 0.4 && winter < 1.2);
        assertTrue(summer > 0.05 && summer < winter);
        assertTrue(mild < 0.02);
        assertTrue(c.restartExtraKwh(-5) < winter / 2);
        // Yuksek kademe surekli evreden fazla ama isitici siniri asilmaz
        assertTrue(c.cabinStartKw(-5) > c.cabinKw(-5));
        EnergyModel.Climate res = c.copy(); res.heatPump = 2;
        assertTrue(res.cabinStartKw(-30) <= 0.15 + 6.0 + 1e-9);
        // Planlayici: isinma ilk bacaga eklenir, yolda yeniden planlamada eklenmez
        Route r = flatRoute(300);
        Vehicle v = testCar();
        PlanParams a = mild(); a.tempOverrideC = -5.0;
        PlanParams b = a.copy(); b.warmupAtStart = false;
        Planner pl = new Planner(r, java.util.Collections.<Site>emptyList(), v);
        double diff = pl.legPct(0, 1, a) - pl.legPct(0, 1, b);
        assertEquals(a.warmupExtraKwh() * (1 + a.consumptionBufferPct / 100) / v.usableKwh * 100, diff, 1e-6);
        assertTrue(diff > 0);
    }

    @Test public void seasonFromMonth() {
        assertEquals(EnergyModel.Season.WINTER, EnergyModel.Season.ofMonth(12));
        assertEquals(EnergyModel.Season.WINTER, EnergyModel.Season.ofMonth(1));
        assertEquals(EnergyModel.Season.SUMMER, EnergyModel.Season.ofMonth(7));
        assertEquals(EnergyModel.Season.SPRING_AUTUMN, EnergyModel.Season.ofMonth(4));
    }

    @Test public void chargeCurveMatchesVehicleAverage() {
        for (Vehicle v : DataLoader.defaultVehicles()) {
            EnergyModel.ChargeCurve c = new EnergyModel.ChargeCurve(v);
            double min = c.minutes(10, 80, 400);
            double avgKw = v.usableKwh * 0.70 / (min / 60.0);
            // istasyon 400 kW iken 0.92 kaybi devreye girmez; ortalama arac verisine %3 icinde olmali
            assertEquals(v.name, v.dcAvgKw10to80, avgKw, v.dcAvgKw10to80 * 0.03);
            // dusuk guclu istasyon daha uzun surmeli
            if (v.dcMaxKw > 50) assertTrue(v.name, c.minutes(10, 80, 50) > min);
        }
    }

    @Test public void ioniq84ChargeTimeIsRealistic() {
        Vehicle v = find("hyundai-ioniq5-84-rwd");
        double min = new EnergyModel.ChargeCurve(v).minutes(10, 80, 350);
        // EV Database: ~18 dk (10-80)
        assertEquals(18, min, 3);
    }

    // ---------- rota ----------
    @Test public void routeTotalEqualsSectionSum() {
        Route r = DataLoader.defaultRoute();
        double sum = 0;
        for (Route.Section s : r.sections) sum += s.roadKm;
        assertEquals(sum, r.totalKm(), 1e-6);
        assertEquals(651.5, r.totalKm(), 1e-6);
    }

    @Test public void projectionOfVertexIsOnRoute() {
        Route r = DataLoader.defaultRoute();
        for (int i = 0; i < r.vertices.size(); i++) {
            Route.Point p = r.vertices.get(i);
            Route.Projection pr = r.project(p.lat, p.lon);
            assertTrue(pr.lateralKm < 0.05);
            assertEquals(r.vertexKm[i], pr.km, 0.5);
        }
    }

    @Test public void elevationEnergySignAndAsymmetry() {
        Route r = DataLoader.defaultRoute();
        // Cubuk Beli -> Antalya: inis, negatif (geri kazanim)
        double down = r.elevationEnergyKwh(r.vertexKm[r.vertexKm.length - 6], r.vertexKm[r.vertexKm.length - 5], 2200);
        assertTrue(down < 0);
        // ayni yukseklik farki icin yokus enerjisi inisin geri kazanimindan buyuk
        Route up = new Route("u", "u", Collections.singletonList(new Route.Section("u", 10, "t",
                Arrays.asList(new Route.Point("a", 0, 0, 0), new Route.Point("b", 0, 0.09, 500)))));
        Route dn = new Route("d", "d", Collections.singletonList(new Route.Section("d", 10, "t",
                Arrays.asList(new Route.Point("a", 0, 0, 500), new Route.Point("b", 0, 0.09, 0)))));
        assertTrue(up.elevationEnergyKwh(0, 10, 2000) > -dn.elevationEnergyKwh(0, 10, 2000));
    }

    // ---------- planlayici: sentetik senaryolar ----------
    @Test public void noStopWhenRangeIsEnough() {
        Route r = flatRoute(150);
        PlanParams p = mild();
        PlanResult res = new Planner(r, sites(r, st("s1", 75, 150, 2)), testCar()).planWithFallback(p);
        assertReservesHeld(res, p);
        assertEquals(0, res.stops.size());
        // 150 km * 0.2 = 30 kWh = %50 -> 90 - 50 = 40
        assertEquals(40, res.arriveDestSocPct, 1.0);
    }

    @Test public void stopsInsertedAndReservesHeld() {
        Route r = flatRoute(500);
        PlanParams p = mild();
        PlanResult res = new Planner(r, sites(r, st("s1", 100, 150, 2), st("s2", 200, 150, 2),
                st("s3", 300, 150, 2), st("s4", 400, 150, 2)), testCar()).planWithFallback(p);
        assertReservesHeld(res, p);
        assertTrue(res.stops.size() >= 2);
    }

    @Test public void infeasibleGapIsReported() {
        Route r = flatRoute(600);
        PlanParams p = mild();
        // 100 -> 500 arasi 400 km = %133 > pencere
        PlanResult res = new Planner(r, sites(r, st("s1", 100, 150, 2), st("s2", 500, 150, 2)), testCar()).planWithFallback(p);
        assertFalse(res.feasible);
        assertTrue(res.warnings.get(res.warnings.size() - 1).contains("pencere"));
    }

    @Test public void backupRuleAvoidsStationWithoutFallback() {
        // 300 km rota. s1 (km 60) ve s2 (km 200). Baslangic %90, 200 Wh/km, 60 kWh -> km basina %0.333.
        // Dogrudan s2'ye gidis: %90 - %66.7 = %23.3 (rezerv ok). Ama s2 calismazsa varisa (300 km = %100) yetmez,
        // yedek kurali s1'de sarj etmeyi zorunlu kilar.
        Route r = flatRoute(300);
        PlanParams p = mild();
        p.maxChargePct = 95; // s1'den sonra yedek kurali %83+ sarj gerektirir
        List<Site> s = sites(r, st("s1", 60, 150, 2), st("s2", 200, 150, 2));
        PlanResult withBackup = new Planner(r, s, testCar()).plan(p);
        assertReservesHeld(withBackup, p);
        assertEquals("s1", withBackup.stops.get(0).site.name);
        for (PlanResult.Stop st : withBackup.stops) assertFalse(st.critical(p.backupFloorPct));

        PlanParams noBackup = p.copy();
        noBackup.requireBackup = false;
        PlanResult without = new Planner(r, s, testCar()).plan(noBackup);
        assertReservesHeld(without, noBackup);
        assertEquals("s2", without.stops.get(0).site.name);
        assertTrue(without.stops.get(0).critical(0));
    }

    @Test public void maxDriveRuleForcesBreaks() {
        Route r = flatRoute(300);
        PlanParams p = mild();
        p.startSocPct = 100;
        p.maxDriveMin = 120; // 90 km/h -> 180 km
        List<Site> s = sites(r, st("s1", 100, 150, 2), st("s2", 170, 150, 2), st("s3", 250, 150, 2));
        PlanResult res = new Planner(r, s, testCar()).planWithFallback(p);
        assertReservesHeld(res, p);
        assertTrue(res.stops.size() >= 1);
        double prev = 0;
        for (PlanResult.Stop st : res.stops) { assertTrue(st.routeKm - prev <= 180 + 1e-6); prev = st.routeKm; }
        assertTrue(r.totalKm() - prev <= 180 + 1e-6);
    }

    @Test public void breakTimeIsFilledWithCharging() {
        Route r = DataLoader.defaultRoute();
        List<Site> s = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        PlanParams p = new PlanParams();
        p.season = EnergyModel.Season.SUMMER;
        p.maxDriveMin = 120; // mola kurali artik varsayilan degil; bu test kurali acikca acar
        PlanResult res = new Planner(r, s, find("hyundai-ioniq5-84-rwd")).planWithFallback(p);
        assertReservesHeld(res, res.paramsUsed);
        double prev = 0;
        for (PlanResult.Stop st : res.stops) {
            // 2 saat kurali: 90 km/h ile en fazla 180 km (sapma payi haric)
            assertTrue(st.routeKm - prev <= 182);
            prev = st.routeKm;
            // mola zaten 15 dk: anlamsiz 2-3 dk'lik sarj yerine en az ~5 dk sarj (ust sinira takilmadikca)
            assertTrue(st.chargeMin >= 5 || st.departSocPct >= p.maxChargePct - 1e-9);
        }
    }

    @Test public void prefersMultiSocketSiteWhenEquivalent() {
        Route r = flatRoute(400);
        PlanParams p = mild();
        p.requireBackup = false;
        // ayni km'ye cok yakin iki secenek: tek soket vs 6 soket
        PlanResult res = new Planner(r, sites(r, st("single", 200, 150, 1), st("multi", 202, 150, 6)), testCar()).plan(p);
        assertReservesHeld(res, p);
        assertEquals("multi", res.stops.get(0).site.name);
    }

    @Test public void clusteringMergesNearbyOperators() {
        Route r = DataLoader.defaultRoute();
        List<Site> s = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        Site sivrihisar = null, dinar = null;
        for (Site x : s) {
            if (x.operators().contains("Tesla") && x.operators().contains("Astor")) sivrihisar = x;
            if (x.operators().contains("Neva")) dinar = x;
        }
        assertNotNull("Sivrihisar Baskent Mola sitesi", sivrihisar);
        assertTrue(sivrihisar.operators().size() >= 3);
        assertNotNull("Dinar Iyas AVM sitesi", dinar);
        assertEquals(3, dinar.operators().size());
        assertEquals(9, dinar.dcSockets());
        // siteler rota km'sine gore sirali
        for (int i = 1; i < s.size(); i++) assertTrue(s.get(i).routeKm >= s.get(i - 1).routeKm);
    }

    // ---------- gercek koridor ----------
    @Test public void realCorridorAllVehiclesAllSeasons() {
        Route r = DataLoader.defaultRoute();
        List<Site> s = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        for (Vehicle v : DataLoader.defaultVehicles()) {
            for (EnergyModel.Season season : EnergyModel.Season.values()) {
                PlanParams p = new PlanParams();
                p.season = season;
                PlanResult res = new Planner(r, s, v).planWithFallback(p);
                if (res.feasible) {
                    assertReservesHeld(res, res.paramsUsed);
                } else {
                    // Plan yoksa uydurma yok: neden acikca raporlanmali
                    assertTrue(v.name + " " + season, res.warnings.get(res.warnings.size() - 1).contains("pencere")
                            || res.warnings.get(res.warnings.size() - 1).contains("Başlangıç"));
                }
            }
        }
    }

    @Test public void longRangeCarsAlwaysFeasibleOnCorridor() {
        Route r = DataLoader.defaultRoute();
        List<Site> s = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        for (Vehicle v : DataLoader.defaultVehicles()) {
            if (v.usableKwh < 70) continue;
            for (EnergyModel.Season season : EnergyModel.Season.values()) {
                PlanParams p = new PlanParams();
                p.season = season;
                PlanResult res = new Planner(r, s, v).planWithFallback(p);
                assertTrue(v.name + " " + season + ": " + res.warnings, res.feasible);
                assertReservesHeld(res, res.paramsUsed);
            }
        }
    }

    @Test public void smallBatteryWinterNeedsHigherChargeLimit() {
        Route r = DataLoader.defaultRoute();
        List<Site> s = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        Vehicle v = find("togg-t10x-sr-rwd");
        PlanParams p = new PlanParams();
        p.season = EnergyModel.Season.WINTER;
        p.reserveAtStationPct = 12;
        assertFalse(new Planner(r, s, v).plan(p).feasible);
        // Varsayilan (%25 / %80) ile dogrudan plan yok; gevsetme %90'a cikarak bulur ve uyarir
        PlanParams d = new PlanParams();
        d.season = EnergyModel.Season.WINTER;
        PlanResult res = new Planner(r, s, v).planWithFallback(d);
        assertTrue(res.warnings.toString(), res.feasible);
        assertTrue(res.warnings.toString(), res.paramsUsed.maxChargePct >= 90 || res.paramsUsed.reserveAtStationPct < 25);
        assertReservesHeld(res, res.paramsUsed);
    }

    static Vehicle find(String id) {
        for (Vehicle v : DataLoader.defaultVehicles()) if (v.id.equals(id)) return v;
        throw new AssertionError(id);
    }

    /** Elle calistirma: plan ciktilarini yazdirir. */
    public static void main(String[] args) {
        Route r = DataLoader.defaultRoute();
        List<Site> s = Site.build(r, DataLoader.defaultStations(), new Site.Filter());
        System.out.println("Rota " + String.format("%.1f", r.totalKm()) + " km, " + s.size() + " site:");
        for (Site x : s) System.out.printf("  km %5.1f  yanal %4.1f  %-45s %3.0f kW %2d soket %s%n",
                x.routeKm, x.lateralKm, x.name, x.maxKw(), x.dcSockets(), x.operators());
        List<String> ids = new ArrayList<>(Arrays.asList(args.length > 0 ? args : new String[]{"hyundai-ioniq5-84-rwd"}));
        for (String id : ids) {
            Vehicle v = find(id);
            for (EnergyModel.Season season : EnergyModel.Season.values()) {
                for (double sens : new double[]{0, 15}) {
                    PlanParams p = new PlanParams();
                    p.season = season;
                    p.consumptionBufferPct = 10 + sens;
                    System.out.println("\n== " + v.name + " | " + season.label + " | guven payi %" + (int) p.consumptionBufferPct);
                    System.out.print(new Planner(r, s, v).planWithFallback(p).describe());
                }
            }
        }
    }
}
