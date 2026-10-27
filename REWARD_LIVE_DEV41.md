# Orbit dev.41 canlı test ve değişiklik raporu

27 Ekim 2026 — 0.2.15-dev.41, versionCode 57.

## Değişiklikler

- Güncel hedef ve kanıt kimlikleri modele isteğe özel r0, r1 gibi kısa kodlarla sunulur. Sonuçlar gerçek kimliklere çevrilir; güncel izinli katalog ve yürütme öncesi ekran kontrolü korunur. Bilinmeyen kod bir dokunuşa çevrilmez.
- Seçilen eylemin tipli alanlarını içeren şema kullanılır. Kanıt dizilerindeki izinli kimlikler sağlayıcıya da verilir. Önceki dizge/yalın yanıtlar yalnızca aynı yerel doğrulamadan geçerse uyumluluk amacıyla kabul edilir.
- Görev paneli açıkken kanıt listesi panel içindeki satırlarla sınırlandırılır. Panel arkasındaki etkinlik başlığı, tamamlanmış ödül kanıtı değildir.
- İsteğe bağlı discovered boş dizi olabilir. Zorunlu evidence_ids boş olamaz; diğer işlem dizilerinin alt sınırı korunur.
- Gri toplama düğmesi ve gezilmiş görev sekmeleri görülünce ana etkinliğe bir kez Geri denenir. Bu gezinme, alanı tamamlanmış saymaz; görünmeyen satırlar ve kademe ödülleri denetlenmemiş kalır.
- “Seni SIRALI oynamaya davet ediyor” ifadesi de davet olarak tanınır. Bir kez Geri denenir; kabul/ret yanıtı seçilmez. Canlı gözlemde Geri daveti kapatmak yerine arka sayfayı değiştirdi: bu pencere için güvenilir kapatma hâlâ çözülmedi.

## Doğrulama

310 JVM testi, assembleDebug ve lintDebug geçti. Testler kısa kodların gerçek hedefe çevrilmesini, bilinmeyen kodların reddini, altyazıların değişmemesini, panel içi kanıt kataloğunu, boş keşif/boş zorunlu kanıt ayrımını, tek seferlik panel dönüşünü ve yeni davet ifadesini kapsar. Önceki ücretsiz ödül, yerel renk, güncellik ve kapsam testleri de geçer.

APK gerçek telefona kuruldu. Dev.40 ve dev.41 üzerinde sınırlandırılmış canlı denemeler yapıldı. İlk denemeler geçersiz karar veya kanıt kimliklerinde durdu; sonraki denemelerde kapsam denetimi hataları ve davet penceresi ilerlemeyi engelledi. Son tek-isteklik kontrol 7 yerel adımın ardından 1 model isteği kullandı; şema hatası olmadan Layla alanını conditional kaydetti ve istek sınırında eksik olarak durdu. Bu tek karar 4596 girdi ve 369 çıktı tokenı kullandı; API süresi 1785 ms idi. Bunlar uçtan uca hız veya önceki sürüme göre tasarruf ölçümü değildir. Görev panelinde denenen Geri de paneli kapatmadı; diğer alanlara geçiş hâlâ güvenilir değil. Otomatik koşulda yeni bir ödül alımı doğrulanmadı. Oyunun davet penceresinden çıkmak için geliştirici tarafından yeniden başlatılması gerekti.

Talimatların ve kısa kimliklerin küçülmesi, toplam canlı token maliyetinin veya sürenin azaldığını kanıtlamaz. Tipli şema dizge şemasından büyüktür; hatalı tekrarları azaltmak için seçildi. Şu aşamada hız/token yüzdesi ve bütün ödüllerin toplandığı iddiası yoktur.

## Son gerçek alımlar — doğrudan cihaz kontrolü

- Kayan Yıldız Mücadele Bileti ×3: sonuç makbuzu görüldü, toplam bilet 12 oldu. Bilet harcanmadı, mini oyun başlatılmadı.
- Layla ücretsiz 800 puan kademesi: 820 mevcut puanla “Yaşasın Epik Cehennemi” emojisi açıldı, 30 koleksiyon puanı penceresi görüldü; 800 kademesi tiklendi. Sonraki kademe 1250, henüz uygun değil.

Bunlar sohbet asistanının taze ekran üzerinden ADB yardımıyla yaptığı alımlardır; Orbit'in otonom başarı hanesine yazılmaz. Önceki alımlar dev.40 raporunda ayrı tutulur. Kırmızı işaretler hâlâ vardır; tüm menüler ve ücretsiz uygun ödüller tamamlanmış sayılmaz. Para/elmas/kupon/bilet harcama, maç, hediye gönderme veya paylaşım yapılmadı.
