package tr.evrota.engine;

/** Planlama parametreleri. Varsayilanlar "mahsur kalmama" onceligine gore temkinlidir. */
public final class PlanParams {
    /** Yola cikis sarji (%). */
    public double startSocPct = 90;
    /** Sarj istasyonuna varista en az kalacak sarj (%). Varsayilan %10 (iklimlendirme tuketime ayrica eklenir). */
    public double reserveAtStationPct = 10;
    /** Varis noktasinda en az kalacak sarj (%). */
    public double reserveAtDestinationPct = 15;
    /** Yolculukta sarj edilecek ust sinir (%). 80 ustu DC sarj belirgin yavaslar. */
    public double maxChargePct = 80;
    /**
     * false (varsayilan, 0.21): her durakta bir sonraki duraga yetecek kadar sarj edilir (en cok ust sinir, %80);
     * istasyona %10 civarinda varilir, durak sayisi en az durak kuraliyla belirlenir.
     * true: ara duraklarda ust sinira kadar sarj (son durakta yalnizca gereken kadar).
     */
    public boolean chargeToMax = false;
    /** Tuketime eklenen guven payi (%). */
    public double consumptionBufferPct = 10;
    /** Mevsim (sicaklik varsayilani buradan gelir). */
    public EnergyModel.Season season = EnergyModel.Season.SUMMER;
    /** Bos degilse mevsim varsayilani yerine kullanilir (C). */
    public Double tempOverrideC = null;
    /** Klima, kabin/koltuk/direksiyon isitma ayarlari. */
    public EnergyModel.Climate climate = new EnergyModel.Climate();
    /**
     * Yola cikista isinma/sogutma evresi (ilk 30-40 dk yuksek kademe) hesaba katilsin. Yolda yeniden planlamada
     * (arac zaten isinmis) kapatilir. Sarj duraklarindan sonraki kismi yeniden isinma her zaman sayilir.
     */
    public boolean warmupAtStart = true;
    /** Ortalama yolculuk hizi (km/h), sure hesabi icin. */
    public double avgSpeedKmh = 90;
    /** Rotadan sapma surusu ortalama hizi (km/h). */
    public double detourSpeedKmh = 40;
    /** Her sarj duragina eklenen sabit sure (park, kablo, odeme), dakika. */
    public double stopOverheadMin = 6;
    /** Bir duragin en kisa suresi (dk): mola zaten verilecekse bu sure sarjla doldurulur. */
    public double minStopMin = 15;
    /** Iki durak arasi azami surus suresi (dk). 0 = kapali (0.15'ten beri varsayilan: surucu molasini kendisi verir). */
    public double maxDriveMin = 0;
    /** Secilen istasyon calismazsa bir sonrakine yetecek sarj sarti. */
    public boolean requireBackup = true;
    /** Yedek istasyona varista en az kalacak sarj (%). */
    public double backupFloorPct = 3;
    /**
     * Ucret agirligi: 1 TL kac dakikaya bedel (0 = yalnizca sure). Dengeli ~0,05 (100 TL = 5 dk), ucuz ~0,25.
     * Guvenlik kisitlari (rezervler, yedek) bundan etkilenmez.
     */
    public double costWeightMinPerTl = 0;
    /** Fiyati bilinmeyen istasyon icin varsayilan TL/kWh. */
    public double defaultPriceTlKwh = 13.0;
    /** Surus profili: tuketim duzeltmesi (%, ornek +10 = %10 fazla tuketim). */
    public double consumptionAdjustPct = 0;
    /**
     * Durak tercihi: her durak icin amac fonksiyonuna eklenen ek dakika. Varsayilan 60: once en az durak,
     * esit durakta en kisa sure (kisa "ust uste doldurma" duraklari secilmez). 0 = yalnizca toplam sure.
     */
    public double extraStopPenaltyMin = 60;
    /** Tercih edilen isletmeciler (Prices.norm bicimi). Bos degilse tercih disi sitelere ceza. */
    public java.util.Set<String> preferredOperators = new java.util.HashSet<>();
    public double nonPreferredPenaltyMin = 10;
    /** Kullanicinin sectigi zorunlu sarj istasyonlari (Station.id). Plan bu sitelerde mutlaka durur. */
    public java.util.Set<String> forcedStationIds = new java.util.HashSet<>();
    /** Otoyol seyir hizi (km/h). Tuketim 110 km/h olcumune gore olceklenir; yavaslamak menzili uzatir. */
    public double cruiseKmh = 110;
    /** Kalkis zamani (epoch ms, UTC). 0 = bilinmiyor: gece/gunduz tercihi ve yogunluk tahmini uygulanmaz. */
    public long departureEpochMs = 0;
    /** Takvim/saat yogunluk tahmini (bayram, tatil, hafta sonu): beklenen bekleme planlamaya ve sureye eklenir. */
    public boolean busyAware = true;
    /** Kullanici bildirimlerinden ek bekleme (Station.id -> dk), ornegin yakin zamanda "sira var" bildirimi. */
    public java.util.Map<String, Double> reportWaitMin = new java.util.HashMap<>();

    public double tempC() {
        return tempOverrideC != null ? tempOverrideC : season.defaultTempC;
    }

    public PlanParams copy() {
        PlanParams p = new PlanParams();
        p.startSocPct = startSocPct;
        p.reserveAtStationPct = reserveAtStationPct;
        p.reserveAtDestinationPct = reserveAtDestinationPct;
        p.maxChargePct = maxChargePct;
        p.chargeToMax = chargeToMax;
        p.consumptionBufferPct = consumptionBufferPct;
        p.season = season;
        p.tempOverrideC = tempOverrideC;
        p.climate = climate.copy();
        p.warmupAtStart = warmupAtStart;
        p.avgSpeedKmh = avgSpeedKmh;
        p.detourSpeedKmh = detourSpeedKmh;
        p.stopOverheadMin = stopOverheadMin;
        p.minStopMin = minStopMin;
        p.maxDriveMin = maxDriveMin;
        p.requireBackup = requireBackup;
        p.cruiseKmh = cruiseKmh;
        p.consumptionAdjustPct = consumptionAdjustPct;
        p.extraStopPenaltyMin = extraStopPenaltyMin;
        p.preferredOperators = new java.util.HashSet<>(preferredOperators);
        p.nonPreferredPenaltyMin = nonPreferredPenaltyMin;
        p.forcedStationIds = new java.util.HashSet<>(forcedStationIds);
        p.costWeightMinPerTl = costWeightMinPerTl;
        p.defaultPriceTlKwh = defaultPriceTlKwh;
        p.backupFloorPct = backupFloorPct;
        p.departureEpochMs = departureEpochMs;
        p.busyAware = busyAware;
        p.reportWaitMin = new java.util.HashMap<>(reportWaitMin);
        return p;
    }

    /** Bu parametrelerle tuketim (Wh/km): sicaklik, hiz, surus profili ve iklimlendirme dahil, guven payi haric. */
    public double whPerKm(Vehicle v) {
        return EnergyModel.baseWhPerKm(v, tempC()) * EnergyModel.speedFactor(cruiseKmh) * (1 + consumptionAdjustPct / 100.0)
                + hvacWhPerKm();
    }

    /** Yola cikis isinma evresinin fazladan enerjisi (kWh) ve kapsadigi mesafe (km). */
    public double warmupExtraKwh() { return warmupAtStart ? climate.warmupExtraKwh(tempC()) : 0; }
    public double warmupKm() { return EnergyModel.Climate.CABIN_WARMUP_MIN / 60.0 * avgSpeedKmh; }
    /** Sarj duragindan sonra yeniden isinma (kWh) ve mesafesi (km). */
    public double restartExtraKwh() { return climate.restartExtraKwh(tempC()); }
    public double restartKm() { return EnergyModel.Climate.RESTART_MIN / 60.0 * avgSpeedKmh; }

    /** Iklimlendirme payi (Wh/km), ortalama yolculuk hizinda. */
    public double hvacWhPerKm() {
        return EnergyModel.hvacWhPerKm(climate, tempC(), avgSpeedKmh);
    }
}
