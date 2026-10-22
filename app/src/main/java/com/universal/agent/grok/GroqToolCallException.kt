package com.universal.agent.grok

/** The provider rejected its generated tool call; no device action was returned. */
class GroqToolCallException(val recoveryHint:String="") : java.io.IOException("Model geçerli eylem üretmedi; başarısız çıktı uygulanmadı")
