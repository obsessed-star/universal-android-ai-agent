package com.universal.agent.grok

/** Only this explicit HTTP 429 condition may pause a running task for bounded recovery. */
class GroqRateLimitException(val retryAfterMillis:Long,message:String,val requestedTokens:Long=0,val quotaKind:String=""):IllegalStateException(message)
