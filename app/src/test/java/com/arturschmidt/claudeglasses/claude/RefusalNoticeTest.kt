package com.arturschmidt.claudeglasses.claude

import org.junit.Assert.assertEquals
import org.junit.Test

class RefusalNoticeTest {

  @Test
  fun `a refusal before any output is spoken as the notice alone`() {
    assertEquals(RefusalNotice.LINE, RefusalNotice.appendTo(""))
  }

  @Test
  fun `a refusal mid-answer keeps what was already said`() {
    assertEquals(
        "Posso te contar que Essa eu prefiro não responder.",
        RefusalNotice.appendTo("Posso te contar que  "),
    )
  }
}
