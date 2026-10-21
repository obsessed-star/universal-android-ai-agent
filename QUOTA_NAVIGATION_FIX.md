# 0.2.2 doğrulaması

- Kaydırma, dokunma ve uzun basma ek fiziksel onay istemez. Yazma/dosya ve ekran görüntüsü aktarımı onayları korunur.
- Groq istekleri sunucu kalan-token/sıfırlanma başlıkları ve en az 8 saniye aralık kullanır. Görev yeniden başlatıldığında aynı süreçteki bekleme korunur. 429 otomatik tekrarlanmaz, Retry-After kullanıcıya gösterilir.
- Yerel kip yalnızca açıkça istenen ayar ekranı gezinmesini kabul eder. Fotoğraf/duvar kâğıdı gibi desteklenmeyen görev telefonu Ayarlar'a yönlendirmez. Seçilen görev kipi hatırlanır.
- 25 JVM testi, lint (0 hata), 4 hedefli Android 16 emülatör testi geçti. Gezinme dokunması ve kaydırma onaysız tamamlandı, dosya yazma reddi eylemi iptal etti, desteklenmeyen yerel komut ekran değiştirmedi, yerel aç/doğrula/durdur geçti.
- RedMagic 11 Air üzerinde USB güncellemesi Success; paket sürümü 0.2.2 / code 4 doğrulandı. Servis denetimi enabled=true; connected=true; running=false. API anahtarı çıkarılmadı veya değiştirilmedi.
- Bu turda ücret/kota tüketmemek için canlı model isteği yapılmadı. Gerçek hesabın dakika/günlük kotası artırılmış değildir; fiziksel telefonda sonraki uçtan uca bulut görevi doğrulanmadı.

Kanıtlar: evidence/v0.2.2/. Groq sınır başlıkları: https://console.groq.com/docs/rate-limits
