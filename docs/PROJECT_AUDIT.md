# Orbit V3 başlangıç denetimi

10 Aralık 2026, başlangıç commit'i: 1b77a51. Android/JVM: 413 test geçti, 57 test sınıfı, 0 hata veya atlama. Bu ölçüm fiziksel cihaz davranışını kapsamaz.

| Önem | Başlangıç bulgusu | Bu dalın kapsamı |
| --- | --- | --- |
| Kritik | Satın alma ve elmas alımı önlenmelidir. Mevcut korumalar büyük ölçüde ekran sinyallerine bağlıdır. Bu incelemede canlı bir atlatma doğrulanmadı. | Mevcut CheckoutGuard ve FreeRewardGuard korunur. MLBB kapsam sabitlemesi eylem sırasında da uygulanır. |
| Yüksek | Oturum bazlı yetki ve mod iptali yoktu. Denetim kapısı yalnızca bazı hassas araçlara uygulanıyordu. | Bellekte oturum ve eylem yetkisi, araç çağrılarında ortak kontrol, açık oturum bitirme. |
| Yüksek | Android Ayarlar başarısı paket adına kısmi eşleşmeyle işaretleniyordu. | Sistem handler'ı ve hedef ekran başlığı doğrulanır. |
| Orta | Bulut açıkken desteklenen Ayarlar komutu da sağlayıcıya yöneliyordu. | Desteklenen komutlar yerelde öncelikli, bulut istekleri sınırlı. |
| Orta | İzinli ekran/öğe kapsamı tüm serbest metin görevleri için tanımlı değil. OCR güvenliği ve cihazlar arası davranış doğrudan ölçülmedi. | Mevcut kontroller korunur. Daha geniş destek açık risk olarak izlenir. |
| Düşük | Cihaz matrisi ve tekrar edilebilir ölçüm kaydı yetersizdi. | Benchmark kaydı ve kalan kabul ölçümleri belgelenir. |

Mevcut temel Kotlin/Compose, Android AccessibilityService, UI ağacı ve yerel OCR, isteğe bağlı görüntü aktarımı, sağlayıcı adaptörleri ve yerel ödül yönlendirmesidir. İlk hedef iş akışı kontrollü Android Ayarlar navigasyonudur.

Geliştirme bilgisayarı AMD Ryzen 5 240, 23.29 GiB RAM, RTX 5050 Laptop (8,151 MiB VRAM). Bu donanım tespiti çıkarım veya eğitim performans ölçümü içermez.
