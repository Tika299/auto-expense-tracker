package expo.modules.notificationlistener

data class QueuedObservation(
  val id: Long,
  val sourceMessageId: String,
  val source: String,
  val channel: String,
  val walletId: String,
  val rawText: String,
  val rawPayloadJson: String,
  val observedAt: String,
  val attemptCount: Int,
)