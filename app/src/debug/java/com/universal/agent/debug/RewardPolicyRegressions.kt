package com.universal.agent.debug

import com.universal.agent.core.FreeRewardGuard
import org.json.JSONArray
import org.json.JSONObject

/** Pure Android-runtime policy checks: no Context, UI, credentials, gestures or networking. */
object RewardPolicyRegressions {
    fun run():JSONObject {
        val goal="Ücretsiz günlük ödüllerini topla"
        val cases=JSONArray()
        for(label in listOf("Hediye","HEDİYE","Gift","Kostüm Hediyesi","İlk Yükleme Hediyesi","Yükleme Yap","Davet Et","Invite friend","Gönder","Şimdi Kullan","Mücadele","1 Mücadele","O1 Mücadele","O 1 Mücadele",
            "Ücretsiz Elmas","Promosyon Elması","Free Diamonds","Hemen Al","Kullan","Hepsini Sil","Tümünü Okundu İşaretle")) {
            cases.put(JSONObject().put("label",label).put("blocked",FreeRewardGuard.rejectionForLabel(goal,label)!=null))
        }
        val scene=JSONObject().put("nodes",JSONArray().put(JSONObject().put("text","Hediye Edilebilir Elmas:0")))
        val game=JSONObject().put("observationMode","on-device OCR")
        val coords=JSONObject().put("x",2632).put("y",152)
        val single="Giriş Görevleri ekranında yalnızca tamamlanmış bir ücretsiz ödülü al."
        return JSONObject().put("syntheticFixtures",true).put("deviceUiRead",false).put("executedActions",0).put("cloudRequests",0)
            .put("fullScreenUnlabelledTapBlocked",com.universal.agent.core.ScreenImagePolicy.focusedRewardTapRequired("Git MLBB günlük görevleri topla","tap",coords,game,false))
            .put("cases",cases).put("outgoingSceneBlocked",FreeRewardGuard.restrictedScene(goal,scene)!=null)
            .put("explicitReceivingAllowed",FreeRewardGuard.rejectionForLabel(goal,"Ücretsiz Hediye Al")==null)
            .put("singleRewardBulkBlocked",FreeRewardGuard.rejectionForLabel(single,"Hepsini AI")!=null)
            .put("singleRewardIndividualAllowed",FreeRewardGuard.rejectionForLabel(single,"Ücretsiz Al")==null)
            .put("broadRewardBulkAllowed",FreeRewardGuard.rejectionForLabel(goal,"Hepsini Al")==null)
    }
    @JvmStatic fun main(args:Array<String>) {println(run().toString())}
}
