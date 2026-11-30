package expo.modules.notificationlistener

import android.content.Context
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import java.time.Instant
import java.util.UUID
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.exception.CodedException
import java.time.format.DateTimeParseException

class NotificationListenerModule : Module() {

  override fun definition() =
    ModuleDefinition {
      Name("NotificationListener")

      Function("getModuleName") {
        "NotificationListener"
      }

      AsyncFunction("pingAsync") {
        true
      }

      AsyncFunction(
        "setWalletMappingAsync",
      ) { sourceValue: String, walletIdValue: String ->
        val context = requireApplicationContext()
        val source = requireSource(sourceValue)

        val walletId =
          try {
            UUID
              .fromString(walletIdValue.trim())
              .toString()
          } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException(
              "walletId must be a valid UUID",
            )
          }

        val mappingStore =
          WalletMappingStore(context)
        val currentWalletId = mappingStore.getWalletId(source)

        require(currentWalletId == null || currentWalletId == walletId) {
          "Clear the existing wallet mapping before selecting another wallet"
        }
        require(mappingStore.getAllMappings().none { (mappedSource, mappedWalletId) ->
          mappedSource != source.backendSource && mappedWalletId == walletId
        }) {
          "This wallet is already mapped to another source"
        }

        mappingStore.setWalletId(
          source = source,
          walletId = walletId,
        )

        val repository =
          NotificationQueueRepository(context)

        try {
          val promotedCount =
            repository.promoteWaitingItems(
              source = source,
              walletId = walletId,
              updatedAt = Instant.now().toString(),
            )

          mapOf(
            "source" to source.backendSource,
            "walletId" to walletId,
            "promotedCount" to promotedCount,
          )
        } finally {
          repository.close()
        }
      }

      AsyncFunction(
        "getWalletMappingsAsync",
      ) {
        WalletMappingStore(
          requireApplicationContext(),
        ).getAllMappings()
      }

      AsyncFunction(
        "clearWalletMappingAsync",
      ) { sourceValue: String ->
        val context = requireApplicationContext()
        val source = requireSource(sourceValue)
        val mappingStore = WalletMappingStore(context)
        val previousWalletId = mappingStore.getWalletId(source)
        if (previousWalletId == null) {
          mapOf("source" to source.backendSource, "demotedCount" to 0)
        } else {
          val repository = NotificationQueueRepository(context)
          try {
            val demotedCount = repository.demotePendingItems(
              source = source,
              walletId = previousWalletId,
              updatedAt = Instant.now().toString(),
            )
            mappingStore.clearWalletId(source)
            mapOf("source" to source.backendSource, "demotedCount" to demotedCount)
          } finally {
            repository.close()
          }
        }
      }

      AsyncFunction("claimQueueBatchAsync") { limit: Int ->
        if (limit !in 1..20) {
          throw CodedException(
            "ERR_QUEUE_INVALID_LIMIT",
            "limit must be between 1 and 20",
            null,
          )
        }

        val repository = NotificationQueueRepository(requireApplicationContext())
        try {
          repository.claimBatch(limit).map { item ->
            mapOf(
              "id" to item.id,
              "sourceMessageId" to item.sourceMessageId,
              "source" to item.source,
              "channel" to item.channel,
              "walletId" to item.walletId,
              "rawText" to item.rawText,
              "rawPayloadJson" to item.rawPayloadJson,
              "observedAt" to item.observedAt,
              "attemptCount" to item.attemptCount,
            )
          }
        } finally {
          repository.close()
        }
      }.runOnQueue(Queues.DEFAULT)

      AsyncFunction("completeQueueItemAsync") {
        id: Long, attemptCount: Int, outcome: QueueCompletionOutcome ->
        if (id <= 0 || attemptCount <= 0) {
          throw CodedException(
            "ERR_QUEUE_INVALID_ARGUMENT",
            "id and attemptCount must be positive",
            null,
          )
        }

        val nextStatus = QueueStatus.entries.firstOrNull {
          it.databaseValue == outcome.status
        }

        val allowedStatuses = setOf(
          QueueStatus.RETRY_WAIT,
          QueueStatus.AUTH_REQUIRED,
          QueueStatus.WAITING_WALLET,
          QueueStatus.SENT,
          QueueStatus.SENT_DUPLICATE,
          QueueStatus.DELIVERED_REJECTED,
          QueueStatus.DEAD_LETTER,
        )

        if (nextStatus == null || nextStatus !in allowedStatuses) {
          throw CodedException(
            "ERR_QUEUE_INVALID_STATUS",
            "Invalid completion status",
            null,
          )
        }

        val retryTimeText = outcome.nextAttemptAt
        if (nextStatus == QueueStatus.RETRY_WAIT && retryTimeText.isNullOrBlank()) {
          throw CodedException(
            "ERR_QUEUE_RETRY_TIME_REQUIRED",
            "RETRY_WAIT requires nextAttemptAt",
            null,
          )
        }

        if (nextStatus != QueueStatus.RETRY_WAIT && retryTimeText != null) {
          throw CodedException(
            "ERR_QUEUE_UNEXPECTED_RETRY_TIME",
            "nextAttemptAt is only valid for RETRY_WAIT",
            null,
          )
        }

        val retryAt = retryTimeText?.let {
          try {
            Instant.parse(it)
          } catch (error: DateTimeParseException) {
            throw CodedException(
              "ERR_QUEUE_INVALID_RETRY_TIME",
              "nextAttemptAt must be an ISO 8601 timestamp",
              error,
            )
          }
        }

        val repository = NotificationQueueRepository(requireApplicationContext())
        try {
          repository.completeItem(
            id = id,
            attemptCount = attemptCount,
            nextStatus = nextStatus,
            httpStatus = outcome.httpStatus,
            errorCode = outcome.errorCode,
            serverObservationId = outcome.serverObservationId,
            nextAttemptAt = retryAt,
          )
        } finally {
          repository.close()
        }
      }.runOnQueue(Queues.DEFAULT)

      AsyncFunction("recoverStaleSendingAsync") {
        val repository = NotificationQueueRepository(requireApplicationContext())
        try {
          repository.recoverStaleSending()
        } finally {
          repository.close()
        }
      }.runOnQueue(Queues.DEFAULT)

      AsyncFunction("resumeAuthRequiredAsync") {
        val repository = NotificationQueueRepository(requireApplicationContext())
        try {
          repository.resumeAuthRequired()
        } finally {
          repository.close()
        }
      }.runOnQueue(Queues.DEFAULT)

      AsyncFunction(
        "getQueueCountsAsync",
      ) {
        val repository =
          NotificationQueueRepository(
            requireApplicationContext(),
          )

        try {
          repository.countByStatus()
        } finally {
          repository.close()
        }
      }

      AsyncFunction(
        "isNotificationAccessEnabledAsync",
      ) {
        NotificationAccessManager(
          requireApplicationContext(),
        ).isAccessGranted()
      }

      AsyncFunction(
        "openNotificationAccessSettingsAsync",
      ) {
        NotificationAccessManager(
          requireApplicationContext(),
        ).openAccessSettings()
      }.runOnQueue(Queues.MAIN)

      AsyncFunction(
        "getCollectionPausedAsync",
      ) {
        NotificationCollectionPreferences(
          requireApplicationContext(),
        ).isPaused()
      }

      AsyncFunction(
        "setCollectionPausedAsync",
      ) { paused: Boolean ->
        NotificationCollectionPreferences(
          requireApplicationContext(),
        ).setPaused(paused)

        paused
      }

    }

  private fun requireApplicationContext(): Context {
    return appContext
      .reactContext
      ?.applicationContext
      ?: throw IllegalStateException(
        "Android application context is unavailable",
      )
  }

  private fun requireSource(
    value: String,
  ): SupportedSource {
    val normalized = value.trim().uppercase()

    return SupportedSource.entries
      .firstOrNull {
        it.backendSource == normalized
      }
      ?: throw IllegalArgumentException(
        "Unsupported source: $value",
      )
  }
}
