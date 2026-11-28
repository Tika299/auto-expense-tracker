package expo.modules.notificationlistener

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatterBuilder

enum class QueueEnqueueResult {
  INSERTED,
  ALREADY_EXISTS,
}

class NotificationQueueRepository(
  context: Context,
) {

  private val databaseHelper =
    NotificationQueueDatabase(
      context.applicationContext,
    )

  private val queueTimeFormatter =
    DateTimeFormatterBuilder()
      .appendInstant(3)
      .toFormatter()

  private fun queueTime(instant: Instant): String =
    queueTimeFormatter.format(instant)

  fun enqueue(
    notification: CapturedNotification,
    walletId: String?,
  ): QueueEnqueueResult {
    val normalizedWalletId =
      walletId
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    val initialStatus =
      if (normalizedWalletId == null) {
        QueueStatus.WAITING_WALLET
      } else {
        QueueStatus.PENDING
      }

    val values =
      ContentValues().apply {
        put(
          NotificationQueueDatabase.COLUMN_SOURCE_MESSAGE_ID,
          notification.sourceMessageId,
        )
        put(
          NotificationQueueDatabase.COLUMN_SOURCE,
          notification.source.backendSource,
        )
        put(
          NotificationQueueDatabase.COLUMN_CHANNEL,
          "ANDROID_NOTIFICATION",
        )
        put(
          NotificationQueueDatabase.COLUMN_PACKAGE_NAME,
          notification.packageName,
        )
        put(
          NotificationQueueDatabase.COLUMN_NOTIFICATION_KEY,
          notification.notificationKey,
        )
        put(
          NotificationQueueDatabase.COLUMN_NOTIFICATION_ID,
          notification.notificationId,
        )
        putNullable(
          NotificationQueueDatabase.COLUMN_CHANNEL_ID,
          notification.channelId,
        )
        putNullable(
          NotificationQueueDatabase.COLUMN_TITLE,
          notification.title,
        )
        putNullable(
          NotificationQueueDatabase.COLUMN_TEXT,
          notification.text,
        )
        putNullable(
          NotificationQueueDatabase.COLUMN_BIG_TEXT,
          notification.bigText,
        )
        putNullable(
          NotificationQueueDatabase.COLUMN_SUB_TEXT,
          notification.subText,
        )
        put(
          NotificationQueueDatabase.COLUMN_TEXT_LINES_JSON,
          JSONArray(notification.textLines).toString(),
        )
        put(
          NotificationQueueDatabase.COLUMN_NOTIFICATION_TIME,
          notification.notificationTime,
        )
        put(
          NotificationQueueDatabase.COLUMN_OBSERVED_AT,
          notification.observedAt,
        )
        put(
          NotificationQueueDatabase.COLUMN_RAW_TEXT,
          notification.rawText,
        )
        put(
          NotificationQueueDatabase.COLUMN_RAW_PAYLOAD_JSON,
          buildRawPayload(notification),
        )
        putNullable(
          NotificationQueueDatabase.COLUMN_WALLET_ID,
          normalizedWalletId,
        )
        put(
          NotificationQueueDatabase.COLUMN_STATUS,
          initialStatus.databaseValue,
        )
        put(
          NotificationQueueDatabase.COLUMN_ATTEMPT_COUNT,
          0,
        )
        put(
          NotificationQueueDatabase.COLUMN_CREATED_AT,
          notification.observedAt,
        )
        put(
          NotificationQueueDatabase.COLUMN_UPDATED_AT,
          notification.observedAt,
        )
      }

    val rowId =
      databaseHelperdatabaseHelper
        .writableDatabase
        .insertWithOnConflict(
          NotificationQueueDatabase.TABLE_QUEUE,
          null,
          values,
          SQLiteDatabase.CONFLICT_IGNORE,
        )

    return if (rowId == -1L) {
      QueueEnqueueResult.ALREADY_EXISTS
    } else {
      QueueEnqueueResult.INSERTED
    }
  }

  fun promoteWaitingItems(
    source: SupportedSource,
    walletId: String,
    updatedAt: String,
  ): Int {
    val values =
      ContentValues().apply {
        put(
          NotificationQueueDatabase.COLUMN_WALLET_ID,
          walletId,
        )
        put(
          NotificationQueueDatabase.COLUMN_STATUS,
          QueueStatus.PENDING.databaseValue,
        )
        put(
          NotificationQueueDatabase.COLUMN_UPDATED_AT,
          updatedAt,
        )
      }

    return databaseHelper
      .writableDatabase
      .update(
        NotificationQueueDatabase.TABLE_QUEUE,
        values,
        """
        ${NotificationQueueDatabase.COLUMN_SOURCE} = ?
        AND ${NotificationQueueDatabase.COLUMN_STATUS} = ?
        """.trimIndent(),
        arrayOf(
          source.backendSource,
          QueueStatus.WAITING_WALLET.databaseValue,
        ),
      )
  }

  fun demotePendingItems(
    source: SupportedSource,
    walletId: String,
    updatedAt: String,
  ): Int {
    val values = ContentValues().apply {
      putNull(NotificationQueueDatabase.COLUMN_WALLET_ID)
      put(
        NotificationQueueDatabase.COLUMN_STATUS,
        QueueStatus.WAITING_WALLET.databaseValue,
      )
      put(NotificationQueueDatabase.COLUMN_UPDATED_AT, updatedAt)
    }

    return databaseHelper.writableDatabase.update(
      NotificationQueueDatabase.TABLE_QUEUE,
      values,
      """
      ${NotificationQueueDatabase.COLUMN_SOURCE} = ?
      AND ${NotificationQueueDatabase.COLUMN_WALLET_ID} = ?
      AND ${NotificationQueueDatabase.COLUMN_STATUS} = ?
      """.trimIndent(),
      arrayOf(
        source.backendSource,
        walletId,
        QueueStatus.PENDING.databaseValue,
      ),
    )
  }

  fun countByStatus(): Map<String, Long> {
    val result =
      QueueStatus.entries.associate {
        it.databaseValue to 0L
      }.toMutableMap()

    databaseHelper
      .readableDatabase
      .query(
        NotificationQueueDatabase.TABLE_QUEUE,
        arrayOf(
          NotificationQueueDatabase.COLUMN_STATUS,
          "COUNT(*) AS item_count",
        ),
        null,
        null,
        NotificationQueueDatabase.COLUMN_STATUS,
        null,
        null,
      )
      .use { cursor ->
        val statusIndex =
          cursor.getColumnIndexOrThrow(
            NotificationQueueDatabase.COLUMN_STATUS,
          )

        val countIndex =
          cursor.getColumnIndexOrThrow("item_count")

        while (cursor.moveToNext()) {
          val status = cursor.getString(statusIndex)
          val count = cursor.getLong(countIndex)

          result[status] = count
        }
      }

    return result
  }

  fun claimBatch(
    limit: Int = 20,
    now: Instant = Instant.now(),
  ): List<QueuedObservation> {
    val db = databaseHelper.writableDatabase
    val nowText = queueTime(now)
    val candidates = mutableListOf<QueuedObservation>()
    val claimed = mutableListOf<QueuedObservation>()

    db.beginTransactionNonExclusive()
    try {
      db.rawQuery(
        """
        SELECT
          ${NotificationQueueDatabase.COLUMN_ID},
          ${NotificationQueueDatabase.COLUMN_SOURCE_MESSAGE_ID},
          ${NotificationQueueDatabase.COLUMN_SOURCE},
          ${NotificationQueueDatabase.COLUMN_CHANNEL},
          ${NotificationQueueDatabase.COLUMN_WALLET_ID},
          ${NotificationQueueDatabase.COLUMN_RAW_TEXT},
          ${NotificationQueueDatabase.COLUMN_RAW_PAYLOAD_JSON},
          ${NotificationQueueDatabase.COLUMN_OBSERVED_AT},
          ${NotificationQueueDatabase.COLUMN_ATTEMPT_COUNT}
        FROM ${NotificationQueueDatabase.TABLE_QUEUE}
        WHERE ${NotificationQueueDatabase.COLUMN_WALLET_ID} IS NOT NULL
          AND (
            ${NotificationQueueDatabase.COLUMN_STATUS} = ?
            OR (
              ${NotificationQueueDatabase.COLUMN_STATUS} = ?
              AND (
                ${NotificationQueueDatabase.COLUMN_NEXT_ATTEMPT_AT} IS NULL
                OR ${NotificationQueueDatabase.COLUMN_NEXT_ATTEMPT_AT} <= ?
              )
            )
          )
        ORDER BY ${NotificationQueueDatabase.COLUMN_ID} ASC
        LIMIT ?
        """.trimIndent(),
        arrayOf(
          QueueStatus.PENDING.databaseValue,
          QueueStatus.RETRY_WAIT.databaseValue,
          nowText,
          limit.coerceIn(1, 20).toString(),
        ),
      ).use { cursor ->
        while (cursor.moveToNext()) {
          candidates += QueuedObservation(
            id = cursor.getLong(0),
            sourceMessageId = cursor.getString(1),
            source = cursor.getString(2),
            channel = cursor.getString(3),
            walletId = cursor.getString(4),
            rawText = cursor.getString(5),
            rawPayloadJson = cursor.getString(6),
            observedAt = cursor.getString(7),
            attemptCount = cursor.getInt(8),
          )
        }
      }

      for (item in candidates) {
        val nextAttemptCount = item.attemptCount + 1
        val values = ContentValues().apply {
          put(
            NotificationQueueDatabase.COLUMN_STATUS,
            QueueStatus.SENDING.databaseValue,
          )
          put(
            NotificationQueueDatabase.COLUMN_ATTEMPT_COUNT,
            nextAttemptCount,
          )
          put(NotificationQueueDatabase.COLUMN_LAST_ATTEMPT_AT, nowText)
          putNull(NotificationQueueDatabase.COLUMN_NEXT_ATTEMPT_AT)
          put(NotificationQueueDatabase.COLUMN_UPDATED_AT, nowText)
        }

        val updated = db.update(
          NotificationQueueDatabase.TABLE_QUEUE,
          values,
          """
          ${NotificationQueueDatabase.COLUMN_ID} = ?
          AND ${NotificationQueueDatabase.COLUMN_STATUS} IN (?, ?)
          """.trimIndent(),
          arrayOf(
            item.id.toString(),
            QueueStatus.PENDING.databaseValue,
            QueueStatus.RETRY_WAIT.databaseValue,
          ),
        )

        if (updated == 1) {
          claimed += item.copy(attemptCount = nextAttemptCount)
        }
      }

      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }

    return claimed
  }

  fun completeItem(
    id: Long,
    attemptCount: Int,
    nextStatus: QueueStatus,
    httpStatus: Int? = null,
    errorCode: String? = null,
    serverObservationId: String? = null,
    nextAttemptAt: Instant? = null,
    now: Instant = Instant.now(),
  ): Boolean {
    require(
      nextStatus in setOf(
        QueueStatus.RETRY_WAIT,
        QueueStatus.AUTH_REQUIRED,
        QueueStatus.WAITING_WALLET,
        QueueStatus.SENT,
        QueueStatus.SENT_DUPLICATE,
        QueueStatus.DELIVERED_REJECTED,
        QueueStatus.DEAD_LETTER,
      ),
    ) {
      "Invalid completion status: $nextStatus"
    }

    require(
      nextStatus != QueueStatus.RETRY_WAIT || nextAttemptAt != null,
    ) {
      "RETRY_WAIT requires nextAttemptAt"
    }

    val values = ContentValues().apply {
      put(NotificationQueueDatabase.COLUMN_STATUS, nextStatus.databaseValue)
      put(NotificationQueueDatabase.COLUMN_UPDATED_AT, queueTime(now))

      if (httpStatus == null) {
        putNull(NotificationQueueDatabase.COLUMN_LAST_HTTP_STATUS)
      } else {
        put(NotificationQueueDatabase.COLUMN_LAST_HTTP_STATUS, httpStatus)
      }

      putNullable(NotificationQueueDatabase.COLUMN_LAST_ERROR_CODE, errorCode)
      putNullable(
        NotificationQueueDatabase.COLUMN_SERVER_OBSERVATION_ID,
        serverObservationId,
      )
      putNullable(
        NotificationQueueDatabase.COLUMN_NEXT_ATTEMPT_AT,
        nextAttemptAt?.let(::queueTime),
      )

      if (nextStatus == QueueStatus.WAITING_WALLET) {
        putNull(NotificationQueueDatabase.COLUMN_WALLET_ID)
      }
    }

    val updated = databaseHelper.writableDatabase.update(
      NotificationQueueDatabase.TABLE_QUEUE,
      values,
      """
      ${NotificationQueueDatabase.COLUMN_ID} = ?
      AND ${NotificationQueueDatabase.COLUMN_STATUS} = ?
      AND ${NotificationQueueDatabase.COLUMN_ATTEMPT_COUNT} = ?
      """.trimIndent(),
      arrayOf(
        id.toString(),
        QueueStatus.SENDING.databaseValue,
        attemptCount.toString(),
      ),
    )

    return updated == 1
  }

  fun recoverStaleSending(
    now: Instant = Instant.now(),
  ): Int {
    val nowText = queueTime(now)
    val cutoffText = queueTime(now.minusSeconds(10 * 60L))

    val values = ContentValues().apply {
      put(
        NotificationQueueDatabase.COLUMN_STATUS,
        QueueStatus.RETRY_WAIT.databaseValue,
      )
      put(NotificationQueueDatabase.COLUMN_NEXT_ATTEMPT_AT, nowText)
      put(NotificationQueueDatabase.COLUMN_LAST_ERROR_CODE, "INTERRUPTED")
      put(NotificationQueueDatabase.COLUMN_UPDATED_AT, nowText)
    }

    return databaseHelper.writableDatabase.update(
      NotificationQueueDatabase.TABLE_QUEUE,
      values,
      """
      ${NotificationQueueDatabase.COLUMN_STATUS} = ?
      AND (
        ${NotificationQueueDatabase.COLUMN_LAST_ATTEMPT_AT} IS NULL
        OR ${NotificationQueueDatabase.COLUMN_LAST_ATTEMPT_AT} <= ?
      )
      """.trimIndent(),
      arrayOf(
        QueueStatus.SENDING.databaseValue,
        cutoffText,
      ),
    )
  }

  fun resumeAuthRequired(
    now: Instant = Instant.now(),
  ): Int {
    val values = ContentValues().apply {
      put(
        NotificationQueueDatabase.COLUMN_STATUS,
        QueueStatus.PENDING.databaseValue,
      )
      put(NotificationQueueDatabase.COLUMN_UPDATED_AT, queueTime(now))
      putNull(NotificationQueueDatabase.COLUMN_NEXT_ATTEMPT_AT)
      putNull(NotificationQueueDatabase.COLUMN_LAST_ERROR_CODE)
    }

    return databaseHelper.writableDatabase.update(
      NotificationQueueDatabase.TABLE_QUEUE,
      values,
      """
      ${NotificationQueueDatabase.COLUMN_STATUS} = ?
      AND ${NotificationQueueDatabase.COLUMN_WALLET_ID} IS NOT NULL
      """.trimIndent(),
      arrayOf(QueueStatus.AUTH_REQUIRED.databaseValue),
    )
  }

  fun close() {
    databaseHelper.close()
  }

  private fun buildRawPayload(
    notification: CapturedNotification,
  ): String {
    return JSONObject().apply {
      put("schemaVersion", 1)
      put("sourceMessageId", notification.sourceMessageId)
      put("packageName", notification.packageName)
      put("notificationKey", notification.notificationKey)
      put("notificationId", notification.notificationId)
      putNullable("channelId", notification.channelId)
      putNullable("title", notification.title)
      putNullable("text", notification.text)
      putNullable("bigText", notification.bigText)
      putNullable("subText", notification.subText)
      put(
        "textLines",
        JSONArray(notification.textLines),
      )
      put(
        "notificationTime",
        notification.notificationTime,
      )
      put("observedAt", notification.observedAt)
      put("rawText", notification.rawText)
    }.toString()
  }

  private fun ContentValues.putNullable(
    key: String,
    value: String?,
  ) {
    if (value == null) {
      putNull(key)
    } else {
      put(key, value)
    }
  }

  private fun JSONObject.putNullable(
    key: String,
    value: String?,
  ) {
    put(
      key,
      value ?: JSONObject.NULL,
    )
  }
}
