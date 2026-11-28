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
