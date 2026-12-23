package com.arturschmidt.claudeglasses.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arturschmidt.claudeglasses.history.SavedConversation
import com.arturschmidt.claudeglasses.ui.theme.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Past conversations, newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    conversations: List<SavedConversation>,
    onBack: () -> Unit,
    onOpen: (SavedConversation) -> Unit,
) {
  Scaffold(
      containerColor = Palette.Canvas,
      topBar = {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Canvas),
            navigationIcon = {
              IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Voltar")
              }
            },
            title = { Text("Histórico", style = MaterialTheme.typography.titleLarge) },
        )
      },
  ) { insets ->
    if (conversations.isEmpty()) {
      Column(
          modifier = Modifier.fillMaxSize().padding(insets).padding(32.dp),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
            "Nenhuma conversa ainda",
            style = MaterialTheme.typography.headlineSmall,
            color = Palette.Ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Quando você começar uma nova conversa, a anterior fica guardada aqui.",
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Muted,
            textAlign = TextAlign.Center,
        )
      }
    } else {
      LazyColumn(
          modifier = Modifier.fillMaxSize().padding(insets),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(conversations, key = { it.startedAt }) { conversation ->
          ConversationRow(conversation, onClick = { onOpen(conversation) })
        }
      }
    }
  }
}

@Composable
private fun ConversationRow(conversation: SavedConversation, onClick: () -> Unit) {
  Surface(
      shape = RoundedCornerShape(12.dp),
      color = Palette.SurfaceSoft,
      modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
  ) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
      Text(
          conversation.title,
          style = MaterialTheme.typography.titleMedium,
          color = Palette.Ink,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(4.dp))
      val photos = conversation.exchanges.count { it.sawPhoto }
      Text(
          buildString {
            append(formatStart(conversation.startedAt))
            append(" · ")
            append(conversation.exchanges.size)
            append(if (conversation.exchanges.size == 1) " mensagem" else " mensagens")
            if (photos > 0) append(" · ").append(photos).append(if (photos == 1) " foto" else " fotos")
          },
          style = MaterialTheme.typography.bodySmall,
          color = Palette.Muted,
      )
    }
  }
}

/** One past conversation, read-only, in the same chat layout as the live one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(conversation: SavedConversation, onBack: () -> Unit) {
  Scaffold(
      containerColor = Palette.Canvas,
      topBar = {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Canvas),
            navigationIcon = {
              IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Voltar")
              }
            },
            title = {
              Column {
                Text(
                    conversation.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    formatStart(conversation.startedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
              }
            },
        )
      },
  ) { insets ->
    MessageList(
        exchanges = conversation.exchanges,
        modifier = Modifier.fillMaxSize().padding(insets),
    )
  }
}

private val startFormat = SimpleDateFormat("d 'de' MMM, HH:mm", Locale.forLanguageTag("pt-BR"))

private fun formatStart(millis: Long): String = startFormat.format(Date(millis))
