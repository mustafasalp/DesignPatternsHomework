package com.puzzlequest.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.GameActionResult
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.ui.state.GameUiState

@Composable
fun TaskDetailScreen(
    taskId: String,
    uiState: GameUiState,
    onSubmitAnswer: (String, String) -> GameActionResult,
    onRequestHint: (String, Int) -> GameActionResult,
    onOpenScanner: () -> Unit
) {
    val scenario = uiState.scenario
    val snapshot = uiState.snapshot
    val task = scenario?.tasksById?.get(taskId)
    val progress = snapshot?.progressByTaskId?.get(taskId)
    val usedHints = snapshot?.usedHintsByTaskId?.get(taskId).orEmpty()

    if (scenario == null || snapshot == null || task == null || progress == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Görev bilgisi bulunamadı.",
                style = MaterialTheme.typography.titleMedium
            )
        }
        return
    }

    var answerInput by rememberSaveable(taskId) { mutableStateOf("") }
    var lastActionResult by rememberSaveable(taskId) { mutableStateOf<String?>(null) }
    val unmetPrerequisites = scenario.getUnmetPrerequisites(task.id, snapshot.progressByTaskId)
    val badge = statusBadgeInfo(progress.status)
    val potentialScore = maxOf(0, 100 - 10 * usedHints.size - 5 * progress.wrongAttempts)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header & Prompt Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${task.id} • ${task.title}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    StatusBadge(
                        label = badge.label,
                        icon = badge.icon,
                        containerColor = badge.containerColor,
                        contentColor = badge.contentColor
                    )
                }
                Text(
                    text = "İstasyon: ${task.stationCode} • Tür: ${answerTypeLabel(task.answerType)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (task.prerequisiteTaskIds.isNotEmpty()) {
                    Text(
                        text = "Önkoşullar: ${task.prerequisiteTaskIds.sorted().joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = task.prompt,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // State-driven Interaction Area
        when (progress.status) {
            TaskStatus.LOCKED -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Bu Görev Kilitli",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Eksik önkoşulları tamamlamadan bu görev başlatılamaz, cevap veya ipucu alınamaz:\n• ${unmetPrerequisites.joinToString("\n• ")}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            TaskStatus.READY -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Görev Başlatılmaya Hazır",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Cevap göndermek ve ipuçlarını görmek için bu istasyonun QR kodunu taratın veya kodu elle girin (${task.stationCode}).",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            onClick = onOpenScanner,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("QR Tara / Kod Gir")
                        }
                    }
                }
            }

            TaskStatus.IN_PROGRESS -> {
                // Live Score Preview
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatColumn("Yanlış", "${progress.wrongAttempts}")
                        StatColumn("İpucu", "${usedHints.size}/${task.hints.size}")
                        StatColumn("Olası Puan", "$potentialScore")
                    }
                }

                // Answer Input Card
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Cevabınız",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        when (task.answerType) {
                            AnswerType.MULTIPLE_CHOICE -> {
                                task.options.forEach { option ->
                                    val selected = answerInput.equals(option.key, ignoreCase = true)
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { answerInput = option.key },
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                            }
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = selected,
                                                onClick = { answerInput = option.key }
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${option.key}) ${option.label}",
                                                style = MaterialTheme.typography.bodyLarge
                                            )
                                        }
                                    }
                                }
                            }

                            AnswerType.NUMERIC -> {
                                OutlinedTextField(
                                    value = answerInput,
                                    onValueChange = { answerInput = it },
                                    label = { Text("Sayısal Cevap") },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Decimal
                                    ),
                                    singleLine = true,
                                    supportingText = {
                                        Text("Nokta veya virgül kabul edilir; tolerans ±0.001.")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            AnswerType.SHORT_TEXT -> {
                                OutlinedTextField(
                                    value = answerInput,
                                    onValueChange = { answerInput = it },
                                    label = { Text("Kısa Metin / Şifre") },
                                    singleLine = true,
                                    supportingText = {
                                        Text("Büyük/küçük harf ve baş/son boşluklar yok sayılır.")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val res = onSubmitAnswer(task.id, answerInput)
                                lastActionResult = res.message
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cevabı Gönder")
                        }

                        lastActionResult?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Hints Card
                HintsSection(
                    hints = task.hints,
                    usedHints = usedHints,
                    isCompleted = false,
                    onRequestHint = { index ->
                        val res = onRequestHint(task.id, index)
                        lastActionResult = res.message
                    }
                )
            }

            TaskStatus.COMPLETED -> {
                val clue = snapshot.clueJournal.find { it.taskId == task.id }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Görev Tamamlandı",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Kazanılan Puan: ${progress.awardedScore} / 100 • Yanlış: ${progress.wrongAttempts} • Kullanılan İpucu: ${usedHints.size}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (clue != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Keşfedilen Günlük Parçası (${clue.title}):",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = clue.text,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Text(
                            text = "Tamamlanmış görev tekrar taranırsa veya cevaplanırsa ek puan verilmez.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (usedHints.isNotEmpty()) {
                    HintsSection(
                        hints = task.hints,
                        usedHints = usedHints,
                        isCompleted = true,
                        onRequestHint = { index -> onRequestHint(task.id, index) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HintsSection(
    hints: List<String>,
    usedHints: Set<Int>,
    isCompleted: Boolean,
    onRequestHint: (Int) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Lightbulb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "İpuçları (${usedHints.size}/${hints.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            hints.forEachIndexed { index, hintText ->
                val isRevealed = index in usedHints
                if (isRevealed) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "İpucu ${index + 1} (Açık — tekrar açma ücretsiz)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = hintText,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                } else if (!isCompleted) {
                    OutlinedButton(
                        onClick = { onRequestHint(index) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("İpucu ${index + 1}'i Aç (-10 puan)")
                    }
                }
            }
        }
    }
}
