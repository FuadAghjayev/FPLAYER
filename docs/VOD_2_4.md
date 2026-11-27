# FPLAYER 2.4

Sürüm kodu: 12. Önceki oynatıcı/donma düzeltmeleri bu sürüme dahildir.

## Film ve dizi arama

Film veya dizi bölümünün üstündeki arama alanı, IPTV sağlayıcısından yüklenen adları ve kategorileri filtreler. Büyük/küçük harf ve Türkçe aksan farkları dikkate alınmaz. Birden fazla sözcükle daraltılabilir.

Kumandayla ilk içerik satırındayken **yukarı** tuşuna veya kumandanın **arama** tuşuna basarak alana gidilir. Ekran klavyesinde arama işlemi tamamlandığında ya da aşağı tuşuna basıldığında içeriklere dönülür. `×` aramayı temizler. Geri tuşu, bölüm listesinden dizi kataloğuna döner; katalogda önce sorguyu temizler, sonra tarayıcıyı kapatır.

Xtream dizi kataloğundaki ilk 12 dizi sınırı kaldırılmıştır. Tüm dizi adları yüklenir; yalnızca seçilen dizinin bölümleri istenir ve sezon sırasına göre gösterilir. Bu, arama kapsamını genişletirken açılışta her dizi için ayrı bölüm isteği yapılmasını önler.

Standart `/movie/` ve `/series/` adresleri içeren M3U kayıtları da film/dizi bölümlerine ayrılır. Sürüm yükseltildikten sonraki ilk açılışta katalog yenilenir.

## Kaldığın yerden devam et

- Film ve her dizi bölümü için ayrı izleme konumu kaydedilir; farklı listelerin kayıtları birbirine karışmaz.
- Aynı film/bölüm yeniden seçildiğinde otomatik olarak kayıtlı konumdan başlar. Kartın üst bilgi alanında **Qaldığın yerdən davam et / Continue watching** ve kayıtlı zaman görünür.
- Dizi açıldığında, mevcut sezon/bölüm listesinde kayıtlı en son izlenen bölüme odaklanılır.
- Konum her 10 saniyede; ayrıca duraklatma, içerik değiştirme, arka plana geçiş ve normal çıkışta kaydedilir. Uygulama işlemi aniden öldürülürse en son periyodik kayıt kullanılır.
- İlk 5 saniye ve kaynak hazırlanırken gelen geçici sıfır konumu eski kaydı silmez.
- Biten içeriğin kaydı temizlenir. Süresi bilinen içerikte hem en az %95 izlenmişse hem de en fazla 30 saniye kalmışsa tamamlanmış sayılır.
- En son izlenen 300 kayda kadar saklanır. Canlı TV kanallarına devam konumu uygulanmaz.
- Sağlayıcının kaydırmayı desteklemeyen bir VOD yayını, kayıtlı konuma gitmeyi desteklemeyebilir.

## Doğrulama

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleRelease --console=plain
```

Eklenen testler: ad/kategori araması ve Türkçe karakterler, tüm dizi kataloğunun yüklenmesi, seçilen dizinin sezon sırası, konum kayıt politikası ve liste ayrımı, diske yazma ve yeni okuyucudan geri alma, arama alanına yazma/temizleme, boş sonuçlar ve devam etiketi.

31 birim testi ve 13 Android testi geçti. Gerçek ExoPlayer ile 20. saniyeden başlayıp ilerlemeyi kaydetme, ekranı ve ViewModel'i yeniden oluşturma, sonraki oturumda son kayıtlı zamandan oynatmaya devam etme de doğrulandı. Bu test sırasında yakalanan ilk liste yerleşimi çakışması, otomatik kaydırmayı bir sonraki yerleşim turuna bırakarak düzeltildi.

IPTV sağlayıcısının gerçek yayınları ve fiziksel TV kutusu ayrıca denenmelidir.
