# 0.2.0 Groq güncellemesi — 21 Ekim 2026

- Kullanıcı anahtarının `console.groq.com` üzerinden alındığını doğruladı. Önceki sürüm xAI Responses API için yazılmıştı; servisler aynı değildir.
- Groq Chat Completions, sağlayıcı seçimi, ayrı anahtar/model/onay saklama, model erişim listesi ve kısa gözlem/geçmiş dönüştürücüsü eklendi.
- `assembleDebug`, **22 JVM testi**, `lintDebug`: başarılı. Lint 0 hata; uyarılar ayrıca kanıt dosyasında saklanır.
- İlk Groq güncellemesi RedMagic 11 Air'e veriler korunarak USB üzerinden kuruldu; telefon içindeki kayıtlı anahtarla sabit, kişisel veri içermeyen tek model isteği gönderildi. Model için **404 / model_not_found** döndü. Anahtar dışarı çıkarılmadı.
- Bunun üzerine model erişim listesi kontrolü ve yalnızca listede bulunan belgelenmiş araç modeli seçimi eklendi. Son paket derlendi; güncelleme sırasında USB bağlantısı kesildi. Kullanıcı ardından sorunun çözüldüğünü bildirdi. Son paketin telefona kurulduğu ve son başarılı canlı bağlantı sonucu geliştirici tarafından ayrıca doğrulanmadı.
- Bu sürümde **10 otomatik Android testi de geçti** (`groq-device-tests-final.log`). İlk emülatör koşusunda servis ilk foreground açılıştan önce bağlanmadı; test hazırlığına ilk activity açılışı eklendi. Ardından testin sihirbaz durumunu taşıdığı görüldü; test başlangıcında kurulumun tamamlanmış olması sağlandı. Son koşu 10/10 geçti. Bu hazırlıklar yalnızca test emülatörüne uygulanır.
- Canlı Groq → çok adımlı telefon kontrolünün tamamlandığı iddia edilmez.

Tanı receiver'ı yalnızca debug kaynak setindedir; `android.permission.DUMP` gerektirir. APK'da sabit API anahtarı yoktur. Canlı testte ekran görüntüsü veya gerçek cihaz bilgisi gönderilmedi.
