package com.universal.agent.grok

/** The provider rejected its generated tool call; no device action was returned. */
class GroqToolCallException : java.io.IOException("Model geçerli araç çağrısı üretemedi (400 tool_use_failed)")
