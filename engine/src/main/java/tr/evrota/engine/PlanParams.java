package tr.evrota.engine;

/** Planlama parametreleri. Varsayilanlar "mahsur kalmama" onceligine gore temkinlidir. */
public final class PlanParams {
    /** Yola cikis sarji (%). */
    public double startSocPct = 90;
    /** Sarj istasyonuna varista en az kalacak sarj (%). Varsayilan: %25 ile gir. */
    public double reserveAtStationPct = 25;
    /** Varis noktasinda en az kalacak sarj (%). */
    public double reserveAtDestinationPct = 15;
    /** Yolculukta sarj edilecek ust sinir (%). 80 ustu DC sarj belirgin yavaslar. */
    public double maxChargePct = 80;
    /**
     * true: her durakta ust sinira (%80) kadar sarj edilir ("%25 ile gir, %80 ile cik").
     * Son durakta yalnizca varisa yetecek kadar sarj edilir (gereksiz bekleme yok).
     * false: her durakta sure acisindan en iyi miktar secilir.
     */
    public boolean chargeToMax = true;
    /** Tuketime eklenen guven payi (%). */
    public double consumptionBufferPct = 10;
    /** Mevsim (sicaklik varsayilani buradan gelir). */
    public EnergyModel.Season season = EnergyModel.Season.SUMMER;
    /** Bos degilse mevsim varsayilani yerine kullanilir (C). */
    public Double tempOverrideC = null;
    /** 30 C'de klima nedeniyle tuketim artisi (oran). Tahmin. */
    public double acPenaltyAt30 = 0.08;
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
    /** Kalkis zamani (epoch ms, UTC). 0 = bilinmiyor: gece/gunduz tercihi uygulanmaz. */
    public long departureEpochMs = 0;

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
        p.acPenaltyAt30 = acPenaltyAt30;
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
        return p;
    }

    /** Bu parametrelerle tuketim (Wh/km): sicaklik, hiz ve surus profili duzeltmesi dahil, guven payi haric. */
    public double whPerKm(Vehicle v) {
        return EnergyModel.whPerKm(v, tempC(), acPenaltyAt30) * EnergyModel.speedFactor(cruiseKmh) * (1 + consumptionAdjustPct / 100.0);
    }
}
