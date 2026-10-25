# Orbit 0.2.15-dev.12 — 25 Ekim 2026 canlı doğrulama

Hedef: yalnız `Git MLBBdeki günlük görevleri topla.` komutuyla bütün alınabilir ücretsiz günlük/etkinlik ödüllerini keşfetmek ve toplamak. Henüz kabul edilmedi; başka oyunlarda ve alarm/ses görevlerinde genel başarı iddia edilmez.

## Doğrulanmış ilerleme

- dev.6 kısa komut denemesinde yerel Hepsini Al işlemi yürütüldü. Layla puanı 560'tan 640'a çıktı (+80); son ekran kanıtı Layla-640-puan.png. Bu deneme geliştirici metin öncelikli modundaydı. Bütün etkinliklerin toplandığı anlamına gelmez. Otomatik makbuz defteri bu puan artışını henüz yakalamıyor.
- Normal akışta Nana/Karnaval görev paneli gözlendi: Sv.31,3120/3200; görünür satırlar işaretli, Hepsini Al gri. Eski Sv.27 görüntüsü farklı bir önceki denemeye aittir; bu son koşuya kesin +EXP miktarı atfedilmez. 28/29/30 kademeleri üzerinde işaret görülmedi; alınmış sayılmaz.
- dev.12 normal 120B denemesinde aynı toplu düğmenin tekrar seçimi yürütme katmanında engellendi. Ancak görüntü modeli önce geçersiz JSON, sonra görüntü sınırı dışı koordinat verdi; görev tamamlanmadan durdu (1250 toplam sayaç). Kapsam defteri catalogAudited=false; yeni makbuz boş.
- Test kurulumunda takılı görev çekmecesinden Android Geri ve görünür uygulama geri oku ile üst etkinlik seçicisine çıkıldı. Bu geliştirici gezinmesidir; ajanın kendi başarısı sayılmaz. Ödül simgelerine geliştirici dokunuşu yapılmadı.
- Güncel APK telefona kurulu: versionCode28, versionName0.2.15-dev.12. Kurulu base.apk ile teslim APK SHA-256 eşleşiyor: aaefb1065aa495be1991bfe697a8f83c9d27ceb81bb5162007346741a33095d0.

## Kaynak değişiklikleri

- Açık toplu alma başlığı + gerçek görev paneli + tamamlanmış sayaç için tek sınırlı alma denemesi. OCR metni enabled/claimed kanıtı sayılmaz; yeni puan/makbuz ayrıca gözlenmelidir. Yerel ve planlayıcı aynı panel düğmesini tekrar çalıştıramaz. Bilinen devre dışı native kontroller reddedilir. Harcama/davet/gönderim kontrolleri korunur.
- Ödül akışında okunabilir menü gezinmesi normal kullanımda metinden planlanır; belirsiz simge, onay sahnesi ve etkisiz eylem hâlâ onaylı güncel görüntü ister. Hızlanmanın tüm görev süresine etkisi henüz ölçülmedi.
- Görüntü modeline planlayıcının özgün ekran koordinatı ve araç çağrısı talimatları iletilmez. Yeniden gözlemde düşünme kapalı, en çok1 kontrol; normal yakın/tam görüntüde3/6 kontrol, kısa etiket şeması. Eksik veya sınır dışı çıktı uygulanmaz.
- Salt okunur kapsam kanıtı, eski OCR kimliğinin tam metni güncel ekranda benzersiz hâlâ görünüyorsa yeniden bağlanabilir; kaybolan/belirsiz metin reddedilir. Bu yol hiçbir dokunuşa izin vermez.
- Hepsini Al/Claim All gibi işlem başlıkları alan adı olamaz. Modelin görünür etkinlikleri önceden sıraya kaydetmesi, sekmeleri/liste sonlarını kontrol edip diğer etkinliğe geçmesi istenir. Bu talimatın bütün oyunlarda doğru uygulanması henüz doğrulanmadı.
- Araç türü hataları artık beklenen türü ve hassas veri içermeyen gerçek tür/array uzunluğunu bildirir.

## Kontroller

247/247 JVM testi; testDebugUnitTest, assembleDebug, lintDebug başarılı. Bunlar canlı bütün-oyun kabulü değildir. Telefonun son okunan parlaklık94,medya70,alarm14,zil/bildirim0 değerleri başlangıçla aynı; yeni alarm/ses görevi yürütülmedi.

Son 20B karşılaştırma denemesi de Qwen gözleminde iki geçersiz JSON yanıtıyla durdu (1257 toplam sayaç). Yeni ödül makbuzu yok; catalogAudited=false. Son running=false doğrulandı. Deneme sonrasında kayıtlı model tekrar openai/gpt-oss-120b olarak geri seçildi. Bütün MLBB etkinlikleri, diğer oyunlar ve genel telefon işleri açık kabul maddeleridir. Yeni genel GitHub APK sürümü yayımlanmadı.

