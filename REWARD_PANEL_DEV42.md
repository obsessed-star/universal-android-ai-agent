# Orbit dev.42 — görev paneli kapanışı

28 Ekim 2026 — 0.2.15-dev.42, versionCode 58.

## Uygulanan çözüm

Android Geri yerine, tanınan görev çekmecesinin dışındaki metin/kontrol içermeyen alana yerel kapatma hareketi eklendi. Noktalar güncel panel sınırlarından hesaplanır; oyun adına veya kayıtlı ekran koordinatına bağlı değildir. Mevcut piksel tutarlılığı eşiği korunur: hareketli bir nokta yerine başka uygun boş nokta aranır. En fazla üç dokunmasız yerel yeniden kontrol yapılır; güvenilir nokta yoksa görsel incelemeye geçilir.

İşlemden hemen önce uygulama, pencere, ekran boyutu, kilit durumu, alan geometrisi, yerel pikseller ve kısıtlı ekranlar yeniden kontrol edilir. Davet, özel metin alanı, onay penceresi veya bilinen kontrollerin üstüne dokunulmaz. Kapanış ayrı bir ekran gözlemiyle doğrulanır: görev paneli gitmiş ve etkinlik menüsü geri gelmiş olmalıdır. Bu gezinme, ödül makbuzu veya bütün alanların tamamlandığı kanıtı sayılmaz. Yerel hata sonrası aynı dokunuş tekrarlanmaz.

Kök etkinlik ekranında da sol menü başlıkları kanıt enumundan çıkarılır. İçerik kanıtı yoksa sınırsız bir denetim aracı sunulmaz. Geliştirici testinde sıfır model isteği sınırı desteklenir; normal kullanıcı görevlerinin varsayılan sınırı değişmez. Salt okunur panel tanılaması ağ isteği veya dokunuş yapmaz.

## Doğrulama ve sınırlar

315 JVM testi, assembleDebug ve lintDebug geçti. Gerçek cihazda Orbit'in görev panelini kapatıp ana etkinlik menüsüne döndüğü 09:55:20–09:55:21 kayıtları ve ekran görüntüsüyle doğrulandı. Bu kapatma işlemi 0 model isteği kullandı. İlk nokta hareketli bulunduğunda diğer boş noktaların aranması, katı piksel eşiğini gevşetmeden bu kapanışı mümkün kıldı.

Daha geniş tarama hâlâ tamamlanmadı: model kanıt kimlikleri/alan değerlendirmelerinde hata üretebiliyor. Sonraki sınırlı canlı koşu iki geçersiz kanıt çıktısında eksik olarak durdu. Yeni ödül alımı bu dev.42 testlerinde doğrulanmadı. Tüm kırmızı noktaların kaybolduğu veya bütün ücretsiz ödüllerin toplandığı iddia edilmez. Toplam uçtan uca hız/token tasarrufu yüzdesi ölçülmedi; yalnızca yerel kapatma adımının API kullanmadığı doğrulandı.

Son APK 28 Ekimde telefona kuruldu. Yeniden kontrol sırasında maç daveti ön plandaydı; davete yanıt verilmedi ve yeni harcama/maç işlemi yapılmadı. Sıfır istekli test seçeneği debug arayüzüne eklendi, fakat bu son davet ekranında panel kapanışı yeniden denenmedi. İlk doğrulanmış otomatik kapanış yukarıdaki ayrı koşuya aittir.
