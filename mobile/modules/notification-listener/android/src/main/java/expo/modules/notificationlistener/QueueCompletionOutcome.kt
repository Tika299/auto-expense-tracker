package expo.modules.notificationlistener

import expo.modules.kotlin.records.Field
import expo.modules.kotlin.records.Record

class QueueCompletionOutcome : Record {
  @Field val status: String = ""
  @Field val httpStatus: Int? = null
  @Field val errorCode: String? = null
  @Field val serverObservationId: String? = null
  @Field val nextAttemptAt: String? = null
}