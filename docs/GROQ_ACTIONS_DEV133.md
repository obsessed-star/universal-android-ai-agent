# Orbit dev.133 | Yazılı komutlar

- Groq metin yorumunda ayar ekranları, depolama, ana ekran, alarm, kamera, galeri, kişiler; parlaklık, telefon yazısı, Chrome metni, klavye ve medya sesi için sınırlandırılmış eylemler eklendi.
- Chrome arama ve sayfada bul metni modelden alınmaz; yalnızca Orbit'in açıkça yazılmış komuttan çıkardığı doğrulanmış metin kullanılır. Normal onay akışları geçerlidir. Yeni bir uygulama seçme yetkisi verilmedi.
- Kibar başlangıç ve bitiş sözleri bilinen tek komutu listeye dönüştürmez. Açık çoklu komut ve olumsuz istek denetimleri korunur.
- MHRS ve tahlil yardımı cihaz içinde açıklanır. Randevu alınmaz, sağlık bilgisi okunmaz. WhatsApp ve zil sesi yardım soruları eyleme dönüştürülmez. Hazır eylem düğmelerinde ayrı emir cümleleri kullanılır.

## Doğrulama kapsamı

- 650 JVM testi başarılı; lint 0 hata ve 40 uyarı. Android 16 emülatöründe dört arayüz testi geçti: erişilebilirlik, yazı boyutu yardımı, hassas yardım ve Groq onay reddi. Baseline 36 görev / 720 sentetik ifade çevrimdışı değerlendirilir.
- İlk canlı örneklem: eski sürümde kullanılan iki yazımla tekrar seçilen 30 örnekte 28 beklenen eylem niyeti ve 2 beklenen yardım. Aynı 30 örneğin dev.132 sonuçlarında 4 doğru eylem niyeti vardı. HTTP/model sınıflandırması, telefonda görevin başarıyla yapılması değildir.
- İlk partiden sonra 3 günlük istek kaldı; kalan uygun örnekler bu raporda doğrulanmış sayılmaz. MHRS/tahlil örnekleri Groq'a gönderilmez.
- RedMagic ve gerçek Chrome/Gboard etkileşimi bu sürüm için uçtan uca doğrulanmadı.
