# 0.2.1 — Görevi başlat düğmesi

RedMagic 11 Air / Android 16 üzerinde kullanıcı, Erişilebilirlik ekranında “Bu hizmet hatalı çalışıyor” uyarısı bildirdi. Android servis listesinin çökmüş hizmetler bölümünde Universal Agent vardı. Süreç çıkış kayıtlarında görev kaldırma ve önceki güncellemeler görüldü; incelenen kayıtlarda Java çökme istisnası bulunmadı. Bu veriler OEM pil yönetiminin kesin kök neden olduğunu kanıtlamaz.

## Değişiklik

- Servis yokken başlatma düğmesi tıklanabilir; görevi çalıştırmak yerine açıklama ve sistem ayarlarına geçiş sunar.
- Activity öne geldiğinde gerçek servis referansından bağlantı durumu yenilenir.
- Bağlantı kapandığında `onUnbind` durumu temizler. Eski servis örneğinin gecikmiş kapanışı yeni bağlantıyı ve görevi durdurmaz.
- Boş komut ve çalışan görev için düğmenin neden kullanılamadığı açıklanır.
- Debug geliştirici tanısında yalnızca DUMP yetkisiyle erişilen `CONTROL_STATUS` etkin/bağlı/çalışıyor boole değerlerini verir; ekran veya anahtar vermez.

## Fiziksel cihaz doğrulaması

0.2.1 telefona veriler korunarak USB üzerinden kuruldu (`Success`) ve activity açıldı. İlk kontrol `enabled=true; connected=false; running=false`, servis bağlandıktan sonraki kontrol `enabled=true; connected=true; running=false` döndürdü. Gerçek ekranda başlatma düğmesi aktif ve yerel Ayarlar açma sonucu doğrulanmış görünüyordu. Kullanıcı komut yazarken ekrana müdahale edilmedi. Bu kontrolde model API isteği yapılmadı. Play Protect ayarları değiştirilmedi; hizmet ADB ile otomatik açılmadı.

## Otomatik doğrulama

- 22 JVM testi geçti; lint 0 hata.
- İlk cihaz koşusu emülatörün API seviyesini okuyamadığı için başlayamadı (`Unknown API Level`); bu uygulama testi başarısı olarak sayılmadı.
- Emülatör yeniden başlatıldıktan sonra bağlantısız başlatma ve yerel ajan başlat/doğrula/durdur senaryoları geçti (`work/start-fix-regressions-final.log`). 0.2.2 yerel görev regresyonu da geçti; kanıt `evidence/v0.2.2/` altında.

Uygulamanın başka üreticilerin arka plan/pil kısıtlamalarını aşacağı iddia edilmez. Hizmet tekrar durursa kullanıcı sistem ekranında yeniden etkinleştirmeli ve ilgili uygulamanın arka plan çalışma tercihini kontrol etmelidir.
