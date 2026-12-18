# Orbit dev.43 — maç davetlerini reddetme

28 Ekim 2026 — 0.2.15-dev.43, versionCode 59.

Tanınan maç davetinde benzersiz, güncel ve devre dışı olmayan Reddet/Decline düğmesi model çağrısı yapmayan yerel akışla seçilir. Kabul Et, Beni Bekle, gönderme, koordinatla kestirme ve arka plan hedefleri engelli kalır. Ret nedeni formu açılırsa hazır yanıt seçilmeden Geri denenir. Bu davranış kullanıcının maç davetlerinin reddedilmesi yönündeki açık talimatıyla eklendi.

Reddet hedefi işlemden hemen önce taze ekranda yeniden doğrulanır. Eski/değişmiş öneri, yürütülmüş bir ret sayılmaz. Kabul edilen dokunuştan sonra pencere kontrol edilir. Davetin kaybolduğu gözlenince sonraki davet için yeniden hazır olur; aynı açık pencerede başarısız dokunuş sınırsız tekrarlanmaz. Ödül kapsamı ve alım makbuzları bu gezinme sonucundan ayrı tutulur.

318 JVM testi, assembleDebug ve lintDebug geçti. Testler yalnızca doğru Reddet kimliğinin açılmasını; kabul, bekleme, gönderme, koordinatlar, eski kimlikler, devre dışı/çift hedefler ve ret nedeni formunun engellenmesini; sonraki davetin tekrar işlenmesini kapsar.

APK hazır. Kurulum sırasında ADB bağlantısı kesildi ve cihaz bulunamadı; dev.43 kurulamadı. Gerçek bir yeni maç davetinde dev.43 henüz canlı doğrulanmadı. Tam ödül toplama kabul testi hâlâ tamamlanmış değildir.
