package com.arturschmidt.claudeglasses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arturschmidt.claudeglasses.assistant.AssistantEngine
import com.arturschmidt.claudeglasses.assistant.AssistantPhase
import com.arturschmidt.claudeglasses.assistant.Exchange
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.RegistrationState

private val Ink = Color(0xFF141413)
private val Paper = Color(0xFFF5F4EE)
private val Clay = Color(0xFFD97757)
private val Muted = Color(0xFF8A8780)

@Composable
fun AssistantScreen(
    engine: AssistantEngine,
    onRegister: () -> Unit,
    onRequestPermission: (Permission) -> Unit,
    onOpenGlassesUpdate: () -> Unit,
) {
  val phase by engine.phase.collectAsStateWithLifecycle()
  val glassesUpdateRequired by engine.glassesUpdateRequired.collectAsStateWithLifecycle()
  val transcript by engine.transcript.collectAsStateWithLifecycle()
  val partial by engine.partialTranscript.collectAsStateWithLifecycle()
  val registration by engine.registrationState.collectAsStateWithLifecycle()
  val devices by engine.devices.collectAsStateWithLifecycle()
  val missingPermission by engine.missingPermission.collectAsStateWithLifecycle()

  val snackbar = remember { SnackbarHostState() }
  LaunchedEffect(Unit) { engine.errors.collect { snackbar.showSnackbar(it) } }

  val registered = registration == RegistrationState.REGISTERED

  Scaffold(
      containerColor = Paper,
      snackbarHost = { SnackbarHost(snackbar) },
  ) { insets ->
    Column(
        modifier = Modifier.fillMaxSize().padding(insets).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      PhaseHeader(phase)

      if (!registered) {
        SetupCard(
            title = "Conecte ao Meta AI",
            body =
                "O app precisa ser vinculado ao app Meta AI antes de falar com os óculos. " +
                    "Estado atual: " + registration.name,
            actionLabel = "Conectar",
            onAction = onRegister,
        )
      }

      if (glassesUpdateRequired) {
        SetupCard(
            title = "Atualize o app dos óculos",
            body =
                "Os óculos precisam de uma atualização para falar com este app. O Meta AI abre " +
                    "a tela certa; depois de atualizar, toque em Acordar de novo.",
            actionLabel = "Atualizar",
            onAction = onOpenGlassesUpdate,
        )
      }

      missingPermission?.let { permission ->
        SetupCard(
            title = "Permissão pendente",
            body =
                "Os óculos precisam liberar " +
                    (if (permission == Permission.CAMERA) "a câmera" else "o microfone") +
                    " para este app.",
            actionLabel = "Conceder",
            onAction = { onRequestPermission(permission) },
        )
      }

      Text(
          text =
              if (devices.isEmpty()) "Nenhum óculos conectado"
              else devices.size.toString() + " dispositivo(s) disponível(is)",
          style = MaterialTheme.typography.bodySmall,
          color = Muted,
      )

      if (partial.isNotBlank()) {
        Text(
            text = partial,
            style = MaterialTheme.typography.bodyLarge,
            color = Muted,
            modifier = Modifier.fillMaxWidth(),
        )
      }

      LazyColumn(
          modifier = Modifier.weight(1f).fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          reverseLayout = true,
      ) {
        items(transcript.reversed()) { exchange -> ExchangeRow(exchange) }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { if (phase == AssistantPhase.IDLE) engine.wake() else engine.sleep() },
            enabled = registered,
            modifier = Modifier.weight(1f),
        ) {
          Text(if (phase == AssistantPhase.IDLE) "Acordar" else "Dormir")
        }
        OutlinedButton(onClick = { engine.clearConversation() }) { Text("Limpar") }
      }

      Text(
          text = "Sem tocar no telefone: diga \"Hey Meta, start Claude\".",
          style = MaterialTheme.typography.bodySmall,
          color = Muted,
      )
    }
  }
}

/** Shown until BLUETOOTH_CONNECT is granted; nothing can reach the glasses before that. */
@Composable
fun BluetoothPermissionScreen(onAllow: () -> Unit, onOpenSettings: () -> Unit) {
  Scaffold(containerColor = Paper) { insets ->
    Column(
        modifier = Modifier.fillMaxSize().padding(insets).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      SetupCard(
          title = "Permita dispositivos próximos",
          body =
              "O app usa o Bluetooth para falar com os óculos. Sem essa permissão ele não " +
                  "consegue encontrá-los.",
          actionLabel = "Permitir",
          onAction = onAllow,
      )
      OutlinedButton(onClick = onOpenSettings) { Text("Abrir ajustes do app") }
    }
  }
}

@Composable
private fun PhaseHeader(phase: AssistantPhase) {
  val (label, dot) =
      when (phase) {
        AssistantPhase.IDLE -> "Dormindo" to Muted
        AssistantPhase.CONNECTING -> "Conectando aos óculos" to Clay
        AssistantPhase.LISTENING -> "Ouvindo" to Color(0xFF3C8C5A)
        AssistantPhase.THINKING -> "Pensando" to Clay
        AssistantPhase.SPEAKING -> "Falando" to Clay
      }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Spacer(Modifier.size(10.dp).clip(CircleShape).background(dot))
    Spacer(Modifier.size(10.dp))
    Text(text = label, style = MaterialTheme.typography.headlineSmall, color = Ink)
  }
}

@Composable
private fun ExchangeRow(exchange: Exchange) {
  Column {
    Text(
        text = if (exchange.fromWearer) "você" else "claude",
        style = MaterialTheme.typography.labelSmall,
        color = if (exchange.fromWearer) Muted else Clay,
        fontWeight = FontWeight.Medium,
        fontFamily = FontFamily.Monospace,
    )
    Text(
        text = exchange.text + if (exchange.sawPhoto) "  [foto]" else "",
        style = MaterialTheme.typography.bodyMedium,
        color = Ink,
    )
  }
}

@Composable
private fun SetupCard(title: String, body: String, actionLabel: String, onAction: () -> Unit) {
  Card(
      shape = RoundedCornerShape(14.dp),
      colors = CardDefaults.cardColors(containerColor = Color(0xFFEFE9DD)),
      modifier = Modifier.fillMaxWidth(),
  ) {
    Column(Modifier.padding(16.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, color = Ink)
      Spacer(Modifier.height(6.dp))
      Text(body, style = MaterialTheme.typography.bodySmall, color = Muted)
      Spacer(Modifier.height(12.dp))
      Button(onClick = onAction) { Text(actionLabel) }
    }
  }
}
