package expo.modules.notificationlistener

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupportedSourceTest {

  @Test
  fun `maps exact supported package names`() {
    assertEquals(
      SupportedSource.VIETCOMBANK,
      SupportedSource.fromPackageName("com.VCB"),
    )
    assertEquals(
      SupportedSource.MBBANK,
      SupportedSource.fromPackageName("com.mbmobile"),
    )
    assertEquals(
      SupportedSource.MOMO,
      SupportedSource.fromPackageName(
        "com.mservice.momotransfer",
      ),
    )
  }

  @Test
  fun `rejects unsupported and similar package names`() {
    assertNull(
      SupportedSource.fromPackageName(
        "com.vn.techcombank.bb.app",
      ),
    )
    assertNull(
      SupportedSource.fromPackageName("com.VCB.fake"),
    )
    assertNull(
      SupportedSource.fromPackageName("com.vcb"),
    )
    assertNull(
      SupportedSource.fromPackageName(" com.VCB "),
    )
  }

  @Test
  fun `rejects empty and null package names`() {
    assertNull(SupportedSource.fromPackageName(""))
    assertNull(SupportedSource.fromPackageName(null))
  }
}
