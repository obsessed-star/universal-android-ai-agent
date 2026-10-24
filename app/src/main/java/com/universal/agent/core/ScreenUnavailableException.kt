package com.universal.agent.core

/** Only a missing/stale accessibility root during an app transition is retryable. */
class ScreenUnavailableException(message: String) : IllegalStateException(message)
