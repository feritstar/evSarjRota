# EV Rota

Elektrikli araçlar için şarj duraklı yolculuk planlayıcı (Android). Hobi/portföy projesi, sürüm 0.3.

**Şu anki kapsam:** Sabit tek rota (Ankara → Polatlı → Sivrihisar → Afyon → Dinar → Burdur → Antalya → Alanya Avsallar), 13 markadan 33 araç versiyonu, 44 DC istasyon kaydı.

## 0.3'te yenilenenler

- **Yolda güncelle:** Konum GPS'ten ya da plandaki duraktan alınır, gerçek şarj girilir ve kalan yol yeniden planlanır. Arkada kalan istasyonlar dışlanır.
- **Sapma ve kalibrasyon:** Girilen şarj plandaki tahminle karşılaştırılır. Tüketim plandan yüksekse kalan yolun güven payı aynı oranda artırılır (en fazla %60). Tüketim düşükse güven payı kullanıcı ayarının altına inmez.
- **"Çalışmıyor" düğmesi:** Arızalı ya da dolu bir istasyon işaretlenince plandan çıkarılır ve o durak konumundan yeniden planlanır.

## 0.2'de yenilenenler

- **Hamburger menü:** Rota planla, Son plan, Profil ve araç, Planlama ayarları, Veri ve kaynaklar.
- **Profil ve araç:** Araç marka → model → versiyon sırasıyla seçilir. Profil ve ayarlar telefonda saklanır.
- **Gerçek yol:** Uygulama ilk planda yol geometrisini, mesafeyi ve süreyi OSRM'den, rakımı Open-Meteo'dan alır ve önbelleğe kaydeder. Ağ yoksa uygulamaya gömülü yaklaşık rota kullanılır.
- **kW bilgisi olmayan istasyonlar:** En düşük DC gücü (50 kW) varsayılır. Daha yüksek bir varsayım şarj süresini olduğundan kısa gösterir.

## Ne yapar

- Araç, yola çıkış şarjı ve mevsim (otomatik) seçilir. Plan, mevsime göre tüketimle hesaplanır.
- Şu kurallara uyan, toplam süresi en kısa şarj durağı dizisini bulur:
  - Her istasyona varışta en az **%12**, varış noktasında en az **%15** şarj kalır.
  - Tüketime **%10 güven payı** eklenir.
  - **Yedek istasyon şartı:** Seçilen durak çalışmazsa bir sonraki istasyona yetecek şarj bulunur. Yalnızca otellerden oluşan istasyonlar yedek sayılmaz.
  - **Mola sınırı:** Varsayılan olarak en fazla 120 dakika kesintisiz sürüş. Her durak en az 15 dakika sayılır ve bu süre şarjla doldurulur.
- Plan bulunamazsa uydurmaz; nedenini ve hangi aralığın sorun olduğunu söyler.
- Birden fazla DC soketi, farklı operatörleri olan ve dinlenme tesisinde bulunan lokasyonlar tercih edilir. Tek soketli ve otel istasyonları cezalandırılır.
- Her durakta o noktadaki tüm istasyonlar operatör, kW ve soket bilgisiyle listelenir.
- Plan Google Maps'e ara noktalarla aktarılır, navigasyon orada yapılır.

## Yapı

| Klasör | İçerik |
|---|---|
| `engine/` | Saf Java hesap motoru (Android'e bağımlı değil) ve birim testleri |
| `engine/src/main/resources/tr/evrota/data/` | `vehicles.json`, `stations_corridor.json`, `route_ankara_avsallar.json` |
| `app/` | Android uygulaması (Kotlin, Jetpack Compose, osmdroid/OpenStreetMap harita) |
| `.github/workflows/android.yml` | Her `main` push'unda test, APK derleme ve indirilebilir sürüm yayınlama |

## Telefona kurulum

1. GitHub'da repo > **Releases** sayfasından en yeni `build-N` sürümündeki `ev-rota-N.apk` dosyasını telefona indir.
2. Dosyayı aç. Android "bilinmeyen kaynak" uyarısı verirse, tarayıcıya veya dosya yöneticisine yükleme izni ver.
3. Yeni derlemeler aynı imzayı kullanır, bu yüzden üzerine kurulabilir; eski sürümü kaldırmaya gerek yok.

## Hesap modeli (özet)

- **Tüketim:** EV Database'in 110 km/h otoyol değerleri kullanılır. −10 °C ile 23 °C arasında doğrusal geçiş yapılır. 23 °C üstünde klima payı eklenir: 30 °C'de +%8 (tahmin).
- **Mevsim sıcaklıkları:** Kış 2 °C, ara mevsim 14 °C, yaz 30 °C (koridor için tahmin).
- **Rakım:** Yokuşta m·g·h / 0,90, inişte %60 geri kazanım. Ara noktaların rakımları tahmindir.
- **Şarj eğrisi:** Genel bir eğri, aracın 10→80% ortalama gücüne ve azami DC gücüne göre ölçeklenir. İstasyon gücünün %92'si üst sınırdır.
- **Optimizasyon:** (durak, varış SoC %) durum uzayında ileri yönlü dinamik programlama.

## Bilinen sınırlar

- Anlık istasyon durumu (doluluk, arıza) **yok**.
- Gerçek yol alınamadığında gömülü rota kullanılır. Bu rotanın bölüm km'leri kaynaklı veya tahmini, ara noktaları yaklaşıktır.
- OSRM'nin genel sunucusu bir demo hizmetidir: garanti yoktur ve yoğun kullanım yasaktır. Rota bu yüzden her planda değil, rota başına bir kez alınır.
- İstasyon verisi topluluk kaynaklı (OpenChargeMap/OSM) ve Ekim–Aralık 2026 tarihli. Eksik istasyonlar var. Örneğin Afyon Tesla Supercharger'ın koordinatı bulunamadığı için eklenmedi.
- Kütle ve bazı şarj değerleri tahmindir. Araç verisinde `estimated` alanında listelenir.

## Veri lisansları

- İstasyon konumları: © OpenChargeMap katkıcıları, © OpenStreetMap katkıcıları (ODbL), araclo.com üzerinden.
- Araç değerleri: ev-database.org (kaynak gösterilerek, kişisel/hobi kullanımı).
- `app/debug.keystore` yalnızca test imzasıdır (standart `android` şifresi). Gizli bilgi içermez. Mağaza yayını için kullanılmamalıdır.
