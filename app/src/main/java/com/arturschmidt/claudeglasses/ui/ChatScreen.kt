package com.arturschmidt.claudeglasses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arturschmidt.claudeglasses.assistant.AssistantEngine
import com.arturschmidt.claudeglasses.assistant.AssistantPhase
import com.arturschmidt.claudeglasses.ui.theme.Palette
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.RegistrationState
import kotlinx.coroutines.launch

/**
 * The main screen: the current conversation, chat-style, with the voice controls where a chat app
 * has its prompt box. Setup problems show as cards above the conversation; history lives in the
 * side menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    engine: AssistantEngine,
    pastConversations: Int,
    onRegister: () -> Unit,
    onRequestPermission: (Permission) -> Unit,
    onOpenGlassesUpdate: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenHistory: () -> Unit,
) {
  val phase by engine.phase.collectAsStateWithLifecycle()
  val transcript by engine.transcript.collectAsStateWithLifecycle()
  val partial by engine.partialTranscript.collectAsStateWithLifecycle()
  val registration by engine.registrationState.collectAsStateWithLifecycle()
  val devices by engine.devices.collectAsStateWithLifecycle()
  val missingPermission by engine.missingPermission.collectAsStateWithLifecycle()
  val glassesUpdateRequired by engine.glassesUpdateRequired.collectAsStateWithLifecycle()

  val registered = registration == RegistrationState.REGISTERED
  val drawer = rememberDrawerState(DrawerValue.Closed)
  val scope = rememberCoroutineScope()
  val snackbar = remember { SnackbarHostState() }
  LaunchedEffect(Unit) { engine.errors.collect { snackbar.showSnackbar(it) } }

  ModalNavigationDrawer(
      drawerState = drawer,
      drawerContent = {
        Sidebar(
            pastConversations = pastConversations,
            registered = registered,
            glassesConnected = devices.isNotEmpty(),
            onNewConversation = {
              scope.launch { drawer.close() }
              onNewConversation()
            },
            onOpenHistory = {
              scope.launch { drawer.close() }
              onOpenHistory()
            },
            onRegister = {
              scope.launch { drawer.close() }
              onRegister()
            },
        )
      },
  ) {
    Scaffold(
        containerColor = Palette.Canvas,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
          CenterAlignedTopAppBar(
              colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Palette.Canvas),
              navigationIcon = {
                IconButton(onClick = { scope.launch { drawer.open() } }) {
                  Icon(Icons.Outlined.Menu, contentDescription = "Menu")
                }
              },
              title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text("Claude", style = MaterialTheme.typography.titleLarge, color = Palette.Ink)
                  StatusLine(phase, glassesConnected = devices.isNotEmpty())
                }
              },
              actions = {
                IconButton(onClick = onNewConversation, enabled = transcript.isNotEmpty()) {
                  Icon(Icons.Outlined.EditNote, contentDescription = "Nova conversa")
                }
              },
          )
        },
        bottomBar = {
          VoiceBar(
              phase = phase,
              partial = partial,
              enabled = registered,
              onWake = engine::wake,
              onSleep = engine::sleep,
          )
        },
    ) { insets ->
      Column(Modifier.fillMaxSize().padding(insets)) {
        SetupCards(
            registered = registered,
            registration = registration,
            glassesUpdateRequired = glassesUpdateRequired,
            missingPermission = missingPermission,
            onRegister = onRegister,
            onOpenGlassesUpdate = onOpenGlassesUpdate,
            onRequestPermission = onRequestPermission,
        )
        val listening = phase == AssistantPhase.LISTENING
        if (transcript.isEmpty() && !(listening && partial.isNotBlank())) {
          EmptyConversation(Modifier.weight(1f))
        } else {
          MessageList(
              exchanges = transcript,
              pendingQuestion = if (listening) partial else "",
              thinking = phase == AssistantPhase.THINKING,
              modifier = Modifier.weight(1f).fillMaxWidth(),
          )
        }
      }
    }
  }
}

@Composable
private fun StatusLine(phase: AssistantPhase, glassesConnected: Boolean) {
  val (label, dot) =
      when (phase) {
        AssistantPhase.IDLE -> (if (glassesConnected) "Óculos conectados" else "Sem óculos") to Palette.MutedSoft
        AssistantPhase.CONNECTING -> "Conectando…" to Palette.Primary
        AssistantPhase.LISTENING -> "Ouvindo" to Palette.Success
        AssistantPhase.THINKING -> "Pensando" to Palette.Primary
        AssistantPhase.SPEAKING -> "Falando" to Palette.Primary
      }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
    Spacer(Modifier.size(6.dp))
    Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
  }
}

@Composable
private fun EmptyConversation(modifier: Modifier = Modifier) {
  Column(
      modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    ClaudeMark(size = 40)
    Spacer(Modifier.height(20.dp))
    Text(
        "Como posso ajudar?",
        style = MaterialTheme.typography.headlineMedium,
        color = Palette.Ink,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(10.dp))
    Text(
        "Diga “Hey Meta, start Claude” nos óculos ou toque no microfone. " +
            "Para ele ver o que você vê, pergunte “o que é isso?”.",
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.Muted,
        textAlign = TextAlign.Center,
    )
  }
}

/** Where a chat app has its prompt box: what the glasses are doing, and the one button. */
@Composable
private fun VoiceBar(
    phase: AssistantPhase,
    partial: String,
    enabled: Boolean,
    onWake: () -> Unit,
    onSleep: () -> Unit,
) {
  Surface(color = Palette.Canvas, modifier = Modifier.navigationBarsPadding().imePadding()) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Palette.SurfaceSoft,
        border = BorderStroke(1.dp, Palette.Hairline),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      Row(
          modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        val hint =
            when {
              !enabled -> "Conecte ao Meta AI para começar"
              phase == AssistantPhase.IDLE -> "Toque para falar com o Claude"
              phase == AssistantPhase.CONNECTING -> "Conectando aos óculos…"
              phase == AssistantPhase.LISTENING && partial.isNotBlank() -> partial
              phase == AssistantPhase.LISTENING -> "Pode falar…"
              phase == AssistantPhase.THINKING -> "Pensando…"
              else -> "Respondendo pelos óculos…"
            }
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyLarge,
            color = if (phase == AssistantPhase.LISTENING && partial.isNotBlank()) Palette.Ink else Palette.Muted,
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(8.dp))
        VoiceButton(phase, enabled, onWake, onSleep)
      }
    }
  }
}

@Composable
private fun VoiceButton(
    phase: AssistantPhase,
    enabled: Boolean,
    onWake: () -> Unit,
    onSleep: () -> Unit,
) {
  val awake = phase != AssistantPhase.IDLE
  val background =
      when {
        !enabled -> Palette.SurfaceStrong
        awake -> Palette.Ink
        else -> Palette.Primary
      }
  Box(
      modifier = Modifier.size(48.dp).clip(CircleShape).background(background),
      contentAlignment = Alignment.Center,
  ) {
    if (phase == AssistantPhase.CONNECTING) {
      CircularProgressIndicator(
          color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
    } else {
      IconButton(onClick = if (awake) onSleep else onWake, enabled = enabled) {
        Icon(
            imageVector = if (awake) Icons.Outlined.Stop else Icons.Outlined.Mic,
            contentDescription = if (awake) "Parar de ouvir" else "Falar",
            tint = if (enabled) Color.White else Palette.Muted,
        )
      }
    }
  }
}

@Composable
private fun SetupCards(
    registered: Boolean,
    registration: RegistrationState,
    glassesUpdateRequired: Boolean,
    missingPermission: Permission?,
    onRegister: () -> Unit,
    onOpenGlassesUpdate: () -> Unit,
    onRequestPermission: (Permission) -> Unit,
) {
  Column(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (!registered) {
      SetupCard(
          title = "Conecte ao Meta AI",
          body =
              "O app precisa ser vinculado ao Meta AI antes de falar com os óculos. " +
                  "Estado atual: ${registration.name.lowercase()}.",
          actionLabel = "Conectar",
          onAction = onRegister,
      )
    }
    if (glassesUpdateRequired) {
      SetupCard(
          title = "Atualize o app dos óculos",
          body =
              "Os óculos precisam de uma atualização para falar com este app. O Meta AI abre " +
                  "a tela certa; depois, toque no microfone de novo.",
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
  }
}

@Composable
private fun SetupCard(title: String, body: String, actionLabel: String, onAction: () -> Unit) {
  Surface(
      shape = RoundedCornerShape(16.dp),
      color = Palette.SurfaceCard,
      modifier = Modifier.fillMaxWidth(),
  ) {
    Column(Modifier.padding(16.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Ink)
      Spacer(Modifier.height(4.dp))
      Text(body, style = MaterialTheme.typography.bodyMedium, color = Palette.Body)
      Spacer(Modifier.height(12.dp))
      Button(
          onClick = onAction,
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(containerColor = Palette.Primary),
      ) {
        Text(actionLabel)
      }
    }
  }
}

@Composable
private fun Sidebar(
    pastConversations: Int,
    registered: Boolean,
    glassesConnected: Boolean,
    onNewConversation: () -> Unit,
    onOpenHistory: () -> Unit,
    onRegister: () -> Unit,
) {
  ModalDrawerSheet(drawerContainerColor = Palette.SurfaceSoft) {
    Column(Modifier.fillMaxSize().padding(vertical = 16.dp)) {
      Row(
          modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        ClaudeMark(size = 30)
        Spacer(Modifier.size(12.dp))
        Column {
          Text("Claude", style = MaterialTheme.typography.titleLarge, color = Palette.Ink)
          Text("nos seus óculos", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        }
      }
      Spacer(Modifier.height(16.dp))

      val itemColors =
          NavigationDrawerItemDefaults.colors(
              unselectedContainerColor = Color.Transparent,
              unselectedIconColor = Palette.Body,
              unselectedTextColor = Palette.Ink,
          )
      NavigationDrawerItem(
          label = { Text("Nova conversa") },
          icon = { Icon(Icons.Outlined.EditNote, contentDescription = null) },
          selected = false,
          onClick = onNewConversation,
          colors = itemColors,
          modifier = Modifier.padding(horizontal = 12.dp),
      )
      NavigationDrawerItem(
          label = { Text("Histórico") },
          icon = { Icon(Icons.Outlined.History, contentDescription = null) },
          badge = {
            if (pastConversations > 0) {
              Badge(containerColor = Palette.SurfaceStrong, contentColor = Palette.Body) {
                Text(pastConversations.toString())
              }
            }
          },
          selected = false,
          onClick = onOpenHistory,
          colors = itemColors,
          modifier = Modifier.padding(horizontal = 12.dp),
      )

      Spacer(Modifier.weight(1f))
      HorizontalDivider(color = Palette.Hairline, modifier = Modifier.padding(horizontal = 24.dp))
      Spacer(Modifier.height(12.dp))
      Text(
          "ÓCULOS",
          style = MaterialTheme.typography.labelSmall,
          color = Palette.MutedSoft,
          modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
      )
      NavigationDrawerItem(
          label = { Text(if (glassesConnected) "Ray-Ban Meta conectado" else "Nenhum óculos conectado") },
          icon = { Icon(Icons.Outlined.Bluetooth, contentDescription = null) },
          selected = false,
          onClick = {},
          colors = itemColors,
          modifier = Modifier.padding(horizontal = 12.dp),
      )
      NavigationDrawerItem(
          label = { Text(if (registered) "Vinculado ao Meta AI" else "Conectar ao Meta AI") },
          icon = {
            Icon(
                if (registered) Icons.AutoMirrored.Outlined.Chat else Icons.Outlined.Link,
                contentDescription = null)
          },
          selected = false,
          onClick = { if (!registered) onRegister() },
          colors = itemColors,
          modifier = Modifier.padding(horizontal = 12.dp),
      )
    }
  }
}

/** Shown until BLUETOOTH_CONNECT is granted; nothing can reach the glasses before that. */
@Composable
fun BluetoothPermissionScreen(onAllow: () -> Unit, onOpenSettings: () -> Unit) {
  Scaffold(containerColor = Palette.Canvas) { insets ->
    Column(
        modifier = Modifier.fillMaxSize().padding(insets).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      ClaudeMark(size = 40)
      Spacer(Modifier.height(20.dp))
      Text(
          "Permita dispositivos próximos",
          style = MaterialTheme.typography.headlineSmall,
          color = Palette.Ink,
          textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(10.dp))
      Text(
          "O app usa o Bluetooth para falar com os óculos. Sem essa permissão ele não consegue " +
              "encontrá-los.",
          style = MaterialTheme.typography.bodyMedium,
          color = Palette.Muted,
          textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(24.dp))
      Button(
          onClick = onAllow,
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(containerColor = Palette.Primary),
      ) {
        Text("Permitir")
      }
      Spacer(Modifier.height(8.dp))
      OutlinedButton(onClick = onOpenSettings, shape = RoundedCornerShape(8.dp)) {
        Text("Abrir ajustes do app", color = Palette.Ink)
      }
    }
  }
}
