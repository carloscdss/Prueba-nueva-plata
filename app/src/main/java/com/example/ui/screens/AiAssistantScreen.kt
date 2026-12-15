package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiAssistantUiState
import com.example.ai.AiStreamState
import com.example.ai.ChatMessage
import com.example.ai.ProcessAiViewModel
import com.example.data.PlantUnit
import com.example.ui.PlantTwinUiState
import com.example.ui.theme.AlarmRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PipingAmber
import com.example.ui.theme.ProcessCyan

@Composable
fun AiAssistantScreen(
  plantState: PlantTwinUiState,
  aiState: AiAssistantUiState,
  aiViewModel: ProcessAiViewModel,
  pendingPrompt: String?,
  onConsumePendingPrompt: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var inputText by rememberSaveable { mutableStateOf("") }
  val listState = rememberLazyListState()

  LaunchedEffect(pendingPrompt) {
    val p = pendingPrompt?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
    onConsumePendingPrompt()
    aiViewModel.sendMessage(
      userPrompt = p,
      unit = plantState.currentUnit,
      selectedEquipment = plantState.selectedEquipment,
      telemetry = plantState.telemetry,
    )
  }

  LaunchedEffect(aiState.messages.size, aiState.streamState) {
    if (aiState.messages.isNotEmpty()) {
      listState.animateScrollToItem(aiState.messages.lastIndex)
    }
  }

  val isBusy =
    aiState.streamState is AiStreamState.Loading || aiState.streamState is AiStreamState.Streaming

  BoxWithConstraints(
    modifier = modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp)
  ) {
    val isCompactHeight = maxHeight < 340.dp

    Column(modifier = Modifier.fillMaxSize()) {
      // Header with active context + High Thinking toggle
      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
      ) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = if (isCompactHeight) 4.dp else 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = "Asistente Gemini DTI",
            tint = ProcessCyan,
            modifier = Modifier.size(if (isCompactHeight) 18.dp else 22.dp),
          )
          Spacer(Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Ingeniero DTI · ${plantState.currentUnit.code}",
              style =
                if (isCompactHeight) MaterialTheme.typography.titleSmall
                else MaterialTheme.typography.titleMedium,
              maxLines = 1,
            )
            if (!isCompactHeight) {
              Text(
                text =
                  plantState.selectedEquipment?.let { "Equipo activo: ${it.tagDti} (${it.lamina})" }
                    ?: "Sin equipo enfocado (contexto general)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Psychology,
              contentDescription = stringResource(R.string.ai_thinking_label),
              tint = if (aiState.highThinkingEnabled) PipingAmber else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = "HIGH",
              style = MaterialTheme.typography.labelSmall,
              color = if (aiState.highThinkingEnabled) PipingAmber else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
            Switch(
              checked = aiState.highThinkingEnabled,
              onCheckedChange = aiViewModel::setHighThinking,
              modifier = Modifier.testTag("high_thinking_switch"),
            )
          }

          IconButton(
            onClick = aiViewModel::clearChat,
            modifier = Modifier.requiredSize(44.dp).testTag("ai_clear_chat_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.DeleteSweep,
              contentDescription = stringResource(R.string.ai_clear),
            )
          }
        }
      }

      if (!isCompactHeight) {
        Spacer(Modifier.height(6.dp))

        // Quick Prompt Suggestions
        val quickPrompts =
          if (plantState.currentUnit == PlantUnit.ALK_6800) {
            listOf(
              "Analiza relación ácido/HC y control de interfase en D-6807 / D-6808",
              "Explica el cabezal 30\" R 1804 A car-seal open hacia el lavador D-6824",
              "¿Cómo opera la Torre Despojadora de Isobutano D-6810 (lámina 0009)?",
            )
          } else {
            listOf(
              "Explica el lazo split-range PIC-283A/B en D-2502 (Normal vs Regeneración)",
              "Verifica calibración térmica de B-2501, D-2501 y D-2503",
              "¿Qué dispara el enclavamiento SD-B2501 y cómo se aísla IEC 62443?",
            )
          }

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          quickPrompts.forEachIndexed { idx, prompt ->
            AssistChip(
              onClick = {
                if (!isBusy) {
                  aiViewModel.sendMessage(
                    userPrompt = prompt,
                    unit = plantState.currentUnit,
                    selectedEquipment = plantState.selectedEquipment,
                    telemetry = plantState.telemetry,
                  )
                }
              },
              label = { Text(prompt, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("ai_quick_prompt_$idx"),
            )
          }
        }
      }

      Spacer(Modifier.height(4.dp))

    // Conversation Thread
    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      contentPadding = PaddingValues(vertical = 8.dp),
    ) {
      items(aiState.messages, key = { it.id }) { msg ->
        ChatBubble(message = msg)
      }

      when (val st = aiState.streamState) {
        is AiStreamState.Loading -> {
          item {
            Row(
              modifier = Modifier.padding(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = if (aiState.highThinkingEnabled) PipingAmber else ProcessCyan,
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text =
                  if (aiState.highThinkingEnabled)
                    "Razonamiento profundo (ThinkingLevel.HIGH) en progreso…"
                  else "Analizando DTI y telemetría…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        is AiStreamState.Streaming -> {
          item {
            ChatBubble(
              message =
                ChatMessage(
                  id = "streaming",
                  isUser = false,
                  text = st.text,
                  isHighThinking = aiState.highThinkingEnabled,
                )
            )
          }
        }
        is AiStreamState.Error -> {
          item {
            Surface(
              color = AlarmRed.copy(alpha = 0.14f),
              shape = RoundedCornerShape(10.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, AlarmRed.copy(alpha = 0.55f)),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = st.message,
                  style = MaterialTheme.typography.bodySmall,
                  color = AlarmRed,
                  modifier = Modifier.weight(1f),
                )
                if (!st.failedPrompt.isNullOrBlank()) {
                  TextButton(
                    onClick = {
                      aiViewModel.sendMessage(
                        userPrompt = st.failedPrompt,
                        unit = plantState.currentUnit,
                        selectedEquipment = plantState.selectedEquipment,
                        telemetry = plantState.telemetry,
                      )
                    },
                    modifier = Modifier.testTag("ai_retry_button"),
                  ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ai_retry))
                  }
                }
              }
            }
          }
        }
        AiStreamState.Idle -> Unit
      }
    }

    // Bottom Input Bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = inputText,
        onValueChange = { inputText = it },
        placeholder = { Text(stringResource(R.string.ai_input_hint), maxLines = 1) },
        singleLine = isCompactHeight,
        maxLines = if (isCompactHeight) 1 else 3,
        modifier =
          Modifier.weight(1f)
            .heightIn(min = 48.dp, max = if (isCompactHeight) 56.dp else 112.dp)
            .testTag("ai_prompt_input"),
      )
      FilledIconButton(
        onClick = {
          val prompt = inputText.trim()
          if (prompt.isNotEmpty()) {
            inputText = ""
            aiViewModel.sendMessage(
              userPrompt = prompt,
              unit = plantState.currentUnit,
              selectedEquipment = plantState.selectedEquipment,
              telemetry = plantState.telemetry,
            )
          }
        },
        enabled = !isBusy && inputText.isNotBlank(),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = ProcessCyan),
        modifier = Modifier.requiredSize(48.dp).testTag("ai_send_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.Send,
          contentDescription = stringResource(R.string.ai_send),
        )
      }
    }
    }
  }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
  Box(
    modifier = Modifier.fillMaxWidth(),
    contentAlignment = if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 560.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(
            if (message.isUser) ProcessCyan.copy(alpha = 0.22f)
            else MaterialTheme.colorScheme.surfaceVariant
          )
          .border(
            width = 1.dp,
            color =
              if (message.isUser) ProcessCyan.copy(alpha = 0.5f)
              else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            shape = RoundedCornerShape(14.dp),
          )
          .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (!message.isUser && (message.isHighThinking || !message.contextLabel.isNullOrBlank())) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (!message.contextLabel.isNullOrBlank()) {
            Text(
              text = message.contextLabel,
              style = MaterialTheme.typography.labelSmall,
              fontFamily = MonoFontFamily,
              color = ProcessCyan,
            )
          }
          if (message.isHighThinking) {
            Text(
              text = "THINKING HIGH",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = PipingAmber,
            )
          }
        }
      }
      Text(
        text = message.text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}
