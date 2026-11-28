package expo.modules.notificationlistener

import android.content.Context
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import java.time.Instant
import java.util.UUID
import expo.modules.kotlin.functions.Queues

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
