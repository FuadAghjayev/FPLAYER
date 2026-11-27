# Kanal geçişi ve performans incelemesi

İncelenen alanlar: ExoPlayer yaşam döngüsü ve medya seçimi, kanal değiştirme ve yeniden deneme akışı, ViewModel ve navigasyon, M3U/Xtream yükleme, program rehberi istekleri ve önbelleği, tercihler, kanal listeleri ve bilgi kartı.

## Düzeltilen sorunlar

- **Oynuyor durumunda kalan donmalar:** Önceki akış `Playing` durumundan çıkılmasını bekliyordu. Oynatma konumu veya video kare sayısı 12 saniye ilerlemezse artık yeniden bağlanır. Veri indirilmesi tek başına görüntünün sağlıklı sayılması için yeterli değildir. Video kare sayacı tunneled playback sırasında kullanılmaz.
- **Takılmış çözücünün tekrar kullanılması:** Oynatma sırasında algılanan donmada ExoPlayer, çözücüler ve MediaSession serbest bırakılıp aynı yüzeye yeniden bağlanır. Normal kanal geçişleri oynatıcıyı yeniden oluşturmaz.
- **Yeniden denemelerin zamanla tükenmesi:** 30 saniyelik sağlıklı oynatma, ardışık hata sayacını sıfırlar. Başarısız açılışlar sınırlı sayıda yeniden denenir; duraklatılmış oynatma hata sayılmaz.
- **Alternatif formatın unutulması:** Çalışan TS/HLS alternatifi yeniden bağlantıda korunur. Alternatif de kesin hata verirse orijinal adrese dönülür.
- **Yanlış duraklatma bilgisi:** Play/pause ve ses odağı değişiklikleri artık durum bildirimlerine yansır; duraklatılmış medya watchdog tarafından yeniden başlatılmaz.
- **Arka planda oynatma:** Ekran yaşam döngüsü durduğunda kaynak kapatılır. Dönüşte canlı yayın yeniden açılır; film/seri konumu aynı ekranın yaşam süresi içinde korunur. HLS canlı yayınları varsayılan canlı konumdan başlar.
- **Birden fazla kanal listesi/ViewModel:** Navigasyon ortak ViewModel kullanır ve menü dönüşlerinde aynı oynatıcı rotasının çoğalmasını önler.
- **Sınırsız video tamponu:** Zaman öncelikli tampon yerine düşük bellekli cihazlarda 32 MiB, diğerlerinde 64 MiB hedef sınır kullanılır. Görüntü çözücünün kendi tamponları bu sınıra dahil değildir.
- **Birikmiş program rehberi istekleri:** Görünmeyen pencereye ait işler ve kanal seçimindeki eski ön yüklemeler iptal edilir. Ön yükleme paralelliği iki istekle, program önbelleği 512 kayıtla sınırlıdır.
- **İptal edilen liste indirmeleri:** M3U ve Xtream HTTP çağrıları coroutine iptalinde bağlantıyı kapatır. İptal, sıradan ağ hatasına dönüştürülmez.
- **Büyük M3U listeleri:** Satırlar tembel olarak işlenir. URL’si eksik bir kayıt sonraki kanalın adresini/başlıklarını devralmaz.
- **Gereksiz tercih ayrıştırması:** Son kanal gibi ilgisiz tercihler değiştiğinde liste JSON’u tekrar ayrıştırılmaz.
- **Boş Xtream yanıtı:** Tamamen boş sonuç geçerli önbelleği ezmez; ağ yüklemesi başarısızsa kayıtlı listeye dönülür.

## Bilgi kartı

Mevcut koyu panel ve altın vurgu korunmuştur. Dar ekranlarda ses/subtitr seçenekleri ayrı satıra geçer; geniş görünümde program açıklaması gösterilir. Canlı, oynatma, bekleme ve duraklatma etiketleri gerçek durumla eşleşir. Saatten bağımsız zaman güncellemesi program ilerlemesini yeniler. Kanal değişince önceki yayının teknik bilgileri temizlenir.

## Otomatik doğrulama

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleRelease --console=plain
```

- 18 JVM testi: donmuş video/oynatma konumu, sağlıklı oynatma, duraklatma, yavaş başlangıç ve zaman aşımı, yeniden deneme bütçesi/format seçimi, HTTP iptali ve hataları, bozuk ve 20.000 kanallı M3U listesi.
- 7 Android emülatör testi: dar/geniş bilgi kartı, duraklatılmış film etiketi; gerçek ExoPlayer ile pause/resume, yüzeyden önce gelen oynatma isteği ve devam konumu, 12 hızlı kaynak değişimi, oynatıcıyı yeniden kurma.
- Android Lint ve release derlemesi. Lint, bağımlılık sürümleri ve ikonlar gibi uyarılar içerebilir; uyarı kontrolleri kapatılmamıştır.

## Gerçek cihazda kalan doğrulama

Emülatör testleri yerel ses dosyası ve örnek kart verileri kullanır. Gerçek IPTV sunucusu, ağ koşulları ve TV kutusunun video donanımı bu ortamda test edilmemiştir.

1. Aynı kategoride 20–30 kez hızlı kanal değiştirin; önceki kanala dönün.
2. TS ve HLS kanallarını, ardından HD/FHD/4K geçişlerini deneyin.
3. Bağlantıyı kısa süre kesip geri getirin; kurtarma ve başarısız kanal göstergesini kontrol edin.
4. Film oynatırken uygulamayı arka plana alıp dönün; konumu ve duraklatma durumunu kontrol edin.
5. Cihaz destekliyorsa tunneled playback ve 1080i ayarlarını ayrı ayrı deneyin.

Donmuş görüntünün algılanması yaklaşık 12 saniye, buna eklenen yeniden bağlantı ve tampon süresi kadar sürer. Bu düzeltmeler yayın sağlayıcısının erişilemeyen bir kanalını çalışır hale getiremez.
