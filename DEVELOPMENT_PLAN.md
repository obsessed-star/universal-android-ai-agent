# Karmaşık görevler için çalışma planı — 22 Ekim 2026

## Mevcut durum

84 JVM testi ve Android 16 emülatörde son tam turda 24/24 test geçti. Bunlar protokol ve cihaz araçlarını doğrular; Mobile Legends ödül görevinin başarısını doğrulamaz. Tüm ücretsiz ödüller hâlâ doğrulanmadı. Son canlı test günlük sağlayıcı kotasında durduruldu; telefon şu an bağlı değil. Yeni canlı çağrı yapılmayacak.

## Neden ilerleme yavaş kaldı?

- Çok geniş ödül görevi, tek bir gezinme hatasını ayırmadan tekrarlandı; kota tüketildi.
- Görsel model sekme/karakter kimliğini bazen yanlış yorumladı. Planlayıcı bu yoruma gereğinden fazla güvendi.
- Kabul edilmiş dokunuş, değişen OCR kimliği veya alt görev metni gerçek ilerleme göstergesi değildir.
- Protokol testleri geçerken görev başarısı eksik kaldı. Bu iki sonuç ayrı raporlanmalı.

## Sıra ve kabul ölçütleri

1. **Çevrimdışı başarısızlık örnekleri.** Kişisel görüntüleri yayımlamadan anonim ekran durumları oluştur: yanlış sekme, kapalı/gri ödül, açılır pencere, etkisiz dokunuş, görüntü/OCR uyuşmazlığı ve kota sonrası eski ekran. Her örnek, yanlış eylemin veya yanlış başarı kararının reddedildiğini sınamalı. Sabit koordinatı ezberleten test yazılmamalı. Durum: henüz yapılmadı.
2. **Plan ve ilerleme denetimi.** Her alt görev için başlangıç durumu, beklenen sonuç, gözlenen kanıt ve açık kalan iş ayrı tutulmalı. Modelin önerdiği plan bağımsız kanıt sayılmamalı. İki etkisiz eylemden sonra aynı yolu tekrarlamak yerine farklı görünür kontrol denenmeli veya gerekçeli durulmalı. Ekran/alt görev değişmeden OCR kimliği değişmesi ilerleme sayılmamalı. Mevcut korumalar var; kalan açıklar örneklerle gösterilip düzeltilecek.
3. **Tek dar canlı görev.** Telefon ve kota uygun olduğunda bir etkinlikte tek ücretsiz ödül/tek alt panel seç. En fazla 12 model isteği veya 3 dakika; önce dolan sınırda dur. Görsel analiz ve planlama ayrı istek sayılır. Önce/sonra ödül durumu veya envanter değişimiyle doğrula. Üç bağımsız başarılı deneme görülmeden geniş ödül taramasına geçme. Durum: bekliyor; bu belge çalışma zamanı sınırlarını değiştirmez.
4. **Genişletme.** Önce aynı etkinliğin bütün uygun ödülleri, sonra farklı etkinlik ve günlük ödüller. Her alan: doğrulandı / uygun değil / erişilemedi / belirsiz. Belirsiz veya erişilemeyen alan varken “tüm ödüller alındı” sonucu yasak. Sonra alarm kurma, zil sesi ve ses düzeyi görevleri aynı kanıt yaklaşımıyla test edilecek. Durum: bekliyor.
5. **Hız ölçümü.** Aynı başlangıç durumu ve görevde toplam süre, API süresi, kota beklemesi, model isteği, etkisiz eylem ve doğrulanmış alt görev sayısını ölç. Doğruluk iyileşmeden hızlı sürüm iddiası yapılmayacak. Kota maliyetini artıran ikinci model çağrısı ancak ölçülen başarı kazancı varsa korunacak. Durum: karşılaştırmalı ölçüm yok.

## Deneme ve yayın disiplini

- Tek seferde bir hata varsayımı değiştir; başarısızlığın kaydı, düzeltme ve hedef test sonucu birlikte değerlendirilsin.
- Kota hatasından sonra uzun kör tekrar başlatma. Kullanıcının yeni anahtar edinmesini veya telefonla sürekli ilgilenmesini başarı şartına dönüştürme.
- Davet reddinde yalnız kullanıcının izin verdiği “Üzgünüm, şu anda müsait değilim.” yanıtı kapsam dahilinde. Gönderildiği henüz doğrulanmadı.
- Kaynak/APK yayını ile gerçek görev başarısını ayrı bildir. Test sayısı, yayın sayısı veya adım sayısı görev başarısı yerine geçmez.
- Kısa durum raporu: hangi somut hata düzeldi, hangi sonuç gerçekten doğrulandı, sıradaki tek test ve engel.
