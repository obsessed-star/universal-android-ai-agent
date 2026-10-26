# Orbit dev.38 — ödül keşfi araştırması ve gerçek sonuç

26 Ekim 2026. Son kaynak değişiklikleri: ffcf0c0 ve 9a02e6c (sonraki rapor/çıktı uyumluluğu düzeltmeleri bu belgeyle kaydedilir).

## Sonuç

**Bütün MLBB günlük/etkinlik ödüllerinin toplandığı doğrulanmadı. Genel oyunlar arası kabul testi geçmedi.**

Canlı dev.25 çalışmasında oyunun ödül sonuç penceresinde **Kayan Yıldız Mücadele Bileti ×3** okundu. Aynı pencerenin iki farklı OCR kopyası vardır; bunlar iki ayrı ödül olarak toplanmamalıdır. Kanıt: çalışma klasöründeki `work/dev25-live01.json` ve `work/dev25-live02.json`, `taskEvidence.observedRewardDetails`.

dev.37 çalışması Groq HTTP 503 ile durdu; `work/dev37-qwen-live01.json` ve PNG. Son çalışmada yeni ödül makbuzu yoktur, catalogAudited=false. Son çalışmanın alan listesi boş olması tüm alanların bitmesi anlamına gelmez: çalışma mevcut görev panelinden başlamış ve katalog keşfine ulaşamamıştır. Model ayrıca görev gereksinimini alan adı sanmış, yerel kayıt bunu reddetmiştir.

120B denemesinde gerçek HTTP 429: TPD Limit 200000, Used 199830, Requested 4061. 20B ve Qwen denemelerinde de eksik/uyumsuz çıktı veya sunulmayan hedef/durum seçimi görüldü. Bunlar çalışmayı durdurdu. Sorun yalnızca kota değildir; planlayıcının güvenilir alan keşfi ve durum değerlendirmesi hâlâ tamamlanmamıştır.

## Bulunan kök nedenler ve uygulama

1. Önceki OCR, ML Kit textBlocks yapısını flatMap(lines) ile atıyordu. Çok satırlı bir tanıtım başlığının `Kazan!` son satırı bağımsız hedef görünüyordu. Yoğun, hizalı metin blokları korunuyor; açık düğme başlıkları/sayılar ve uzak sütunlar için birleştirme sınırları var. Gerçek canlı gözlemde Nana başlığı tek satır kaydı olarak görüldü. Bu bir metin gruplamasıdır, düğme/uygunluk kanıtı değildir.
2. Gözlenen yan menü başlıkları cihazda otomatik olarak bekleyen keşif listesine giriyor. Uygun sabit komşu başlıklar ve aynı konum varken sınırlı OCR yazım farkları sadece katalog kimliği için eşleştiriliyor. Dokunma kimliği veya ödül durumu bu eşleştirmeden üretilmiyor. Bazı bölünmüş/kötü OCR okumaları hâlâ yinelenen alanlar yaratabilir.
3. Seçilmiş yan menü başlığının tekrar dokunulması ve menü başlığının ödül simgesi diye yakın incelenmesi sınırlandırıldı. Görev çekmecesi algılandığında arka plan başlıkları hedeflerden çıkarılıyor. Alanı tamamlandı/koşula bağlı saymak için yalnızca menü adı yeterli değil; iç içerikten güncel kanıt gerekiyor.
4. Açık ve tekil Görevler/Tasks girişleri, ücretsiz etkinliğin Git/Go girişi ve görünen kök ödül menüleri için görev kapsamıyla sınırlı yerel gezinme eklendi. Oyun/paket adına özel rota veya sabit dokunma koordinatı yok. Bir harflik OCR toleransı yalnızca tanınmış etkinlik kataloğundaki görev gezinmesine uygulanır; ödül almaya uygulanmaz. Yerel dokunmalar da normal taze ekran/izin/kapsam denetimlerinden geçer.
5. Groq için düz seçim şeması hazırlanıyor; seçilen eylem/hedef yerelde doğrulanıyor. Eksik/bozuk JSON yürütülmez. Sağlayıcı sıkı şemada da ret/ayrıştırma hatası verdiğinden tek taze yeniden planlama ile JSON modu kullanılabilir. Tam ve aynı anlamı taşıyan eylem biçimleri yerelde çözümlenebilir; eksik zorunlu eylem argümanı veya eski hedef tahmin edilmez. Bilinen bağlam alanları başka bir eylem olarak yürütülmez. Seçici çelişkileri ve ikinci eylem alanları reddedilir.
6. Görev panellerinin gri toplu alma düğmesi ve onay işaretleri artık görsel gözlem gerektirir. Görüntü açıklaması yalnızca başlığa indirgenmez; gözlenebilir sekme/düğme durumu taşır. Görüntü modeli bu durumu yine yanlış yorumlayabilir; model çıkarımı makbuz değildir.
7. `1 Mücadele` gibi oyun/bilet kullanımı başlatan düğmeler ayrıca engellendi. Para, oyun parası, bilet harcama, hediye/alıcı ve mesaj sınırları korunuyor.

## Canlı hazırlık müdahaleleri

Davet pencereleri lobide kalınca oyun bir kez ADB ile durdurulup yeniden açıldı. Yeniden açılış reklamındaki X, cihazdaki yerel şekil tanıyıcının tekil adayı ve taze piksel eşleşmesi doğrulandıktan sonra geliştirici tarafından kapatıldı (`work/dev34-ad-corner.json`: x=2277,y=147, pixel matches=true). Bu adım Orbit'in özerk başarısı sayılmaz. Davet yanıtı veya hazır ret mesajı seçilmedi.

## Doğrulama ve teslim

- dev.37 için 284 JVM testi başarılı; testDebugUnitTest, assembleDebug, lintDebug başarılı.
- dev.37 (versionCode 53) APK üretildi ve bağlı telefona kuruldu.
- Groq sağlayıcısı korundu. Yeni ücretli plan/anahtar/hizmet eklenmedi. Denemelerde mevcut 120B, 20B ve Qwen modelleri kullanıldı.
- Son ölçümlerde parlaklık 2, medya sesi 0, alarm sesi 14; başlangıçla aynı.
- APK ve SHA256 bu çalışma klasörünün outputs dizinindedir. Bunlar yeni bir GitHub APK yayını değildir.
- Testler kontrol akışı ve yerel sınırları doğrular; bütün ödüllerin toplandığını veya bütün oyunların desteklendiğini kanıtlamaz.

## Birincil kaynaklar

- ML Kit blok/satır yapısı ve sınır kutuları: https://developers.google.com/ml-kit/vision/text-recognition/v2
- Android gerçek native durum alanları: https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo
- Groq sıkı/gevşek yapılandırılmış çıktı ayrımı: https://console.groq.com/docs/structured-outputs
- Groq kota kapsamı: https://console.groq.com/docs/rate-limits

Bu belgelerdeki biçim garantisi, canlı denemedeki hataların yok sayılması için kullanılmamıştır; yerel doğrulama zorunludur.

## Son güncelleme: dev.38

285 JVM testi, testDebugUnitTest/assembleDebug/lintDebug başarılı. versionCode 54 APK fiziksel telefona kuruldu. Katalog henüz bilinmiyorsa açık görev çekmecesinden bir kez Android Back ile çıkmayı deneyen görev-yerel başlangıç adımı eklendi; sıradan sayfalarda ve bilinen katalogda çalışmaz, aynı pencere için tekrarlanmaz. Bu davranışın gerçek oyun etkisi henüz doğrulanamadı.

Son canlı deneme `work/dev38-qwen-live01.json`: running=false, status=Telefon kilitli; kilidi kendiniz açın. İlk adımda durdu; requests=1513 önceki dev.37 ile aynı, yani bu son denemede yeni bulut isteği veya ödül toplama olmadı. Kullanıcıdan fiziksel kilidi açması istendi. Kilit aşma denenmedi.

Son cihaz okumasında medya sesi 10 ve muted=false olarak görüldü (dev.37 ölçümünde 0/muted=true idi). Bu değişimi ajana atfetmek için kanıt yok; ses değiştirme komutu yürütülmedi ve yeni durum geri alınmadı. Parlaklık 2 ve alarm sesi 14 kaldı. Son deneme modeli Groq Qwen, sağlayıcı Groq.

**Güncel sonuç: istek tamamlanmadı.** Doğrulanan ödül bu turdaki önceki dev.25 makbuzundan Kayan Yıldız Mücadele Bileti ×3'tür. Bütün günlük/etkinlik/posta/mağaza/üyelik ödüllerinin alınması veya bütün oyunlarda çalışması doğrulanmadı. Telefon kilidi açılınca kalan canlı tarama gerekir.
