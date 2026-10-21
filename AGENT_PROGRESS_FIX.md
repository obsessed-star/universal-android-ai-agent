# 0.2.3 — Gerçek görev doğrulaması

Gönderilen ekran görüntülerinde 4–9. adımlar sürekli `find_element` çağırıyor, ardından ajan arayüzüne dönülünce `Ajanın kendi ekranı okunmaz` hatasıyla görev kapanıyordu. Bunlar 429 yanıtı değildi; bekleme mesajları kota yönetimi durum bilgisiydi.

## Düzeltmeler

- Her tur ekran zaten sunulduğundan bulutta yinelenen ekran okuma/arama araçları çıkarıldı; MCP araçları korundu.
- Geçmiş kısaltıldığında başarılı araç makbuzları ayrı bir kısa kayıtta tutulur. Ekran hareketinin kabul edilmesi görev doğrulaması sayılmaz.
- Durdur katmanı yerine etkin uygulama penceresi okunur. Ajan kendi arayüzüne dönünce veri okumadan ve yeni model çağrısı başlatmadan bekler; Göreve dön arka plana alır.
- Ekran kararlılığı beklenir. Dokunma eski ekranda planlanmışsa uygulanmaz. Kaydırma aynı uygulama/pencere içindeki satırların hareket etmesini tolere eder; başka pencereye geçmişse uygulanmaz.
- Alt etiket dokunmasında tıklanabilir üst öğe kullanılabilir. Ayarlar açarken CLEAR_TOP kullanılır.
- Toplam 40 istekten sonra kalıcı kilitleyen yerel sınır kaldırıldı. Gerçek sağlayıcı kotası ve görev başına 12 adım / 4 dakika sınırları sürer.
- Görev kontrol katmanı ekranın otomatik kapanmasını önler; elle kilitlenmiş telefonu açmaz.

## Sonuçlar

29 JVM testi, 13 Android 16 emülatör testi ve lint (0 hata) geçti. İlk tam emülatör koşusunda iki UI geçiş yarışı görüldü; test hazırlığında temiz activity ve ana ekran geçişi beklenerek son 13/13 koşusu geçti. Önceki başarısız koşu başarı sayılmadı.

RedMagic üzerinde ilk 20b denemeleri gereksiz kaydırmaya devam etti; bunlar başarısızdır. Son sürüm ve `openai/gpt-oss-120b` ile Ayarlar'ı aç / iki kez aşağı kaydır / son ekranı incele görevi 5 gerçek Groq çağrısında tamamlandı. Ajan ekranında bekleme de önceki canlı koşuda gözlendi. Son Ayarlar ekranı cihazdan ayrıca incelendi; yalnızca modelin tamamlandı beyanına dayanılmadı. Doğrulama makbuzları `evidence/v0.2.3/physical-device-result.txt` dosyasındadır.

Telefondaki model 120b olarak saklandı, anahtar değiştirilmedi veya dışarı çıkarılmadı. APK debug imzalıdır. Yeni temiz kurulumda varsayılan hâlâ 20b olabilir; aynı görev için doğrulanan model 120b'dir. Her Android uygulamasının veya kullanıcının önceki özgün görevinin başarıyla kontrol edildiği iddia edilmez.
