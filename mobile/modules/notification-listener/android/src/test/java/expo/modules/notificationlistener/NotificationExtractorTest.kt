package expo.modules.notificationlistener

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationExtractorTest {

  @Test
  fun `prefers big text and joins title with one newline`() {
    val result =
      NotificationExtractor.buildRawText(
        title = "Nhận chuyển khoản",
        text = "Nội dung ngắn",
        bigText = "Số tiền 5.000 ₫ về Túi Thần Tài.",
        textLines = emptyList(),
      )

    assertEquals(
      "Nhận chuyển khoản\n" +
        "Số tiền 5.000 ₫ về Túi Thần Tài.",
      result,
    )
  }

  @Test
  fun `falls back to text when big text is blank`() {
    val result =
      NotificationExtractor.buildRawText(
        title = "Thông báo biến động số dư",
        text = "GD: -68,000 VND",
        bigText = "   ",
        textLines = emptyList(),
      )

    assertEquals(
      "Thông báo biến động số dư\nGD: -68,000 VND",
      result,
    )
  }

  @Test
  fun `appends only text lines missing from body`() {
    val result =
      NotificationExtractor.buildRawText(
        title = "Giao dịch thành công",
        text = "Số tiền +80,000 VND",
        bigText = null,
        textLines =
          listOf(
            "Số tiền +80,000 VND",
            "Người nhận NGUYEN VAN A",
            "Người nhận NGUYEN VAN A",
          ),
      )

    assertEquals(
      "Giao dịch thành công\n" +
        "Số tiền +80,000 VND\n" +
        "Người nhận NGUYEN VAN A",
      result,
    )
  }

  @Test
  fun `preserves Vietnamese currency and casing`() {
    val result =
      NotificationExtractor.buildRawText(
        title = "  Nhận chuyển khoản  ",
        text = "  Số tiền +1.822.540 ₫  ",
        bigText = null,
        textLines =
          listOf("Đã nhận thành công"),
      )

    assertEquals(
      "Nhận chuyển khoản\n" +
        "Số tiền +1.822.540 ₫\n" +
        "Đã nhận thành công",
      result,
    )
  }

  @Test
  fun `returns empty text when title and body are blank`() {
    val result =
      NotificationExtractor.buildRawText(
        title = " ",
        text = " ",
        bigText = null,
        textLines = listOf("", "   "),
      )

    assertEquals("", result)
  }
}
