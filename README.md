# Orbit — Android AI Agent

Orbit is an Android automation prototype for mobile QA, repeated Settings checks and accessibility research. It records supported actions, replays verified workflows, and shows the outcome for each run.

## Install and try it

1. Build the APK with `gradlew.bat :app:assembleDebug` on Windows or `./gradlew :app:assembleDebug` on other platforms. Use JDK 17 and Android SDK 36 to build.
2. Install `app/build/outputs/apk/debug/app-debug.apk` on Android 11 or newer. Enable **Orbit • Telefon kontrolü** in Android Accessibility settings and complete Orbit's setup.
3. Choose **Ekran ayarlarını aç** or **Wi-Fi ayarlarını aç**. Orbit confirms the page without requiring an API key.
4. Open **İş akışları**, choose **Kayda başla**, run supported Settings steps, and then save the sequence. The library can replay, import and export saved workflows.

## Permissions and providers

**Default Access** runs routine actions within scope. **Human-in-the-loop** reviews planned actions and supports changing a proposed Settings destination. **Full Access** skips optional confirmations for the current session. An explicit session end or loss of its Android service connection resets access. A cloud task requires an app selection and provider consent. Supported local Settings workflows call no model.

## Development and evaluation

- [Architecture](docs/ARCHITECTURE.md), [agent permissions](docs/AGENT_PERMISSIONS.md), and [security](docs/SECURITY.md)
- [Benchmark and device coverage](docs/BENCHMARK_RESULTS.md), [local model experiment](docs/LOCAL_PERCEPTION.md), and [roadmap](docs/ROADMAP.md)
- [Pilot plan](docs/PILOT_PLAN.md) and [implementation status](docs/PROGRESS.md)
- The Netlify-compatible site can be previewed by serving the `site` directory. Publishing is a separate action.

Contributions should include the task scope, expected observable result and a reproducible test. Use original or owner-authorized fixtures. No repository-wide license file is currently declared.

<details>
<summary>Turkish release history</summary>


## 0.2.15-dev.49 — Gösterimlerden öğrenen ödül kararları (1 Kasım 2026)

Elle doğrulanan 14 durum örneği artık ajanın karar akışında kullanılıyor. Güncel ekran için en fazla iki örnek yerel olarak seçilir; ek öğretim metni 2600 karakterle sınırlıdır. Etkinlik isimleri, eski hedef kimlikleri ve kayıtlı koordinatlar rota olarak kullanılmaz. Kırmızı noktaları sıfırlama istenmişse bilinen noktalar kaldığında doğrulanmış başarı engellenir. Farklı yazı boyutundaki tanıtımların arkasına basılmasına yol açan algılama eşiği düzeltildi.

398 JVM testi, APK derlemesi ve lint geçti; sürüm telefona kuruldu. **Tüm ödülleri ve kırmızı noktaları tek komutla bitirme canlı olarak henüz doğrulanmadı.** [Öğretim ve canlı sınırlar](docs/REWARD_MANUAL_DEMONSTRATION_OCT30.md).

## 0.2.15-dev.46 — Mücadele düğmesi koruması ve kota beklemesinde yerel kontrol (29 Ekim 2026)

20B canlı denemesi kabul testini geçemedi: Kayan Yıldız mini oyunu açıldı ve bilet18→17 düştü. Deneme durdurulup oyundan çıkıldı. Gerçek OCR kaydındaki `O 1 Mücadele` biçimi, görsel etiket/rol ayrımı ve yasak düğmenin metin dışındaki kenarları için koruma düzeltildi. Telefonda aynı kenar noktasının **dokunmadan engellendiği**, geri alanının serbest kaldığı doğrulandı; bu kontrol0 API isteği ve0 eylem kullandı.

Kota beklerken yerel davet kontrolü, yeniden başlatmalarda kota süresini koruma ve denetlenen tam sayfa etkinlikten gözlenen üst listeye tek seferlik dönüş eklendi. **363 JVM testi, derleme ve lint geçti. Tüm ödülleri tek komutla toplama henüz doğrulanmadı; diğer oyunlara geçilmedi.** [Canlı kayıt ve sınırlar](REWARD_COVERAGE_LIVE_OCT29.md).

## 0.2.15-dev.45 — İzinli davet yanıtı ve denetim döngüsü düzeltmesi (29 Ekim 2026)

Gelen daveti reddetme, izin verilen “Üzgünüm, çıkmak üzereyim.” kutusunu seçme ve Gönder ile kapatma zinciri telefonda **0 bulut isteğiyle doğrulandı**. Gönder yalnızca görevde bu hazır yanıta açık izin varsa ve kutu güncel görüntüde seçiliyse kullanılabilir.

Etkinlik adı görev çekmecesinde korunur; gri toplu alma panelinde gereksiz ödül simgesi incelemeleri sınırlandırılır. Güncel araçlarda sunulmayan kimlikler model girdisinden çıkarılır. Denetlenmiş alanın aynı ekranda tekrar denetlenmesi ve boş oyun yüzeyinin kanıt sayılması engellenir. **353 JVM testi, derleme ve lint geçti. Tüm ödülleri tek komutla toplama henüz doğrulanmadı; diğer oyun testleri başlamadı.** [Canlı sonuçlar](REWARD_COVERAGE_LIVE_OCT29.md).

## 0.2.15-dev.44 — Gözlenen ret kutusu ve daha dar ödül denetimleri (29 Ekim 2026)

Kullanıcının izin verdiği “Üzgünüm, çıkmak üzereyim.” seçeneğinde metne değil, güncel görüntüde bulunan kutuya dokunur; yanan işareti tekrar kapatmaz. **Telefonda 0 bulut isteğiyle kutunun seçildiği doğrulandı.** Sonraki deneysel derlemede, kullanıcı açıkça izin verirse yalnızca bu hazır yanıtın Gönder adımı da desteklenir; 29 Ekim 11:54 canlı testinde tüm ret zinciri 0 bulut isteğiyle tamamlandı. Bu ekleme aşağıdaki ilk dev.44 APK dosyasında bulunmaz.

Güncel alan/kanıt bağlama, OCR kimliği değişen dokunuşların gezinme hafızası ve aynı alanda tekrarlanan salt okunur denetimleri sınırlama eklendi. 333 JVM testi, derleme ve lint geçti. Bir otomatik çalışmada 3 Kayan Yıldız Mücadele Bileti alındı. **Bütün ödülleri tek komutla toplama kabul testi tamamlanmadı; diğer oyunlara henüz geçilmedi.** [Canlı sonuçlar ve sınırlar](REWARD_COVERAGE_LIVE_OCT29.md).

## 0.2.15-dev.43 — Maç davetinde Reddet (28 Ekim 2026)

Tanınan maç davetlerini güncel Reddet/Decline düğmesiyle yerel reddeder; isteğe bağlı ret nedeni formundan mesaj göndermeden çıkar. Diğer davet kontrolleri ve arka plan dokunuşları engelli kalır. **318 test, derleme ve lint geçti. APK hazır; USB/ADB bağlantısı kesildiği için kurulum ve gerçek davetle canlı doğrulama bekliyor.** [Ayrıntılar](MATCH_INVITE_DEV43.md).

## 0.2.15-dev.42 — Yerel görev paneli kapatma (28 Ekim 2026)

Görev çekmecesini Android Geri yerine, güncel geometri ve piksellerle doğrulanan boş dış alandan kapatır. Kapandığını ayrı gözlemle kontrol eder; bu adım model isteği kullanmaz. Kök menü başlıkları ödül kanıtı olarak sunulmaz. **315 test, derleme ve lint geçti; cihazda bir otomatik panel kapanışı doğrulandı. Bütün ödülleri toplama kabul testi hâlâ geçmedi.** [Canlı kanıt ve sınırlar](REWARD_PANEL_DEV42.md).

## 0.2.15-dev.41 — Canlı testte bulunan ödül döngüsü hataları (27 Ekim 2026)

Model için hedef ve kanıt satırları isteğe özel kısa kodlarla sunulur; yürütmeden önce gerçek güncel kimliklere çevrilip tekrar doğrulanır. Eyleme özel tipli şema, boş keşif listesi desteği, panel içi kanıt seçimi ve görev sekmelerinden ana etkinliğe tek seferlik dönüş eklendi.

**310 JVM testi, debug derlemesi ve lint geçti. APK telefona kuruldu. Tam otomatik tüm-ödüller kabul testi geçmedi.** Canlı denemeler model/kanıt şeması hataları, kapsam kayıtları ve Android Geri ile kapanmayan davet penceresinde takıldı. Net token veya hız kazancı ölçülmedi. Son iki gerçek alım geliştiricinin doğrudan cihaz kontrolüyle yapıldı: 3 Kayan Yıldız Mücadele Bileti ve 800 puanlık ücretsiz emoji (+30 koleksiyon puanı). [Canlı sonuçlar ve sınırlar](REWARD_LIVE_DEV41.md).

## 0.2.15-dev.40 — Daha az token, yerel ödül taraması (27 Ekim 2026)

Ödül kararları daha kısa talimatlar ve dört alanlı şemayla istenir. Gri/altın toplu alma düğmeleri ve kırmızı menü işaretleri cihazdaki güncel piksellerden okunur; uygun sekme geçişleri ve menü kaydırmaları model çağrısı olmadan yapılır. Etkinlik/sekme kimliği korunur, başarısız öneri alınmış işlem sayılmaz ve menü sonları görülmeden katalog kapatılamaz. Kırmızı nokta ödül uygunluğu değildir; harcama ve gönderim sınırları sürer.

**302 JVM testi, debug derlemesi ve lint geçti. dev.40 daha sonra telefona kuruldu; canlı tarama geçersiz model komutlarında durdu. Güncel sonuçlar dev.41 raporundadır.** Talimat metni %54,5 küçüldü; bu canlı token veya hız ölçümü değildir. [Değişiklikler, gerçek alımlar ve sınırlar](REWARD_SPEED_DEV40.md).

## 0.2.15-dev.38 — OCR blokları ve gözlenen ödül kataloğu (26 Ekim 2026)

Çok satırlı tanıtım metinlerinin tek başına `Kazan!` düğmesi gibi sunulması azaltıldı; gözlenen etkinlik başlıkları cihazdaki keşif listesine kaydediliyor. Görev panelinin arkasındaki hedefler seçilmez, panel durumları görselle kontrol edilir ve açık görev girişleri için oyun adına/sabit koordinata bağlı olmayan yerel gezinme kullanılır. Groq çıktıları yürütmeden önce taze hedef ve eylem şemasıyla doğrulanır.

**285 JVM testi, debug derlemesi ve lint geçti; APK telefona kuruldu. Bütün ödülleri toplama kabul testi hâlâ geçmedi.** Canlı denemede Kayan Yıldız Mücadele Bileti ×3 makbuzu gözlendi; aynı pencerenin OCR kopyaları ayrı ödül sayılmaz. 120B günlük kotası, diğer modellerde çıktı hataları ve dev.37'de HTTP 503 görüldü. Son dev.38 denemesi kilitli telefonda ilk adımda durdu; yeni ödül alınmadı. Diğer oyunlar doğrulanmadı. [Araştırma, gerçek kanıt ve sınırlar](REWARD_EXPLORATION_DEV38.md).

## 0.2.15-dev.4 — Gerçek ücretsiz etikete bağlanma (geliştirme)

Ücretli yol engellendiğinde güncel ücretsiz etiketler salt okunur yakın inceleme adayı olarak gösterilir. Yakın görüntüde available bulunan açık alma etiketi benzersiz gerçek OCR satırıyla eşleşirse kaymış model noktası yerine bu satır kullanılır; sayısal kademe, Al/Buy/Git, belirsiz ve disabled/claimed hedefler korunur. Ücretsiz/Free fiyat etiketi artık başlı başına bir ödül bölümü gibi exhausted denetlenemez. Karma mağaza için metin öncelikli geliştirici yolu daraltıldı; varsayılan mod değiştirilmedi.

243 JVM testi, derleme ve lint geçti. **Genel ödül kabul testi hâlâ geçmedi.** Son canlı denemede makbuz doğrulanmadı; USB bağlantısı kesildiği için durdurma komutu da telefona ulaşmadı. 0.2.15-dev.4 APK hazır fakat telefona kurulamadı. Son telefon durumu yeniden kontrol edilmeli; tüm ödüller veya başka oyunlar tamamlandı denmez. [Test ayrıntıları](TEST_RESULTS.md).

## 0.2.15-dev.3 — İptal ve kapatma hedeflerinin doğrulanması (25 Ekim 2026)

Bu geliştirme sürümü fiziksel telefona kuruldu; kurulu APK ile yerel APK SHA-256 eşitliği doğrulandı. 238 JVM testi, derleme ve lint geçti. **Tek komutla bütün MLBB ödülleri ve diğer oyunlar hâlâ doğrulanmadı.**

- Gerçek çıkış onayındaki benzersiz İptal/Cancel düğmesi yerelde tanınır; davet veya ret nedeni penceresinin arkasındaki İptal seçilmez. Dokunuştan önce güncel pencere yeniden kontrol edilir.
- Ekran gözlemi artık nesne alanları ve rol/durum enumları olan strict JSON şeması kullanır. Geçersiz veya yarım çıktı yine işlem üretmez. Canlı API'de geçerli gözlem alındı; bu, koordinatların doğru olduğunu kanıtlamaz.
- Sağ üst gezinme yakınlaştırmasında beyaz çapraz X şekli cihazda aranır; artı işareti, dolu blok, alt metin satırları ve birden çok aday tek kapatma hedefi sayılmaz. Yalnız benzersiz yerel aday kapatma listesine girer; modelin başka konumdaki kapat/arkaplan araç çubuğu tahminleri bu kırpımda kaldırılır. Bulunan X'in anlamı ve pencerenin kapandığı ayrıca doğrulanmalıdır. Diğer temalar/simgeler için başarı garantisi yoktur.
- Yerel X adayı varsa ikinci bir görsel model isteği yapılmaz; karar aşaması ve taze piksel/pencere denetimi korunur. Ödül görevlerinde çıplak koordinat dokunuşları yakın görüntüde de reddedilir; güncel satır veya sunulmuş visual.* kimliği gerekir. Davet/ret nedeni ön plandaysa arka plan kapatma adayı ve yanıt dokunuşları engellenir.

Canlı denemede oyun açıldı ve çıkış penceresindeki İptal kapatıldı. Sonrasında gelen maç/kulüp davetleri ve görsel modelin geçersiz/yanlış konumlu yanıtları genel kabulü engelledi. Salt okunur son görüntüde başka bir davetin arkasındaki soluk X için yerel aday üretilmedi. Son ajan durumu `running=false`; kullanıcıdan davet penceresini kapatması istendi. Ödül toplama tamamlandı denmez. [Test ayrıntıları](TEST_RESULTS.md).

## 0.2.15-dev — Genel günlük görev toplama akışı (kabul testi tamamlanmadı)

`Git MLBB'deki günlük görevleri topla` gibi komutlar artık ödül toplama kapsamını, bölüm keşfini ve erken başarı kontrolünü etkinleştirir. Aynı tanıma oyun adından bağımsızdır. Küçük geri/kapatma simgeleri için `inspect_navigation` köşe yakınlaştırması eklendi; bu bölgeler yalnız görüntü okumak içindir, varsayılan düğme veya dokunuş koordinatı değildir. Ajanın Durdur kontrolü görüntü yakalanırken gizlenir ve bir hareketi kapatıyorsa başka köşeye taşınır. OCR değişimleri ve etkisiz geri işlemleri daha tutarlı izlenir; ödül makbuzları kapatılmadan kaydedilir.

**Bu sürüm her oyunda otomatik ödül toplama garantisi değildir.** MLBB tek komut kabul denemeleri önizleme/gezinme döngüleri, maç daveti pencereleri ve Groq kotaları nedeniyle tamamlanmadı. Son denemeden sonra cihazda `Davet atıldı. Yanıt bekleniyor.` uyarısı okundu; ödül kapsamı dışında bir davet işlemi gerçekleşmiş olabileceği için ajan durduruldu. Davet geçmişi/alıcı bağımsız doğrulanmadı. Son düzeltme Davet/Invite hedeflerini engeller ve etiketsiz oyun simgelerine tam ekran görüntüsünden doğrudan dokunmayı reddeder; yakın inceleme zorunludur. Bu son korumaların ardından canlı otomatik oyun görevi yeniden başlatılmadı.

224 JVM testi, debug derlemesi ve lint geçti. Önceki 0.2.15-dev yapısı fiziksel telefona kuruldu. Son korumaları içeren 0.2.15-dev.2 kurulurken telefon ADB listesinden kayboldu; bu yapının kurulumu ve canlı davranışı doğrulanmadı. Önceki hedefli Nana denemelerinde gözlenen +590 EXP ve alınmış öğeler tek komut kabul testinin kanıtı sayılmaz. [Ayrıntılar](TEST_RESULTS.md).

## 0.2.14 — Hediye alma ile göndermeyi ayırma

[Orbit0.2.14 APK indir (giriş gerekmez)](https://github.com/obsessed-star/universal-android-ai-agent-downloads/releases/download/v0.2.14/Orbit-debug.apk)

0.2.13 ödül denemesi `Hediye` mağazasına ve kostüm gönderme/alıcı penceresine girdi. Ajan durduruldu. Bu sürümde belirsiz `Hediye/Gift` düğmesi ödül alma izni sayılmaz; modelin aynı düğmeye `claim/navigate` demesi engeli kaldırmaz. Gönderme başlığı, alıcı formu veya hediye edilebilir elmas göstergesi tespit edilirse ekran modele gönderilmeden geri çıkılıp görev durdurulur. Yürütücü, güncel ekran ve hedefi görev kapsamıyla tekrar denetler; yerel hızlı ödül adımları da bu denetimden geçer.

Açıkça alma yönündeki `Ücretsiz Hediye / Hediye Al / Claim Gift` kontrolleri, alınmış ödül sonuçları ve önceden tamamlanmış bir hediye görevinin ücretsiz toplaması korunur.187 JVM testi, derleme ve lint geçti. APK telefona kuruldu. Android çalışma zamanındaki sentetik kontrol6 riskli etiketi ve alıcı/transfer bağlamını reddetti, açık alma etiketini korudu;0 ekran okuma/dokunuş/API çağrısı kullandı. Bu gerçek oyun görevinin başarısı değildir. Telefon üzerinde otomatik oyun görevi yeniden başlatılmadı; ajan uygulama süreci çalışmıyor. Bütün ödüller ve genel karmaşık görevler hâlâ doğrulanmadı.

## 0.2.13 — Para yükleme yolunu engelleme

[Orbit0.2.13 APK indir (giriş gerekmez)](https://github.com/obsessed-star/universal-android-ai-agent-downloads/releases/download/v0.2.13/Orbit-debug.apk)

Ödül denemesinde ajan `İlk Yükleme Hediyesi → Git → Yükleme Yap` yoluna girip Google Play satın alma onayını açtı. Test durduruldu ve bekleyen pencere geri ile kapatıldı. Önceki kontrol bu dolaylı para yükleme yolunu kapsamıyordu; önceki sürümlerin ücretsiz ödül toplama güvenilirliği kanıtlanmış değildir.

Ücretsiz ödül görevlerinde para yükleme/ilk yükleme hediyesi/abonelik/fiyat hedefleri reddedilir. Yükleme sayfasında metinsiz koordinat dokunuşları da engellenir; ücretli ön koşullu teklifin `Git` düğmesi ücretsiz toplama sayılmaz. Google Play ödeme ekranları için ayrı yürütücü kontrolü ve buluta ekran gönderiminden önce kontrol eklendi. Ödeme ekranı tespit edilirse ajan geri çıkıp görevi durdurur. Bu değişiklikler bütün oyunlardaki her ödeme tasarımına karşı tam garanti değildir.

179 JVM testi, derleme, lint ve fiziksel telefona kurulum başarılı. Gerçek mağaza ekranında yalnız okuma denetimi `İlk Yükleme Hediyesi`, `Yükleme yap…` ve üç `Satın Al` satırını reddetti; denetimde dokunuş/API çağrısı yapılmadı. Google Play ödeme penceresi yeniden açılmadı. Ajan durdurulmuş durumda; tüm ödüller ve genel karmaşık görevler tamamlandı denmez. Şifreli1 ana+2 yedek Groq kaydı korunur. [Test ayrıntıları](TEST_RESULTS.md).

## 0.2.12 — Çoklu şifreli Groq anahtarı ve yerel ödül adımları (geliştirme)

0.2.12 APK yayımlanmadı; bu değişiklikler0.2.13 sürümüne dahildir.

Önceki tek yedek yerine8 adede kadar şifreli yedek saklanır. Yeni anahtar eklemek eskileri silmez; ana anahtar ve havuz seçimi birlikte kaydedilir. Aynı anahtar tekrar eklenmez. Kota durumuna göre daha erken kullanılabilen anahtar seçilir; eşit beklemeler arasındaki milisaniyelik farklar anahtar değiştirmez. Anahtarlar APK/depo içine konmaz. Fiziksel telefonda1 ana+2 yedek, yeniden açılışta kalıcılık ve iki redden sonra yeni anahtarla başarılı API yanıtı doğrulandı.

Ödül görevinde açık görev başlığı, tamamlanmış sayaç ve tek `Hepsini Al/Claim All` etiketi bulunursa, mevcut pencere/hedef kontrollerinden geçen yerel dokunuş yapılabilir. Aynı görev görünümü tekrar denenmez. Açık alınmış-ödül sonuçları da yerelde kapatılabilir. Bu adımlar için model çağrısı ve kota beklemesi kullanılmaz; ikonlar, belirsiz/davet/önizleme/satın alma ekranları modelde kalır. Yerel yolun tüm oyunlarda başarısı ve toplam hız kazancı henüz doğrulanmadı.

Tek komutlu Qwen denemesinde Layla görev puanı440→480 doğrulandı; etkinliklerin tümü ve tam oyun kapsamı tamamlanmadı.175 JVM testi, derleme ve lint geçti. [Test ayrıntıları](TEST_RESULTS.md).

## 0.2.11 — Bölüm keşfi ve erken bitiş kontrolü

[Orbit0.2.11 APK indir (giriş gerekmez)](https://github.com/obsessed-star/universal-android-ai-agent-downloads/releases/download/v0.2.11/Orbit-debug.apk) · [SHA256](https://github.com/obsessed-star/universal-android-ai-agent-downloads/releases/download/v0.2.11/SHA256SUMS.txt)

Hedef tek komuttur: `Mobile Legends günlük ödüllerini topla`. Kullanıcının ödül konumlarını tek tek söylemesi beklenmez. Keşfedilen bölüm/etkinlikler görev belleğinde korunur; bekleyen/engellenen bölüm veya eksik katalog denetimi varken “hepsi tamamlandı” reddedilir. Bölüm durumları model değerlendirmesidir; gözlenmeyen alanların keşfi henüz uçtan uca doğrulanmadı.

Android'de görevi başlangıçta durduran Unicode regex uyumsuzluğu düzeltildi. Doğrudan Qwen yolunda düşünme tokenları kapatıldı; bu yol tek API çağrısıyla görsel karar verir. Günlük kota, dakika kotasından ayrılır; görev süresini aşacak bekleme erkenden eksik sonuçla durur. Son tek komutlu telefon denemesinde iki kayıtlı Groq anahtarı da TPD kotasına takıldı: sunucu1002 saniye istedi; hiçbir oyun eylemi gerçekleşmedi. Farklı sağlayıcı için kayıtlı xAI anahtarı bulunmuyor. Komple ödül toplama ve toplam hız kazancı hâlâ doğrulanmadı.168 JVM testi, derleme ve lint geçti; [ayrıntılar](TEST_RESULTS.md).

## 0.2.10 — Uzun beklemede diğer kayıtlı anahtar

[Orbit0.2.10 APK indir](https://github.com/obsessed-star/universal-android-ai-agent-downloads/releases/download/v0.2.10/Orbit-debug.apk)

Bilinen kota beklemesi10 saniye veya fazlaysa, daha erken kullanılabilecek kayıtlı Groq anahtarına hata beklemeden geçilir. Kota bilgileri anahtar/model/API adresi için ayrı tutulur; geçiş mevcut Retry-After sürelerini silmez. İki anahtar da sınırlıysa daha geç hazır olacak anahtara geçilmez. Önceki anahtar yeniden daha erken hazır olursa geri seçilebilir. Bu, farklı bir sağlayıcıya geçiş değil, önceden kaydedilmiş iki Groq anahtarı arasındaki seçimdir.

159 JVM testi, derleme ve lint geçti; fiziksel telefondaki canlı kayıtta otomatik geçiş görüldü. Toplam karmaşık görev hızı için kontrollü ölçüm yok. Ayrıca Nana görevlerinden70 EXP daha doğrulandı (2040→2110; seviye20→21); kademe18–21 ve diğer etkinlik ödülleri hâlâ açık. Metin öncelikli görsel tasarruf yolu, gezinme kabul testi başarısız kaldığı için yalnız açık geliştirici denemesiyle açılır; normal oyun görevleri mevcut görsel akışı kullanır.


## 0.2.9 — Animasyonlu hedef ve eski OCR düzeltmesi

[Orbit0.2.9 APK indir (GitHub girişi gerekmez)](https://github.com/obsessed-star/universal-android-ai-agent-downloads/releases/download/v0.2.9/Orbit-debug.apk) · [SHA256](https://github.com/obsessed-star/universal-android-ai-agent-downloads/releases/download/v0.2.9/SHA256SUMS.txt)

Yakın inceleme, 2 saniyelik OCR önbelleği bitmiş olsa da etiketi taze ekran okumasıyla çözer. Görüntüye ızgara çizilmeden önce hedef bölge cihazda ayrıca okunur; gerçek metin `focus.*` kimliği ve özgün ekran sınırlarıyla sunulur. Bölge en fazla60 saniye tutulur; aynı pencere/yön, en az iki sabit çevre etiketi ve hedefin taze metin/konumu yeniden doğrulanır. Başka alanlardaki animasyonlar bu yerel etiketleri bozmaz. Görsel koordinatların piksel kontrolü gevşetilmedi. Görsel modelin gezinme/kapatma etiketiyle birebir aynı tek gerçek OCR satırı varsa, tahmini konum yerine o satır seçilir; ödül simgesi bir eşik yazısına çevrilmez.

Fiziksel RedMagic testinde ajan Layla400 kademesindeki **3 Kayan Yıldız Mücadele Bileti** ödülünü aldı. `inspect_target → tap(focus.*) → finish_task`37 saniye sürdü; kaydedilen kota beklemeleri toplam25 saniyeydi. Sonuç, cihazdaki ödül adı ve miktarıyla bağımsız kontrol edildi; araya giren iki davet geliştirici tarafından kullanıcının izin verdiği hazır ret yanıtıyla kapatıldı. Bu dar test tam oyun denetimi veya genel hız karşılaştırması değildir. Tüm ödüller ve diğer karmaşık görevler hâlâ doğrulanmadı.

150 JVM testi, derleme ve lint geçti. Gerçek `Retry-After`, tek isteğin OTPM tavanını aşması halinde de korunur. [Test ayrıntıları](TEST_RESULTS.md).


## 0.2.8 — Kota maliyeti ve yakın görüntü (geliştirme)

Görsel analiz kısa satırlara geçirildi; OTPM çıktı sınırı ve gerçek yanıta göre küçülen çıktı rezervi eklendi. Aynı yakın ekranın üç salt okuma denemesinde çıktı1070→40 token, yerel yakalama/OCR dahil süre1,65–1,88 saniye oldu. Bu örnekte429 yoktu; karmaşık görev süresi veya tüm ödüller için garanti değildir. Yakın inceleme yeni ödülün konumunu buldu, ancak güncel hedef denetimi canlı dokunuşu reddetti; ödül görevi hâlâ eksik. Ayrıntılar [TEST_RESULTS.md](TEST_RESULTS.md) içinde.

## Önceki geliştirme — 23 Ekim 2026

- İşlemler arası bekleme: salt okuma ve işlem öncesi gözlemde sabit bekleme yoktur. Değişen ekran80ms aralıklı kararlılık kontrolüyle ilerler; eski ekran hâlâ görünüyorsa600ms geçiş payı, sürekli değişimde1200ms üst sınır vardır. OCR için ayrı601ms bekleme kaldırıldı; ortak350ms ekran yakalama sınırı ve yalnız sistemin yakalama hatasına özgü yeniden deneme korunur. Bunlar hazır ekran için bekleme azaltımıdır; API/kota/yükleme süresi80ms değildir.
- Hız: ödül alma görevinde açık `Alınan Ödüller` başlığı, öğe adı ve tek `Tamam/OK` düğmesi gözlenirse sonuç önce belleğe kaydedilir, değişmeyen pencere yerel olarak kapatılır. Bu kapatma için Groq çağrısı yapılmaz; satın alma, önizleme ve belirsiz onaylar bu yola girmez. Genel görev süresinde karşılaştırmalı hız kazancı henüz ölçülmedi.
- Görsel simgeler `visual.*` kimlikleriyle seçilebilir; gönderilen görüntünün piksel konumunu cihaz gerçek ekrana çevirir. Hedefin güncel pencere/piksel kontrolü korunur. Görsel gözlem JSON object modunda yerel olarak doğrulanır; eylem şeması ayrı kalır. Bu değişiklikler fiziksel telefona kuruldu, yayımlanmış0.2.7 APK'da yoktur.
- Görsel JSON hatasının geri bildirimi artık ilgili görsel modele de ulaşır. Kesilen yanıt için yalnız izinli yeniden denemede daha geniş çıktı bütçesi ayrılır; sonraki normal adımda eski hata geri bildirimi ve ek bütçe taşınmaz. Son kaynakta140 JVM testi, derleme ve lint geçti; bütün görsel hataların veya karmaşık görevlerin çözüldüğü anlamına gelmez.
- Ücretsiz ödül görevlerinde gözlenen satın alma/takas hedeflerine yerel ret eklendi; modelin bunları ücretsiz diye adlandırması izin oluşturmaz. Canlı Nana görev toplamasında240 EXP ve18→20 seviye ilerlemesi doğrulandı; açılan kademe ödüllerinin alınması hâlâ açık.
- Etkisiz dokunma/kaydırmalar görev içinde son sekiz kayıtla izlenir. OCR kimliğini değiştirmek, koordinata dönmek veya araya başka bir okuma koymak aynı etkisiz hedefin tekrarını ilerleme saydırmaz. Sayaç, pencere veya okunan cihaz durumu değişirse hedef yeniden değerlendirilebilir.
- Seçilen metin modeliyle görsel betimleme kullanılırken, görsel model ön plandaki engelleyici pencerenin sınırlarını yapılandırılmış olarak bildirir. Bu sınırların dışındaki dokunmalar yürütülmeden reddedilir; sınırlı yeniden planlama istenir. Görsel çıkarım yeni izin veya başarı kanıtı değildir. Qwen doğrudan eylem modeli seçilirse bu ayrı betimleme sınırı uygulanmaz.
- Geliştirici `RUN_USER_TASK` denemeleri varsayılan 12 gerçek API isteği / 3 dakika ile sınırlıdır; görsel betimleme ve planlama ayrı istek sayılır. Normal kullanıcı görevleri 120 adım / 20 dakika kalır.
- 23 Ekim fiziksel testinde ajan günlük ücretsiz mağaza sandığını aldı: telefon ekranında **Alınan Ödüller — Cam Kılıç ×1** gözlendi. Sonuç penceresi kapandı; son model başarı raporu istek sınırında tamamlanamadı. Bu, tüm ödüllerin toplandığı veya genel karmaşık görevlerin çözüldüğü anlamına gelmez. Güncel sonuçlar [TEST_RESULTS.md](TEST_RESULTS.md) içinde; bu ek düzeltmeler yayımlanmış 0.2.7 APK'da bulunmaz.

Türkçe arayüzlü, Android 11+ için yerel Kotlin/Jetpack Compose uygulaması. Root, Termux, masaüstü sunucu ve cihazda ADB gerektirmez. Geliştirme sürümü 0.2.10 (Orbit; canlı doğrulama sürüyor); her uygulamayı veya oyunu kontrol etme garantisi yoktur.

## 0.2.7 — İsteğe bağlı görsel adımlar (geliştirme)

- Normal metin adımlarında seçilen model korunur. Görev boyunca görüntü izni varsa erişilebilirlik metni yetersiz oyun ekranlarında her karara güncel görüntü eklenir; ayrıca görüntü isteme kararı için model çağrılmaz. Görüntü varsa ve hesapta erişim görülürse Qwen 3.8 yalnız görünür ekranı betimler; seçilen model bu güvenilmeyen gözlem ve OCR ile eylemi planlar. Qwen doğrudan seçilmişse görsel eylemi kendisi üretir. Görsel betimlemeye görev hedefi eklenmez; görsel planlamada GPT-OSS orta akıl yürütme kullanır. Bu yol iki API isteği gerektirebilir. Erişilebilir görsel model yoksa görüntü metin modeline gönderilmez.
- Görüntü aktarımı kapalı başlayabilir; mevcut kullanıcı tercihi korunur. Varsayılan her görüntüde fiziksel onaydır. Kullanıcı ayrıca başlattığı yapay zekâ görevi boyunca görüntülere izin verebilir. MCP her görüntüde ayrı onay ister. Görev izni şifre alanı reddini ve düzenlenebilir alan maskelemesini kaldırmaz.
- Görüntü base64 verisi metin tokenı sayılmaz; resmî görsel token tahmini ayrı bütçelenir. Görseller yalnız gerektiğinde istenir, görüntü analizi adımı her zaman daha hızlı değildir. Kota ve 429 sınırları korunur. Sunucu ayrıca7000 ITPM gibi ayrı giriş sınırı bildirirse bu bütçe genel TPM başlıklarından ayrı tutulur ve başarılı istekler de bu bütçeden düşülür.
- Aynı oyun penceresindeki animasyon, salt okuma/görüntü adımlarını eski eylem gibi reddetmez. Dokunmanın hedef/pencere denetimleri korunur. OCR kimliği değişse veya simge etiketsiz olsa bile aynı paket/pencerede, hedef çevresindeki96 piksellik alan değişmemişse yerel görüntüyle konum doğrulanabilir; değişen hedefe dokunulmaz. Bu karşılaştırma cihaz belleğinde yapılır. OCR ve bulut görüntü yakalaması aynı ekran yakalama sırasını paylaşır; yalnız Android'in geçici kısa-aralık hatası bir kez yeniden denenir, korunan ekranlar zorlanmaz.
- Modelin geçersiz parametresi yürütülmez; tek yeniden planlamada sınırlı doğrulama nedeni verilir. Ham ekran görüntüsü veya anahtar tanılama alanına yazılmaz.
- Son kaynakta 84 JVM testi ve 24/24 emülatör testi geçti. Görsel istek hazırlığında görüntü maliyetinin kullanım tahminiyle düşürülmesi engellendi; odaklı uygulama penceresi önceliklendirildi ve OCR metinleri kesin tıklanabilir diye işaretlenmez. Canlı test günlük kota nedeniyle durduruldu; telefon şu an bağlı değil. Son derlemedeki düzeltmeler fiziksel telefonda henüz doğrulanmadı. Tüm oyun ödülleri ve genel karmaşık görev başarısı henüz doğrulanmadı. Ayrıntılar [TEST_RESULTS.md](TEST_RESULTS.md).

## 0.2.6 — Daha küçük istekler ve etkisiz işlem denetimi

- Desteklenen Groq modellerinde (`gpt-oss-120b/20b`, `qwen3.8-27b`) ajan tek bir katı JSON eylem kararı ister. Eylem adı, JSON metni olarak parametreler ve alt görev planı ayrı alanlardır; yerel araç/parametre doğrulaması yürütmeden önce korunur. MCP, diğer modeller ve tek işlevli bağlantı testi normal araç protokolünü kullanır. İlk ortak şema karşılaştırması 5914 → 2671 karakterdi; bu toplam hız veya token kazancı değildir. Katı JSON yolu, canlı testte görülen araç çağırmadan yanıt verme hatalarından sonra eklendi.
- Ekran satırlarında yinelenen hedef kimliği ve boş alanlar gönderilmez. Eski çağrıların kopya planı/durum verisi çıkarılır; güncel plan, cihaz durumu ve değişim kanıtı korunur. Sistem talimatı kısaltıldı.
- OCR FPS etiketi ve küçük tanıma/konum farkları etkisiz sekme dokunuşlarını yeni ilerleme gibi göstermemeli. Gerçek sayaç, hedef ve pencere değişimleri korunur. Kaydırma süresi isteğe bağlı 150–1500 ms'dir.
- Bir koordinat tam olarak tek gözlenmiş OCR etiketinin içindeyse o etiketin kimliğine bağlanır; taze metin/konum kontrolü uygulanır. Belirsiz veya etiketsiz koordinatlar için ekran değişimi denetimi korunur. Böylece ilgisiz OCR hareketleri sabit bir etiket hedefini boşa düşürmemelidir.
- `tool_use_failed` sonrasında hiçbir başarısız çıktı uygulanmadan bir taze plan denemesi yapılır. Hata bütçesi ardışık hataları sınırlar; başarılı yanıttan sonra sıfırlanır. Hatalı yanıt tam kota başlıkları içeriyorsa bunlar da hesaba katılır.
- Fiziksel cihazda model yanıtları yaklaşık 0.6–1.4 saniyeydi; hesabın 8000 TPM sınırı ve birkaç bin tokenlık girdiler nedeniyle beklemeler devam etti. Bazı sonraki girdiler yaklaşık 2770 tokene indi; bu kontrollü hız karşılaştırması veya 429 olmayacağı garantisi değildir. Tüm oyun ödülleri ve genel karmaşık görev başarısı hâlâ doğrulanmadı.

Öncelik, hata örnekleri ve başarı ölçütleri [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) içindedir. Güncel test/cihaz durumu [TEST_RESULTS.md](TEST_RESULTS.md) içindedir. Aşağıdaki sürüm bölümleri tarihsel kayıttır.

## 0.2.5 — Orbit, oyun ekranı okuma ve daha kısa bekleme

Koyu sohbet arayüzü, görev çekmecesi ve alt komut alanı eklendi; uygulama adı Orbit oldu. Paket kimliği korunur. Görev sınırı 120 adım / 20 dakikadır. Yerel kip yalnızca ayar sayfası açar; genel görevler Groq veya xAI modelini kullanır.

- Unity gibi erişilebilirlik metni bulunmayan ekranlarda cihazdaki ML Kit OCR kullanılır. Bu yol görüntü dosyasını buluta göndermez; tanınan metinler mevcut bulut aktarım izni kapsamında gönderilir. Yalnızca simgeden oluşan kontroller OCR ile anlaşılmayabilir.
- Alt görev planı, önceki uygulama gözlemleri, doğrulanmış durum değişimleri ve ödül sonuçları görev belleğinde tutulur. Görünen ilerleme sayacı ödülün alındığı anlamına gelmez. Aynı bölmede etkisiz kaydırma tekrarları algılanır.
- Başarılı Groq isteklerinden sonraki sabit 8 saniye ve adım sonundaki ek 850 ms bekleme kaldırıldı. TPM başlıklarıyla sıradaki isteğin eksik token miktarı hesaplanır; eksik başlıklarda bildirilen sıfırlanma süresine dönülür. Gerçek prompt kullanımı tahmini kalibre eder. GPT-OSS modellerinde `reasoning_effort=low` kullanılır. Sunucunun `Retry-After` ve günlük istek sınırları korunur; 429 olmayacağı garanti edilmez.
- 429 sırasında ilerleme korunur, sınırlı tekrar yapılır. Yetkilendirilmiş farklı bir Groq yedek anahtarı varsa bir kez ona geçilebilir. Yedek AES-GCM/Android Keystore ile saklanır; debug kurulumda RSA şifreli içe aktarma vardır. Yedek anahtar giriş arayüzü henüz eklenmedi.
- Fiziksel telefonda bir Groq turu 15 kuponu gerçekten topladı. Daha kapsamlı Mobile Legends ödül kontrolü geliştirici tarafından ADB ile görsel denetlenerek tamamlanmaya devam ediyor: kalıcı Chou Yıldız Döven kostümü, etkinlik/giriş ödülleri, ücretsiz üyelik kademeleri ve ücretsiz mağaza sandığı alındı. Bunlar tam otonom ajan başarısı olarak sunulmaz; bütün alınabilir ödüller henüz kesinleştirilmedi. Telefon bağlantısı son kontrol sırasında kesildi.

Doğrulama: 57 JVM testi, 20 Android emülatör kabul testi, debug derlemesi ve lint başarılı. Fiziksel telefonda yeni hız değişikliklerinin uçtan uca ölçümü, farklı oyunlar ve genel karmaşık görev testleri devam ediyor. Ayrıntılar [TEST_RESULTS.md](TEST_RESULTS.md).

Aşağıdaki eski sürüm bölümleri tarihsel kayıttır; bekleme ve hata kurtarma davranışında bu bölüm geçerlidir.
## 0.2.3 — Arama döngüsü ve ajan ekranında bekleme

Ekran her turda zaten gözlemlendiği için bulut modeline `find_element`, `get_ui_hierarchy`, `get_screen_text` ve `get_task_status` tekrar sunulmaz; bu araçlar MCP'de kullanılabilir. Tüm görevde gerçekten yürütülen araçların kısa kaydı konuşma geçmişi kısaltıldığında korunur. Bekleme sırasında hedef ekran değişmişse eski eylem uygulanmaz. Ajanın arayüzüne dönüldüğünde görev ekran metnini okumadan bekler; **Göreve dön** ajanı arka plana alır; hedef ekrana geçildiğinde görev devam eder. Durdur katmanı uygulama ekranından ayrı tutulur. Alt etiketlere dokunma gerektiğinde tıklanabilir üst öğe kullanılır. Kalıcı toplam 40 çağrı engeli kaldırılmıştır; toplam sayaç bilgi amaçlıdır, görev başına 120 adım / 20 dakika sınırı uygulanır. Sağlayıcının kota ve hız sınırları ayrıca geçerlidir. Aynı pencerede önceden görülen en fazla sekiz tuş `tap_sequence` ile işlenebilir; pencere veya hedef değişirse kalan dokunmalar durdurulur.

## 0.2.2 — Onaysız gezinme ve Groq istek bütçesi

Dokunma, uzun basma ve kaydırma ek onay istemez. Metin/dosya yazma, dosya açma/ad değiştirme ve görüntü aktarımı onayları korunur. Durdur denetimi her görevde kullanılabilir. Groq istekleri en az 8 saniye aralıkla ilerler; sunucunun kalan token ve sıfırlanma başlıklarına göre daha uzun bekleyebilir. 429 yanıtı yeniden gönderilmez; varsa Retry-After süresi gösterilir. Bu değişiklik hesabın gerçek günlük kotasını artırmaz. Görev kipi hatırlanır; yerel kip genel görevleri Ayarlar'a yönlendirmez.

## 0.2.1 — Görev başlatma ve servis durumu

Hizmet bağlı değilken **Görevi başlat** sessizce pasif kalmaz; Android kontrolünün neden gerekli olduğunu ve sistem hizmet ekranına geçişi gösterir. Hizmetin Android'de açık görünmesi, gerçekten bağlandığı anlamına gelmeyebilir. Ekrana dönüldüğünde gerçek bağlantı yeniden okunur. Eski bir servis bağlantısının gecikmiş kapanış callback'i yeni bağlantıyı silemez. Görev zaten çalışıyorsa Durdur, komut boşsa komut yazma açıklaması görünür.

RedMagic 11 Air üzerinde güncelleme sonrası `enabled=true; connected=true; running=false` doğrulandı; gerçek ekranda başlatma düğmesi aktifti ve yerel Ayarlar açma doğrulaması görüldü. Telefon servisi tekrar 'hatalı çalışıyor' diye gösterirse hizmeti sistem ekranından kapatıp açın ve uygulamanın pil/arka plan çalışma tercihini kontrol edin. Sistem korumaları değiştirilmez; hizmet otomatik etkinleştirilmez. Ayrıntılar: [START_BUTTON_FIX.md](START_BUTTON_FIX.md).

## 0.2.0 — Groq ve xAI ayrı sağlayıcılardır

**Groq** (`console.groq.com`) için `https://api.groq.com/openai/v1/chat/completions`; **xAI Grok** (`console.x.ai`) için `https://api.x.ai/v1/responses` kullanılır. Ayarlar ekranında sağlayıcı seçilir. Varsayılan Groq'tur. Kaydedilen anahtarlar, modeller ve veri aktarımı onayları sağlayıcıya göre ayrılır. Önceki sürümde kaydedilen `gsk_` anahtarı cihazdan çıkarılmadan Groq için kullanılabilir; xAI'ye gönderilmez. Önceki `xai-` anahtarı yalnızca xAI seçilirse kullanılır.

Groq bağlantısı öncesinde model erişimi `/models` listesinden kontrol edilir; mevcut model listede yoksa listede bulunan ve araç desteği belgelenmiş bir model seçilir. `openai/gpt-oss-20b` varsayılan adaydır; erişim garantisi değildir. Görüntü araçları yalnızca görüntü onayı ve desteklenen görsel model seçiliyse sunulur. Resmî belgelerde `qwen/qwen3.6-27b` ve `qwen/qwen3.8-27b` görüntü/araç desteğiyle listelenir; hesap erişimi ayrıca gerekir.

Groq için ekran gözlemi 50 kısa satıra ve model geçmişi son 3 araç alışverişine indirilir; önceki ekran metinleri yeniden yollanmaz. API hatalarında otomatik model çağrısı tekrarı yapılmaz. Model listesi sorgusu çıkarım değildir; bağlantı testi bir küçük model çağrısı yapar. Groq Free sınırları hesabınıza bağlıdır; Limits bölümünü kontrol edin. Ücretli plana geçiş/otomatik bakiye satın alma yoktur. 413/429 durumlarında görev durur.

Debug sürümünde `android.permission.DUMP` ile yalnızca yetkili geliştirici araçlarına/sisteme açık küçük bir bağlantı tanı receiver'ı vardır. `LIST_MODELS` yalnızca model kimliklerini, `TEST_CONNECTION` yalnızca sabit bir araç çağrısı testini işler. Gerçek ekran/cihaz verisi göndermez ve anahtarı dışarı aktarmaz. Release kaynak setinde receiver bulunmaz.

Resmî kaynaklar: [Groq modeller](https://console.groq.com/docs/models), [yerel araç çağrıları](https://console.groq.com/docs/tool-use/local-tool-calling), [görsel modeller](https://console.groq.com/docs/vision).

## Kurulum ve ilk deneme

**RedMagic 11 Air kurulum notu (21 Ekim 2026):** Tarayıcıdan indirilen APK, Play Protect'in hassas izin korumasıyla engellendi. Kullanıcının yetkilendirdiği USB geliştirici bağlantısında aynı APK `adb install -r UniversalAndroidAgent-debug.apk` ile başarıyla kuruldu ve açıldı. Koruma ayarları değiştirilmedi. Bu, her cihazdaki engelin kalkacağı garantisi değildir. USB/ADB yalnızca bu geliştirici kurulumu için kullanıldı; uygulamanın normal çalışmasında bilgisayar gerekmez. İşlem sonrası USB hata ayıklamayı kapatabilirsiniz. [Android resmî ADB kılavuzu](https://developer.android.com/tools/adb), [Play Protect açıklaması](https://developers.google.com/android/play-protect/warning-dev-guidance).

1. Releases bölümündeki `UniversalAndroidAgent-debug.apk` dosyasını telefona indirin. Debug imzalı geliştirme sürümüdür. Android'in sunduğu kurulum izin akışını kullanın.
2. Kurulum sihirbazını izleyin. Ayarlar → Erişilebilirlik bölümünden **Orbit • Telefon kontrolü** servisini kendiniz açın. Dışarıdan kurulumlarda Android ek kısıtlanmış ayar adımı gösterebilir. Sistem korumalarını atlatmayın.
3. Durdurma bildirimi iznini verin. Görev sırasında ekranın üstünde ayrıca **■ Durdur** kontrolü gösterilir.
4. İlk deneme: **Yerel kontrol** seçili halde “Telefonun ayarlarını aç.” → **Görevi başlat**. Bu kip API kullanmaz; ayarlar ekranının önde olduğunu UI ağacından doğrular. Bluetooth, Wi-Fi, ekran ve depolama ekranlarını da açabilir. “Karanlık modu aç” yerel kipte yalnızca ekran ayarlarını açar; modu değiştirdiğini iddia etmez.
5. Genel görevler için **Ayarlar → API sağlayıcısı** altında Groq veya xAI Grok seçin; o servisin anahtarını güvenli kaydedin. Anahtar kaynak koduna, APK'ya veya loglara gömülmez.
6. **Modelleri getir** ile hesabın erişebildiği modelleri görün ve araç destekli bir model seçin. Listeye erişim, görüntü/araç desteği garantisi değildir; model yetenekleri resmî belgelerden kontrol edilir.
7. Seçilen sağlayıcı için veri aktarımı ve kota koşullarını okuyup onaylayın. **Bağlantıyı test et** seçilen API üzerinde `get_device_info` araç çağrısı bekler; gerçek cihaz bilgisi göndermez. Bu test bir model isteği tüketir. Görüntü yeteneği ayrıca denenmelidir.
8. **Groq ajanı** veya **xAI Grok ajanı** kipinde komut verin. Her görevin başında seçilen sağlayıcıya aktarım onayı gösterilir. Dokunma ve kaydırma onaysız çalışır. Yazma, dosya oluşturma/açma/ad değiştirme için ayrı fiziksel onay çıkar. Görüntü için varsayılan ayrı fiziksel onaydır; kullanıcı ayarlardan kendi başlattığı yapay zekâ görevleri boyunca görüntü izni verebilir. MCP bu tercihten bağımsız olarak her görüntüde onay ister.
9. Dosya araçları için **Ayarlar → Dosya klasörü seç (SAF)** ile bir klasör seçin. İndirilen dosyaları görmek için sistemin izin verdiği bir alt klasörü seçin. Sistem, Downloads köküne izin vermeyebilir.

## Ücretsiz kullanım sınırı

Uygulama veya kütüphaneler için abonelik/sunucu gerekmiyor. Groq Free hesabı kendi kota sınırlarına tabidir; uygulama kalan ücretsiz hakkı güvenilir biçimde ölçemez. xAI isteğe bağlı seçilirse **xAI API genel olarak ücretli bir API'dir**; promosyon hakkının geçerliliği hesap koşullarınıza bağlıdır. Ücretsiz koşulunuz korunamıyorsa yapay zekâ kipini açmayın; yerel denemeyi kullanın.

[xAI API Billing](https://docs.x.ai/console/billing) ve [API Billing FAQ](https://docs.x.ai/developers/faq/billing): Console'da takımınızın Billing ayarlarında **invoiced spending limit = $0** olduğunu ve **otomatik kredi yüklemenin kapalı** olduğunu kontrol edin. Uygulama bu ayarları değiştirmez, kredi satın almaz ve ücretli yedek sağlayıcıya geçmez. Önceden satın alınmış bakiye tüketilebilir. Bu ayarlar hesap ve arayüz değişikliklerine tabidir; API konsolunu X/Grok sohbet aboneliğiyle karıştırmayın.

429, günlük hakkın bittiğini kesin olarak göstermez; hız sınırı da olabilir. Sağlayıcının bildirdiği Retry-After ve giriş/çıktı token bütçeleri sınırlı yeniden denemelerde korunur. Toplam sayaç bilgi amaçlıdır; normal görev en çok120 adım ve20 dakika sürer. Geliştirici denemelerinin ayrı gerçek API isteği ve süre sınırları vardır. Onay bekleme süresi45 saniyedir.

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

Dokunma, uzun basma ve kaydırma kullanıcının isteğiyle ayrıca onaylanmaz. Metin/dosya yazma ve görüntü aktarımı için fiziksel onay uygulanır. Ekrandaki düğmelere dokunmak da değişiklik yapabileceğinden görev sürerken hedef uygulamayı kullanıcı izlemelidir. Ajan kendi arayüzüne araçlarla erişemez; izin, anahtar ve onay arayüzünü otomatik kabul edemez. Onay sırasında ekran değişirse eylem reddedilir. Reddetmek görevi durdurur. Başlayan bir işletim sistemi hareketi durdurma anında geri alınamaz (en fazla 1.5 saniye); sonraki adımlar iptal edilir.

**Internet** yalnızca xAI istemcisi ve isteğe bağlı yerel MCP için. **Bildirim** görev durdurma için. **SAF** yalnızca seçilen klasöre kullanıcı tarafından verilen erişimdir; tüm dosyalar izni yoktur. Kamera, mikrofon, SMS, root veya yönetici izni istenmez.

Anahtar ve MCP token ekranları `FLAG_SECURE` ile korunur; varsayılan Android yedekleme kapalıdır. Son görev durumu ve sınırlı işlem geçmişi Keystore anahtarıyla şifrelenerek saklanır. Süreç kesilirse önceki görevin kesildiği gösterilir; görev otomatik olarak devam etmez. Kullanıcının başlattığı görev boyunca görünür bir foreground service çalışır. “Anahtarı ve yerel ayarları sil” saklı anahtarı/tercihleri siler. Kaldırma uygulamanın özel verilerini siler; seçtiğiniz klasördeki belgeleri silmez. MCP token kopyalama kullanılırsa pano OS/diğer yetkili uygulamalar tarafından okunabilir; oturumu kapatmak tokenı geçersiz yapar.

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

</details>

