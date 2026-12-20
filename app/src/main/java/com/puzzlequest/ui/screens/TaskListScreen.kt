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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.TaskDefinition
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.ui.state.GameUiState

@Composable
fun TaskListScreen(
    uiState: GameUiState,
    onTaskClick: (String) -> Unit,
    onStartNewGame: () -> Unit,
    onOpenScanner: () -> Unit
) {
    val scenario = uiState.scenario
    val snapshot = uiState.snapshot

    if (scenario == null) return

    if (snapshot == null || uiState.activeSession == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Aktif oyun oturumu yok",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Görevleri görmek ve bulmacaları çözmek için yeni bir oyun oturumu başlatın.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onStartNewGame) {
                Text("Yeni Oyun Başlat")
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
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
                            text = "Genel İlerleme",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${snapshot.totalScore} / ${snapshot.maxScore} Puan",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    val overallRatio = if (scenario.orderedTasks.isNotEmpty()) {
                        snapshot.progressByTaskId.values.count { it.status == TaskStatus.COMPLETED }
                            .toFloat() / scenario.orderedTasks.size.toFloat()
                    } else 0f
                    LinearProgressIndicator(
                        progress = { overallRatio },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tamamlanan: ${snapshot.session.completedTaskCount}/${scenario.orderedTasks.size} görev",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Button(onClick = onOpenScanner) {
                            Text("QR Tara")
                        }
                    }
                }
            }
        }

        items(snapshot.groupSummaries, key = { it.groupId }) { group ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${group.groupName} (${group.groupId})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${group.completedCount}/${group.totalCount} tamamlandı",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                LinearProgressIndicator(
                    progress = { group.ratio },
                    modifier = Modifier.fillMaxWidth()
                )

                val tasksInGroup = group.taskIds.mapNotNull { scenario.tasksById[it] }
                tasksInGroup.forEach { task ->
                    val progress = snapshot.progressByTaskId[task.id]
                    val unmet = scenario.getUnmetPrerequisites(task.id, snapshot.progressByTaskId)
                    TaskItemCard(
                        task = task,
                        progress = progress,
                        unmetPrerequisites = unmet,
                        onClick = { onTaskClick(task.id) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }
}

@Composable
private fun TaskItemCard(
    task: TaskDefinition,
    progress: TaskProgress?,
    unmetPrerequisites: List<String>,
    onClick: () -> Unit
) {
    val status = progress?.status ?: TaskStatus.LOCKED
    val badge = statusBadgeInfo(status)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (status == TaskStatus.LOCKED) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (status == TaskStatus.LOCKED) 0.dp else 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${task.id} • ${task.title}",
                    style = MaterialTheme.typography.titleMedium,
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
                text = "Tür: ${answerTypeLabel(task.answerType)} • İstasyon: ${task.stationCode}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (status) {
                TaskStatus.LOCKED -> {
                    Text(
                        text = "Eksik önkoşullar: ${unmetPrerequisites.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }

                TaskStatus.READY -> {
                    Text(
                        text = "Önkoşullar tamamlandı. Başlatmak için QR kodu taratın veya kodu elle girin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                TaskStatus.IN_PROGRESS -> {
                    Text(
                        text = "Devam ediyor • Yanlış deneme: ${progress?.wrongAttempts ?: 0}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Medium
                    )
                }

                TaskStatus.COMPLETED -> {
                    Text(
                        text = "Kazanılan puan: ${progress?.awardedScore ?: 0} • Yanlış: ${progress?.wrongAttempts ?: 0}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

data class StatusBadgeData(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
fun statusBadgeInfo(status: TaskStatus): StatusBadgeData = when (status) {
    TaskStatus.LOCKED -> StatusBadgeData(
        label = "Kilitli",
        icon = Icons.Default.Lock,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    TaskStatus.READY -> StatusBadgeData(
        label = "Hazır",
        icon = Icons.Default.RadioButtonUnchecked,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    )

    TaskStatus.IN_PROGRESS -> StatusBadgeData(
        label = "Devam Ediyor",
        icon = Icons.Default.PlayArrow,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    )

    TaskStatus.COMPLETED -> StatusBadgeData(
        label = "Tamamlandı",
        icon = Icons.Default.CheckCircle,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )
}

@Composable
fun StatusBadge(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.height(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

fun answerTypeLabel(answerType: AnswerType): String = when (answerType) {
    AnswerType.MULTIPLE_CHOICE -> "Çoktan Seçmeli"
    AnswerType.NUMERIC -> "Sayısal"
    AnswerType.SHORT_TEXT -> "Kısa Metin / Şifre"
}
