# Orbit: doğal Türkçe niyet çözümleme

## Dev.131 başlangıç ölçümü

`OrbitTurkishIntentBaselineTest` mevcut yerel planlayıcıyı 31 ifadeyle karşılaştırır. Bu test telefon, ağ veya model kullanmaz; bir işlemin gerçekten tamamlandığını ölçmez.

| Grup | Sonuç |
|---|---:|
| 7 kısa, doğrudan komut | 7 doğru |
| Aynı 7 niyetin 14 doğal, yeniden ifade edilmiş hâli | 0 doğru; 14 tanınmadı |
| İşleme dönüşmemesi gereken 10 ifade | 9 durdu; 1 yanlış plan çıktı |

Yanlış plan: “Telefonun yazı boyutunu nasıl büyütürüm?” sorusu yerel planlayıcıda açıklama yerine `FONT_UP` üretti. Bu ölçüm sırasında ayar değiştirilmedi. Bu küçük, sentetik örneklem gerçek kullanıcı doğruluk oranı değildir.

## Uygulama yönü

1. **Kesin komutlar yerelde hızlı kalsın.** Yeni ifadeler için ikinci katmanda çevrimdışı bir Türkçe niyet sınıflandırıcısını deneyin. Sınıflandırıcı yalnızca kısıtlı kimlikler üretsin: örneğin `READ_BATTERY`, `OPEN_ACCESSIBILITY_SETTINGS`, `HELP`, `CLARIFY` veya `UNSUPPORTED`. Ham komut üretmesin ve hiçbir araca doğrudan erişmesin.
2. **Önce salt okuma ve ayar ekranı açma.** Erişilebilirlik menüsü kısayolu ile ayar sayfası birbirinden ayrı niyetlerdir. Belirsiz bir cümle için tek kısa soru sorun; yanlışlıkla ayar değiştirmeyin. “Nasıl yaparım?” ve olumsuz ifadeler eylemden ayrı değerlendirilir. Değişiklik desteği eklenirse hedef ve işlem doğrulanır; mevcut onaylar kaldırılmaz.
3. **Uygulayan ve doğrulayan Orbit olsun.** Niyetin geçerli bir göreve karşılığı yoksa durur. Bulut planlayıcısı gerekiyorsa mevcut açık onay akışı korunur; cihaz dışına metin veya ekran sessizce gönderilmez.
4. **Ayrı test verisiyle karar verin.** Bu örnekleri modele öğretmeyin. Eğitim/geliştirme verisinden tamamen ayrı, gerçek kullanıcılardan izinli örnekler kullanın. Yanlış hedef ve istenmeyen eylemleri ayrı sayın. Doğal ifadelerde baz çizgiyi geçmeden, güvenlik örneklerinde yanlış eylem üretmeden, RedMagic’te süre/bellek ve uçtan uca sonucu ölçmeden yeni yönlendirmeyi varsayılan yapmayın.
