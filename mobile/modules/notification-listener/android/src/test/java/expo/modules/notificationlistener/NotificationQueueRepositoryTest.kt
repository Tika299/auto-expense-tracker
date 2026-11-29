package expo.modules.notificationlistener

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import org.junit.Assert.assertFalse

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NotificationQueueRepositoryTest {

  private lateinit var context: Context
  private lateinit var repository:
    NotificationQueueRepository

  @Before
  fun setUp() {
    context =
      RuntimeEnvironment
        .getApplication()
        .applicationContext

    context.deleteDatabase(
      NotificationQueueDatabase.DATABASE_NAME,
    )

    repository =
      NotificationQueueRepository(context)
  }

  @After
  fun tearDown() {
    repository.close()

    context.deleteDatabase(
      NotificationQueueDatabase.DATABASE_NAME,
    )
  }

  @Test
  fun `inserts a new queue item`() {
    val result =
      repository.enqueue(
        notification = capturedNotification(),
        walletId = null,
      )

    assertEquals(
      QueueEnqueueResult.INSERTED,
      result,
    )

    assertEquals(
      1L,
      repository.countByStatus()[
        QueueStatus.WAITING_WALLET.databaseValue
      ],
    )
  }

  @Test
  fun `ignores duplicate source message ID`() {
    val notification = capturedNotification()

    val first =
      repository.enqueue(
        notification = notification,
        walletId = null,
      )

    val second =
      repository.enqueue(
        notification = notification,
        walletId = null,
      )

    assertEquals(
      QueueEnqueueResult.INSERTED,
      first,
    )
    assertEquals(
      QueueEnqueueResult.ALREADY_EXISTS,
      second,
    )
    assertEquals(
      1L,
      repository.countByStatus()[
        QueueStatus.WAITING_WALLET.databaseValue
      ],
    )
  }

  @Test
  fun `stores waiting wallet defaults`() {
    val notification = capturedNotification()

    repository.enqueue(
      notification = notification,
      walletId = null,
    )

    val databaseHelper =
      NotificationQueueDatabase(context)

    try {
      databaseHelper
        .readableDatabase
        .query(
          NotificationQueueDatabase.TABLE_QUEUE,
          arrayOf(
            NotificationQueueDatabase.COLUMN_STATUS,
            NotificationQueueDatabase.COLUMN_WALLET_ID,
            NotificationQueueDatabase.COLUMN_ATTEMPT_COUNT,
          ),
          "${NotificationQueueDatabase.COLUMN_SOURCE_MESSAGE_ID} = ?",
          arrayOf(notification.sourceMessageId),
          null,
          null,
          null,
        )
        .use { cursor ->
          assertTrue(cursor.moveToFirst())

          val statusIndex =
            cursor.getColumnIndexOrThrow(
              NotificationQueueDatabase.COLUMN_STATUS,
            )
          val walletIdIndex =
            cursor.getColumnIndexOrThrow(
              NotificationQueueDatabase.COLUMN_WALLET_ID,
            )
          val attemptCountIndex =
            cursor.getColumnIndexOrThrow(
              NotificationQueueDatabase.COLUMN_ATTEMPT_COUNT,
            )

          assertEquals(
            QueueStatus.WAITING_WALLET.databaseValue,
            cursor.getString(statusIndex),
          )
          assertTrue(cursor.isNull(walletIdIndex))
          assertEquals(
            0,
            cursor.getInt(attemptCountIndex),
          )
        }
    } finally {
      databaseHelper.close()
    }
  }

  @Test
  fun `clearing a mapping only demotes unsent items for its source and wallet`() {
    val mbWallet = "11111111-1111-4111-8111-111111111111"
    val vcbWallet = "22222222-2222-4222-8222-222222222222"
    val mbNotification = capturedNotification().copy(
      sourceMessageId = "b".repeat(64),
      source = SupportedSource.MBBANK,
    )
    val vcbNotification = capturedNotification().copy(
      sourceMessageId = "c".repeat(64),
      source = SupportedSource.VIETCOMBANK,
    )

    repository.enqueue(mbNotification, mbWallet)
    repository.enqueue(vcbNotification, vcbWallet)

    assertEquals(
      1,
      repository.demotePendingItems(
        source = SupportedSource.MBBANK,
        walletId = mbWallet,
        updatedAt = "2026-11-28T08:15:00Z",
      ),
    )
    assertEquals(1L, repository.countByStatus()[QueueStatus.WAITING_WALLET.databaseValue])
    assertEquals(1L, repository.countByStatus()[QueueStatus.PENDING.databaseValue])

    val databaseHelper = NotificationQueueDatabase(context)
    try {
      databaseHelper.readableDatabase.query(
        NotificationQueueDatabase.TABLE_QUEUE,
        arrayOf(NotificationQueueDatabase.COLUMN_STATUS, NotificationQueueDatabase.COLUMN_WALLET_ID),
        "${NotificationQueueDatabase.COLUMN_SOURCE_MESSAGE_ID} = ?",
        arrayOf(mbNotification.sourceMessageId),
        null,
        null,
        null,
      ).use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals(
          QueueStatus.WAITING_WALLET.databaseValue,
          cursor.getString(cursor.getColumnIndexOrThrow(NotificationQueueDatabase.COLUMN_STATUS)),
        )
        assertTrue(cursor.isNull(cursor.getColumnIndexOrThrow(NotificationQueueDatabase.COLUMN_WALLET_ID)))
      }
    } finally {
      databaseHelper.close()
    }
  }

    @Test
    fun `claimBatch only takes mapped pending items once`() {
      val walletId = "11111111-1111-4111-8111-111111111111"
      val mapped = capturedNotification()
      val waiting = capturedNotification().copy(
        sourceMessageId = "b".repeat(64),
      )
      val now = Instant.parse("2026-11-29T10:00:00Z")

      repository.enqueue(mapped, walletId)
      repository.enqueue(waiting, null)

      val firstBatch = repository.claimBatch(limit = 20, now = now)

      assertEquals(1, firstBatch.size)
      assertEquals(mapped.sourceMessageId, firstBatch.single().sourceMessageId)
      assertEquals(walletId, firstBatch.single().walletId)
      assertEquals(1, firstBatch.single().attemptCount)
      assertTrue(repository.claimBatch(limit = 20, now = now).isEmpty())

      assertEquals(
        1L,
        repository.countByStatus()[QueueStatus.SENDING.databaseValue],
      )
      assertEquals(
        1L,
        repository.countByStatus()[QueueStatus.WAITING_WALLET.databaseValue],
      )
    }

    @Test
    fun `completeItem rejects old attempt and saves success`() {
      val walletId = "11111111-1111-4111-8111-111111111111"
      val now = Instant.parse("2026-11-29T10:00:00Z")

      repository.enqueue(capturedNotification(), walletId)
      val item = repository.claimBatch(now = now).single()

      assertFalse(
        repository.completeItem(
          id = item.id,
          attemptCount = 0,
          nextStatus = QueueStatus.SENT,
          httpStatus = 201,
          now = now,
        ),
      )

      assertTrue(
        repository.completeItem(
          id = item.id,
          attemptCount = item.attemptCount,
          nextStatus = QueueStatus.SENT,
          httpStatus = 201,
          serverObservationId = "server-observation-001",
          now = now,
        ),
      )

      assertEquals(
        1L,
        repository.countByStatus()[QueueStatus.SENT.databaseValue],
      )
      assertTrue(repository.claimBatch(now = now).isEmpty())
    }

    @Test
    fun `retry item is claimed only when next attempt is due`() {
      val walletId = "11111111-1111-4111-8111-111111111111"
      val now = Instant.parse("2026-11-29T10:00:00Z")
      val retryAt = now.plusSeconds(60)

      repository.enqueue(capturedNotification(), walletId)
      val firstAttempt = repository.claimBatch(now = now).single()

      assertTrue(
        repository.completeItem(
          id = firstAttempt.id,
          attemptCount = firstAttempt.attemptCount,
          nextStatus = QueueStatus.RETRY_WAIT,
          errorCode = "NETWORK_TIMEOUT",
          nextAttemptAt = retryAt,
          now = now,
        ),
      )

      assertTrue(
        repository.claimBatch(now = now.plusSeconds(59)).isEmpty(),
      )

      val secondAttempt = repository.claimBatch(now = retryAt).single()

      assertEquals(2, secondAttempt.attemptCount)
      assertEquals(
        firstAttempt.sourceMessageId,
        secondAttempt.sourceMessageId,
      )
    }

    @Test
    fun `recoverStaleSending only recovers old sending item`() {
      val walletId = "11111111-1111-4111-8111-111111111111"
      val now = Instant.parse("2026-11-29T10:00:00Z")

      repository.enqueue(capturedNotification(), walletId)
      val firstAttempt = repository.claimBatch(now = now).single()

      assertEquals(
        0,
        repository.recoverStaleSending(now = now.plusSeconds(9 * 60)),
      )
      assertEquals(
        1,
        repository.recoverStaleSending(now = now.plusSeconds(11 * 60)),
      )

      val secondAttempt =
        repository.claimBatch(now = now.plusSeconds(11 * 60)).single()

      assertEquals(2, secondAttempt.attemptCount)

      // Phản hồi muộn của lần gửi đầu không được ghi đè lần gửi mới.
      assertFalse(
        repository.completeItem(
          id = firstAttempt.id,
          attemptCount = firstAttempt.attemptCount,
          nextStatus = QueueStatus.SENT,
          httpStatus = 201,
          now = now.plusSeconds(12 * 60),
        ),
      )

      assertEquals(
        1L,
        repository.countByStatus()[QueueStatus.SENDING.databaseValue],
      )
    }

    @Test
    fun `resumeAuthRequired makes item ready after login`() {
      val walletId = "11111111-1111-4111-8111-111111111111"
      val now = Instant.parse("2026-11-29T10:00:00Z")

      repository.enqueue(capturedNotification(), walletId)
      val firstAttempt = repository.claimBatch(now = now).single()

      assertTrue(
        repository.completeItem(
          id = firstAttempt.id,
          attemptCount = firstAttempt.attemptCount,
          nextStatus = QueueStatus.AUTH_REQUIRED,
          httpStatus = 401,
          errorCode = "AUTH_REQUIRED",
          now = now,
        ),
      )

      assertTrue(repository.claimBatch(now = now).isEmpty())

      assertEquals(
        1,
        repository.resumeAuthRequired(now = now.plusSeconds(60)),
      )

      val secondAttempt =
        repository.claimBatch(now = now.plusSeconds(60)).single()

      assertEquals(2, secondAttempt.attemptCount)
      assertEquals(
        firstAttempt.sourceMessageId,
        secondAttempt.sourceMessageId,
      )
    }

  private fun capturedNotification():
    CapturedNotification {
    return CapturedNotification(
      sourceMessageId =
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" +
          "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      source = SupportedSource.MOMO,
      packageName =
        "com.mservice.momotransfer",
      notificationKey = "fixture-key-001",
      notificationId = 1001,
      channelId = "fixture-channel",
      title =
        "Nhận chuyển khoản từ NGUYEN VAN A",
      text =
        "Số tiền 5.000 ₫ về Túi Thần Tài.",
      bigText =
        "Số tiền 5.000 ₫ về Túi Thần Tài.",
      subText = null,
      textLines = emptyList(),
      notificationTime =
        "2026-11-23T03:00:00Z",
      observedAt =
        "2026-11-23T03:00:01Z",
      rawText =
        "Nhận chuyển khoản từ NGUYEN VAN A\n" +
          "Số tiền 5.000 ₫ về Túi Thần Tài.",
    )
  }
}
