package com.arturschmidt.claudeglasses.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UtteranceClassifierTest {

  @Test
  fun `a question about the scene asks for a photo`() {
    assertTrue(UtteranceClassifier.wantsToSee("O que estou vendo agora?"))
    assertTrue(UtteranceClassifier.wantsToSee("Leia isso pra mim"))
    assertTrue(UtteranceClassifier.wantsToSee("What am I looking at?"))
  }

  @Test
  fun `an ordinary question does not ask for a photo`() {
    assertFalse(UtteranceClassifier.wantsToSee("Quanto e dois mais dois?"))
  }

  @Test
  fun `a thank-you on its own ends the conversation`() {
    assertTrue(UtteranceClassifier.isDismissal("Obrigado!"))
    assertTrue(UtteranceClassifier.isDismissal("ok, valeu"))
    assertTrue(UtteranceClassifier.isDismissal("Pode parar."))
  }

  @Test
  fun `a real question is not a dismissal`() {
    assertFalse(UtteranceClassifier.isDismissal("Qual a previsao do tempo?"))
  }
}
