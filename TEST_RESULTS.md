# 0.2.8 — Görsel çıktı ve kota maliyeti (23 Ekim 2026)

- 140 JVM testi, derleme ve lint geçti; bu kaynakla tam emülatör instrumentation turu yapılmadı. Fiziksel telefona kurulum başarılıdır.
- Sunucu ayrıca OTPM1000 (dakikadaki çıktı tokenı) sınırı bildirdi. Önceki ayrıştırıcı yalnız TPM/ITPM okuyordu; artık OTPM ve Used alanı bulunmayan Request too large biçimi ayrılır. Tek isteğin çıktısı sınırı aşıyorsa değişmeyen isteği bekletmek/anahtar döndürmek yerine çıktı tavanı öğrenilir ve sınırlı yeni plan istenir. Gerçek Retry-After ve tükenen çıktı bütçesi korunur; başarılı istekler gerçek completion_tokens ile çıktı bütçesinden düşülür.
- Görsel gözlem kısa kontrol satırlarına geçirildi; yakın görüntüde yalnız controls döner, bölgenin sınırları cihazdan gelir. Uzun düşünme normal görüntü analizinde kapalıdır. İki doğrulanmış yanıttan sonra gerçek tamamlanma tokenlarından %35+64 payla sonraki çıktı rezervi hesaplanır; yakın görsel alt sınırı256, eylem planlama alt sınırları ayrı kalır. Eksik/geçersiz yanıt örnek sayılmaz; kesilme çıktıyı uygulamadan bütçeyi eski seviyeye döndürür. Başlangıç kota hesabı da küçülen rezervi kullanır.
- Aynı Haberler bölgesinde eski uzun düşünmeli gözlem1070 çıktı tokenı kullandı; sonraki istek OTPM1000 sınırında reddedildi. Yeni normal moddaki üç salt okuma yakın inceleme40'ar çıktı tokenı kullandı. Yerel yakalama/OCR dahil süreler1880/1655/1757ms, yalnız API770/684/686ms. Gerçek istek tavanı800/800/256 oldu; üçü de başarılı, kota beklemesi ve429 yoktu. Bu tek bölgenin tanılamasıdır; bütün oyun görevlerinin süresi/doğruluğu kanıtı değildir. Tam ekran kısa biçim ayrıca212 token/976ms API ile geçerli gözlem döndürdü.
- Genel inspect_target aracı benzersiz güncel etiket/kimlik çevresini yakın inceler; gizleme ve görüntü onayı korunur. İşaretli hücre cihazda özgün konuma çevrilir, kırpma dışı hedef reddedilir. Varsayılan tam ekran ızgarası yoktur. Bu araç şu anda Groq GPT-OSS120B/20B + Qwen görsel zincirinde sunulur; doğrudan Qwen/xAI için aynı yol açılmadı.
- Layla400 ödülünde yakın plan bilet simgesini doğru konuma ayırdı; fiziksel eylem turunda güncel piksel denetimi dokunuşu reddetti. Yeni bir ödül alınmadı. Nana18–20, Layla400, diğer etkinlikler ve genel karmaşık görev doğrulaması açıktır. Bazı yeniden kurulum sonrası denemeler yanlış başlangıç ekranında kaldı; ödül başarısı sayılmadı. Bir sonraki dar iş, gerçek hedef reddinin piksel/pencere nedenini ölçmek ve animasyonu eski hedef değişiminden ayırmaktır.
- Ham ekranlar, API yanıtları ve hesap bilgileri depoya eklenmez.0.2.8 geliştirme yayını bu değişiklikleri içerir; önceki0.2.7 bağlantısının içeriği değiştirilmez.

# Hız ve görsel hedef eşlemesi — 23 Ekim 2026

- Yerel bekleme regresyonları: işlem öncesi/salt okuma0 yapay uyku, hemen değişip duran ekranda80ms,240ms geciken geçişte320ms, etkisiz işlemde640ms, sürekli değişimde1200ms, boş geçişte400ms ve400ms yükleme etiketinde480ms. Bunlar sanal saatle politika testleridir; fiziksel toplam görev süresi ölçümü değildir. Eski ekrana erken devam edilmemesi ve sınırsız beklenmemesi sınanır. Açık `wait` aracının alt sınırı500→80ms, üst sınırı10000ms oldu; negatif/sınır dışı değerler reddedilir. OCR'nin ayrı601ms beklemesi kaldırılırken ortak350ms yakalama koruması kaldı.
- Hız düzeltmesi: alınmış ödülün tek `Tamam/OK` hedefi yerel olarak kapatılır; sonuç belleğe kapatmadan önce alınır. Önizleme, satın alma/takas/kullanım onayı, iki OK, boş öğe, hassas alan ve değişen pencere/hedef için regresyon testleri vardır. Bu yolun bulut çağrısı0'dır; gerçek yeni ödül sonucunda otomatik kapatma henüz gözlenmedi.
- Son fiziksel salt okuma tanılamasında görsel API1201ms, planlayıcı1194ms sürdü; iki istek toplam2395ms (kota beklemesi olmayan tek örnek, görev süresi karşılaştırması değildir). Görsel model artık adaylar döndürdü; Etkinlik Mağazası fiyatları satın alma olarak ayrıldı. Ön plan penceresi bayrağını yine yanlış false bildirdi; genel algılama doğruluğu çözülmüş sayılmaz. Bu tanılama hiçbir cihaz eylemi yürütmedi.
- Güncel görsel adaylar görüntü pikseliyle bildirilir ve cihazda özgün boyuta ölçeklenir; önceki normalize koordinat denemesi canlı ekranda yanlış hedef gösterdi. JVM örnekleri960×434→2688×1216 dönüşümü, kademe numarası/ödül simgesi ayrımı, eski/uydurma kimlik, alınmış/devre dışı hedef, yön değişimi ve şablonun hedef yapılamamasını kapsar. Strict görsel şema canlıda eksik nesne400 ürettiğinden yalnız gözlem JSON object moduna alındı; bütün alanlar yerel doğrulanır. Eylem şemaları korunur.

# Görsel yanıt kurtarması — 23 Ekim 2026, devam

- Son kaynak: **140 JVM testi, 0 başarısızlık**, derleme ve lint geçti. Yeni örnekler reddedilen metnin geri bildirime kopyalanmaması, hatalı tür/geometri tanılaması, yarım kalan JSON metni, geri bildirimin görsel modele ulaşması ve yalnız ilgili yeniden denemede genişletilen yanıt bütçesinin sonraki normal adımda düşürülmesini kapsar. Ücretsiz ödül görevinde satın alma/takas etiketinin kimlik, koordinat, uzun basma veya seri dokunmayla seçilmesi ve Türkçe ödülleri al talimatının da sonuç kanıtı gerektirmesi ayrıca test edildi. Testlerde gerçek sağlayıcı yerine MockWebServer kullanılır.
- Canlı sandık durum kontrolü ve Yıldız Üyelik turu yeni bir ödül doğrulamadı; görsel `json_validate_failed` hataları ve istek sınırı nedeniyle durdular. Art arda başarısız görsel yanıtların planlayıcı/cihaz eylemi olarak yürütülmediği görüldü. Bu turlar başarı sayılmaz.
- Daha ayrıntılı tanılamada `screen_observation` yanıtının kapanmamış metin alanıyla kesildiği gözlendi. Önceki kurtarma geri bildirimi görsel istekten çıkarılıyordu. Artık yalnız son başarılı araç kararından sonraki uygulama geri bildirimi görsel modele iletilir; önceki adımların geri bildirimi tekrar taşınmaz. Kesilme/çıktı sınırı işareti varsa tek izinli yeniden denemede görsel çıktı bütçesi800→1600 olur; normal adımlar800 kalır. Tüm mevcut kota, görev isteği ve süre sınırları korunur. Bu, sunucudaki bütün400 hatalarının çözüldüğü iddiası değildir.
- Debug tanılama son şema hatasının modelini ve yalnız yapısal özetini korur; reddedilen ekran metni/eylemi saklanmaz ve yeniden yürütülmez. Sonraki başarılı API yanıtı bu yapısal tanılamayı silmez; yeni görevde sıfırlanır.
- Son salt okuma kontrolü iki API isteğiyle, görünür bir başlık bulunmadığını ve gözlenen NEW/FREE etiketlerini bildirerek bitti. Bu dar gözlem sonucu, ödül toplama başarısı sayılmaz. Nana turu iç görev paneline ulaştı; ekranda uygun görevler ve Hepsini Al görüldü. Bir yanlış koordinat ön plan sınırıyla engellendi. `tap.id` alanının benzersiz tam görünen metni de kabul ettiği araç açıklamasında netleştirildi; bulanık eşleştirme veya sabit oyun koordinatı eklenmedi.
- Sonraki Nana turu gözlenen Hepsini AI hedefini kullandı. Bağımsız fiziksel ekran karşılaştırmasında görev ilerlemesi1800→2040, seviye18→20 oldu: **240 etkinlik EXP** doğrulandı. Ajan daha sonra Etkinlik Mağazası/Takas Hatırlatıcısı alanını ücretsiz seviye ödülüyle karıştırdı; geliştirici turu durdurdu. Kontrolde etkinlik parası400 kaldı; yeni bir takas ödülü iddia edilmedi. Bu hatadan sonra ücretsiz ödül görevlerinde gözlenen satın alma/takas etiketlerine yerel ret eklendi. Bu ret yalnız gözlenen etiketlere dayanır; tüm etiketsiz fiyat simgelerini tanıdığı iddia edilmez.
- Açılmış18/19/20 kademelerini alma turu3 dakika sonunda durdu. Kademe numarası/önizleme seçimi, gerçek ödül simgesine dokunmayla karıştırıldı; bu kademelerin alınması henüz doğrulanmadı. Görsel yanıt kesilmesi için genişletilen bütçe yoluna ait hata işaretleri de canlı kayıtta görüldü; bu değişiklik tüm kesilmeleri önlemedi. Sonraki temel iş, görsel kontrollerin görevden bağımsız, sınırlı adaylar ve görüntü piksel konumlarıyla ayrıştırılıp cihazda eşlenmesiydi; bu eşleme aşağıdaki kaynakta uygulandı, ödül sonucu doğrulaması açık; yeni uygulamaya özel koordinat eklemek değildir.
- Bu ek kaynak fiziksel telefona kuruldu; son kaynakla tam emülatör instrumentation turu yapılmadı. Yayımlanan0.2.7 APK bu devam düzeltmelerini içermez. Tüm alınabilir ücretsiz ödüller ve farklı karmaşık görevler henüz doğrulanmadı.

# Yayımdan sonraki düzeltmeler — 23 Ekim 2026

- JVM: **94 test, 0 başarısızlık**; derleme ve lint geçti. Yeni regresyon örnekleri: değişen OCR kimliği/koordinatla etkisiz hedefi tekrar seçme, araya başka eylem girme, gerçek sayaç/pencere/cihaz değişikliğinde yeniden değerlendirme, aynı bölmede etkisiz kaydırma, ön plan penceresi arkasındaki hedefin reddi, yön değişimi ve geçersiz geometri. Mock sağlayıcı zinciri, görsel sınırın planlayıcı yanıtına taşınıp arka plan hedefini engellediğini ayrıca sınar. Bu örnekler genel görsel anlama doğruluğu kanıtı değildir.
- Fiziksel RedMagic 11 Air'de ilk dar ücretsiz sandık denemesi reklam pencerelerinde kaldı; 12 gerçek API isteğinde durdu. Bir Mağaza dokunuşu ön plan reklamının arkasındaydı. Bu başarısızlık sonrasında yapılandırılmış ön plan sınırı ve yerel yürütme engeli eklendi.
- İkinci dar deneme mağazaya girdi ve günlük ücretsiz sandığı aldı. Bağımsız ekran kontrolünde **Alınan Ödüller — Cam Kılıç ×1** ve kullanılan sandık simgesi görüldü. Model kararları ve fiziksel ekran birlikte incelendi; geliştirici sandık düğmesine basmadı. Bu tek ödülün alınması için kanıttır.
- İkinci turda bir Qwen `json_validate_failed`400 yanıtı geldi; başarısız çıktı uygulanmadı ve tek taze deneme yapıldı. Bir arka plan dokunuşu yeni ön plan sınırıyla engellendi; ardından `press_back` ödül penceresini kapattı. Tur 12 API isteğinde (yaklaşık 108 saniye) kesildi; son `finish_task` raporu gelmedi. Bu nedenle eksiksiz uçtan uca başarı veya kontrollü hız kazancı sayılmaz.
- Son kaynak için Android instrumentation yeniden çalıştırılmadı. Aşağıdaki 24/24 emülatör sonucu önceki 0.2.7 kaynağına aittir. Son sınırlı tekrar engeli derlemesi fiziksel telefona kuruldu (`adb install -r: Success`); ana activity `Status: ok`, servis `enabled=true; connected=true; running=false`. Geçici ekranı açık tutma ayarı önceki değerine döndürüldü. Tüm ödüller ve diğer karmaşık görevler hâlâ açık.
- Güncel çalışma sırası [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) içinde. Ham ekranlar ve kişisel tanılama kayıtları depoya eklenmez. Bu ek düzeltmeler yayımlanan 0.2.7 APK'da bulunmaz.

# 0.2.7 Orbit — geliştirme doğrulaması (22 Ekim 2026)

- Güncel JVM çalıştırması: **84 test, 0 başarısızlık**; eyleme özel görsel şema, model yönlendirme, görüntü base64 verisinin metin tokenı sayılmaması, desteklenmeyen görüntünün metin modeline gönderilmemesi ve doğrulama geri bildirimi dahil. Hedef çevresindeki görüntü farklarıyla sabit hedef/değişen hedef/pencere/yön kontrolleri ayrıca test edildi.
- Görsel hedef denetimi eklendikten sonra Android 16 emülatörde **24/24** test geçti (2m22s); görev boyunca görüntü izniyle gerçek ölçekli yakalama, genel görüntü izninin zorunlu kalması, MCP/default yürütücünün ayrı fiziksel onayı ve peş peşe üç ekran yakalaması dahil. Kişisel telefonda instrumentation çalıştırılmadı.
- İlk emülatör turunda hızlı durdur/başlat testinin ayarlar ekranı açılışını sabit 1200 ms sonra kontrol etmesi başarısız oldu. Gerçek ayarlar penceresini en fazla 8 saniye bekleyen koşullu kontrol sonrası 22/22, sonra 24/24 geçti. Yeni görevin durumunun eski iptal callback'iyle ezilmemesi denetimi korunur.
- Fiziksel RedMagic'te animasyonun salt görüntü okuma isteğini eski eylem gibi reddetmesi düzeltildi. Ardından canlı Android screenshot hata kodu3 görüldü: OCR yakalamasının hemen arkasından gelen bulut görüntü isteği platformun kısa-aralık sınırına çarpıyordu. Ortak yakalama sırası ve yalnız bu hata için tek geçici tekrar eklendi. Sonraki gerçek görüntü isteği başarılı oldu; korunan ekranlar yeniden denenmez.
- İlk Qwen görsel yanıtları, JSON içinde ayrıca JSON metni üretme veya ortak parametre alanlarını yanlış eyleme ekleme nedeniyle reddedildi; telefon işlemi uygulanmadı. Qwen için eylem adına bağlı, türlenmiş `anyOf` şeması eklendi. 21:42 canlı turunda `get_screen` ardından geçerli eylemler geldi; sonraki metin isteğinde seçili120B, 2901 girdi tokenı/498 ms API süresi görüldü. Bu kontrollü toplam hız karşılaştırması değildir.
- Kısa lobi gezinme turu 9 adımda modelin lobi görünür raporuyla durdu. Geliştirici ekran kontrolünde lobi arkasında davet ret nedeni penceresi hâlâ açıktı. Bu sonuç tam temiz gezinme veya ödül başarısı sayılmadı; geniş ödül taraması yeniden başlatıldı.
- Canlı turda OCR etiketinin yazımı ve buna bağlı kimliği her okumada değişirken sabit Nana sekmesi reddedildi. Aynı paket/penceredeki yerel hedef görüntüsünü karşılaştırarak eski OCR kimliğini doğrulanmış konuma bağlama eklendi; son yerel kontroller geçti, canlı ödül testi sürüyor.
- Sonraki tam emülatör tekrarında23/24 geçti; bağlantısız başlatma testinin metin alanına yazma sonrası görünür metni bekleme denetimi bir kez başarısız oldu. Aynı test değiştirilmeden tek başına tekrarlandığında geçti. Bu aralıklı test başarısızlığı gizlenmedi. Son kaynakla tam tekrar 2m19s içinde 24/24 geçti.
- Görev boyunca görüntü izni varsa oyun/OCR ekranı artık her kararda güncel görüntüyle değerlendirilir; salt metin adımları seçilen modelde kalır. İlk otomatik görsel turda Nana etkinliği, Git ve18. seviye alanına ulaşıldı; ödülün alınması doğrulanmadı. Sunucunun `json_validate_failed`400 yanıtı da başarısız çıktıyı yürütmeden tek yeniden planlama bütçesine alındı.
- Canlı hata gerçek ayrımı gösterdi: genel başlık8000 TPM iken sunucu ayrıca **7000 ITPM** (giriş tokenı/dakika), Used3732, Requested5276 bildirdi. Bu ayrı sınır için kalan/refill hesabı, sonraki başarılı istekleri düşme ve sunucunun bildirdiği istek maliyetiyle tahmin düzeltme eklendi. Deterministik testler bu sınırın8000 TPM başlığıyla silinmediğini doğrular; canlı tekrar sürüyor.
- Son mimaride Qwen görev hedefini görmeden yalnız ekranı betimler (reasoning=none); seçili GPT-OSS bu güvenilmeyen gözlemi orta akıl yürütmeyle planlar. Görsel kullanım tahmini görüntü kabul maliyetinin altına düşmez. Odaklı uygulama penceresi önceliklendirilir; OCR metni kesin tıklanabilir sayılmaz. Son JVM/derleme/lint ve tam emülatör turu geçti.
- Canlı turda yanlış sekme ve yanlış hedef seçimleri devam etti; bu turda yeni ödül kazanımı doğrulanmadı. Son test 200000 günlük token sınırına takılınca durduruldu. Telefon bağlantısı yok; kullanıcı şu an bağlayamıyor. Tüm alınabilir ücretsiz ödüller, farklı oyunlar ve genel karmaşık görev başarısı henüz doğrulanmadı. Yeni görüntü hazırlığı düzeltmesi fiziksel telefonda doğrulanmadı. Sonraki çalışma [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) kabul ölçütleriyle ilerleyecek.

# 0.2.6 Orbit — geliştirme doğrulaması (22 Ekim 2026)

- Güncel JVM kontrolü: **72 test, 0 hata/başarısızlık**, derleme ve lint geçti. Yeni testler ortak eylem şeması, katı JSON istek gövdesi, protokol/geçmiş eşlemesi, korunmuş hedef/sonuç verisi, hata yanıtındaki kota başlıkları, tek OCR etiketine koordinat bağlama ve OCR konum farkları yüzünden gizlenen tekrarları kapsar. Bunlar tek başına canlı görev başarısı değildir.
- Android 16/API36 emülatörde son 0.2.6 koduyla **21/21** kabul testi geçti (2m14s). Bir uzun görevde araya başarılı işlemler giren üç ayrı 429 sonrası ilerlemenin korunması ve ardışık hataların sınırlandırılması test edildi. Ağ hatası testlerinde sentetik sağlayıcı kullanılır; gerçek katı JSON istek gövdesi JVM ve canlı API testleriyle ayrıca doğrulanır.
- Tek ortak işlevi zorunlu seçen ilk optimizasyon, canlı görevde `Tool choice is required, but model did not call a tool` hatasını ortadan kaldırmadı. Bu deneme başarı sayılmadı. Ardından desteklenen modellerde `response_format=json_schema`, `strict=true` kullanan tek eylem kararı eklendi; eski araç geçmişi bu yolda düz JSON karar/gözlem geçmişine çevrilir. Yerel doğrulama, eksik/kesilmiş yanıt reddi ve mevcut izin kontrolleri korunur. İlk canlı katı JSON turunda 200 yanıt, 2705 girdi tokenı / 1058 ms API süresi görüldü. Eski koordinat ekran değişimi kontrolü birkaç eylemi reddetti; bunun ardından tek gözlenmiş OCR etiketine bağlama eklendi. Bu kayıt tam görev başarısı veya tüm 400 hatalarının çözüldüğü anlamına gelmez.
- Fiziksel RedMagic'e 0.2.6 geliştirme APK'sı kuruldu ve erişilebilirlik bağlantısı doğrulandı. Önceki canlı isteklerde 3422–3828 girdi tokenı ve 0.6–1.4 saniye API süresi görüldü. Kısaltılan istemle bir sonraki istekte 2770 girdi tokenı / 951 ms ölçüldü; ekran içerikleri farklı olduğundan kontrollü hız karşılaştırması sayılmaz. 8000 TPM ve beklemeler devam eder.
- İlk ortak araç biçimi denemesinde model eski `tap` işlevini doğrudan çağırarak 400 verdi; sunucu tarafında `android_action` zorunlu seçimi ve açık biçim talimatı eklendikten sonra gerçek eylemler döndü. Sonraki `swipe(milliseconds=500)` yerel bilinmeyen parametre hatası sınırlandırılmış isteğe bağlı süre desteğiyle giderildi.
- Son canlı turda yinelenen Nana sekmesi dokunuşları görüldü ve görev elle durduruldu. OCR tekrar düzeltmesi bunun ardından kuruldu; uçtan uca sonucu ayrıca doğrulanmalıdır. Tüm alınabilir ödüller henüz doğrulanmadı.
- Sistem çıkış kaydında Orbit SIGKILL ile kapanırken aynı anda başka uygulamalar da kapanmıştı. Yalnızca Orbit için Android pil istisnası ve RedMagic `Arka plan çalışıyor: İzin veriliyor` ayarı uygulandı, ekranla doğrulandı. Bu ayarların tüm olası kapatmaları önlediği henüz kanıtlanmadı.

## 0.2.5 tarihsel doğrulama

- Güncel kaynak: 60 JVM testi, derleme ve lint geçti. Android 16 emülatörde yeni `malformedCallGetsOneFreshPlanAndRepeatedFailureStopsWithoutDeviceReceipts` testi geçti: `tool_use_failed` sonrası taze ekranla tek plan denemesi yapılır; tekrar hata verirse iki sağlayıcı çağrısından sonra durulur, başarısız çıktıya cihaz makbuzu eklenmez. Bu test sentetik sağlayıcıyla kontrol akışını doğrular; canlı Groq hatasının temel nedenini veya oyun başarısını kanıtlamaz. Bu son kurtarma düzeltmesi henüz fiziksel cihaza kurulmadı ve yayımlanan 0.2.5 APK içinde bulunmaz.
- Fiziksel cihazda 18:49 denemesi: ajan başladı, ancak değişen oyun ekranı/FPS nedeniyle eski planlar reddedildi; ödül toplanmadı. Üstteki OCR FPS etiketi artık ekran imzasını değiştirmez; aynı paket/pencerede `press_back` satır kimliklerine bağlı değildir. Tıklama hedefi ve pencere değişimi korumaları korunur. Bu düzeltmenin 59 JVM testli derlemesi telefona kuruldu; canlı etkisi henüz doğrulanmadı.
- Sonraki denemede Groq `400 tool_use_failed` verdi. Hesapta bulunmayabilecek sabit bir model önerisi kaldırıldı; geliştirici tanılamasına anahtar kalıpları maskelenmiş, sınırlı hata açıklaması eklendi. Son test başlatıldıktan sonra USB yeniden kaybolduğu için durumu okunamadı; süreç öldü veya görev tamamlandı diye sayılmaz.
- Yayın sonrası kaynak düzeltmesi: aynı `Tebrikler` başlığını taşıyan farklı ödüllerin gözlenen adları/miktarları artık sınırlı ayrı kayıtlarda korunur. Tekrar okunan aynı ekran çoğaltılmaz; bu kayıtlar tüm ödüllerin alındığına dair bağımsız kanıt sayılmaz. Güncel kaynakta 58 JVM testi, derleme ve lint geçti. Bu ek düzeltme yayımlanan 0.2.5 APK içinde henüz bulunmaz; aşağıdaki 20 cihaz testi yayımlanan APK sürümüne aittir.
- `testDebugUnitTest`: 57 test, 0 başarısızlık. Token bütçesi varken iki ardışık istekte ek bekleme olmadığı; yetersiz token için yalnızca eksik miktarın ve geçen zamanın hesaba katıldığı; 429 Retry-After ve günlük istek sıfırlanmasının korunduğu; seçilen 120B modelinin değiştirilmediği test edildi. Bunlar sahte HTTP sunucusu ve deterministik saat girdileriyle yapılan testlerdir.
- `connectedDebugAndroidTest`: Android 16/API36 emülatörde 20/20 geçti. OCR motoru, ekran kimlikleri, yanlış Ayarlar alt sayfasını sürdürmeme, 429 sonrası ilerleme/taze gözlem, beklerken durdurma ve bağlantısız hizmetten başlatma açıklaması dahil. Kişisel telefonda instrumentation çalıştırılmadı.
- `assembleDebug` ve `lintDebug` başarılı. Lint uyarıları gizlenmedi.
- Fiziksel RedMagic üzerinde canlı Groq 120B, 15 Görev Atlama Kuponu sonucunu gözledi. Yeni yedek anahtara şifreli geçişten sonra canlı model yanıtı alındı.
- Geliştirici görsel ADB denetiminde: 240 Düşsel Çekirdek; Layla 250 puan deneme kademesi; Chou yan ödülleri ve kalıcı Yıldız Döven kostümü; karnaval 16. seviye ödülleri; ücretsiz üyelik ödülleri; ücretsiz mağaza sandığı; ücretsiz çarktan 50 Sihir Tozu; 10 Yıllık Serüven unvanı alındı. Gün yenilenince ayrıca giriş ödülleri toplandı (kupon toplamı30, Layla330, karnaval seviye17). Özel fotoğraflar ve oyun ekranları repoya eklenmedi.
- Bu elle denetlenmiş alımlar, ajanın tüm oyunu kendi başına tamamladığına kanıt değildir. Son ödül taraması USB kesildiği için eksik; tüm alınabilir ödüller doğrulanmış değildir. Yeni hız sürümünün fiziksel cihaz hızı ve karmaşık genel görev başarısı henüz ölçülmedi. Oyun içinde ajan süreci kapanması da gözlendi; nedeni henüz doğrulanmadı.

Aşağıdaki bölüm eski sürümlerin tarihsel kaydıdır.
# Test sonuçları — 21 Ekim 2026

## 0.2.4 güncellemesi

- Görev sınırı **120 adım / 20 dakika**. Fiziksel RedMagic cihazında yeni APK kuruldu; canlı görev günlüğünde `2/120` görüldü. Groq kota ve hız sınırları değişmez.
- Son JVM çalıştırması: **42 test, 0 başarısızlık**; derleme ve lint başarılı.
- Android 16 emülatörü: **15/15 test geçti**. Testler kişisel telefonun anahtarını veya erişilebilirlik ayarlarını değiştirmeden ayrı cihazda çalıştırıldı.
- Hızlı durdur/yeniden başlat akışındaki foreground-service başlangıç yarışı düzeltildi. Son görev durumu ve sınırlı geçmiş şifreli saklanır; kesilen görev otomatik sürdürülmez.
- Kaynak kimlikleriyle hedef çözümleme, tıklanabilir üst öğe/önizleme bağlantısı, taze UI ağacı, yalnızca sayısal hesap makinesi sonuçlarını okuyabilme ve aynı pencerede sınırlı tuş dizileri eklendi. Pencere/hedef değişirse dizi durur.
- Canlı Groq + fiziksel cihaz testinde Ayarlar arayüzünden ana ekran duvar kâğıdı değişti; ana ekran kimliği değişirken kilit ekranı kimliği korundu. Kullanıcı doğru kamera fotoğrafının göründüğünü doğruladı. Ajan işlemden sonra gereksiz gezinip döngü korumasına takıldığı için bu deneme uçtan uca ajan başarısı olarak sayılmadı.
- Önceki çok uygulamalı denemede hesap makinesinde `137 × 24 = 3288` okundu ve otomatik döndürme `0 → 1 → 0` doğrulandı. Deneme önceki 24 adım sınırında kesildi; tamamlandı sayılmadı. 120 adımlık tekrar denemesi hedef ayar yerine geri gezinmeye başladığı için altıncı adımda elle durduruldu; otomatik döndürme başlangıç değerinde kaldı. Genel çok uygulamalı görev başarısı henüz doğrulanmadı.

Aşağıdaki bölüm ilk 0.1.0 sürümünün tarihsel kabul kaydıdır; güncel sonuçlar yukarıdadır.

Sürüm: 0.1.0, `com.universal.agent`, Android 11+; debug APK.

**Fiziksel cihaz güncellemesi:** Kullanıcının RedMagic 11 Air (NX799J, Android 16 / API 36) telefonunda tarayıcıdan APK kurulumu Play Protect tarafından engellendi. Kullanıcının yetkilendirdiği USB geliştirici bağlantısıyla aynı APK için `adb install -r` **Success**, ana activity için `am start -W` **Status: ok** döndürdü; kurulu paket ve öndeki activity ayrıca doğrulandı. Play Protect ayarları değiştirilmedi. Kullanıcı kurulum sihirbazından sistem Erişilebilirlik ekranına ilerledi ve servis listede görüldü; bu aşamada kapalıydı. Fiziksel cihazda tüm kontrol araçları ve canlı Grok akışı henüz test edilmedi.

Otomatik cihaz testleri Android 16 / API 36 x86_64 emülatörde yapıldı. Diğer OEM cihazları ve Android 11–15 ayrıca denenmedi. **Gerçek xAI API anahtarı kullanılmadı:** canlı Grok bağlantısı, canlı görüntü anlama ve canlı Grok → telefon uçtan uca akışı çalıştırılamadı. Protokol testlerindeki model yanıtları MockWebServer ile sentetiktir; Android eylemleri gerçek emülatör API'leriyle test edildi.

## Ölçülen sonuçlar

- `assembleDebug`: başarılı; APK üretildi.
- JVM testleri: **14 test, 0 hata/başarısızlık**.
- Android instrumentation: **10 test, 0 hata/başarısızlık**.
- `lintDebug`: **0 hata**; daha yeni bağımlılık sürümleri, Türkçe sabit metinler, KTX önerileri ve API 31 niteliğinin API 30'da kullanılmaması gibi uyarılar bulunur. Uyarılar gizlenmedi; ham rapor `evidence/lint-results-debug.txt` içindedir.
- APK `apksigner verify --verbose`: **başarılı, v2 imzası geçerli**, Android Debug / RSA 2048. v3/v4 imzası yok; varmış gibi raporlanmaz.
- `adb install -r`: **Success**. Ana activity açıldı; sihirbaz ve ana ekran ayrıca görsel olarak incelendi.
- APK SHA-256: `de79578b1ec994fe274204037d4ca36dbc45d549271ce993bff67cd11b9252cc`.

JVM testleri: JSON şemaları, bilinmeyen araç/parametre, eksik/yanlış tür, hedefi olmayan dokunma, içerik boyutu, Responses HTTP gövdesi/araç devamı, 401 gizlilik/hata yönetimi, 402/429 açıklamaları, kesilen bağlantıda tekrar yapmama, yerel istek sınırının ağı durdurması, gönderilmiş görüntünün sonraki istek geçmişinden çıkarılması.

Emülatör testleri: ana ekran/API alanı, Keystore şifreleme geri okuması, gerçek UI ağacı ve ayar açma, gerçek erişilebilirlik screenshot API'si, fiziksel onaylı dinamik öğe tıklaması, geçersiz eylemin başarısız dönmesi, reddedilen onayın tıklamayı iptal etmesi, yerel ajan doğrulama/durdurma, MCP gerçek HTTP kimlik/Origin denetimi ve gerçek cihaz aracı, sistem SAF klasör seçimi/izin verme/yeni belge yazma/geri okuma/listeleme. Oluşturulan geçici test belgesi test sonunda verilen SAF izniyle silindi.

## İstenen 18 kabul senaryosu

| # | Senaryo | Gerçek sonuç |
|---|---|---|
| 1 | APK derlemesi | Başarılı. Gerçek APK, wrapper ve kaynaklar teslim edildi. |
| 2 | Android'de açılış | Emülatörde başarılı. RedMagic 11 Air fiziksel telefonda USB geliştirici kurulumu ve ana activity açılışı başarılı; tarayıcıdan kurulum Play Protect engeline takıldı. |
| 3 | Ana ekran | UIAutomator ve görsel inceleme başarılı; `evidence/home.png`. |
| 4 | Anahtar girişi | API metin alanının varlığı doğrulandı; Keystore kaydetme/okuma ayrı Android testiyle geçti. Gerçek anahtar girilmedi. |
| 5 | Grok bağlantı testi | Test düğmesi gerçek Responses API'ye bağlı; **canlı test çalıştırılamadı**. Yerel HTTP protokol/401/bağlantı kesilmesi testleri başarılı. |
| 6 | Erişilebilirlik servisi | Emülatörde bağlandı. Test için UiAutomation'ın servis bastırması kapatıldı; etkinleştirme yalnızca ayrılmış emülatörde ADB ile yapıldı. Kullanıcı cihazında manuel izin gerekir. |
| 7 | UI hiyerarşisi | Gerçek `com.android.settings` ağacında 5'ten fazla öğe okundu. |
| 8 | Ekran görüntüsü | Gerçek AccessibilityService API'siyle ARGB görüntü alındı. xAI'ye canlı görsel gönderilmedi. |
| 9 | Butona dokunma | Gerçek ayar ekranında dinamik öğe kimliği, ekrandaki onay ve sistemin eylem kabulü doğrulandı. Bu, hedef görev anlamının otomatik doğrulandığı iddiası değildir. |
| 10 | Ayarlar uygulaması | Gerçek Intent ile açıldı; öndeki paketin ayarlar olduğu doğrulandı. |
| 11 | Grok araç çağrısı | Sentetik Responses araç çağrısı ayrıştırıldı. **Canlı Grok çalıştırılamadı**. |
| 12 | Grok → gerçek eylem | Android yürütücü ve MCP'den gerçek araç ayrı ayrı geçti. **Canlı Grok → cihaz zinciri çalıştırılamadı**. |
| 13 | Sonuç doğrulama | Yerel ayar açma ve dosya geri okuması başarılı. Genel görevlerde Grok'un semantik değerlendirmesi garanti edilmez. |
| 14 | Durdurma | Başlatılan yerel görev durduruldu; red onayı mutasyon yapmadan iptal etti. Uygulama, üst ekran kontrolü ve bildirim durdurma yolları içerir; her OEM bildirimi denenmedi. |
| 15 | API kesilmesi | MockWebServer bağlantıyı kestiğinde güvenli hata ve tek istek doğrulandı; gerçek xAI kesintisi denenmedi. |
| 16 | Dosya oluştur/kaydet | Gerçek sistem klasör seçicisi, kalıcı SAF izni, Türkçe UTF-8 belge kaydı, geri okuma ve listeleme emülatörde geçti. PDF görüntüleyicide açma ve ad değiştirme ayrıca çalıştırılmadı. |
| 17 | Başarısız eylem | Olmayan uygulama için `ok:false`; onay reddinde iptal; kabul edilmiş dokunma için `verified:false`. |
| 18 | MCP parametreleri | `initialize`, `tools/list`, `tools/call`, token/Origin, cihaz bilgisi ve bilinmeyen araç hatası gerçek yerel HTTP üzerinden geçti. Üçüncü taraf resmî MCP istemcisiyle birlikte çalışma ayrıca denenmedi. |

## Düzeltme kaydı

İlk derlemede en yeni Compose BOM SDK 37 gerektirdi; SDK 36 ile uyumlu BOM seçildi. İlk cihaz testlerinde UiAutomation erişilebilirliği bastırdı; test yapılandırması düzeltildi. Varsayılan Android Button büyük harf dönüşümü nedeniyle onay düğmesini test bulamadı; görünür metin ve test düzeltildi. SAF testinin ilk dönüş türü JUnit için void değildi; düzeltildi. Lint'in Windows SDK yolu, ağ güvenliği şeması ve Compose StateFlow kullanım hataları düzeltildi. Son sonuçlar yukarıdaki başarılı çalıştırmalardır; ilk hatalar gizlenmedi.

## Tekrarlama

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest connectedDebugAndroidTest lintDebug --console=plain
```

Emülatör testi için API 36 cihazı gerekir; MCP testinde API düzeyi 36 varsayımı vardır. Testler erişilebilirlik ayarını değiştirir; kişisel telefon üzerinde çalıştırmayın. Ham JUnit XML, son build logları ve lint raporu `evidence/` içindedir. Gerçek API testi için uygulamaya anahtarı kendiniz girin; CI/depo sırrı gerektirmez.
