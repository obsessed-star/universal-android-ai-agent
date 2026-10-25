# Orbit0.2.15-dev.20 — Groq karar ve toparlanma düzeltmeleri

25Ekim2026. Kullanıcı koşulları: Groq korunacak, ücretsiz kullanım ve telefonda çalışma devam edecek. Başka sağlayıcı veya yerel model kurulmadı. Bütün MLBB günlük/etkinlik ödülleri, başka oyunlar ve genel telefon işleri henüz kabul edilmedi.

## Son davranış

- Ödül kararlarında özel JSON/JSON-içinde-JSON zarfı yerine Groq'un doğrudan araç çağırma protokolü kullanılıyor. Parametrelerin kendi türleri ve gerekli alanları araç tanımında sunuluyor. Diğer görevlerin mevcut protokolü korunuyor.
- Ödül kararları yalnız ilgili13 araç türüne daraltılıyor; yalnız önceden sunulmuş araçlar seçilebilir. Güncel ekrandaki ilk50 satırdan özel/devre dışı/kapsam dışı dokunma hedefleri çıkarılıyor. Tap yalnız güncel id seçebilir; x,y alanları sunulmuyor. Son ekranın ardından üretilen geçerli visual.* hedefleri eklenebiliyor; eski görüntünün hedefleri taşınmıyor.
- Sunucu şemayı ihlal eden bir yanıt döndürse bile araç adı, alanları, parametre türü ve güncel hedef/kanıt kimlikleri yerelde denetleniyor. Bir kararda en çok1 araç çağrısı kabul ediliyor. Bu kontroller enabled/claimed anlamı veya ödül makbuzu üretmiyor; kapsam, taze ekran/piksel ve sonuç denetimleri devam ediyor.
- Geçmişteki tek görüntü gözleminin sonraki metin adımlarını da sürekli medium düşünmeye sokması düzeltildi. Ödül kararları low,1500token başlangıç bütçesiyle yürür; öğrenilen alt bütçe1024(sunucu tavanları saklıdır). Bu kaynak tüketimi değişikliği uçtan uca hız kazancı olarak henüz ölçülmedi.
- Görüntü şeması reddinde controller'ın izin verdiği tek yeniden gözlem JSON object biçimini deneyebilir; yerel geometri/rol/tür denetimleri korunur. Yarım çıktı onarılıp yürütülmez. Gizli sağlayıcı tekrarları eklenmedi.
- İki geçersiz görüntü gözlemi sonrası ödül koşusu görsel araçları kapatıp okunabilir OCR/native bölümlerle sınırlı devam edebilir. Belirsiz simgeler ve tüm-görev verified=true engellenir; eksik görsel kontroller raporlanmalıdır.
- Salt okunur kapsam kaydı modelin gerçekten gördüğü karar ekranındaki kanıta bağlanır. Dönen mağaza reklamı sonradan değiştiğinde eski karar kanıtı rastgele güncel satırlarla değiştirilmez. Bu kayıt model değerlendirmesidir; hiçbir dokunuş yetkisi sağlamaz. Cihaz eylemleri güncel ekranla yeniden denetlenir.
- Son hata bildirimi düzeltmesi: sağlayıcının missing properties hatasındaki status/evidence_ids gibi bilinen alan adları yeniden planlamaya iletilir. Önceki özet yalnız reddedilen JSON boyutunu iletiyor, asıl eksik alanı kaybediyordu. Ham failed_generation, ekran metni ve bilinmeyen alan adları geri bildirime kopyalanmaz.

## Doğrulama

258/258 JVM testi; testDebugUnitTest, assembleDebug ve lintDebug başarılı. Kapsam: güncel/eski görüntü kimliği ayrımı; özel/devre dışı/kapsam dışı hedefler; çıplak koordinat ve eski kanıt reddi; gerçek gönderilen native120B araç şeması; isteğe bağlı discovered olmadan kapsam çağrısı; gönderilmemiş araç/alan kontrolü; parametresiz typed işlemler; hatalı görüntü konumunun planlayıcıya ulaşmaması; geçmiş görüntünün düşünme düzeyini değiştirmemesi; değişen reklamla salt okunur karar kanıtının saklanması; eksik alanın hassas veri taşımadan geri bildirime ulaşması.

## Canlı deneme sonucu ve sınırlar

- Başlangıçta telefon ADB'de görünüyordu. Media50,brightness94,alarm14 başlangıç olarak okundu. Bu turda ses/alarm değişikliği yapılmadı; son okunabilen dev.19 durumunda aynıydı.
- Kısa Git MLBBdeki günlük görevleri topla. komutuyla uygulama kendiliğinden açıldı ve mağazaya geçildi. Bu ödül alma kanıtı değildir.
- 120B ücretsiz günlük token kotası doldu: sağlayıcı200000limit,198700kullanılmış token bildirdi. Aynı Groq sağlayıcısındaki20B modeliyle sınırlı karşılaştırmalar yapıldı. Ücretli plana geçilmedi.
- Görüntü JSON yeniden gözlemi bir dev.15 denemesinde HTTP200 ve geçerli gözlem üretti; ayrı koşularda yine başarısız oldu. Bu yolun bütün ekranlarda çalıştığı söylenemez.
- Native protokol kapsam çağrıları üretti; dev.18'de iki geçersiz görüntü sonrası OCR ile sınırlı devam yolu canlıda tetiklendi. Ardından dönen reklam nedeniyle salt okunur kanıt reddi tekrarlandı; karar ekranına bağlı kayıt bunun üzerine düzeltildi.
- Son telefona kurulup hash eşleştirilen yapıdev.19(versionCode35). Hash:30f7dea07395a3238d0f2564dfbd78940fa1d3a5d9b039642b1f1eedf153e883. Bu son koşu yine missing status araç doğrulama hatasında durdu; yeni makbuz yok, catalogAudited=false, running=false doğrulandı. Eksik alanın geri bildirimde kaybolması bunun üzerinedev.20'de düzeltildi.
- dev.20(versionCode36) kurulumunda ADB device not found döndü. Yeniden adb devices listesi boştu; Windows bağlı aygıtlar arasında telefonun ADB arayüzü yoktu. dev.20 telefona kurulamadı ve son eksik-alan düzeltmesi canlı denenemedi. Son doğrulanan koşu zaten durmuştu; bağlantı kaybından sonraki telefon durumu yeniden okunamadı.
- Yeni bir ödül makbuzu veya bütün etkinliklerin toplandığı doğrulanmadı. Görülen Hediye/exhausted gibi model değerlendirmeleri makbuz sayılmaz. Kaynak ve APK hazır olması uçtan uca kabul değildir.

## Teslim

APK:Orbit-0.2.15-dev.20.apk
SHA-256:2a3de3b0bfbb09e019a5700fc04c3959c59c75300a851a2aedede8d95c33ab60

Son kayıtlı model20B olarak kaldı(120B kotası nedeniyle); sağlayıcıGroq. Anahtarlar dışarı çıkarılmadı ve başka servise ekran gönderilmedi. Yeni genel GitHub APK sürümü yayımlanmadı.

Groq şema/protokol başvurusu: https://console.groq.com/docs/structured-outputs
