# Orbit V3 geliştirme ve doğrulama raporu

- **Sürüm ve tarih** · 0.2.15-dev.63 · 10 Aralık 2026
- **Yerel uygulama commit’i** · `1e7a197` (`codex/orbit-v3`)

Bu sürümde Android Ayarlar akışları yerel olarak doğrulanıyor. Kullanıcı akışı kaydedip yeniden çalıştırabiliyor ve her adımın sonucunu görebiliyor. Erişim modu görev yürütülürken uygulanıyor ve oturum bitince Default Access’e dönüyor.

## Uygulanan değişiklikler

- **Yerel yürütme.** Orbit, uygun Android sistem bileşenini açıp ön plandaki uygulamayı ve sayfa başlığını doğruluyor. Genel, Ekran, Wi-Fi, Bluetooth, Depolama ve Uygulamalar rotaları mevcut. Bu rotalar API anahtarı gerektirmiyor.
- **Akış kaydı ve replay.** Doğrulanmış Ayarlar adımları kaydedilebiliyor, tekrar oynatılabiliyor, içe ve dışa aktarılabiliyor. Sürümlü akış dosyası yalnızca ad, kimlik ve desteklenen Ayarlar adımlarını içeriyor.
- **Oturum izinleri.** Default Access, Human-in-the-loop ve Full Access eylem yürütücüsünde uygulanıyor. Human-in-the-loop modunda kullanıcı önerilen Ayarlar hedefini değiştirebiliyor. Orbit alternatif hedefi doğruluyor ve özgün görevi kısmi sonuç olarak işaretliyor.
- **Kapsam ve gizlilik.** Bulut görevi kullanıcı tarafından seçilen uygulamayla sınırlı. Bilinen hassas ekranlar engelleniyor, bazı tanımlayıcılar sağlayıcıya giden veride maskeleniyor. Yerel çalışma geçmişi ve isteğe bağlı onay geri bildirimi uygulamadan incelenebiliyor.
- **Ürün hazırlığı.** Netlify uyumlu site taslağı, kurulum açıklamaları, mimari ve güvenlik belgeleri ile pilot planı hazırlandı. Site 390 ve 1280 piksel genişlikte yerel olarak kontrol edildi.

## Doğrulama sonuçları

| Kontrol | Sonuç |
| --- | --- |
| Dev.63 derlemesi | 426 JVM testi, dört hedefli Android emülatör testi ve lint geçti. |
| Android 16 emülatörü | Ekran Ayarları 20/20 ardışık çalıştı. Medyan 1,70 sn, P95 1,90 sn, 0 model isteği. |
| Kayıt ve tekrar oynatma | Ekran ve Wi-Fi adımları kaydedildi. İki adım emülatörde tekrar doğrulandı, 0 model isteği. |
| RedMagic 11 Air, Türkçe Android 16 | Dev.63 kuruldu. Ekran ve Wi-Fi ayrı ayrı doğrulandı, her biri 0 API isteği. Orbit’in görev başlangıcından doğrulamaya ölçtüğü süreler sırasıyla 350 ms ve 289 ms. |
| RedMagic üzerinde insan denetimi | Ekran önerisi Wi-Fi ile değiştirildi. Orbit onay bekledi, Wi-Fi’yi doğruladı ve ilk isteği kısmi sonuç olarak kaydetti. Oturum kapatılınca Default Access göründü. |
| Doğrudan Android intent karşılaştırması | Emülatörde 5/5, medyan 1,14 sn. Bu süre intent gönderiminden ekranın görünmesine kadar ölçüldü. Orbit ölçümü ayrıca komut gönderimi ve sonuç kaydını kapsıyor. |

RedMagic ilk denemelerde sayfaları açtı. Doğrulamanın geçmesi için cihazın başlık kaynağı ve Wi-Fi sayfasındaki «Kablosuz» başlığı eklendi. Sonraki testlerde iki rota da geçti.

## Açık kalan işler

- **Otomasyon kapsamı.** Ayarlar dışındaki uygulamalar için genel replay, ayrıntılı ekran ve öğe izin listeleri ile daha geniş cihaz ve arayüz matrisi açık.
- **Model değerlendirmesi.** Küçük ekran sınıflandırıcı, çevrimdışı deneyde ayrılmış 240 sentetik örnek üzerinde çalıştırıldı. Gerçek ekran doğrulaması, nesne algılama ve cihaz üzerindeki performans ölçümü bekliyor.
- **MLBB.** Elmas ve satın alma korumaları yerel testlere dahil. Canlı günlük ödül toplama doğrulanmadı. Moonton’un koşulları oyuna otomatik etkileşimi kısıtlıyor. [Moonton kullanım koşulları](https://mlbbesports.com/legal/terms)
- **Yayın ve pilot.** Site taslağı yerelde kontrol edildi. Netlify yayını, gerçek kullanıcı pilotu ve canlı bulut maliyeti karşılaştırması bekliyor.
