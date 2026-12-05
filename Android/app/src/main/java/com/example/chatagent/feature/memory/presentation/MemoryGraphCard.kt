package com.example.chatagent.feature.memory.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.memory.domain.AtomicClaimSnapshot
import com.example.chatagent.feature.memory.domain.MemoryTopicAssignmentSnapshot

internal data class MemoryGraphTopic(
    val key: String,
    val label: String,
    val memories: List<AtomicClaimSnapshot>
)

internal data class MemoryGraphDomain(
    val key: String,
    val label: String,
    val topics: List<MemoryGraphTopic>
)

/** A memory can appear under multiple paths, while each canonical L1/L2 pair has one node. */
internal fun projectMemoryGraph(
    claims: List<AtomicClaimSnapshot>,
    assignments: List<MemoryTopicAssignmentSnapshot>
): List<MemoryGraphDomain> {
    val claimById = claims.associateBy { it.id }
    return assignments.groupBy { it.l1Key }.mapNotNull { (domainKey, domainAssignments) ->
        val topics = domainAssignments.groupBy { it.l2Key }.mapNotNull { (topicKey, topicAssignments) ->
            val memories = topicAssignments.mapNotNull { claimById[it.claimId] }.distinctBy { it.id }
                .sortedByDescending { it.createdAt }
            if (memories.isEmpty()) null else MemoryGraphTopic(topicKey, topicAssignments.first().l2Label, memories)
        }.sortedWith(compareByDescending<MemoryGraphTopic> { it.memories.size }.thenBy { it.label })
        if (topics.isEmpty()) null else MemoryGraphDomain(domainKey, domainAssignments.first().l1Label, topics)
    }.sortedWith(compareByDescending<MemoryGraphDomain> { domain ->
        domain.topics.flatMap { it.memories }.distinctBy { it.id }.size
    }.thenBy { it.label })
}

@Composable
internal fun MemoryGraphCard(
    claims: List<AtomicClaimSnapshot>,
    assignments: List<MemoryTopicAssignmentSnapshot>
) {
    val domains = remember(claims, assignments) { projectMemoryGraph(claims, assignments) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Memory Graph", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "L1 주제 → L2 세부 주제 → atomic memory",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (domains.isEmpty()) {
                Text(
                    if (claims.isEmpty()) "추출된 메모리가 생기면 그래프가 표시돼요."
                    else "Topic 분류 대기 중이에요. 위의 정리 버튼을 눌러주세요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "L1 ${domains.size}개 · L2 ${domains.sumOf { it.topics.size }}개 · 연결된 메모리 ${assignments.map { it.claimId }.distinct().size}개",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                domains.forEach { domain ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                "L1  ${domain.label}",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        domain.topics.forEach { topic ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("↳", color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            "L2  ${topic.label}  ·  ${topic.memories.size}",
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    topic.memories.forEach { memory ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                "L3  ${memory.expression} · ${memory.profileType}" +
                                                    if (memory.hasHistoryData) " · History 데이터 있음" else "",
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
