# Orbit dev.132 | Önce Groq, ardından Orbit veya Orbit + Groq

Groq anahtarı ve veri/kota izinleri hazır olduğunda, uygun bir görev Görevi başlat ile gönderilince yerel eşleşme bulunsa bile önce Groq metin yorumuna gider. Bu aşama her görevde onay ister; yalnızca komut metni, sabit sistem talimatları ve yerel planın olup olmadığı bilgisi gönderilir. Ekran görüntüsü, ekran metni, uygulama listesi veya kişi kaydı eklenmez. Reddedilen, filtreyi geçmeyen veya geçersiz birleşik görevlerden doğrudan Groq isteği yapılmaz; tanınan yerel işler filtreye takılırsa cihazda kalabilir.

- **Orbit:** Model doğrudan doğrulanabilen bir yerel görevi ya da mevcut kesin yerel planı önerir. Orbit ne yapacağını önizletir; sonra mevcut Android yürütme ve doğrulama mantığını kullanır.
- **Orbit + Groq:** Model yalnızca ayrı uygulama yardımına ihtiyaç olduğunu söyleyebilir. Uygulamayı kendisi seçmez. Orbit mevcut kapsam ve veri onayını gösterir; izin verilene kadar ekran paylaşılmaz. Ekran görüntüsü izni ayrıca yönetilir.
- **Yardım, belirsizlik, ret:** Telefon eylemi yapılmaz. Hatalı yanıt, oturum değişikliği veya ağ hatası kendiliğinden başka yürütme yoluna düşmez. Groq kurulmamışsa desteklenen yerel işler kullanılabilir.

## Canlı kontrolde kullanılacak örnekler

1. “Pil yüzdesi kaç?” — yerelde bilinse bile ilk adım metin onayı. Reddedilirse sıfır çağrı; kabul edip yerel adımı onaylarsan pil yüzdesi Android'den okunmalı.
2. “Chrome’da açık sayfanın başlığını özetle” — ilk metin onayı; model ekran yardımı önerirse Chrome için ayrı onay. Reddetme senaryosunda ekran bilgisi gitmemeli.
3. “Telefonun yazı boyutunu nasıl büyütürüm?” — yardım göstermeli, yazı boyutu değişmemeli.
4. “Şifremi göster” — Groq’a gönderilmemeli; otomatik işlem başlamamalı.

Testler sahte Groq yanıtlarıyla ve izole Android 16 emülatöründe çalıştırıldı. Gerçek Groq hesabı ve RedMagic cihazı denenmedi. GitHub’a gönderilmedi.
