# Universal Android AI Agent

Türkçe arayüzlü, Android 11+ için yerel Kotlin/Jetpack Compose uygulaması. Root, Termux, masaüstü sunucu ve cihazda ADB gerektirmez. İlk sürüm 0.1.0'dır; her uygulamayı veya oyunu kontrol etme garantisi yoktur.

## Kurulum ve ilk deneme

**RedMagic 11 Air kurulum notu (21 Ekim 2026):** Tarayıcıdan indirilen APK, Play Protect'in hassas izin korumasıyla engellendi. Kullanıcının yetkilendirdiği USB geliştirici bağlantısında aynı APK `adb install -r UniversalAndroidAgent-debug.apk` ile başarıyla kuruldu ve açıldı. Koruma ayarları değiştirilmedi. Bu, her cihazdaki engelin kalkacağı garantisi değildir. USB/ADB yalnızca bu geliştirici kurulumu için kullanıldı; uygulamanın normal çalışmasında bilgisayar gerekmez. İşlem sonrası USB hata ayıklamayı kapatabilirsiniz. [Android resmî ADB kılavuzu](https://developer.android.com/tools/adb), [Play Protect açıklaması](https://developers.google.com/android/play-protect/warning-dev-guidance).

1. Releases bölümündeki `UniversalAndroidAgent-debug.apk` dosyasını telefona indirin. Debug imzalı geliştirme sürümüdür. Android'in sunduğu kurulum izin akışını kullanın.
2. Kurulum sihirbazını izleyin. Ayarlar → Erişilebilirlik bölümünden **Universal Agent • Telefon kontrolü** servisini kendiniz açın. Dışarıdan kurulumlarda Android ek kısıtlanmış ayar adımı gösterebilir. Sistem korumalarını atlatmayın.
3. Durdurma bildirimi iznini verin. Görev sırasında ekranın üstünde ayrıca **■ Durdur** kontrolü gösterilir.
4. İlk deneme: **Yerel kontrol** seçili halde “Telefonun ayarlarını aç.” → **Görevi başlat**. Bu kip API kullanmaz; ayarlar ekranının önde olduğunu UI ağacından doğrular. Bluetooth, Wi-Fi, ekran ve depolama ekranlarını da açabilir. “Karanlık modu aç” yerel kipte yalnızca ekran ayarlarını açar; modu değiştirdiğini iddia etmez.
5. Genel görevler için **Ayarlar** sekmesinden **xAI** anahtarınızı girip güvenli kaydedin. Anahtar Groq anahtarı değildir. Anahtar kaynak koduna, APK'ya veya loglara gömülmez.
6. Modeli seçin; **Modelleri getir** hesabın erişebildiği `/v1/models` listesini getirir. Listede olmak görüntü ve araç desteği garantisi değildir. Varsayılan `grok-4.7`, 21 Ekim 2026'da resmî model/görüntü/araç belgelerinden doğrulandı. Model düzenlenebilir. Seçtiğiniz modelin hesabınızdaki izinleri değişebilir.
7. Veri aktarımı ve harcama ayarlarını okuyup onaylayın. **Bağlantıyı test et** gerçek `/v1/responses` isteğiyle zorunlu `get_device_info` araç çağrısı bekler. Bu test bir API isteği tüketir. Görüntü yeteneği canlı test edilmez; görevde ekran görüntüsü gerektiğinde sınanır.
8. **Grok ajanı** kipinde komut verin. Her görevin başlangıcında xAI veri aktarımı/maliyet onayı gösterilir. Görüntü, dokunma, yazma, dosya oluşturma/açma/ad değiştirme için ayrı fiziksel işlem onayı çıkar. Ekranı inceleyip yalnızca istediğiniz işlemi onaylayın.
9. Dosya araçları için **Ayarlar → Dosya klasörü seç (SAF)** ile bir klasör seçin. İndirilen dosyaları görmek için sistemin izin verdiği bir alt klasörü seçin. Sistem, Downloads köküne izin vermeyebilir.

## Ücretsiz kullanım sınırı

Uygulama veya kütüphaneler için abonelik/sunucu gerekmiyor. **xAI API genel olarak ücretli bir API'dir.** Hesabınızdaki promosyon hakkının ücretsiz ve geçerli olduğunu uygulama güvenilir biçimde ölçemez; ücretsiz kullanım garantisi vermez. Ücretsiz koşulunuz korunamıyorsa Grok kipini açmayın; yerel denemeyi kullanın.

[xAI API Billing](https://docs.x.ai/console/billing) ve [API Billing FAQ](https://docs.x.ai/developers/faq/billing): Console'da takımınızın Billing ayarlarında **invoiced spending limit = $0** olduğunu ve **otomatik kredi yüklemenin kapalı** olduğunu kontrol edin. Uygulama bu ayarları değiştirmez, kredi satın almaz ve ücretli yedek sağlayıcıya geçmez. Önceden satın alınmış bakiye tüketilebilir. Bu ayarlar hesap ve arayüz değişikliklerine tabidir; API konsolunu X/Grok sohbet aboneliğiyle karıştırmayın.

402, 429 ve diğer API hatalarında otomatik tekrar yapılmaz. 429 ücretsiz hakkın bittiğini kesin olarak göstermez; hız sınırı da olabilir. Yerel 40 istek sınırı yeniden kuruluma/veri silmeye kadar sayar; mali koruma veya gerçek bakiye değildir. Bir görev en çok 12 model adımı ve 4 dakika sürer. Onay bekleme süresi 45 saniyedir.

## Gerçek yetenekler

- Erişilebilir UI ağacı: metin/açıklama, dinamik öğe kimliği, sınırlar, tıklanabilirlik, kaydırılabilirlik. En fazla 180 görünür öğe, 24 seviye.
- Dokunma, uzun basma, kaydırma, şifre olmayan düzenlenebilir alana yazma; geri, ana ekran, uygulama başlatma ve ayar ekranları.
- Android 11+ `AccessibilityService.takeScreenshot`: kullanıcı onayı, en fazla 960 piksel uzun kenar, JPEG %65; değişmeyen görüntüyü yeniden göndermez. MediaProjection veya kamera/mikrofon izni yoktur.
- OBSERVE → THINK → ACT → VERIFY döngüsü. Eylemin kabul edilmesi görev başarısı sayılmaz. Grok'un son değerlendirmesi arayüzde “Grok değerlendirmesi” olarak etiketlenir; semantik doğruluk garantisi yoktur. Yerel ayar açma ve belge yazma ayrı gerçek durum kontrollerine sahiptir.
- SAF klasöründe dosya listeleme/arama, yeni UTF-8 belge kaydetme ve geri okuyarak doğrulama, uygun uygulamada açma, ad değiştirme. Üzerine yazma veya dosya silme aracı yoktur.
- Keystore AES-GCM ile anahtar saklama, ağda HTTPS; yalnızca localhost için HTTP istisnası.
- Aynı kontrol katmanına bağlanan isteğe bağlı yerel MCP Streamable HTTP/JSON-RPC adaptörü.

## Güvenlik ve izinler

**Erişilebilirlik** çok geniş bir yetkidir: uygulamalarınızı görebilir/kontrol edebilir. Yalnızca bu yetkiyi bilerek verin. Servis olayları pasif ekran geçmişi olarak kaydedilmez; yalnızca başlatılan görev veya açık MCP oturumu gözlem yapar. Yine de açık MCP oturumunda token sahibi yerel istemci ekranı okuyabilir. Kullanım sonrası kapatın.

Şifre alanları ve düzenlenebilir alan değerleri gözlemlerden çıkarılır; şifre alanı olan ekranın görüntüsü reddedilir, düzenlenebilir alanlar görüntüde siyaha boyanır. UI ağacında temsil edilmeyen/canvas üzerindeki kişisel veriler otomatik olarak tespit edilemeyebilir. Görüntüyü ve hedef uygulamayı onaylamadan kontrol edin. Kimlik doğrulama, banka ve ödeme ekranları için kullanmayın. Korunan ekranlar zorlanmaz. Telefon kilitliyken çalışmaz.

Her dokunma/yazma için fiziksel onay, duyarlı işlemleri modelin sınıflandırmasına bırakmadan uygulanır. Ajan kendi arayüzüne araçlarla erişemez; izin, anahtar ve onay arayüzünü otomatik kabul edemez. Onay sırasında ekran değişirse eylem reddedilir. Reddetmek görevi durdurur. Başlayan bir işletim sistemi hareketi durdurma anında geri alınamaz (en fazla 1.5 saniye); sonraki adımlar iptal edilir.

**Internet** yalnızca xAI istemcisi ve isteğe bağlı yerel MCP için. **Bildirim** görev durdurma için. **SAF** yalnızca seçilen klasöre kullanıcı tarafından verilen erişimdir; tüm dosyalar izni yoktur. Kamera, mikrofon, SMS, root veya yönetici izni istenmez.

Anahtar ve MCP token ekranları `FLAG_SECURE` ile korunur; varsayılan Android yedekleme kapalıdır. İşlem geçmişi bellektedir, uygulama süreci bitince silinir. “Anahtarı ve yerel ayarları sil” saklı anahtarı/tercihleri siler. Kaldırma uygulamanın özel verilerini siler; seçtiğiniz klasördeki belgeleri silmez. MCP token kopyalama kullanılırsa pano OS/diğer yetkili uygulamalar tarafından okunabilir; oturumu kapatmak tokenı geçersiz yapar.

## MCP kullanımı

**Araçlar → MCP oturumu aç** ve erişim açıklamasını onaylayın. Yalnızca telefondaki `127.0.0.1:8766/mcp` dinlenir. Token her oturumda 256 bit rastgele üretilir, diske yazılmaz. İnternete tünel yoktur. Yerel istemciye endpoint ve `Authorization: Bearer TOKEN` başlığını verin. `Origin` varsa yalnızca localhost:8766 kabul edilir. `Host` doğrulanır. İstek boyutu 64 KiB ile sınırlıdır, aynı anda bir araç çağrılır. Grok çalışırken MCP kontrol çağrıları reddedilir. MCP'yi kapatmak devam eden MCP çağrısını iptal eder.

Protokol: `2025-11-25`; `initialize`, `notifications/initialized`, `ping`, `tools/list`, `tools/call`; HTTP POST JSON yanıtı, bildirime 202. SSE akışı kullanılmadığından GET 405 döner. Stateless olduğundan DELETE 405 döner. Kaynaklar/prompts/subscriptions/session resumption uygulanmaz. Android uyumsuz masaüstü SDK bağımlılığından kaçınan dar bir yerel adaptördür; tam MCP uygunluk sertifikası iddia edilmez. Resmî referans: [MCP transports](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports).

```json
{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"local-client","version":"1"}}}
```

```json
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"open_settings","arguments":{"section":"bluetooth"}}}
```

Araçların açıklamaları ve JSON şemaları `tools/list` ile alınır; tek kaynak `tools/ToolCatalog.kt` dosyasıdır. Sonuç `{ok:true,...}` veya `{ok:false,error:...}`; MCP `content` ve `isError` alanına sarar. Doğrulanmamış eylemler `verified:false`, doğrulanan belge yazımı `verified:true` döndürür. Parametre, izin, kilit, onay, dosya erişimi, API ve sistem hataları görev geçmişinde gösterilir. İstemci dış cihazdaysa localhost'a doğrudan erişemez; dış erişim bu sürümde geliştirilmemiştir.

## Kaynaktan derleme

JDK 17, Android SDK platform 36 ve build-tools 36.0.0 kurun. Android Studio SDK Manager kullanılabilir. SDK yolunu `local.properties` içine `sdk.dir=C:/.../Android/Sdk` şeklinde yazın veya ANDROID_HOME ayarlayın. Windows'ta yolları ileri eğik çizgiyle yazın. Gradle Wrapper 9.3.1, AGP 9.1.0, AGP yerleşik Kotlin 2.2.10, Compose compiler 2.2.10 ve SDK 36 ile uyumlu Compose BOM 2025.10.01 kullanılır.

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
# Bağlı test cihazı/emülatör varsa; kişisel telefon kullanmayın:
.\gradlew.bat connectedDebugAndroidTest
```

Linux/macOS: `chmod +x gradlew && ./gradlew assembleDebug`. APK `app/build/outputs/apk/debug/app-debug.apk` altında oluşur. Teslim adı: `dist/UniversalAndroidAgent-debug.apk`. `scripts/package.ps1` build/test/lint sonrası bu adı oluşturur. Android üzerinde cihaz testleri kişisel erişilebilirlik ayarını değiştirir; yalnızca ayrılmış emülatörde çalıştırın.

Paket: `com.universal.agent`; minSdk 30 (Android 11), targetSdk/compileSdk 36. Üretici ROM'ları veya erişilemeyen özel canvas ekranlarında sınırlamalar vardır. Jetpack Compose, Material 3, coroutines, DocumentFile, OkHttp, JUnit, AndroidX Test ve UIAutomator kullanılır. Model sağlayıcısı `AiProvider` arayüzüyle ayrıdır. `LocalModelProvider` açıkça uygulanmamış genişletme noktasıdır; cihazda yerel model içermez. Termux entegrasyonu, gerçek zamanlı oyun, PDF üretme ve genel tüm depolama tarama yoktur. PDF dosyasını izinli klasörde bulma/açma desteklenir; metin belgesi üretimi UTF-8 `.txt` içindir.

## Release imzalama ve sonraki geliştirmeler

Bu APK debug imzalıdır. Üretim için Android Studio **Generate Signed Bundle / APK** ile kendi upload keystore'unuzu oluşturun; özel anahtarı/passwordleri bu depoya koymayın. Aynı uygulamanın güncellemeleri aynı imzayı gerektirir. Önce gerçek telefon testleri, üretici uyumluluğu ve güvenlik incelemesi yapın. Play dağıtımı için erişilebilirlik politika beyanı ve mağazanın güncel kuralları ayrıca değerlendirilmelidir; mağaza kabulü garantisi yoktur.

İleri aşamalar: seçilebilir cihaz üstü model motoru, görüntü önizlemeli bölge onayı, OEM test matrisi, erişilebilirlik dışı canvas hedefleme, MCP resmî SDK ile istemci birlikte çalışabilirlik testleri, daha iyi görev sonu doğrulama ve yalnızca sıra tabanlı oyun adaptörü.

## Kaynaklar ve test kanıtları

- [xAI model listesi](https://docs.x.ai/developers/models)
- [Responses araç çağrıları](https://docs.x.ai/developers/tools/function-calling)
- [Görüntü girdisi](https://docs.x.ai/developers/model-capabilities/images/understanding)
- [Android AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)
- Kabul testlerinin gerçek sonuçları: [TEST_RESULTS.md](TEST_RESULTS.md).
