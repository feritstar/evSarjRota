# Rota2Go

Elektrikli araçlar için şarj duraklı yolculuk planlayıcı (Android). Hobi/portföy projesi, sürüm 0.23.

**Şu anki kapsam:** Türkiye içinde istenen başlangıç, varış ve en fazla 3 ara nokta, yalnızca Türkiye'de resmi satılan 148 araç versiyonu (yıla göre, makyajlı / makyaj öncesi ayrımıyla), EPDK'dan günlük güncellenen ~8.100 DC istasyon.

## 0.69'da yenilenenler

- **Düzeltme:** 0.68'de yolculuk haritası ekran dönünce çöküyordu (harita düzenler arasında taşınırken harita kütüphanesi kendini kapatıyordu). Giderildi; dikey ↔ yatay dönüş artık otomatik testle de denetleniyor.
- **Çökme kaydı:** "Telefona kaydet" eklendi (İndirilenler klasörüne .txt). Kayıt artık paylaşımdan sonra silinmiyor; son 5 kayıt Ayarlar › Çökme kayıtları'nda durur. Paylaşım dosyayla birlikte metni de gönderir (dosya almayan uygulamalar için).

## 0.68'de yenilenenler

- Yolculuk ve serbest sürüş haritası ekran dönünce yeniden yüklenmez: aynı harita dikey ve yatay düzen arasında taşınır; yakınlaştırma, yön, karolar ve açık istasyon kartı korunur. Yatayda listeyi sabitleme/gizleme de haritayı yeniden kurmaz.

## 0.67'de yenilenenler

- Serbest sürüşte tarifin yoluna geçince haritadaki ana çizgi de o yol olur; eski koyu mavi çizgi kalmaz. Varış süresi ve "varışta şarj" yeni yolun uzunluğuyla hesaplanır (önceden eski rotanın uzunluğu kullanılıyordu). Android Auto zaten yeni yolu çiziyordu.
- Tarifin yolu için rakım servisinden yükseklik alınır; yokuşlar şarj tahminine girer. Alınamazsa ekranda "rakım alınamadı" uyarısı çıkar.

## 0.66'da yenilenenler

- **Yol tarifinin farklı yolundaki istasyonlar:** Serbest sürüşte yol tarifi (açık mavi çizgi) planlanan rotadan başka bir yol seçerse, o yolun 5 km koridorundaki istasyonlar da haritada görünür. Renk kuralı aynı: yeşil gittiğin yönde ve menzilde, mor karşı yönde, mavi yoldan uzak, gri menzil yetmez. Sade haritada yalnız yeşiller kalır. Kartta "tarifin yolunda" yazar. Android Auto haritasında da aynı.
- **Tarifin yoluna geçince:** O yola girdiğinde şarj tahmini, son güvenli istasyon uyarıları ve istasyon listesi bu yola taşınır; şarj korunur.

## 0.65'te yenilenenler

- **Planlı yolculukta pil kendiliğinden düzelir:** Araçtan okunan şarjla durak tahminleri kaydırılır. Sıradaki durağa (yoksa varışa) güvenli payın altında varılacaksa kalan yol kendiliğinden yeniden planlanır ve sesle söylenir (en fazla 10 dakikada bir). Fazla şarj durak silmez; plan yalnız güvenlik için değişir.
- **Daha az soru:** Araç pil verisi veriyorsa duraktan çıkışta ve varışta "şarjın kaç?" sorulmaz; değer araçtan kaydedilir, tüketim ölçümü de buna göre yapılır.
- **Veri gerçekten geliyor mu:** Ayarlar › Araç verisi'nde pil, hız ve kilometre için ayrı durum: geliyor (kaç saniye önce), izin yok, araç vermiyor, yanıt bekleniyor. İlk başarılı okumada araç ekranında "Pil araçtan okunuyor: %X" görünür.
- **Bağlantı anında uyarı:** Android Auto bağlanınca izin eksikse araç ekranındaki soruya ek olarak telefona bildirim gelir. İzin olduğu halde 60 saniyede pil verisi gelmezse hem araç ekranında hem telefonda nedeniyle birlikte uyarılır.

## 0.64'te yenilenenler

- **Araç verisi (Android Auto, izinle):** Android Auto bağlıyken aracın paylaştığı pil yüzdesi ve kalan menzil okunur. Pil yüzdesi yola çıkış şarjına yazılır ("Araçtan alındı" etiketiyle) ve serbest sürüşte tahmin buna göre sessizce düzelir. Yolda yeniden plan ekranı da tahmin yerine gerçek pille açılır.
- **Hız ve kilometre (isteğe bağlı):** Tünelde GPS kesilince yol tarifindeki konum aracın hızıyla en fazla 3 km ilerletilir. Kilometre ve pil birlikte gelirse gerçek tüketim (kWh/100 km) ölçülür.
- İzin tanıtımın 6. sayfasında, Ayarlar › Araç verisi'nde ve ilk Android Auto bağlantısında araç ekranında sorulur. Android'in izin penceresi araç dururken telefonda açılır. Her araç bu veriyi paylaşmaz; paylaşmazsa elle giriş aynen kalır. Veri telefonda kalır.

## 0.63'te yenilenenler

- **İlk açılış tanıtımı:** Yeni kullanıcı profil ekranından önce beş sayfalık bir tanıtım görür: ne yaptığı, planı neye göre kurduğu, harita renklerinin anlamı, yolda (Android Auto, sesli yönlendirme, durak kaçırma) ve konum izninin nedeni. Her sayfada "Geç" var. Mevcut kullanıcılar görmez.
- "Planlar tahmindir" uyarısı tanıtımın içinde okunduğu için ayrıca açılır pencere olarak çıkmaz.

## 0.62'de yenilenenler

- **Kampanyalar yenilendi:** 13 kampanya; her biri işletmecinin, bankanın ya da sigortanın kendi sayfasından doğrulandı, kaynak bağlantısı kartta. Yeni: Trugo'da Togg sahiplerine %20, VakıfBank kartlarıyla Trugo/ZES/CTG/En Yakıt/MyCharge/Voltrun'da %20 (ayda en çok 300 TL, Aralık), ZES'te Vodafone Red ve TAV Passport %15, Pirelli ELECT lastiğe 1.250 TL ZES şarjı, Otopriz'de ayın son günü DC'de %30, WAT Mobilite salı %10 ve Ford sahiplerine %4, Voltrun'da Sigortam.net poliçelilere 6 ay %10.
- Belli günlere bağlı kampanyalar (salı, ayın son günü) o gün "bugün geçerli" diye yeşil görünür.
- **Çökme kaydı:** Uygulama beklenmedik kapanırsa hata telefona yazılır; sonraki açılışta sorulur, istersen paylaşım menüsünden sen gönderirsin. Konum, ad ya da araç bilgisi içermez; dışarıya kendiliğinden hiçbir şey gitmez.
- **Plan kaybolmaz:** Android uygulamayı arka planda kapatsa da son 12 saatteki plan açılışta sessizce yeniden kurulur, "Planın hazır" şeridi geri gelir.

## 0.61'de yenilenenler

- **Şarj kampanyaları sayfası (menü › Şarj kampanyaları):**
  - Şarj işletmecilerinin indirimleri; son günü yakın olan önce gelir, süresi geçenler gösterilmez. Her kampanyada kimlerin yararlanabileceği ve kaynak bağlantısı var.
  - Ana sayfada geçerli kampanya sayısı görünür.
  - Veri `data/campaigns/campaigns.json` dosyasından gelir; yeni kampanya için uygulama güncellemesi gerekmez.
  - Android Auto'da gösterilmez (sürüş dikkati).
- **Plan sonucu kaybolmuyor:**
  - Geri tuşu artık geldiğin sayfaya döner (örneğin Son plan › Ayarlar › geri = Son plan).
  - Rota planla sayfasında, mevcut plan için "Planın hazır · Göster →" şeridi var.
- **İstasyon verisi iki kez indirilmiyor:** Açılışta telefondaki veri yükleniyor. 20 saatten eskiyse arka planda bir kez yenileniyor. Rota planı artık her açılışta ikinci kez indirmiyor.
- **Hoş geldin:** Yolculuklarım sayfasında "Hoş geldin [ad]" yazısı var. Ad girilmediyse "Adını ekle" kısayolu çıkar.
- **Pil sürükleme daha akıcı:** Doluluk parmağı kesintisiz izliyor; dokununca yaylanarak oturuyor.
- **Daha hızlı:** Açılış ekranı 1,2 sn yerine en az 0,6 sn. Rota boyunca istasyon listesi planla birlikte arka planda hazırlanıyor.

## 0.60'ta yenilenenler

- **Pusula:** Harita döndürüldüğünde sağ altta görünür; kırmızı ucu kuzeyi gösterir.
  - Elle döndürülen yön artık pusulaya dokunana kadar korunur. Takip 20 sn sonra yine araca döner.
  - Pusulaya dokununca harita otomatik yöne döner.
  - Navigasyonda pusula hep görünür ve "gidiş yönü yukarı / kuzey yukarı" arasında geçiş yapar.
  - Plan haritasında pusula haritayı kuzeye çevirir.
- **Şarj ayarı pilin kendisinde:** Kaydırma çubuğu kalktı. Pili parmakla sağa sola sürükleyince ya da bir yerine dokununca yüzde değişir; 5'in katlarında hafif titreşim olur. Doluluğun ucundaki ince çizgi tutamak işaretidir. Plan, serbest sürüş şarj sorusu, yolda yeniden planlama ve "buraya git" ekranlarında aynı. TalkBack ile de ayarlanabilir.

## 0.59'da yenilenenler

- **Android Auto telefonla eşitlendi:**
  - Araç haritasında da rota boyunca istasyonlar, yöne göre renkler ve kümeler telefondaki kurallarla çiziliyor.
  - Liste satırlarında gidiş yönü ("yönünde / karşı yön") ve işletmeciler var; karşı yakadaki istasyon mor gösteriliyor.
  - Araç ekranına "Tüm istasyonlar / Yalnız yeşiller" düğmesi eklendi.
  - Navigasyon ve "yalnız harita" ekranları da aynı işaretleri gösteriyor.
- **Sade harita (varsayılan):**
  - Serbest sürüşte yalnızca yeşil (gittiğin yöndeki, ulaşılabilir) istasyonlar ve turuncu son güvenli istasyon görünüyor.
  - Planlı yolculukta ve plan haritasında yalnızca duraklar görünüyor.
  - "Diğer istasyonları göster" kutusu hepsini açar. Ayar kalıcı; telefon ve araç ekranı aynı ayarı kullanıyor.
  - Yolun tam üstündeki istasyonlar da yeşil sayılıyor.
- **Dikey ekranda liste gizlenebiliyor:** Haritanın altındaki "Listeyi gizle ▾" şeridiyle; harita tüm ekranı alır. "Listeyi göster ▴" ile geri gelir.
- **Harita iki parmakla döndürülebiliyor** (Google Haritalar gibi). Yolculuk haritası 20 sn sonra (ya da "Konumum" ile) yeniden aracın yönüne döner.

## 0.58'de yenilenenler

- **Planlayıcı yolun karşı yakasından kaçınıyor:** Rotaya 600 m'den yakın ve yolun solunda kalan istasyon (otoyolda çoğu zaman geçilemez) yalnızca başka seçenek yoksa durak olur; 60 dk eşdeğeri ceza alır. Karşılıklı tesislerde bizim yakamızdaki seçilir.
- **Serbest sürüşte de aynısı:** Karşı yakadaki istasyonlar "son güvenli istasyon" sayılmaz ve sesli olarak önerilmez.
- **Yöne göre renkler:**
  - yeşil: gittiğin yönde
  - mor: karşı yakada
  - mavi: yoldan uzak ya da tarafı belirsiz
  - turuncu: son güvenli
  - gri: şarj yetmez
  - Planlı rotada duraklar dolu daire, diğer istasyonlar aynı renklerde halka. Serbest sürüş listesinde ve plan haritasında renk göstergesi var.
- **Yol tarifi simgesi:** İstasyon kartında ve kümedeki her satırda var. Yolculukta uygulama içi tarif açıksa istasyona sapma yapılır; tarif kapalıysa telefonun harita uygulaması açılır. Plan ekranından ise uygulamanın "buraya git" akışı başlar.

## 0.57'de yenilenenler

- **İstasyon bilgi kartı:** Haritadaki bir noktaya dokununca osmdroid balonu yerine haritanın altında bir kart açılıyor. Kartta işletmeciler, DC/AC soketler, konum türü, gidiş yönü ve serbest sürüşte "Git" düğmesi var. Kümeye dokununca içindeki noktalar listeleniyor; birine dokununca ayrıntısı açılıyor. Kart, harita yeniden çizilse de açık kalıyor ve mesafesi güncelleniyor; balonun boş gelme sorunu böylece kökten kalktı.
- **Gidiş yönü:** Rotaya 600 m'den yakın istasyonlarda yolun hangi tarafında olduğu hesaplanıyor.
  - Sağda olanlar "Gittiğin yönde", solda olanlar "Karşı yönde · otoyolda geçilemeyebilir" olarak gösteriliyor.
  - Serbest sürüşte karşı yöndeki noktalar haritada boş daireyle çiziliyor.
  - Gerçek rotalarda, adında yön yazan 92 istasyonun 86'sında hesap tuttu (%93).
- **Karşılıklı tesisler ayrıldı:** Yolun iki yakasındaki dinlenme tesisleri artık tek noktada birleşmiyor.

## 0.56'da yenilenenler

- **Harita balonları:** Bir istasyona dokununca açılan balon artık boş gelmiyor ve ilk dokunuşta açılıyor. Eskiden harita her konum güncellemesinde ve dokununca kayarken noktaları silip yeniden çiziyordu; açık balon silinen noktaya bağlı kalıyordu. Artık noktalar korunuyor, yalnızca yazıları güncelleniyor.
- **Sayılar:** Her noktada istasyon sayısı yazıyor (tek istasyonlu yerlerde 1).
- **Planlı rota renkleri:** Durakların dolu yeşil noktaları ile diğer istasyonlar artık karışmıyor; diğer istasyonlar açık zeminli, renkli halkalı boş daire. Bir kümede durak varsa küme yeşil görünür.

## 0.55'te yenilenenler

- **Rota boyunca bütün istasyonlar.** Rotaya 5 km'den yakın tüm halka açık DC istasyonlar başlangıçtan varışa kadar haritada görünür; görmek için yolda ilerlemek gerekmez. Bu listede planlamanın güç eşiği, işletmeci tercihi ve seyreltmesi uygulanmaz. Harita kaydırıldıkça yeni bölgenin istasyonları çizilir.
- **Plan sonucunda yeni "İstasyonlar" sekmesi:** rota km'sine göre sıralı. Her satırda rotadan sapma, dinlenme tesisi ya da akaryakıt bilgisi, işletmeciler ve soket güçleri var. Planın durakları yeşil işaretli. Satıra dokununca harita o noktaya yakınlaşır.
- **Serbest sürüş listesinde "Önerilen / Tümü" seçimi:** "Tümü", rota boyunca bütün istasyonları gösterir.
  - Haritadaki renkler: yeşil ulaşılabilir, turuncu son güvenli istasyon, gri şarj yetmez.
- **Planlı sürüş:** duraklara ek olarak koridordaki diğer istasyonlar gri-mavi gösterilir.
- **İstasyon ayrıntısı:** haritadaki noktaya dokununca işletmeciler, DC soket güçleri (örn. "2×180 + 1×60 kW"), aynı yerdeki AC soketleri ve dinlenme tesisi/akaryakıt bilgisi görünür.
- **EPDK verisi:** artık aynı istasyondaki AC soketlerini ve farklı güçteki DC soketlerini de içeriyor.

## 0.54'te yenilenenler

- **Gece Sürüşü belirginleşti:** zemin neredeyse siyah, kartlar ince çizgilerle ayrılıyor, düğmeler degradesiz düz camgöbeği. Eski Koyu temadan artık açıkça ayırt ediliyor; OLED ekranlarda gece sürüşünde daha az ışık yayıyor.

## 0.53'te yenilenenler

- **Koyu tema kaldırıldı.** Koyu görünüm artık Gece Sürüşü.
  - Koyu'yu seçmiş olanlar otomatik olarak Gece Sürüşü'ne geçer.
  - "Sistem" seçeneği, telefon koyu temadayken Gece Sürüşü'nü kullanır.
- **Görünüm seçenekleri:** Sistem, Açık, Gece Sürüşü, Yol Defteri, Otoyol.

## 0.52'de yenilenenler

- **Klasik temalar geri geldi:** Sistem, Açık ve Koyu seçenekleri 0.50'deki görünümleriyle yeniden seçilebilir.
- **Üç yeni görünüm yanlarında:** Ayarlar › Görünüm'de klasik temaların altında, küçük önizlemeleriyle duruyor: Gece Sürüşü, Yol Defteri ve Otoyol.
- 0.51'de "Gece" seçildiyse uygulama Koyu'ya, "Yol Defteri" seçildiyse Açık'a döner. Yeni görünümü yeniden seçmek gerekir.

## 0.51'de yenilenenler

- **Üç görünüm:** Ayarlar › Görünüm'den seçilir.
  - **Gece:** koyu grafit zemin, camgöbeği vurgu; Space Grotesk ve Inter yazı tipleri.
  - **Yol Defteri:** açık kâğıt zemin, koyu yeşil vurgu; IBM Plex Sans, sayılar Plex Mono.
  - **Otoyol:** otoyol yeşili zemin, sarı ana düğme; Barlow Condensed ve Barlow.
- **Otomatik seçenek:** telefon açık temadaysa Yol Defteri, koyu temadaysa Gece kullanılır.
- **Önceki seçim korunur:** eski "Açık" seçimi Yol Defteri, "Koyu" seçimi Gece olarak devam eder.
- **Köşeler temaya göre:** Gece yuvarlak, Yol Defteri keskin, Otoyol tabela gibi az yuvarlak.
- **Durum çubuğu:** artık temayla aynı renkte; açık temada simgeler koyu.
- Yazı tipleri uygulamanın içinde geliyor (OFL lisanslı, Türkçe karakterler dahil); internet gerektirmez.

## 0.50'de yenilenenler

- Telefonun ses motoru uygulama dilinde konuşamıyorsa (ses paketi yok) ya da ses motoru yoksa açılışta açılır pencere: "Ses paketini indir" (motorun indirme ekranı), "Google ses motorunu seç / yükle", "Daha sonra". Paket indirilip uygulamaya dönülünce pencere kendiliğinden kapanır. "Sesli komutu dene" de sorun bulursa aynı pencereyi açar.

## 0.49'da yenilenenler

- Telefon yatayda plan sonucu iki sütun: solda süre, km, durak, çipler ve "Yola çık / Yoldayım"; sağda Duraklar/Harita. Duraklar ilk bakışta görünür (yatayda batarya grafiği listenin sonuna iner). Plan ve sonuç ekranları yatayda ekranın tamamını kullanır.

## 0.48'de yenilenenler

- **Sesli komut teşhisi:** Ayarlar → Sesli uyarılar → "Sesli komutu dene": örnek bir cümle okunur; ses motoru, dil paketi ve medya sesi kontrol edilip sorun varsa ne yapılacağı yazılır.
- Yolculuk başında ses motoru başlatılamazsa, dil paketi yoksa ya da medya sesi kapalıysa üst çubukta ve bildirimde uyarı.
- Yol tarifi kaydına ses olayları eklendi (ses motoru durumu, medya sesi, okunamayan anonslar, sesli komut açık/kapalı).

## 0.47'de yenilenenler

- **Google Haritalar'dan paylaş → Rota2Go:** Google Haritalar'da (ya da konum paylaşan başka bir uygulamada) bulunan yer paylaşılınca varış noktası olur, kalkış "Konumum" olur ve plan ekranı açılır. geo: bağlantıları da açılır. Arama firmayı bulamadığında pratik yol.
- **Yer arama penceresi:** Google Haritalar bağlantısı ya da koordinat yapıştırılabilir; "Haritadan seç" ile haritayı kaydırıp nokta seçilir (adı otomatik bulunur); aramada sonuçlar bulunduğun yere yakın olanlardan başlar.
- **Yol tarifi kaydı:** Her yolculukta konumlar, alınan tarif, rotadan çıkma anları ve anonslar telefona kaydedilir (son 5 yolculuk, yalnızca telefonda). Ayarlar → Sesli uyarılar → "Son yolculuğun kaydını paylaş". Yanlış yönlendirme incelemesi için.

## 0.46'da yenilenenler

- Telefon yatayda plan ekranı iki sütun: solda nereden-nereye, sağda araç/mevsim/ayar çipleri, yola çıkış şarjı ve "Rotayı planla". Form artık kesilmiyor.
- Plan ekranında iki ayrı "Dengeli" çipi ayırt edildi: "Öncelik: dengeli / en hızlı / en ucuz" (süre-maliyet tercihi) ve "Hazır ayar: Güvenli / Dengeli / Hızlı / Özel" (şarj payları).

## 0.45'te yenilenenler

- Tablet ve geniş ekran: harita dışındaki ekranlar (plan, sonuç, ana sayfa, ayarlar…) ortada en çok 720 dp genişlikte; satırlar ekran boyu uzamaz. Harita ekranları tam genişlik.
- Telefon yatayda (alçak ekran) tüm ekranlarda ince üst çubuk: içeriğe yer kalır.
- Geliştirme: her test dalında ana ekranların görüntüsü dar telefon (360 dp), normal telefon (412 dp), yatay telefon, dikey ve yatay tablet boyutlarında otomatik çıkarılır ("screens" dalı). Düzen sorunları telefona gelmeden görülür.

## 0.44'te yenilenenler

- Telefondaki haritalar ekran yoğunluğuna göre ölçeklenir: yoğun ekranlı küçük telefonlarda (ör. Galaxy S25) sokak adları ve simgeler küçülüp sıkışmaz; her telefonda yaklaşık aynı boyda görünür.
- Sistem yazı boyutu çok büyütülmüşse düzen bozulmasın diye büyüme sınırlanır: sürüş ekranlarında en çok 1,15, diğer ekranlarda 1,3 kat.

## 0.43'te yenilenenler

- Yolculuk ve serbest sürüş haritasında "konumum" düğmesi: haritada elle gezinince sağ altta belirir, dokununca araca döner ve takip yeniden başlar (dokunulmazsa 20 sn sonra kendiliğinden döner). Araç ekranında aynı iş ◎ düğmesiyle yapılır.

## 0.42'de yenilenenler

- Düzeltme: GPS yokken (bina içi, otopark, tünel) yol tarifi ağ konumuyla alınıyor ama şerit hiç görünmüyordu; listeden istasyona yönlendirmede "hesaplanıyor…" yazısı takılı kalıyordu. Artık tarif gelir gelmez şerit görünür; GPS 15 sn yokken ağ konumu harita ve tarife (sessiz, anons yapmadan) uygulanır, istasyona yönlendirme de hesaplanır.
- Planlı yolculuk haritası GPS yokken ağ konumuna gider (Kızılay'da beklemez).
- Serbest sürüşte şarj etmeden varılamıyorsa varış etiketi "%0" yerine "şarj gerekir" yazar.

## 0.41'de yenilenenler

- Düzeltme: ilk kurulumda profil oluşturma ekranı yeniden açılıyor (0.34–0.40 arasında doğrudan Yolculuklar ekranı geliyordu). Uygulamayı daha önce kullanmış olanlar (araç seçmiş ya da rota girmiş) profil ekranını yeniden görmez.

## 0.40'ta yenilenenler

- Kompakt yol tarifi şeridine dokununca 5 saniyeliğine tam kart açılır (cümle, "ardından", kalan yol, şeritler).
- Hıza göre yakınlaştırma (telefon ve araç ekranı): otoyolda harita uzaklaşır, şehirde yaklaşır. Elle yakınlaştırınca bir süre (telefonda 20 sn, araçta 60 sn) dokunulmaz.
- Haritanın sol altında "Varış 18:40 · %22": planlı yolculukta kalan sürüş + kalan durakların şarj süresi, serbest sürüşte sürüş süresi; varışta tahmini şarj (%10 altı turuncu).
- Hız sınırı levhası (telefon ve araç ekranı): OpenStreetMap verisi, yol tarifi alınınca ayrıca istenir. Yalnızca bilinen yerde görünür; tahmin gösterilmez. Sınır 5 km/h aşılırsa levhanın içi kırmızılaşır. Ölçülen kapsam: otoyollarda ~%100, bölünmüş yollarda yola göre %0–99, il ve köy yollarında düşük (Ankara→Baydiğin %73, Ankara→Antalya %35).

## 0.39'da yenilenenler

- Harita üstündeki yol tarifi şeridi tek satıra indi ve yalnızca içeriği kadar geniş (harita görünür kalır). Dönüşe 2 km'den fazla varken yalnızca ok ve mesafe; 2 km içinde manevra cümlesi; 800 m içinde şerit okları ve yakın ikinci manevra ("ardından") oku eklenir.
- Yatay ekrandaki liste düğmeleri (», «, raptiye) turkuaz çerçeveli, daha belirgin.

## 0.38'de yenilenenler

- Varış noktası önerisi yedek istasyon şartını da gözetir: şart açıkken (varsayılan) en yakın hızlı istasyon çalışmazsa bir sonrakine gidebilecek varış şarjı hesaplanır. Aynı yerdeki istasyonlar tek sayılır. Örnek: Yozgat Baydiğin'de en yakın hızlı istasyon ~17 km, yedeği ~37 km yolda; varış %20–25 önerilir.
- Yatay ekranda listeyi sabitleme simgesi kilit yerine raptiye.

## 0.37'de yenilenenler

- **Varsayılan şarj kuralı yeniden: her durakta %80'e kadar şarj.** İstasyonlara daha yüksek şarjla varılır; karşılığında duraklarda bekleme biraz uzar. Dengeli hazır ayarındaki kullanıcılar otomatik geçer, kendi ayarını yapmış olanlarınki korunur. "Gerektiği kadar şarj" Ayarlar'dan açılabilir (Hızlı hazır ayarı onu kullanır).
- **Varış noktasında hızlı şarj az uyarısı:** Rota planlanmadan (planlı ya da serbest) önce, varış noktasına en yakın 50 kW ve üstü istasyon hesaplanır. Oraya varıştan sonra gidebilmek için gereken şarj, ayarlanan varış şarjından yüksekse uygulama sorar: "Varış şarjını %X yapalım mı?" [Uygula] / [Böyle kalsın]. Öneri yalnızca o yolculuk için geçerlidir ve en çok %60'tır (daha fazlası son durakta yavaş %80 üstü şarj demek). Her hedef için bir kez sorulur. Veride yalnızca DC istasyonlar olduğundan evde/konaklamada AC şarjı olanlar "Böyle kalsın" diyebilir.

## 0.36'da yenilenenler

- Yatay ekranda (planlı yolculuk ve serbest sürüş) sağdaki istasyon listesi küçük "»" ile sağa gizlenir, harita tam ekran olur. Sağ kenardaki "«" listeyi haritanın üstünde açar; kilit simgesiyle yeniden sabitlenir. Varsayılan: sabit. Tercih hatırlanır.
- Android Auto: istasyon listesinde "Listeyi gizle »" haritayı tek başına açar, "« Liste" ile dönülür. Yol tarifi açıksa aynı düğme yol tarifi ekranını açar, oradan "« İstasyonlar" ile dönülür. Android Auto'nun "şablonda tek yazılı düğme" kuralına uyuldu (diğer düğmeler simge).
- Rota hesaplanırken, uygulama açılırken ve yol tarifi hazırlanırken dönen çember yerine atan şimşek animasyonu.

## 0.35'te yenilenenler

- Navigasyon haritası (telefon ve araç ekranı): yol tarifi sürerken araç ekranın alt kısmında durur, önündeki yol görünür; harita gidiş yönüne döner (Ayarlar > Görünüm'den "kuzey yukarı" seçilebilir). Yolculuk başından yakın ölçekte açılır.
- Dikey ekranda durak/istasyon listesi yalnızca içeriği kadar yer kaplar (en fazla ekranın %45'i); kalan alan haritanın.
- Yol tarifi GPS beklemeden başlar: son bilinen ya da ağ konumuyla hemen istenir (bina içinde, otoparkta "hazırlanıyor" daha kısa sürer).
- Yatay ekranda yolculuk ve serbest sürüş üst çubuğu daha ince, yazılar daha küçük.

## 0.34'te yenilenenler

- Örnek rota (Ankara → Avsallar) kaldırıldı: yeni kurulumda ve örnek rotası hiç değiştirilmemiş kullanıcılarda plan ekranında "Nereden? / Nereye?" yazar.
- Yolculuk haritasında sıradaki durak, mesafe ve tahmini şarj üst çubukta; ayrı satır kalktı ("Bitir" üst çubukta). Kaçan durak uyarısı kırmızı şerit olarak kalır.
- Yol tarifi şeridi (manevra ve "hazırlanıyor" durumu) yolculuk ve serbest sürüş haritalarının üstüne biner; harita küçülmez.

## 0.33'te yenilenenler

- **İngilizce dil desteği:** arayüz, uyarılar, plan mesajları, araç ekranı (Android Auto) ve sesli yol tarifi komutları İngilizce. Ayarlar > Görünüm > "Dil / Language": Telefonun dili (varsayılan; telefon Türkçe ise Türkçe, değilse İngilizce) / Türkçe / English. Dil değişince uygulama yeniden başlar; yolculuk sürerken değiştirilemez.
- Metin altyapısı: ekran metinleri `L("…")` ile, motor mesajları `I18n.t("…")` ile; çeviriler `engine/src/main/resources/tr/evrota/i18n/en.tsv` (783 kalıp). Çevirisi olmayan metin eklenirse birim testi başarısız olur.
- İngilizcede sayılar nokta ondalıklı, yüzde "80%" biçiminde; araç versiyon adları (Önden çekiş → FWD, Makyajlı → Facelift) çevrilir.

## 0.32'de yenilenenler

- Şerit yönlendirmesi: harita verisinde şerit bilgisi olan kavşaklarda sesli komuta "Soldaki iki şeridi kullanın / Sağ şeride geçin" eklenir; manevra şeridinde şerit okları (uygun şeritler parlak), araç ekranında Android Auto şerit gösterimi.
- Şerit bilgisi OpenStreetMap'teki şerit etiketlerinden gelir; Türkiye'de çoğunlukla otoyol ayrımlarında var, şehir içinde az. Bilgi olmayan yerde tarif eskisi gibi sürer.
- Yol tarifi isteği OSRM biçimine geçti; 8 gerçek rotada benzetim yeniden yapıldı (tüm manevralar anons edildi, sapmalar algılandı).

## 0.31'de yenilenenler

- Google Haritalar artık otomatik açılmıyor: "Yola çık", serbest sürüş, durak/istasyon "Git" düğmeleri, kaçan durağa dönüş ve daha iyi istasyon önerisi uygulama içi yol tarifini kullanıyor.
- Yolculuk yokken bir istasyonda "Git": şarj sorulur, o istasyona serbest sürüş ve yol tarifi başlar. Yolculuk sürerken: yol tarifi o istasyona çevrilir.
- Ayarlardaki seçenek artık yalnızca sesli komutları açıp kapatır ("Sesli yol tarifi komutları", varsayılan açık); harita ve manevra şeridi her yolculukta var.
- Yol servisi yanıt vermezse manevra şeridinde elle "Başka haritada aç" düğmesi çıkar (tek istisna, otomatik değil).

## 0.30'da yenilenenler

- Araç ekranından yolculuk başlatma: "Başlat" → son yolculuk veya geçmişten seç (planlı / serbest), şu anki şarjı seç; plan hazırlanır ve yol tarifi o yolculuk için açılır. Listede bir istasyona dokunmak, yolculuk yoksa o istasyona serbest sürüş başlatır; yolculuk sürerken yol tarifini o istasyona çevirir.
- Telefonda planlı yolculuk haritası (menüde "Yolculuk haritası"): canlı harita, yol tarifi çizgisi, kalan şarj durakları; "Yola çık" artık bu ekranı açar. Kendi yol tarifi açıksa Google Haritalar açılmaz.
- Haritada araç simgesi seçilebilir (Ayarlar > Görünüm): mavi ok, sarı ok, yarış arabası, otomobil (5 renk); gidiş yönüne döner. Telefon ve araç ekranında aynı.
- Serbest sürüş ve yolculuk listelerinde istasyona dokunmak, yol tarifi açıkken uygulama içinde o istasyona yönlendirir.

## 0.29'da yenilenenler

- Android Auto artık navigasyon uygulaması: harita uygulamanın kendisi tarafından çiziliyor (OpenStreetMap; araç gece modundayken koyu), rota ve tarif çizgisi, araç konumu ve istasyon işaretleri (birden fazla istasyonda sayı) haritada.
- Telefonda adım adım yol tarifi açıkken araç ekranı navigasyon görünümüne geçer: manevra kartı (ok, mesafe, cümle, "ardından …"), kalan km, süre ve varış saati; gösterge paneli destekleyen araçlarda sonraki manevra orada da görünür.
- Araç ekranında harita düğmeleri: kaydır, yakınlaştır, uzaklaştır, araca dön; "İstasyonlar" ile listeye, "Yol tarifi" ile navigasyona geçiş.
- İstasyon bul: işletmeci filtresinde çoklu seçim (ör. Trugo + Astor + ZES aynı anda); seçim kalıcı.
- Not: APK ile kurulan navigasyon uygulamasının Android Auto'da görünmesi için Android Auto geliştirici ayarlarında "Bilinmeyen kaynaklar" açık olmalı.

## 0.28'de yenilenenler

- Adım adım sesli yol tarifi (deneme, Ayarlar > Sesli uyarılar, varsayılan kapalı): "300 metre sonra, sağa dönün, Atatürk Bulvarı" gibi Türkçe komutlar; otoyolda 2 km / 800 m / son an, şehirde 400 veya 250 m / son an anonsu; uzun düz yolda "… kilometre boyunca düz devam edin"; yakın art arda manevralarda "ardından …".
- Ekranın üstünde manevra şeridi (simge, mesafe, cümle, kalan km ve süre).
- Rotadan çıkınca (3 konum üst üste 60 m'den uzak) yol tarifi yeniden hesaplanır; planlı yolculukta sıradaki şarj durakları, serbest sürüşte ara noktalar hedefe eklenir.
- Yol tarifi motoru 8 gerçek Türkiye rotasında (şehir içi, otoyol, yonca kavşak, ara duraklı) saniyede bir konumla benzetildi; tüm manevralar anons edildi, sapmalar algılandı.

## 0.27'de yenilenenler

- Canlı haritada üst üste binen istasyon işaretleri tek dairede birleşiyor; dairede toplam istasyon sayısı yazıyor, yakınlaştırınca ayrılıyor. Birleşik daireye dokununca içindeki noktalar listeleniyor.
- Liste satırında fiyat varış satırına taşındı; dar yatay panelde artık kesilmiyor.

## 0.26'da yenilenenler

- Serbest sürüş yatay ekran: harita %70, istasyon listesi %30.
- Dikey ekranda da şarj kartı kaldırıldı (şarj üst çubuktaki yüzdeden veya menüdeki "Şarj durumu"ndan girilir); harita üstte, liste altta sabit.
- Liste satırları sıkıştırıldı: mesafe, ad, kW · istasyon sayısı · fiyat, varış şarjı; yatay ve dikeyde aynı boyut.

## 0.25'te yenilenenler

- Serbest sürüşte üst çubuktaki "tahmini %X" yazısına (kalem simgesi) dokununca şarj düzeltme penceresi açılıyor; menüye gitmeye gerek yok.

## 0.24'te yenilenenler

- Ekran yan çevrilince uygulama yeniden yüklenmiyor, düzen anında uyum sağlıyor.
- Yatay modda sol menü kaydırılabiliyor.
- Serbest sürüş haritasında işaretler artık liste numarası göstermiyor; bir noktada birden fazla istasyon varsa istasyon sayısı yazıyor, tek istasyonda düz nokta.
- Şarj durumu kartı menüde ayrı "Şarj durumu" sekmesine taşındı; yatay modda sağdaki istasyon listesi sabit ve aracın konumuna göre güncelleniyor.
- Haritalardaki +/- yakınlaştırma düğmeleri kaldırıldı (iki parmakla yakınlaştırma).
- Serbest sürüş durumu (tahmini şarj, menzil, GPS) üst çubuğa alındı, ikinci satır kaldırıldı; "Bitir" üst çubukta.
- Araç ekranında (Android Auto) da işaretler istasyon sayısını gösteriyor.

## 0.23'te yenilenenler
- **Android Auto (1. adım):** araç ekranında harita ve yanında yakın şarj istasyonları listesi (Android Auto'nun şarj uygulaması şablonu; haritayı Android Auto çizer, işaretler ve liste uygulamadan gelir). Serbest sürüşte telefondaki canlı liste ve tahmini şarj, planlı yolculukta kalan duraklar, yolculuk yokken aracın konumuna en yakın hızlı (≥50 kW) istasyonlar gösterilir; araç ilerledikçe 3 sn'de bir yenilenir. Bir istasyona dokununca yol tarifi aracın navigasyonuna (Google Haritalar) gider. Serbest sürüşte "Durum" düğmesi tahmini şarjı sesli söyler.
  - Test: Android Auto uygulamasında sürüm numarasına 10 kez dokunarak geliştirici modunu aç, ⋮ → Geliştirici ayarları → "Bilinmeyen kaynaklar"ı işaretle; telefon araca bağlanınca uygulama listesinde Rota2Go görünür. Play Store'a çıkmadan önce Google'ın araç uygulaması incelemesi gerekir.
- **Senaryo testinde rakım önbelleği:** 40 rotanın rakım verisi CI önbelleğinde tutulur; ikinci çalıştırmadan itibaren servis çağrılmaz, rakımsız (düz yol) test kalmaz.

## 0.22'de yenilenenler
- **Serbest sürüşte mesafeler aracın konumuna göre canlı:** konum en seyrek 5 sn'de bir alınır (GPS yokken ağ konumu yedek), liste ve tahmini şarj her konumda güncellenir; 10 km altında mesafe ondalıklı gösterilir; başlıkta "konum x sn önce" yazar.
- **Rotanın dışındayken** (ör. şehir içinde rotaya henüz girmemişken ya da bir istasyona sapınca) liste donmaz: aracın bulunduğu yere en yakın istasyonlar, yaklaşık yol mesafesiyle (kuş uçuşu × 1,25, "≈" işaretli) sıralanır; rota dışında gidilen yol tahmini şarjdan düşülür, rotaya dönünce çifte sayılmaz.
- **Canlı sürüş haritası:** aracın konumu, rota ve listedeki numaralarla yakın istasyonlar; harita aracı izler (kaydırınca 20 sn sonra araca döner). Telefon yatay tutulunca solda harita, sağda canlı istasyon listesi (ileride Android Auto ekranında kullanılacak düzen).

## 0.21'de yenilenenler
- **Varsayılan şarj kuralı: en az durak + gerektiği kadar şarj (en çok %80).** Her durakta bir sonraki durağa yetecek kadar (güven payı dahil) şarj edilir; istasyona %10 civarında varılır. Ankara→Kars testinde durak sayısı aynı kalırken yol 24 dk kısaldı, ortalama varış %15'e indi. Her durakta %80'e kadar doldurmak isteyen ayarlardan açabilir ("Güvenli" hazır ayarı da bunu kullanır). Durak kartı "bir sonraki durağa yetecek kadar" notu gösterir.
- **40 senaryolu yayın öncesi test:** kullanıcının verdiği 16 rota (Ankara→İstanbul Anadolu/Avrupa, Bursa, Afyon→Antalya, Konya→Antalya, Afyon→Fethiye, Afyon→Bodrum, İstanbul→Bodrum, İzmir, Kars, Erzurum, Sivas, Gaziantep, Adana→Mersin, Kazan→Kadıköy, bayram arifesi) ve 24 ek il-il rotası (en az 400 km; 437-1114 km). Ankara→Kars için tanı raporu (yedek istasyon şartı, istasyon boşlukları) üretilir.

## 0.20'de yenilenenler
- **İklimlendirme iki evreli:** yola çıkışta ilk 30 dk klima/kalorifer, ilk 40 dk koltuk ve direksiyon ısıtma yüksek kademede (soğuk ya da sıcak kalmış kabini oda sıcaklığına getirme) sayılır; sonra oda sıcaklığı ve orta kademe (koltuk kısık ~40 W, direksiyon çoğunlukla kapalı ~20 W). Fazladan enerji yolun ilk ~30 dakikalık kısmına eklenir; şarj molasından sonra 15 dk, yarım şiddette yeniden ısınma/soğutma sayılır. Yolda yeniden planlamada (araç zaten ısınmış) çıkış evresi eklenmez.
- Ayarlar ve "Hava ve tüketim" kartı çıkış evresinin ek kWh'ini gösterir.

## 0.19'da yenilenenler
- **İstasyona varış alt sınırı %10** (önceki %25). Ayarına dokunmamış kullanıcılar otomatik geçer.
- **Klima ve ısıtma ayrı hesaplanıyor:** kabin (kapalı / eko / normal), ısıtmalı koltuk (yok / sürücü / iki koltuk), direksiyon ısıtma ve ısı pompası (bilmiyorum / var / yok) ayarlanabilir. Bu yükler zamana bağlı (kW) hesaplanıp ortalama hıza bölünür: yavaş giderken km başına etkisi artar. Katalogdaki soğuk hava tüketiminden içindeki ısıtma payı ayrılarak çifte sayım önlendi. Ayarlar ekranı seçilen ayarın 0 °C ve 32 °C'deki etkisini gösterir; sonuç ekranında "Hava ve tüketim" kartı klima/ısıtma payını ve yol boyu kWh'ini gösterir.
- **Yoğunluk tahmini:** Diyanet takvimine göre 2025-2027 Ramazan ve Kurban bayramları (arife, öncesi, dönüş günleri), resmî tatiller, uzun hafta sonları, yaz hafta sonları ve günün saatine göre talep hesaplanır; durakta beklenen bekleme soket sayısıyla ölçeklenir. Planlayıcı bu dönemlerde çok soketli istasyonları tercih eder, beklemeyi toplam süreye ekler, durak kartında yoğunluk düzeyini ve yedek durağı gösterir. Ayarlardan kapatılabilir. Katsayılar tahmindir.
- **Soket durumu bildirimi:** yolculuk modunda durağa varınca "Boş / Sıra var (kaç araç) / Arızalı" sorulur; sıradaysan "Şarja başladım" ile bekleme süresi ölçülür (basılmazsa duraktan ayrılırken tahmin edilir). Arızalı bildirimi istasyonu sonraki planlardan çıkarır ve yedeği gösterir. Sonuç ekranındaki her durak için elle de bildirilebilir. Bildirimler şimdilik telefonda saklanır ve kendi planlarını etkiler; diğer kullanıcılarla paylaşım için sunucu gerekir.
- Senaryo testine bayram arifesi (yoğunluk) ve -5 °C ısıtma senaryoları eklendi (15 senaryo).
- APK yalnızca main dalından yayınlanır; test dallarında yalnızca derleme denetimi yapılır.

## 0.18'de yenilenenler
- **Yeni varsayılan şarj kuralı:** istasyona en az %25 ile girilir, %80'e kadar şarj edilip çıkılır; son durakta yalnızca varışa (en az %15) yetecek kadar şarj edilir. Plan ekranında hangi kuralla planlanacağı yazar; dokununca ayarlara gider. Ayarlarda "Her durakta %80'e kadar şarj et" anahtarı ile kapatılabilir.
- **En az durak varsayılan oldu:** planlayıcı önce durak sayısını en aza indirir, eşitse en kısa süreyi seçer (kısa "üstüne doldurma" durakları çıkmaz). Durak tercihi: En az durak (varsayılan) / Dengeli / En kısa süre.
- **Seyrek istasyonlu rotalarda kademeli gevşetme:** plan çıkmazsa sırasıyla "gerektiği kadar şarj", istasyona varış %15, şarj üst sınırı %90, yedek istasyon şartı ve en son %10 / %100 denenir; her gevşetme uyarı olarak yazılır.
- Ayarına dokunmamış kullanıcılar yeni varsayılana geçer; özel ayarı olanların değerleri korunur.
- Motorun kendi varsayılanında kalmış olan "120 dakikada bir mola" kuralı kaldırıldı (uygulama 0.15'ten beri kapatıyordu).
- **Yayın öncesi senaryo testi** (`.github/workflows/scenarios.yml`, `tools/probe/Scenarios.java`): gerçek rota, rakım ve EPDK istasyonlarıyla 13 Türkiye rotası (bayram, yaz tatili, batıdan doğuya, küçük batarya, kış) planlanır; durak sırası, %25/%80 kuralı, varış rezervi, bacak enerjisi tutarlılığı ve "gerçekten en az durak mı" kontrol edilir.

## 0.17'de yenilenenler
- **Araç kataloğu Türkiye'ye göre ayıklandı:** Seçim listesinde yalnızca Türkiye'de resmi satılmış batarya versiyonları görünür (148 versiyon). Türkiye'ye hiç gelmeyenler gizlendi: Tesla Model 3, VW ID.3, Skoda Elroq 85, Kia EV9 76,1 kWh, MG4 77 kWh, Peugeot e-3008 98 kWh vb. (42 versiyon).
- **Makyajlı / makyaj öncesi etiketi ve Türkiye donanım adı:** örn. "IONIQ 5 · 58 kWh · Advance / Progressive · Makyaj öncesi (2022–2024)", "IONIQ 5 · 63 kWh · Advance · Makyajlı", "Model Y · Premium · Makyajlı (Juniper)", "Kona Electric 1. nesil / 2. nesil".
- **Türkiye'ye özel versiyonlar eklendi:** BYD SEAL Design 160 kW (61,4 kWh), SEALION 7 Design 160 kW (71,8 kWh), Kia EV9 Prestige arkadan itiş, Kia EV2 (42,2 / 61 kWh). VW ID. Buzz Türkiye değeriyle düzeltildi (84 brüt / 79 net), ID.4 Pure 55/52 kWh.
- Daha önce gizlenen bir versiyonu seçmiş kullanıcının planı bozulmaz; profil ekranı aracı yeniden seçmesini ister.

## 0.16'da yenilenenler

- **İstasyon bul:** rota boyunca ya da yakınımda; hız (50/100/150/250+ kW), soket (1/2+/4+) ve işletmeci filtresi; mesafe/hız/fiyat sıralaması. "Şarj durağı yap" ile planda zorunlu durak (planlayıcı o istasyonu atlayamaz; güvenli plan çıkmazsa serbest bırakır ve söyler).
- **Sürüş geçmişi ve tüketim ölçümü:** yolculuk modunda duraktan ayrılınca geliş/çıkış şarjı, varışta son şarj sorulur. Girilen değerler modelin tahminiyle karşılaştırılır (en az 25 km ve %4 düşüş); araç başına son 5 yolculuktan (en az 100 km) tüketim düzeltmesi önerilir, tek dokunuşla uygulanır.
- **Serbest sürüş düzeltmesi:** şarj sorusu artık istasyondan ayrılırken (şarj bittikten sonra) gelir; önceki sürümde durunca sorulduğu için tahmin düşük kalıyordu.
- **Ara noktaları sürükleyerek sıralama.**

## 0.15'te yenilenenler

- **Hazır ayar:** Güvenli / Dengeli / Hızlı (rezervler, güven payı, yedek istasyon, en kısa durak). Varsayılan Dengeli.
- **Zorunlu mola kalktı:** Mola aralığı sınırı varsayılan kapalı (eski kurulumlarda bir kez kapatılır). En kısa durak süresi 0–60 dk.
- **Sürüş profili:** tüketim düzeltmesi (±%), göreli hız (%), en yüksek hız.
- **Duraklar:** Dengeli / Daha az / En az durak; en az soket sayısı (1, 2+, 4+); işletmeci tercihi ve hariç tutma.
- **Rota:** otoyoldan ve feribottan kaçınma (Valhalla); "yetmiyorsa yavaşla" (100/90/80 km/h ile yeniden dener, açıkça söyler).
- **Hava:** Tahmin / Mevsimsel / Elle sıcaklık.
- **Araç:** net kWh etiketi ("59 kWh net (63 brüt)"), araç arama, katalogda olmayan araç için kendi değerlerini girme.
- **Plan özeti:** sürüş süresi, şarj süresi ve şarj edilen kWh ayrı.

## 0.14'te yenilenenler

- **Yer arama düzeltmesi:** Photon servisi yanıt vermiyordu (zaman aşımı). Arama artık önce uygulamaya gömülü OSM yer adı dizininde (81 il, ~920 ilçe, ~23 bin semt/mahalle, ~37 bin köy; haftalık güncellenir) internetsiz ve anında yapılır; Photon kısa zaman aşımıyla denenir; adres için "Ara" ile Nominatim.

- **Şarj fiyatları:** 50 işletmecinin DC liste fiyatı (`data/prices/operators.json`, elle derlenir; uygulama 12 saatte bir repodan alır, yoksa gömülü tablo). Durak kartında TL/kWh ve durak ücreti, sonuçta toplam şarj ücreti. Fiyat telefonda düzeltilebilir. Yüksek güç tarifesi (ör. ZES ≥150 kW) ayrı.
- **Öncelik:** En hızlı / Dengeli / En ucuz. Ücret, planlayıcının amacına dakika karşılığıyla girer (dengeli 100 TL = 5 dk, ucuz 100 TL = 25 dk); rezerv ve yedek kuralları değişmez.
- **Serbest sürüş:** Durak planlanmaz. Tahmini şarj ve menzil, önündeki istasyonlar (mesafe, varış şarjı, kW, fiyat), menzildeki son istasyon. Sesli: şarj ~%50'ye inince bir kez özet, sonra hızlı/tesis istasyonlarına 5 km kala; son güvenli istasyona 15 km ve 3 km kala (kapatılamaz, %3 ek pay); geçilirse alarm ve kurtarma ekranı. İstasyonda 2 dk durunca yeni şarj sorulur. İsteğe bağlı 15/30 km düzenli anons.
- **Yolda daha iyi istasyon:** Planlı yolculukta plan dışı bir istasyon kalan yolu ≥10 dk kısaltıyor ya da ≥150 TL ucuzlatıyorsa 5 km kala tek sesli öneri; "Gir" ile o istasyondan sonrası yeniden planlanır.

## 0.13'te yenilenenler

- **Yolculuk modu:** "Yola çık" ile bildirimli konum servisi açılır (yalnızca uygulama içinden başlatılır, arka plan konum izni gerekmez). Duraktan uzakta 15 sn'de bir, yakında 2 sn'de bir konum.
- **Kademeli sesli uyarı:** 15 km (durak ve tahmini şarj), 3 km (sağ şeride geç, titreşim), 800 m (şimdi çık).
- **Durak kaçırma tespiti:** durak 1,5 km geride kaldıysa ve durakta (400 m içinde, 2 dk) durulmadıysa alarm: ses, titreşim, yüksek öncelikli bildirim.
- **Kurtarma ekranı:** araçtaki şarjı onayla; seçenekler: ileride şarj, kaçan durağa geri dönüş, 100/90/80 km/h ile yavaş plan, acil plan (%5 rezerv, yedeksiz), hiçbiri yoksa güvenli durma ve yardım.
- Hızın tüketime etkisi modele eklendi (110 km/h = 1; 90 km/h ≈ 0,80; yaklaşık).

## 0.12'de yenilenenler

- **"Volt" renk paleti:** gece mavisi zemin, turkuaz→yeşil enerji gradyanı; Material'ın varsayılan mor tonları kaldırıldı.
- **Yol boyunca batarya grafiği:** şarj yüzdesi km'ye göre, durakta sıçrar; renk batarya düzeyini izler, rezerv kesikli çizgi.
- **Batarya göstergesi:** plan ekranında yola çıkış şarjı ve yaklaşık otoyol menzili.
- **Araç kartı:** ana sayfada araç ve menzil; profilde kutucuklar ve mevsime göre menzil çubukları.
- Düz gradyanlı kaydırıcılar, değer rozetleri, büyük harfli istasyon adlarının düzeltilmesi, sade veri sayfası.

## 0.11'de yenilenenler

- **Sade arayüz:** Sonuç ekranında büyük toplam süre, simgeli km/durak/varış satırı, dokununca ayrıntı açan renkli çipler (ücretli yol, karanlıkta dağ, sıcaklık), saatli durak şeridi ve batarya çubuklu kısa durak kartları. Operatör listesi katlanır; Git / Paylaş / Çalışmıyor simge düğmeleri. Plan ekranında araç, kalkış, ücretli yol, mevsim ve güvenlik tek satırlık çiplerde; "Rotayı planla" altta sabit. Ayar açıklamaları (i) düğmesinde.
- **Durağı paylaş:** Durak, araç uygulamasına (Bluelink, Kia Connect vb.) ya da mesajla gönderilebilir.
- **Tek dokunuşla gündüz kalkışı:** Önerilen kalkış saatiyle yeniden planlama düğmesi.
- **Hakkında:** Sürüm, sorumluluk reddi, gizlilik, veri kaynakları, açık kaynak bileşenler, telif. Lisans: © 2026 ZeyLa, tüm hakları saklıdır (bkz. LICENSE).
- **Düzeltmeler:** Alternatif rota yalnızca belirgin kazançta (≥10 km ve ≥%25 daha az karanlık dağ yolu) seçilir; "-0 °C" ve "+0 sa" yazımı; kalkış önerisi tam/buçuk saat; geçmiş kartlarının köşesindeki kırmızı kenar; varış noktası ara noktalarda tekrar ederse uyarı.

## 0.10'da yenilenenler

- **Ana sayfa (Yolculuklarım):** Yeni rota düğmesi ve geçmiş yolculuklar (en fazla 20). Dokununca güncel istasyon verisiyle yeniden planlanır; uzun basınca sabitlenir, sola kaydırınca silinir. Liste boşken soluk "Henüz planlanmış rota yok" yazısı.
- **Koyu tema:** Sistem / Açık / Koyu seçimi (Planlama ayarları → Görünüm). Koyu temada harita karoları da koyulaştırılır.
- **Planlama ayarları:** Değişiklikler anında kaydedilir; sayfadan çıkarken "Plan ayarları güncellendi" bilgi şeridi çıkar. Altta sabit "Rota planla" düğmesi.
- **Kalkış önerisi düzeltmesi:** Öneri yalnızca 06:00–17:00 arasından seçilir; bu aralıkta dağlar gündüz geçilemiyorsa konaklama önerilir.
- Mevsim, hava tahmini yoksa kalkış tarihine göre seçilir. Dağlık kesim listesi katlanır; kaç alternatif rotanın karşılaştırıldığı yazılır. %80 üstü şarj yapılan duraklarda ek süre gösterilir.

## 0.9'da yenilenenler

- **Araç seçimi:** Model yılı → marka → model → batarya. Türkiye'de satılan modellerin batarya versiyonları. Profilde toplam ve kullanılabilir kapasite ile resmi WLTP menzil (yalnızca karşılaştırma için) gösterilir. Ölçüm olmayan versiyonlarda otoyol tüketimi WLTP'den tahmin edilir ve "tahmini" diye işaretlenir.
- **Ücretli yol:** Rota ücretli otoyol/köprü kullanıyorsa kaç km olduğu yazılır; "Ücretli yolları kullanma" seçeneğiyle ücretsiz alternatif rota planlanır. Yönlendirme FOSSGIS Valhalla sunucusuna taşındı (OSRM demo sunucusu ücretli yol bilgisi vermiyor; yedek olarak duruyor).
- **Kalkış saati ve hava tahmini:** Kalkış tarih/saati seçilir; yol boyunca geçiş saatlerindeki sıcaklık (Open-Meteo) tüketime yansır.
- **Karanlıkta dağ yolu:** Dağlık kesimler rakımdan bulunur; her kesime varış saati hesaplanır, güneş batmışsa uyarılır. Alternatifler arasından karanlıkta en az dağ yolu olan seçilir (en fazla %30 daha uzun sürmek şartıyla) ve dağları gündüz geçmek için en yakın kalkış saati önerilir.
- **Durak yeri tercihi:** Dinlenme tesisi, akaryakıt istasyonu ve il/ilçe merkezleri (OpenStreetMap, haftalık güncellenir) öncelikli; karanlıkta bu öncelik güçlenir. Her durakta tahmini varış saati ve yer türü gösterilir.
- **Batarya sağlığı** ayarı: kullanılabilir kapasite bu oranda azaltılır.

## 0.8'de yenilenenler

- Uygulamanın adı **Rota2Go** oldu.

## 0.7'de yenilenenler

- Uygulamanın adı **Rota2Go** oldu (eski çalışma adı: EV Rota).
- İkon her telefon maskesinde (daire, yuvarlak kare, kare) tam görünecek şekilde güvenli alana yerleştirildi.
- Açılış ekranı: logo, isim ve yükleme göstergesi; istasyon ve rota önbelleği bu sırada yüklenir.
- İlk açılışta profil ve araç kurulumu, ardından rota belirleme ekranı. Eski sürümden güncelleyenlerde kurulum tekrar sorulmaz.

## 0.6'da yenilenenler

- Uygulama ikonu (uyarlanabilir ikon).
- Araç kataloğu Türkiye'de satılan modellerle genişletildi (ODMD satış listelerinde öne çıkan sedan, hatchback ve SUV'ler): KGM Torres EVX, MINI Countryman E, Opel Frontera/Mokka, Citroën ë-C3 ve ë-C3 Aircross, BYD Dolphin/ATTO 2/SEAL, Hyundai INSTER, BMW iX3 (yeni), Mercedes CLA, Renault 5 ve Scenic, Skoda Elroq, Peugeot e-208, Fiat 600e ve Grande Panda, VW ID.7, Kia Niro EV ve EV9. Değerler EV Database'den alınır; ilan sitelerinden veri çekilmez.
- Not: 44-45 kWh bataryalı küçük araçlar (ë-C3, ë-C3 Aircross 44, Frontera 44, ATTO 2 45) varsayılan ayarlarla (en fazla %80 şarj) uzun koridorda kışın plan üretemeyebilir; uygulama bunu açıkça söyler. Ayarlardan şarj üst sınırı artırılabilir.

## 0.5'te yenilenenler

- **Başlangıç, varış ve ara noktalar:** Başlangıç noktası "Mevcut konum" (GPS) ya da arama ile seçilir; en fazla 3 ara nokta eklenebilir. Yolculuk ve son kullanılan 8 yer telefonda saklanır. "Örnek rota" Ankara → Avsallar yolculuğunu geri getirir.
- **Yer arama:** Photon (komoot, OpenStreetMap verisi) kullanılır. Arama yazmayı bıraktıktan 0,6 sn sonra ve en az 3 harfle yapılır; sonuçlar Türkiye ile sınırlıdır. Nominatim'in genel sunucusu yazarken aramaya izin vermediği için kullanılmadı.
- **Rota önbelleği yolculuk başına:** Son 6 yolculuğun yolu ve rakımı saklanır. GPS'li başlangıçta yol her planda yeniden alınır. Rakım servisine ulaşılamazsa yol düz kabul edilir ve uyarı gösterilir.
- **Google Maps'e aktarım:** Şarj duraklarıyla birlikte kullanıcının ara noktaları da rota sırasıyla gönderilir.
- **Motor:** Hızlı izdüşüm, koridor ızgarası ve planlayıcıda baskın durum budaması eklendi. ~1.900 km'lik bir rotada istasyonları yerleştirmek ~0,2 sn, plan ~0,4–0,6 sn sürüyor (masaüstü ölçümü). İstasyon boşluğu yüzünden plan imkânsızsa motor kısıtları gevşetip boşuna yeniden denemiyor.

## 0.4'te yenilenenler

- **Türkiye geneli istasyon verisi (EPDK):** `.github/workflows/epdk.yml` her gece 04:17'de EPDK Serbest Erişim Platformu'na tek istek atar ve halka açık, DC soketi olan istasyonları `data/epdk/stations_dc.json` dosyasına yazar. İlk çalıştırmada ~8.100 istasyon geldi. Uygulama bu dosyayı günde en fazla bir kez indirir, telefonlar EPDK'ya doğrudan bağlanmaz. İndirme başarısız olursa önbellekteki veri, o da yoksa gömülü koridor verisi kullanılır.
- Gizlilik: EPDK'nın kişi adı içerebilen `sarjIstasyonuIsletmecisi` alanı hiç okunmaz.
- Koruma: Görev şüpheli yanıtları yayınlamaz (3.000'den az DC istasyon ya da bir günde %10'dan fazla düşüş). Veri 4 günden eskiyse görev başarısız olur ve GitHub e-posta ile bildirir.
- Motor 8 bin istasyonla da hızlı çalışıyor: kutu ön elemesi, kümulatif rakım hesabı ve 5 km'lik pencerelerde en iyi 3 şarj noktasıyla seyreltme.

## 0.3'te yenilenenler

- **Yolda güncelle:** Konum GPS'ten ya da plandaki duraktan alınır, gerçek şarj girilir ve kalan yol yeniden planlanır. Arkada kalan istasyonlar dışlanır.
- **Sapma ve kalibrasyon:** Girilen şarj plandaki tahminle karşılaştırılır. Tüketim plandan yüksekse kalan yolun güven payı aynı oranda artırılır (en fazla %60). Tüketim düşükse güven payı kullanıcı ayarının altına inmez.
- **"Çalışmıyor" düğmesi:** Arızalı ya da dolu bir istasyon işaretlenince plandan çıkarılır ve o durak konumundan yeniden planlanır.

## 0.2'de yenilenenler

- **Hamburger menü:** Rota planla, Son plan, Profil ve araç, Planlama ayarları, Veri ve kaynaklar.
- **Profil ve araç:** Araç marka → model → versiyon sırasıyla seçilir. Profil ve ayarlar telefonda saklanır.
- **Gerçek yol:** Uygulama ilk planda yol geometrisini, mesafeyi ve süreyi OSRM'den, rakımı Open-Meteo'dan alır ve önbelleğe kaydeder. Ağ yoksa uygulamaya gömülü yaklaşık rota kullanılır.
- **kW bilgisi olmayan istasyonlar:** En düşük DC gücü (50 kW) varsayılır. Daha yüksek bir varsayım şarj süresini olduğundan kısa gösterir.

## Ne yapar (0.33 itibarıyla)

### Araç ve profil
- Türkiye'de resmi satılmış 148 batarya versiyonu (model yılı → marka → model → batarya); makyajlı / makyaj öncesi ve Türkiye donanım adları ayrı.
- Katalogda olmayan araç için kendi değerlerini girme; batarya sağlığı ayarı.
- Tüketim düzeltmesi, göreli hız ve en yüksek hız ayarları.
- Sürüş geçmişinden tüketim ölçümü ve tek dokunuşla düzeltme önerisi.

### Rota planlama
- Başlangıç: mevcut konum ya da arama; en fazla 3 ara nokta, sürükleyerek sıralama.
- İnternetsiz ve anında yer arama (81 il, ilçeler, semtler, köyler uygulamanın içinde).
- Gerçek yol, rakım ve ücretli yol bilgisi; ücretli yoldan, otoyoldan, feribottan kaçınma.
- Kalkış saati seçimi; yol boyunca geçiş saatlerindeki hava tahmini tüketime yansır.
- Dağlık kesim karanlıkta geçilecekse uyarı ve gündüz kalkış önerisi.
- Plan çıkmazsa uydurmaz: sorunlu aralığı söyler ya da daha yavaş gitmeyi önerir (100/90/80 km/h).

### Şarj planı
- Varsayılan: en az durak, her durakta gerektiği kadar şarj (en çok %80); istasyona en az %10, varışa en az %15.
- Hazır ayarlar: Güvenli / Dengeli / Hızlı. Öncelik: En hızlı / Dengeli / En ucuz.
- Yedek istasyon şartı: durak çalışmazsa bir sonrakine yetecek şarj kalır.
- Klima, ısıtmalı koltuk, direksiyon ısıtma ve ısı pompası ayrı hesaplanır; yolun başındaki ısıtma/soğutma evresi eklenir.
- Bayram, tatil ve hafta sonu yoğunluk tahmini: çok soketli istasyon tercihi ve bekleme süresi.
- 50 işletmecinin fiyatı, toplam şarj ücreti; fiyat telefonda düzeltilebilir.
- İşletmeci tercih / hariç tutma, en az soket sayısı, dinlenme tesisi tercihi.

### Sonuç ekranı
- Toplam süre, saatli durak şeridi, batarya grafiği, ücretli yol ve dağ uyarıları.
- Her durakta o noktadaki tüm istasyonlar (kW, soket, fiyat) ve yedek durak; Git / Paylaş / Çalışmıyor.

### İstasyon verisi
- EPDK'dan her gece güncellenen ~8.000 DC istasyon.
- İstasyon bul: rota boyunca ya da yakınımda; hız, soket ve işletmeci filtresi (çoklu seçim, kalıcı); seçilen istasyonu zorunlu durak yapma.

### Yolculuk (planlı)
- "Yola çık" uygulama içi yolculuk haritasını açar: canlı harita, kalan duraklar, varış → çıkış şarjı.
- Durağa 15 km / 3 km / 800 m kala sesli uyarı; kaçırılırsa alarm ve kurtarma ekranı (ileride şarj, geri dönüş, yavaş plan, acil plan).
- Yolda daha iyi istasyon önerisi (≥10 dk ya da ≥150 TL kazanç).
- Durakta soket durumu bildirimi (boş / sıra / arızalı) ve şarj sorusu; bildirimler şimdilik telefonda.
- "Yolda güncelle": gerçek şarjla kalan yolu yeniden planlama.

### Serbest sürüş
- Durak planlanmaz; tahmini şarj ve menzil, önündeki istasyonlar canlı mesafe ve varış şarjıyla.
- Rota dışındayken en yakın istasyonlar yaklaşık mesafeyle; menzildeki son istasyon uyarıları ve alarm.
- Üst çubuktaki yüzdeye dokunarak şarjı düzeltme.

### Yol tarifi (uygulama içinde; Google Haritalar açılmaz)
- Türkçe sesli komutlar ("300 metre sonra, sağa dönün, Atatürk Bulvarı") ve ekranın üstünde manevra şeridi.
- Rotadan çıkınca yeniden hesaplama; şarj durakları yol tarifinin hedeflerine eklenir.
- Şerit bilgisi olan kavşaklarda şerit yönlendirmesi (Türkiye'de OSM verisinde az sayıda kavşakta var).
- Her yerde "Git": yolculuk varsa yol tarifi oraya çevrilir; yoksa şarj sorulur ve o istasyona serbest sürüş başlar.
- Sesli komutlar Ayarlar'dan kapatılabilir. Yol servisi yanıt vermezse yalnızca elle "Başka haritada aç".

### Harita
- Aracı izleyen canlı harita; aynı yerdeki istasyonlar tek işarette birleşir ve sayı gösterir.
- Seçilebilir araç simgesi (mavi ok, sarı ok, yarış arabası, otomobil 5 renk), gidiş yönüne döner.
- Yatayda harita %70 / liste %30; koyu tema.

### Android Auto
- Navigasyon uygulaması: harita uygulama tarafından çizilir (gece modunda koyu).
- Navigasyon görünümü: manevra kartı, şeritler, kalan km, süre ve varış saati.
- Araç ekranından yolculuk başlatma (son yolculuk / geçmiş, şarj seçimi).
- Yakın istasyonlar listesi; dokununca o istasyona yol tarifi.

### Dil
- Türkçe ve İngilizce (telefonun diline göre ya da Ayarlar'dan); sesli yol tarifi komutları da iki dilde.

### Kalite kontrol
- Her sürümden önce gerçek veriyle 40 Türkiye rotasında plan testi.
- Yol tarifi için 8 gerçek rotada saniyede bir konumla sürüş benzetimi (elle çalıştırılır).

## Yapı

| Klasör | İçerik |
|---|---|
| `engine/` | Saf Java hesap motoru (Android'e bağımlı değil) ve birim testleri |
| `engine/src/main/resources/tr/evrota/data/` | `vehicles.json`, `stations_corridor.json`, `route_ankara_avsallar.json` |
| `app/` | Android uygulaması (Kotlin, Jetpack Compose, osmdroid/OpenStreetMap harita) |
| `.github/workflows/android.yml` | Her `main` push'unda test, APK derleme ve indirilebilir sürüm yayınlama |
| `.github/workflows/epdk.yml`, `tools/epdk/` | Gece EPDK verisi indirme görevi ve testleri |
| `data/epdk/` | Görevin ürettiği istasyon verisi (elle düzenlenmez) |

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

- Trafik bilgisi **yok** (ücretli sağlayıcıların şartları araştırılıyor).
- Anlık istasyon durumu (doluluk, arıza) **yok**; soket bildirimleri kullanıcılar arasında paylaşılmıyor (sunucu gerekir).
- Yol tarifi ve rota gönüllülerin işlettiği ücretsiz Valhalla sunucusuna (FOSSGIS) bağlı; çalışma garantisi yoktur. Ağ yoksa ilk rota için gömülü yaklaşık rota kullanılır.
- Şerit bilgisi yalnızca OpenStreetMap'te şerit etiketi olan kavşaklarda var.
- Android Auto tarafı henüz araçta denenmedi; APK ile kurulumda Android Auto geliştirici ayarlarında "Bilinmeyen kaynaklar" gerekir.
- Kütle, bazı şarj değerleri ve yoğunluk katsayıları tahmindir (araç verisinde `estimated` alanı).

## Lisans

© 2026 ZeyLa. Tüm hakları saklıdır. Ayrıntı: [LICENSE](LICENSE).

## Veri lisansları

- İstasyon verisi: EPDK Serbest Erişim Platformu (şarj hizmeti verileri). Eski gömülü koridor verisi: © OpenChargeMap katkıcıları, © OpenStreetMap katkıcıları (ODbL).
- Harita, yer adları, rota ve yol tarifi: © OpenStreetMap katkıcıları (ODbL); yönlendirme Valhalla (FOSSGIS sunucusu); rakım ve hava Open-Meteo.
- Araç değerleri: ev-database.org (kaynak gösterilerek, kişisel/hobi kullanımı).
- `app/debug.keystore` yalnızca test imzasıdır (standart `android` şifresi). Gizli bilgi içermez. Mağaza yayını için kullanılmamalıdır.
