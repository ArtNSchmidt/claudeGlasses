package com.arturschmidt.claudeglasses.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.arturschmidt.claudeglasses.assistant.Exchange
import com.arturschmidt.claudeglasses.ui.theme.Palette

/**
 * The conversation as chat: the wearer's lines in bubbles on the right, Claude's as plain text on
 * the left, the way AI chat apps lay it out. [pendingQuestion] is what the glasses are hearing
 * right now; [thinking] adds the "pensando" line under the last question.
 */
@Composable
fun MessageList(
    exchanges: List<Exchange>,
    modifier: Modifier = Modifier,
    pendingQuestion: String = "",
    thinking: Boolean = false,
    state: LazyListState = rememberLazyListState(),
) {
  val extraItems = (if (pendingQuestion.isNotBlank()) 1 else 0) + (if (thinking) 1 else 0)
  val lastIndex = exchanges.size + extraItems - 1
  LaunchedEffect(lastIndex, pendingQuestion) {
    if (lastIndex >= 0) state.animateScrollToItem(lastIndex)
  }

  LazyColumn(
      modifier = modifier,
      state = state,
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    itemsIndexed(exchanges) { _, exchange ->
      if (exchange.fromWearer) WearerBubble(exchange.text, exchange.sawPhoto)
      else ClaudeMessage(exchange.text)
    }
    if (pendingQuestion.isNotBlank()) {
      item { WearerBubble(pendingQuestion, sawPhoto = false, pending = true) }
    }
    if (thinking) {
      item { ThinkingLine() }
    }
  }
}

@Composable
private fun WearerBubble(text: String, sawPhoto: Boolean, pending: Boolean = false) {
  Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
    Column(
        modifier =
            Modifier.widthIn(max = 300.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                .background(if (pending) Palette.SurfaceSoft else Palette.SurfaceCard)
                .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
      if (sawPhoto) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
              Icons.Outlined.PhotoCamera,
              contentDescription = null,
              tint = Palette.Muted,
              modifier = Modifier.size(14.dp),
          )
          Spacer(Modifier.size(6.dp))
          Text("Foto dos óculos", style = MaterialTheme.typography.labelMedium, color = Palette.Muted)
        }
        Spacer(Modifier.size(4.dp))
      }
      Text(
          text = text,
          style = MaterialTheme.typography.bodyLarge,
          color = if (pending) Palette.Muted else Palette.Ink,
          fontStyle = if (pending) FontStyle.Italic else FontStyle.Normal,
      )
    }
  }
}

@Composable
private fun ClaudeMessage(text: String) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
    ClaudeMark()
    Spacer(Modifier.size(12.dp))
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = Palette.Ink,
        modifier = Modifier.padding(top = 2.dp),
    )
  }
}

@Composable
private fun ThinkingLine() {
  val pulse = rememberInfiniteTransition(label = "thinking")
  val alpha by
      pulse.animateFloat(
          initialValue = 0.35f,
          targetValue = 1f,
          animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
          label = "thinking-alpha",
      )
  Row(verticalAlignment = Alignment.CenterVertically) {
    ClaudeMark(modifier = Modifier.alpha(alpha))
    Spacer(Modifier.size(12.dp))
    Text("Pensando…", style = MaterialTheme.typography.bodyMedium, color = Palette.Muted)
  }
}

/** Claude's side of the chat: a small terracotta badge, not a logo. */
@Composable
fun ClaudeMark(modifier: Modifier = Modifier, size: Int = 26) {
  Box(
      modifier = modifier.size(size.dp).clip(CircleShape).background(Palette.Primary),
      contentAlignment = Alignment.Center,
  ) {
    Icon(
        Icons.Outlined.AutoAwesome,
        contentDescription = null,
        tint = androidx.compose.ui.graphics.Color.White,
        modifier = Modifier.size((size * 0.58f).dp),
    )
  }
}
