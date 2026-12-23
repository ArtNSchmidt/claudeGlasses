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
  fun `cues match the accented text the glasses actually transcribe`() {
    assertTrue(UtteranceClassifier.wantsToSee("O que é isso?"))
    assertTrue(UtteranceClassifier.wantsToSee("Lê isso aqui"))
    assertTrue(UtteranceClassifier.wantsToSee("O que está escrito na placa?"))
    assertTrue(UtteranceClassifier.wantsToSee("Dá uma olhada nisso"))
    assertTrue(UtteranceClassifier.wantsToSee("Tá escrito o quê?"))
  }

  @Test
  fun `asking whether Claude can see takes a photo`() {
    assertTrue(UtteranceClassifier.wantsToSee("Você vê o que eu vejo?"))
    assertTrue(UtteranceClassifier.wantsToSee("Você consegue ver isso?"))
    assertTrue(UtteranceClassifier.wantsToSee("Tá vendo isso aqui?"))
    assertTrue(UtteranceClassifier.wantsToSee("Que lugar é esse?"))
    assertTrue(UtteranceClassifier.wantsToSee("Tira uma foto e me diz o que é"))
    assertTrue(UtteranceClassifier.wantsToSee("O que tem na minha frente?"))
    assertTrue(UtteranceClassifier.wantsToSee("Can you see this?"))
  }

  @Test
  fun `an ordinary question does not ask for a photo`() {
    assertFalse(UtteranceClassifier.wantsToSee("Quanto e dois mais dois?"))
    assertFalse(UtteranceClassifier.wantsToSee("Que horas são?"))
    assertFalse(UtteranceClassifier.wantsToSee("Me lembra de comprar pão"))
  }

  @Test
  fun `a thank-you on its own ends the conversation`() {
    assertTrue(UtteranceClassifier.isDismissal("Obrigado!"))
    assertTrue(UtteranceClassifier.isDismissal("ok, valeu"))
    assertTrue(UtteranceClassifier.isDismissal("Pode parar."))
  }

  @Test
  fun `a dismissal wrapped in filler words still ends the conversation`() {
    assertTrue(UtteranceClassifier.isDismissal("Muito obrigado, Claude."))
    assertTrue(UtteranceClassifier.isDismissal("É isso, valeu"))
    assertTrue(UtteranceClassifier.isDismissal("Chega por enquanto"))
  }

  @Test
  fun `a real question is not a dismissal`() {
    assertFalse(UtteranceClassifier.isDismissal("Qual a previsao do tempo?"))
  }

  @Test
  fun `a question that merely ends on a dismissal word is not a dismissal`() {
    assertFalse(UtteranceClassifier.isDismissal("A que horas o voo chega?"))
    assertFalse(UtteranceClassifier.isDismissal("Em que ponto o ônibus para?"))
    assertFalse(UtteranceClassifier.isDismissal("Como se diz obrigado"))
  }
}
