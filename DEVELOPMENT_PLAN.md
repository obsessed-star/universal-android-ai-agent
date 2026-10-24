# Güncel kabul koşulu — tek komutla keşif

24 Ekim0.2.14:0.2.13 telefon denemesi Hediye mağazasını ödül sanıp alıcı/kostüm gönderme penceresine girdi; başarısızdır. Telefon ajanı durduruldu. Yeni hedef+sahne+yürütücü denetimleri ve187 JVM testi, Android üzerinde yalnız saf/sentetik politika kontrolüyle doğrulandı. Otomatik oyun görevi yeniden başlatılmadı. Yerel regresyon veya kurulum, bütün ödüller/diğer görevler kabul koşulunun yerine geçmez. Yeni doğrulamalar hiçbir gönderme/harcama eylemi içermemeli; alanın alma yönü belirsizse eksik raporlanmalı.

Kullanıcı yalnız `Mobile Legends günlük ödüllerini topla` der. Ödül odalarını, etkinlik adlarını veya kademe konumlarını kullanıcıdan istemek kabul edilmez. Ajan görünür menülerden kendisi keşfeder, görev boyunca kapsam listesini korur, tüm ilgili alt sekmeleri/liste sonlarını ve yeni açılan ödülleri kontrol eder. Bekleyen veya engellenen bölüm varsa eksik raporlanır. Satın alma, para/kupon/bilet harcama ve maç başlatma kapsam dışıdır.

0.2.11 geliştirmesinde kalıcı bölüm listesi ve erken bitiş kontrolü eklendi. Bölüm denetimleri model değerlendirmesidir; yalnız adların ve kanıt satırlarının gözlenmiş olması yerel olarak doğrulanır. İlk tek komutlu telefon denemesinde Android ICU regex uyumsuzluğu bulundu ve düzeltildi. Sonraki kabul testi yine yalnız tek cümle kullanmalı; elle veya oda adıyla yönlendirilen denemeler uçtan uca başarı sayılmaz. Test sayısı veya yayın sayısı kabul koşulunun yerine geçmez.

# Karmaşık görevler için çalışma planı — 22 Ekim 2026

## Güncel kanıt —23 Ekim0.2.10

- Önceki animasyon engeli giderildi: ajan Layla400 kartından3 Kayan Yıldız Mücadele Bileti aldı; bağımsız öğe/miktar ekranı görüldü. Nana2040→2110 ve20→21 ek70 EXP doğrulandı. Bu sonuçlar tüm etkinliklerin tamamlandığını kanıtlamaz.
- Uzun beklemede diğer kayıtlı Groq anahtarını10 saniyeden itibaren seçme uygulanıp159 JVM testiyle doğrulandı; canlı geçiş kaydı var. Anahtar/model sınırları ayrı saklanır, gerçek beklemeler silinmez. Varsayılan oyun akışı görseldir; metin öncelikli akışın çekmece kapatma testi başarısız kaldığı için debug denemesi olarak kalır.
- Sıradaki somut açık: Nana görev çekmecesini doğru kapatma, yatay ücretsiz kademe şeridinde18–21'i açma ve her gerçek öğe sonucunu doğrulama. Yakındaki seviye yazısı veya kabul edilen dokunuş başarı değildir. Sonra etkinlik denetim defterindeki tüm diğer açık alanlar taranacak; belirsiz/erişilemeyen alan kaldıkça tüm ödüller alındı denmeyecek.
- Davetlerde yalnız izinli hazır ret mesajı kullanıldı; iki davet geliştirici tarafından kapatıldı. Ajanın otomatik davet yönetimi kanıtlanmadı. Alarm, zil sesi, ses düzeyi ve başka oyun görevleri hâlâ kabul testi bekliyor. Aşağıdaki0.2.8 değerlendirmesi tarihsel durumdur.

## Önceki durum (0.2.8)

0.2.8: OTPM1000 sınırı ayrı ele alındı; kısa yakın görüntü40 token ve üç başarılı1,65–1,88sn salt okuma sonucu verdi. Bu gözlem hızıdır. Yakın plan Layla400 simgesini doğru konuma ayırsa da gerçek dokunuş güncel hedef denetiminde reddedildi. Öncelikli tek test: piksel farkının nedenini sayısal olarak ölç, animasyonu gerçek hedef/pencere değişiminden ayır; hedef kontrolünü kanıtsız gevşetme. Ödül sonucu gelmeden genel tarama veya başka oyunlar için başarı bildirme.

23 Ekim: son kaynakta140 JVM testi, derleme ve lint geçti. Önceki kaynakta Android 16 emülatör turu24/24 idi; son kaynakla bu tam tur tekrarlanmadı. Günlük ücretsiz sandıktan Cam Kılıç ×1 ve devamındaki Nana görevlerinden240 EXP (1800→2040; seviye18→20) bağımsız telefon ekranı kontrolüyle doğrulandı. Nana18–20 kademe ödülleri hâlâ açık. Devam turları görsel JSON kesilmesini, yanlış koordinatı ve takas/ücretsiz ödül karışıklığını gösterdi; kurtarma ve yerel ret eklendi. Tüm ücretsiz ödüller hâlâ doğrulanmadı; geniş tarama henüz yeniden başlatılmayacak.

Sıradaki temel hata: görsel ödül simgesiyle seviye numarası/önizleme karıştırılıyor. Görevden bağımsız algılama, sınırlı sayıda görünür kontrol adayını gönderilen görüntünün piksel konumu ve rolüyle bildirmeli; cihaz bu konumları orijinal ekrana çevirmeli ve güncel hedef piksel/pencere kontrollerini korumalı. Uzun serbest görsel açıklama veya oyuna özel sabit koordinat bu ayrımı sağlamıyor. Aday eşleme uygulandı; gerçek ödül simgesine doğru dokunma ve ödül sonucu kabul ölçütü henüz karşılanmadı.

## Neden ilerleme yavaş kaldı?

- Çok geniş ödül görevi, tek bir gezinme hatasını ayırmadan tekrarlandı; kota tüketildi.
- Görsel model sekme/karakter kimliğini bazen yanlış yorumladı. Planlayıcı bu yoruma gereğinden fazla güvendi.
- Kabul edilmiş dokunuş, değişen OCR kimliği veya alt görev metni gerçek ilerleme göstergesi değildir.
- Protokol testleri geçerken görev başarısı eksik kaldı. Bu iki sonuç ayrı raporlanmalı.

## Sıra ve kabul ölçütleri

1. **Çevrimdışı başarısızlık örnekleri.** Kişisel görüntüleri yayımlamadan anonim ekran durumları oluştur: yanlış sekme, kapalı/gri ödül, açılır pencere, etkisiz dokunuş, görüntü/OCR uyuşmazlığı ve kota sonrası eski ekran. Her örnek, yanlış eylemin veya yanlış başarı kararının reddedildiğini sınamalı. Sabit koordinatı ezberleten test yazılmamalı. Durum: değişen OCR kimliğiyle tekrar, araya eylem girmesi, sayaç/pencere farkı ve ön plan dışındaki hedef örnekleri uygulandı; diğer anlamsal örnekler açık.
2. **Plan ve ilerleme denetimi.** Her alt görev için başlangıç durumu, beklenen sonuç, gözlenen kanıt ve açık kalan iş ayrı tutulmalı. Modelin önerdiği plan bağımsız kanıt sayılmamalı. İki etkisiz eylemden sonra aynı yolu tekrarlamak yerine farklı görünür kontrol denenmeli veya gerekçeli durulmalı. Ekran/alt görev değişmeden OCR kimliği değişmesi ilerleme sayılmamalı. Mevcut korumalar var; kalan açıklar örneklerle gösterilip düzeltilecek.
3. **Tek dar canlı görev.** Telefon ve kota uygun olduğunda bir etkinlikte tek ücretsiz ödül/tek alt panel seç. En fazla 12 model isteği veya 3 dakika; önce dolan sınırda dur. Görsel analiz ve planlama ayrı istek sayılır. Önce/sonra ödül durumu veya envanter değişimiyle doğrula. Üç bağımsız başarılı deneme görülmeden geniş ödül taramasına geçme. Durum: debug çağrı ve süre sınırı artık kodda uygulanıyor. İki turdan birinde gerçek sandık ödülü alındı; son model raporu tamamlanmadığından üç tam başarı eşiği karşılanmadı. Normal kullanıcı görevlerindeki 120 adım sınırı korunuyor.
4. **Genişletme.** Önce aynı etkinliğin bütün uygun ödülleri, sonra farklı etkinlik ve günlük ödüller. Her alan: doğrulandı / uygun değil / erişilemedi / belirsiz. Belirsiz veya erişilemeyen alan varken “tüm ödüller alındı” sonucu yasak. Sonra alarm kurma, zil sesi ve ses düzeyi görevleri aynı kanıt yaklaşımıyla test edilecek. Durum: bekliyor.
5. **Hız ölçümü.** Aynı başlangıç durumu ve görevde toplam süre, API süresi, kota beklemesi, model isteği, etkisiz eylem ve doğrulanmış alt görev sayısını ölç. Doğruluk iyileşmeden hızlı sürüm iddiası yapılmayacak. Kota maliyetini artıran ikinci model çağrısı ancak ölçülen başarı kazancı varsa korunacak. Durum: karşılaştırmalı ölçüm yok.

## Deneme ve yayın disiplini

- İlk dar denemeler varsayılan12 API isteği /3 dakika ile sınırlı. Gezintinin bu bütçeyi tükettiği görülünce, aynı etkinliğin zaten açılmış görev panelindeki toplama denemesi24 isteğe kadar genişletildi;3 dakika sınırı korunur. Bu test bütçesi değişikliği normal görevlerdeki120 adımı azaltmaz; görevin tamamlandığına kanıt değildir.

- Tek seferde bir hata varsayımı değiştir; başarısızlığın kaydı, düzeltme ve hedef test sonucu birlikte değerlendirilsin.
- Kota hatasından sonra uzun kör tekrar başlatma. Kullanıcının yeni anahtar edinmesini veya telefonla sürekli ilgilenmesini başarı şartına dönüştürme.
- Davet reddinde yalnız kullanıcının izin verdiği “Üzgünüm, şu anda müsait değilim.” yanıtı kapsam dahilinde. Gönderildiği henüz doğrulanmadı.
- Kaynak/APK yayını ile gerçek görev başarısını ayrı bildir. Test sayısı, yayın sayısı veya adım sayısı görev başarısı yerine geçmez.
- Kısa durum raporu: hangi somut hata düzeldi, hangi sonuç gerçekten doğrulandı, sıradaki tek test ve engel.
