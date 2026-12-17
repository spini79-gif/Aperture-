package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.roundToInt
import com.example.R
import com.example.data.DuplicateGroup
import com.example.data.DuplicateMatchType
import com.example.data.ExportMatchStatus
import com.example.data.GooglePhotosExportAnalysis
import com.example.data.GooglePhotosExportCandidate
import com.example.data.GooglePhotosSyncSummary
import com.example.data.ImportDuplicateAnalysis
import com.example.data.ImportDuplicatePolicy
import com.example.data.PhotoItem
import com.example.data.PhotoSource
import com.example.data.SyncStorageRetention

private sealed interface InlineSyncPendingAction {
    data object AllLowerQuality : InlineSyncPendingAction
    data class ApplyRetention(
        val retention: SyncStorageRetention,
        val targetCount: Int,
        val bytes: Long
    ) : InlineSyncPendingAction
    data class CleanSingleGroup(
        val groupId: String,
        val keepIds: Set<String>,
        val removeCount: Int
    ) : InlineSyncPendingAction
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GooglePhotosSyncSheet(
    summary: GooglePhotosSyncSummary,
    isGooglePhotosInstalled: Boolean,
    keepHigherQualityOnGooglePhotos: Boolean,
    skipDuplicatesOnGooglePhotos: Boolean,
    autoSyncCheck: Boolean,
    syncStorageRetention: SyncStorageRetention = SyncStorageRetention.KEEP_BOTH,
    duplicateGroups: List<DuplicateGroup> = emptyList(),
    hasScannedDuplicates: Boolean = false,
    onSelectSyncStorageRetention: (SyncStorageRetention) -> Unit = {},
    onApplySyncStorageRetention: (retention: SyncStorageRetention, permanently: Boolean) -> Unit = { _, _ -> },
    onSyncNow: () -> Unit,
    onExportPendingToGooglePhotos: () -> Unit,
    onImportFromGooglePhotos: () -> Unit,
    onOpenGooglePhotosApp: () -> Unit,
    onOpenCloudMediaSettings: (() -> Unit)?,
    onOpenSettings: () -> Unit = {},
    onReviewDuplicates: () -> Unit = {},
    onCleanDuplicateGroup: (groupId: String, keepIds: Set<String>, permanently: Boolean) -> Unit = { _, _, _ -> },
    onDismissDuplicateGroup: (groupId: String) -> Unit = {},
    onOpenPhoto: (photoId: String) -> Unit = {},
    onDeleteLowerQualityDuplicates: (permanently: Boolean) -> Unit = {},
    onAutoClose: () -> Unit = {}
) {
    var pendingAction by remember { mutableStateOf<InlineSyncPendingAction?>(null) }
    var deletePermanently by remember { mutableStateOf(false) }
    val initialCompletedSeq = remember { summary.syncCompletedSeq }
    var syncRequestedInSheet by remember { mutableStateOf(summary.isSyncing) }
    var showSyncFinishedCard by remember { mutableStateOf(false) }

    LaunchedEffect(summary.isSyncing) {
        if (summary.isSyncing) {
            syncRequestedInSheet = true
            showSyncFinishedCard = false
        }
    }

    LaunchedEffect(summary.isSyncing, summary.syncCompletedSeq, syncRequestedInSheet) {
        if (syncRequestedInSheet && !summary.isSyncing && summary.syncCompletedSeq > initialCompletedSeq) {
            showSyncFinishedCard = true
        }
    }

    val rawProgress = when {
        showSyncFinishedCard -> 1f
        summary.syncTotalCount > 0 ->
            (summary.syncProcessedCount.toFloat() / summary.syncTotalCount.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val animatedSyncProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 220),
        label = "googlePhotosSyncProgress"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("google_photos_sync_sheet")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.CloudSync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.google_photos_sync_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (summary.lastSyncMillis > 0L) {
                        "Ostatnia synchronizacja: ${Formatters.formatDateTime(summary.lastSyncMillis)}"
                    } else {
                        "Porównaj lokalne zdjęcia z aparatu z biblioteką Zdjęć Google"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AnimatedVisibility(
            visible = summary.isSyncing || showSyncFinishedCard,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (showSyncFinishedCard) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (showSyncFinishedCard) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .testTag("gp_sync_progress_card")
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (showSyncFinishedCard) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = if (showSyncFinishedCard) {
                                    "Synchronizacja zakończona"
                                } else {
                                    summary.syncPhaseLabel.ifBlank { "Synchronizowanie biblioteki i sprawdzanie duplikatów…" }
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (summary.syncTotalCount > 0 || showSyncFinishedCard) {
                                "${(animatedSyncProgress * 100f).roundToInt()}%"
                            } else {
                                "Przetwarzanie…"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (summary.syncTotalCount > 0 || showSyncFinishedCard) {
                        LinearProgressIndicator(
                            progress = { animatedSyncProgress },
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("gp_sync_progress_bar")
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (showSyncFinishedCard) {
                                "Sprawdzono kroki: ${summary.syncTotalCount} • Przejrzyj pamięć i duplikaty poniżej"
                            } else {
                                "Przeanalizowano: ${summary.syncProcessedCount} z ${summary.syncTotalCount}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("gp_sync_progress_bar")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2x2 sync status tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SyncMetricTile(
                value = "${summary.syncedLibraryCount}",
                label = "W Zdjęciach",
                modifier = Modifier.weight(1f)
            )
            SyncMetricTile(
                value = "${summary.backedUpLocalCount}",
                label = "Dopasowane",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SyncMetricTile(
                value = "${summary.pendingUploadCount}",
                label = "Nowe do eksportu",
                highlight = summary.pendingUploadCount > 0,
                modifier = Modifier.weight(1f)
            )
            SyncMetricTile(
                value = "${summary.upgradesAvailableCount}",
                label = "Wyższa jakość",
                highlight = summary.upgradesAvailableCount > 0,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        val activePolicies = buildList {
            if (keepHigherQualityOnGooglePhotos) add("Zachowuj najlepszą jakość")
            if (skipDuplicatesOnGooglePhotos) add("Pomijaj dokładne duplikaty")
            if (autoSyncCheck) add("Auto-sprawdzanie po skanie")
        }
        Surface(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gp_sync_policy_summary_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Reguły synchronizacji (Ustawienia)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (activePolicies.isEmpty()) {
                            "Wszystkie filtry wyłączone • Dotknij, aby skonfigurować w Ustawieniach"
                        } else {
                            activePolicies.joinToString(" • ")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Button(
            onClick = onSyncNow,
            enabled = !summary.isSyncing,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gp_sync_now_button")
        ) {
            if (summary.isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.CloudSync,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (summary.isSyncing) {
                    "Synchronizowanie biblioteki i sprawdzanie duplikatów…"
                } else {
                    stringResource(R.string.action_sync_google_photos_now)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        FilledTonalButton(
            onClick = onExportPendingToGooglePhotos,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gp_sync_export_pending_button")
        ) {
            Icon(
                imageVector = Icons.Filled.CloudUpload,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            val exportCount = summary.pendingUploadCount + summary.upgradesAvailableCount
            Text(
                if (exportCount > 0) {
                    "Eksportuj nowe / wyższej jakości ($exportCount)"
                } else {
                    stringResource(R.string.action_export_google_photos)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = onImportFromGooglePhotos,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gp_sync_import_button")
        ) {
            Icon(
                imageVector = Icons.Filled.CloudDownload,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.action_import_google_photos_long))
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Post-sync storage retention selector (Both / Phone Storage / Google Photos)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gp_sync_retention_card")
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = stringResource(R.string.gp_retention_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))

                SyncStorageRetention.entries.forEach { option ->
                    val selected = option == syncStorageRetention
                    val optionDetail = when (option) {
                        SyncStorageRetention.KEEP_BOTH ->
                            "Zachowaj zsynchronizowane zdjęcia w pamięci telefonu i w Zdjęciach Google"
                        SyncStorageRetention.KEEP_ON_PHONE_ONLY ->
                            if (summary.matchedGooglePhotoIds.isNotEmpty()) {
                                "Do usunięcia ze Zdjęć Google: ${summary.matchedGooglePhotoIds.size} (${Formatters.formatFileSize(summary.matchedGooglePhotosReclaimableBytes)})"
                            } else {
                                option.subtitle
                            }
                        SyncStorageRetention.KEEP_ON_GOOGLE_PHOTOS_ONLY ->
                            if (summary.backedUpLocalPhotoIds.isNotEmpty()) {
                                "Do usunięcia z telefonu (mają kopię): ${summary.backedUpLocalPhotoIds.size} (${Formatters.formatFileSize(summary.backedUpLocalReclaimableBytes)})"
                            } else {
                                option.subtitle
                            }
                    }

                    Surface(
                        onClick = { onSelectSyncStorageRetention(option) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .testTag("gp_retention_option_${option.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelectSyncStorageRetention(option) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = optionDetail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val applyCount = when (syncStorageRetention) {
                    SyncStorageRetention.KEEP_BOTH -> 0
                    SyncStorageRetention.KEEP_ON_PHONE_ONLY -> summary.matchedGooglePhotoIds.size
                    SyncStorageRetention.KEEP_ON_GOOGLE_PHOTOS_ONLY -> summary.backedUpLocalPhotoIds.size
                }
                val applyBytes = when (syncStorageRetention) {
                    SyncStorageRetention.KEEP_BOTH -> 0L
                    SyncStorageRetention.KEEP_ON_PHONE_ONLY -> summary.matchedGooglePhotosReclaimableBytes
                    SyncStorageRetention.KEEP_ON_GOOGLE_PHOTOS_ONLY -> summary.backedUpLocalReclaimableBytes
                }

                FilledTonalButton(
                    onClick = {
                        if (syncStorageRetention == SyncStorageRetention.KEEP_BOTH || applyCount == 0) {
                            onApplySyncStorageRetention(syncStorageRetention, false)
                        } else {
                            deletePermanently = false
                            pendingAction = InlineSyncPendingAction.ApplyRetention(
                                retention = syncStorageRetention,
                                targetCount = applyCount,
                                bytes = applyBytes
                            )
                        }
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gp_apply_retention_button")
                ) {
                    Text(
                        text = when {
                            syncStorageRetention == SyncStorageRetention.KEEP_BOTH -> "Zastosuj: zachowaj w obu miejscach"
                            applyCount > 0 -> "Zastosuj: ${syncStorageRetention.shortLabel} (usuń $applyCount)"
                            else -> "Zapisz regułę: ${syncStorageRetention.label}"
                        }
                    )
                }
            }
        }

        if (summary.lowerQualityDuplicateCount > 0 || summary.lowerQualityLocalCount > 0) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gp_sync_duplicate_cleanup_card")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HighQuality,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            val totalOffer = maxOf(
                                summary.lowerQualityDuplicateCount,
                                summary.lowerQualityLocalCount
                            )
                            Text(
                                text = "Wykryto duplikaty niższej jakości: $totalOffer",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            val detailText = buildString {
                                append("Zachowuje zdjęcie najlepszej jakości z telefonu i Zdjęć Google")
                                if (summary.lowerQualityPhoneCount > 0 || summary.lowerQualityGooglePhotosCount > 0) {
                                    append(" (${summary.lowerQualityPhoneCount} w telefonie, ${summary.lowerQualityGooglePhotosCount} w Zdjęciach Google)")
                                }
                                if (summary.reclaimableDuplicateBytes > 0L) {
                                    append(" • Zysk: ${Formatters.formatFileSize(summary.reclaimableDuplicateBytes)}")
                                }
                            }
                            Text(
                                text = detailText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.88f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (summary.lowerQualityDuplicateCount > 0) {
                            Button(
                                onClick = {
                                    deletePermanently = false
                                    pendingAction = InlineSyncPendingAction.AllLowerQuality
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .testTag("gp_sync_delete_lower_dupes_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CleaningServices,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Najlepsze (${summary.lowerQualityDuplicateCount})",
                                    maxLines = 1
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onReviewDuplicates,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gp_sync_review_dupes_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FilterNone,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pełny widok", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Inline Duplicate Photos List with direct resolution actions
        Spacer(modifier = Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gp_sync_duplicates_list_section"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Duplikaty zdjęć (${duplicateGroups.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (duplicateGroups.isNotEmpty()) {
                    TextButton(onClick = onReviewDuplicates) {
                        Text("Pełny ekran")
                    }
                }
            }

            if (duplicateGroups.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (hasScannedDuplicates) {
                            "Nie znaleziono duplikatów w pamięci telefonu ani w Zdjęciach Google."
                        } else {
                            "Dotknij „Sprawdź synchronizację” powyżej, aby przeskanować pamięć telefonu i Zdjęcia Google."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            } else {
                val visibleGroups = duplicateGroups.take(15)
                visibleGroups.forEach { group ->
                    InlineSyncDuplicateGroupCard(
                        group = group,
                        onOpenPhoto = onOpenPhoto,
                        onDismissGroup = { onDismissDuplicateGroup(group.groupId) },
                        onRequestCleanGroup = { groupId, keepIds, removeCount ->
                            deletePermanently = false
                            pendingAction = InlineSyncPendingAction.CleanSingleGroup(
                                groupId = groupId,
                                keepIds = keepIds,
                                removeCount = removeCount
                            )
                        }
                    )
                }
                if (duplicateGroups.size > visibleGroups.size) {
                    OutlinedButton(
                        onClick = onReviewDuplicates,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Zobacz wszystkie grupy duplikatów (${duplicateGroups.size})")
                    }
                }
            }
        }

        if (isGooglePhotosInstalled || onOpenCloudMediaSettings != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isGooglePhotosInstalled) {
                    OutlinedButton(
                        onClick = onOpenGooglePhotosApp,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Otwórz Zdjęcia", maxLines = 1)
                    }
                }
                if (onOpenCloudMediaSettings != null) {
                    OutlinedButton(
                        onClick = onOpenCloudMediaSettings,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Dostęp w chmurze", maxLines = 1)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
    }

    val activePending = pendingAction
    if (activePending != null) {
        val dialogTitle = when (activePending) {
            InlineSyncPendingAction.AllLowerQuality ->
                "Usunąć duplikaty niższej jakości (${summary.lowerQualityDuplicateCount})?"
            is InlineSyncPendingAction.ApplyRetention ->
                when (activePending.retention) {
                    SyncStorageRetention.KEEP_ON_PHONE_ONLY ->
                        "Zachować w telefonie i usunąć kopie ze Zdjęć Google (${activePending.targetCount})?"
                    SyncStorageRetention.KEEP_ON_GOOGLE_PHOTOS_ONLY ->
                        "Zachować w Zdjęciach Google i usunąć pliki z telefonu (${activePending.targetCount})?"
                    SyncStorageRetention.KEEP_BOTH -> "Zachować w obu miejscach?"
                }
            is InlineSyncPendingAction.CleanSingleGroup ->
                "Usunąć zaznaczone kopie duplikatów (${activePending.removeCount})?"
        }

        val dialogBody = when (activePending) {
            InlineSyncPendingAction.AllLowerQuality ->
                "Aperture zachowa kopię najwyższej jakości z pamięci telefonu i Zdjęć Google we wszystkich grupach (${summary.duplicateGroupCount}, oszczędność: ${Formatters.formatFileSize(summary.reclaimableDuplicateBytes)})."
            is InlineSyncPendingAction.ApplyRetention ->
                when (activePending.retention) {
                    SyncStorageRetention.KEEP_ON_PHONE_ONLY ->
                        "Usuwa dopasowane kopie ze Zdjęć Google (${activePending.targetCount}, ${Formatters.formatFileSize(activePending.bytes)}) i zachowuje wszystkie lokalne oryginały w pamięci telefonu."
                    SyncStorageRetention.KEEP_ON_GOOGLE_PHOTOS_ONLY ->
                        "Przenosi do Kosza pliki z telefonu mające już kopię zapasową (${activePending.targetCount}, ${Formatters.formatFileSize(activePending.bytes)}), zachowując kopie w Zdjęciach Google i niewysłane zdjęcia lokalne."
                    SyncStorageRetention.KEEP_BOTH ->
                        "Zachowuje zsynchronizowane kopie w obu lokalizacjach."
                }
            is InlineSyncPendingAction.CleanSingleGroup ->
                "Niezaznaczone kopie w tej grupie duplikatów zostaną usunięte, a wybrane kopie pozostaną bezpieczne."
        }

        AlertDialog(
            onDismissRequest = { pendingAction = null },
            icon = {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(dialogTitle) },
            text = {
                Column {
                    Text(
                        text = dialogBody,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { deletePermanently = !deletePermanently }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = deletePermanently,
                            onCheckedChange = { deletePermanently = it }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_delete_permanently),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val perm = deletePermanently
                        val target = activePending
                        pendingAction = null
                        when (target) {
                            InlineSyncPendingAction.AllLowerQuality ->
                                onDeleteLowerQualityDuplicates(perm)
                            is InlineSyncPendingAction.ApplyRetention ->
                                onApplySyncStorageRetention(target.retention, perm)
                            is InlineSyncPendingAction.CleanSingleGroup ->
                                onCleanDuplicateGroup(target.groupId, target.keepIds, perm)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("gp_sync_confirm_delete_dupes_button")
                ) {
                    Text(
                        if (deletePermanently) {
                            stringResource(R.string.recycle_bin_delete_forever)
                        } else {
                            stringResource(R.string.action_move_to_bin)
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineSyncDuplicateGroupCard(
    group: DuplicateGroup,
    onOpenPhoto: (String) -> Unit,
    onDismissGroup: () -> Unit,
    onRequestCleanGroup: (groupId: String, keepIds: Set<String>, removeCount: Int) -> Unit
) {
    val context = LocalContext.current
    val keepMap = remember(group.groupId, group.items) {
        mutableStateMapOf<String, Boolean>().apply {
            group.items.forEach { put(it.photo.id, it.isRecommendedKeep) }
        }
    }
    val keepIds = keepMap.filterValues { it }.keys.toSet()
    val removeCount = group.items.count { it.photo.id !in keepIds }
    val phoneIds = remember(group.items) {
        group.items.filter { it.photo.source != PhotoSource.GOOGLE_PHOTOS }.map { it.photo.id }.toSet()
    }
    val googleIds = remember(group.items) {
        group.items.filter { it.photo.source == PhotoSource.GOOGLE_PHOTOS }.map { it.photo.id }.toSet()
    }
    val hasCrossSource = phoneIds.isNotEmpty() && googleIds.isNotEmpty()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gp_sync_inline_dup_${group.groupId}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (group.matchType == DuplicateMatchType.EXACT_FILE) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                ) {
                    Text(
                        text = if (group.matchType == DuplicateMatchType.EXACT_FILE) {
                            "Dokładne dopasowanie (${group.items.size})"
                        } else {
                            "Warianty jakości (${group.items.size})"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (group.matchType == DuplicateMatchType.EXACT_FILE) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = "Zysk: ${Formatters.formatFileSize(group.reclaimableBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            group.items.forEachIndexed { idx, candidate ->
                val photo = candidate.photo
                val isGooglePhotos = photo.source == PhotoSource.GOOGLE_PHOTOS
                val isKept = keepMap[photo.id] == true

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { keepMap[photo.id] = !isKept }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onOpenPhoto(photo.id) }
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(photo.uri)
                                .crossfade(true)
                                .size(180)
                                .build(),
                            contentDescription = photo.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isGooglePhotos) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                }
                            ) {
                                Text(
                                    text = if (isGooglePhotos) "Zdjęcia Google" else "Pamięć telefonu",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isGooglePhotos) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            if (candidate.isRecommendedKeep) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "Najlepsza",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = photo.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${candidate.qualityLabel} • ${candidate.comparisonNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Checkbox(
                        checked = isKept,
                        onCheckedChange = { keepMap[photo.id] = it }
                    )
                }
                if (idx < group.items.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = {
                        val keeps = setOf(group.recommendedKeepId)
                        onRequestCleanGroup(
                            group.groupId,
                            keeps,
                            group.items.count { it.photo.id !in keeps }
                        )
                    },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.duplicates_action_keep_best),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                if (hasCrossSource) {
                    Surface(
                        onClick = {
                            onRequestCleanGroup(
                                group.groupId,
                                phoneIds,
                                group.items.count { it.photo.id !in phoneIds }
                            )
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = stringResource(R.string.duplicates_action_keep_phone),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        onClick = {
                            onRequestCleanGroup(
                                group.groupId,
                                googleIds,
                                group.items.count { it.photo.id !in googleIds }
                            )
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.duplicates_action_keep_google),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Surface(
                    onClick = onDismissGroup,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = stringResource(R.string.duplicates_action_keep_both),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (removeCount > 0 && keepIds.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { onRequestCleanGroup(group.groupId, keepIds, removeCount) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Usuń zaznaczone kopie ($removeCount)")
                }
            }
        }
    }
}

@Composable
private fun SyncMetricTile(
    value: String,
    label: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (highlight) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (highlight) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SyncPolicySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun GooglePhotosExportSheet(
    analysis: GooglePhotosExportAnalysis,
    defaultSkipDuplicates: Boolean,
    defaultKeepHigherQuality: Boolean,
    onOpenInGooglePhotos: (PhotoItem) -> Unit,
    onConfirmExport: (
        toExport: List<GooglePhotosExportCandidate>,
        lowerQualityLocalToTrash: List<PhotoItem>
    ) -> Unit,
    onDismiss: () -> Unit
) {
    // All files start selected by default so batch export is ready immediately;
    // users can still toggle exclusion switches or individual checkboxes.
    var excludeLowerQualityLocal by remember(analysis) { mutableStateOf(false) }
    var excludeExactDuplicates by remember(analysis) { mutableStateOf(false) }
    var trashLowerQualityLocalCopies by remember(analysis) { mutableStateOf(false) }

    val selectionOverrides = remember(analysis) {
        mutableStateMapOf<String, Boolean>().apply {
            analysis.candidates.forEach { put(it.photo.id, true) }
        }
    }

    fun applyFilterSelection(skipLowerLocal: Boolean, skipExact: Boolean) {
        analysis.candidates.forEach { item ->
            val include = when (item.status) {
                ExportMatchStatus.NEW_TO_GOOGLE_PHOTOS -> true
                ExportMatchStatus.HIGHER_QUALITY_UPGRADE -> true
                ExportMatchStatus.LOWER_QUALITY_LOCAL -> !skipLowerLocal
                ExportMatchStatus.EXACT_ALREADY_ON_GOOGLE_PHOTOS -> !skipExact
            }
            selectionOverrides[item.photo.id] = include
        }
    }

    val selectedCandidates = analysis.candidates.filter { item ->
        selectionOverrides[item.photo.id] == true
    }
    val allSelected = analysis.candidates.isNotEmpty() && selectedCandidates.size == analysis.candidates.size
    val lowerQualityLocalItems = analysis.candidates
        .filter { it.status == ExportMatchStatus.LOWER_QUALITY_LOCAL }
        .map { it.photo }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("google_photos_export_sheet")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.CloudUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.gp_export_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "Sprawdzono ze Zdjęciami Google: ${analysis.totalCount} elem.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExportCountPill(
                text = "Nowe: ${analysis.newCount}",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
            ExportCountPill(
                text = "Wyższa jakość: ${analysis.upgradeCount}",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
            ExportCountPill(
                text = "Dopasowane: ${analysis.exactDuplicateCount + analysis.lowerQualityLocalCount}",
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                SyncPolicySwitchRow(
                    title = "Pomijaj lokalne duplikaty niższej jakości",
                    subtitle = if (defaultKeepHigherQuality) {
                        "Odznacz lokalne kopie niższej rozdzielczości, gdy w Zdjęciach Google jest lepsza"
                    } else {
                        "Zachowaj wyższą jakość w Zdjęciach Google i wyklucz słabsze kopie lokalne"
                    },
                    checked = excludeLowerQualityLocal,
                    onCheckedChange = { checked ->
                        excludeLowerQualityLocal = checked
                        applyFilterSelection(checked, excludeExactDuplicates)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SyncPolicySwitchRow(
                    title = "Pomijaj dokładne duplikaty (${analysis.exactDuplicateCount})",
                    subtitle = if (defaultSkipDuplicates) {
                        "Odznacz pliki identyczne z zapisanymi już w Zdjęciach Google"
                    } else {
                        "Wyklucz dokładne duplikaty obecne już w Zdjęciach Google"
                    },
                    checked = excludeExactDuplicates,
                    onCheckedChange = { checked ->
                        excludeExactDuplicates = checked
                        applyFilterSelection(excludeLowerQualityLocal, checked)
                    }
                )
                if (lowerQualityLocalItems.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SyncPolicySwitchRow(
                        title = "Usuń lokalne kopie niższej jakości (${lowerQualityLocalItems.size})",
                        subtitle = "Zachowaj zdjęcie wyższej jakości w Zdjęciach Google i przenieś słabsze kopie lokalne do Kosza",
                        checked = trashLowerQualityLocalCopies,
                        onCheckedChange = { trashLowerQualityLocalCopies = it }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Select All / Deselect All header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    val target = !allSelected
                    analysis.candidates.forEach { selectionOverrides[it.photo.id] = target }
                    if (target) {
                        excludeLowerQualityLocal = false
                        excludeExactDuplicates = false
                    }
                }
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .testTag("gp_export_select_all_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Zaznacz wszystkie pliki (${selectedCandidates.size}/${analysis.candidates.size})",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Checkbox(
                checked = allSelected,
                onCheckedChange = { target ->
                    analysis.candidates.forEach { selectionOverrides[it.photo.id] = target }
                    if (target) {
                        excludeLowerQualityLocal = false
                        excludeExactDuplicates = false
                    }
                },
                modifier = Modifier.testTag("gp_export_select_all_checkbox")
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(analysis.candidates, key = { it.photo.id }) { item ->
                val checked = selectionOverrides[item.photo.id] == true
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectionOverrides[item.photo.id] = !checked }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(item.photo.uri)
                                .crossfade(true)
                                .size(160)
                                .build(),
                            contentDescription = item.photo.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.photo.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.statusDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = when (item.status) {
                                    ExportMatchStatus.HIGHER_QUALITY_UPGRADE -> MaterialTheme.colorScheme.tertiary
                                    ExportMatchStatus.LOWER_QUALITY_LOCAL -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.matchedGooglePhotoItem != null &&
                            item.status == ExportMatchStatus.HIGHER_QUALITY_UPGRADE
                        ) {
                            IconButton(
                                onClick = { onOpenInGooglePhotos(item.matchedGooglePhotoItem) }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Otwórz starszą kopię w Zdjęciach Google",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { selectionOverrides[item.photo.id] = it }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(
                onClick = {
                    val toTrash = if (trashLowerQualityLocalCopies) lowerQualityLocalItems else emptyList()
                    onConfirmExport(selectedCandidates, toTrash)
                },
                enabled = selectedCandidates.isNotEmpty() || (trashLowerQualityLocalCopies && lowerQualityLocalItems.isNotEmpty()),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .weight(1.4f)
                    .testTag("gp_confirm_export_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudUpload,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    if (selectedCandidates.isNotEmpty()) {
                        "Eksportuj (${selectedCandidates.size})"
                    } else if (trashLowerQualityLocalCopies && lowerQualityLocalItems.isNotEmpty()) {
                        "Wyczyść lokalne (${lowerQualityLocalItems.size})"
                    } else {
                        "Nic nie zaznaczono"
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun ExportCountPill(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun GooglePhotosImportDuplicateSheet(
    analysis: ImportDuplicateAnalysis,
    onConfirmImport: (
        policy: ImportDuplicatePolicy,
        moveLowerQualityLocalToBin: Boolean,
        selectedIncomingUris: Set<String>,
        permanentlyDeleteLowerQuality: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPolicy by remember(analysis) { mutableStateOf(ImportDuplicatePolicy.KEEP_HIGHER_QUALITY) }
    var moveLowerQualityLocalToBin by remember(analysis) { mutableStateOf(true) }
    var permanentlyDeleteLowerQuality by remember(analysis) { mutableStateOf(false) }

    // All incoming files are selected by default
    val selectionMap = remember(analysis) {
        mutableStateMapOf<String, Boolean>().apply {
            analysis.candidates.forEach { put(it.persistedOrStagedUriString, true) }
        }
    }
    val selectedUris = selectionMap.filterValues { it }.keys
    val allSelected = analysis.candidates.isNotEmpty() && selectedUris.size == analysis.candidates.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("google_photos_import_duplicate_sheet")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.HighQuality,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.gp_import_dupe_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "Wykryte duplikaty: ${analysis.duplicateCount} • nowe: ${analysis.uniqueCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        ImportPolicyOptionCard(
            title = "Zachowaj najlepszą jakość (zalecane)",
            subtitle = "Importuj nowe elementy i wersje wyższej rozdzielczości (${analysis.higherQualityIncomingCount}); pomiń słabsze duplikaty.",
            selected = selectedPolicy == ImportDuplicatePolicy.KEEP_HIGHER_QUALITY,
            onClick = { selectedPolicy = ImportDuplicatePolicy.KEEP_HIGHER_QUALITY }
        )
        Spacer(modifier = Modifier.height(8.dp))
        ImportPolicyOptionCard(
            title = "Pomiń wszystkie duplikaty",
            subtitle = "Importuj wyłącznie nowe elementy (${analysis.uniqueCount}), których nie ma jeszcze w Aperture.",
            selected = selectedPolicy == ImportDuplicatePolicy.SKIP_DUPLICATES,
            onClick = { selectedPolicy = ImportDuplicatePolicy.SKIP_DUPLICATES }
        )
        Spacer(modifier = Modifier.height(8.dp))
        ImportPolicyOptionCard(
            title = "Importuj wszystkie zaznaczone (${selectedUris.size})",
            subtitle = "Zachowaj zarówno zdjęcia z pamięci telefonu, jak i zaimportowane kopie.",
            selected = selectedPolicy == ImportDuplicatePolicy.IMPORT_ALL,
            onClick = { selectedPolicy = ImportDuplicatePolicy.IMPORT_ALL }
        )

        if (selectedPolicy == ImportDuplicatePolicy.KEEP_HIGHER_QUALITY &&
            analysis.higherQualityIncomingCount > 0
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { moveLowerQualityLocalToBin = !moveLowerQualityLocalToBin }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = moveLowerQualityLocalToBin,
                    onCheckedChange = { moveLowerQualityLocalToBin = it }
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Zaproponuj usunięcie zastąpionych kopii niższej jakości z telefonu",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (moveLowerQualityLocalToBin) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { permanentlyDeleteLowerQuality = !permanentlyDeleteLowerQuality }
                        .padding(start = 16.dp, top = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = permanentlyDeleteLowerQuality,
                        onCheckedChange = { permanentlyDeleteLowerQuality = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_delete_permanently),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Select All files bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    val target = !allSelected
                    analysis.candidates.forEach { selectionMap[it.persistedOrStagedUriString] = target }
                }
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .testTag("gp_import_select_all_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Zaznacz wszystkie pliki (${selectedUris.size}/${analysis.candidates.size})",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Checkbox(
                checked = allSelected,
                onCheckedChange = { target ->
                    analysis.candidates.forEach { selectionMap[it.persistedOrStagedUriString] = target }
                },
                modifier = Modifier.testTag("gp_import_select_all_checkbox")
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(analysis.candidates, key = { it.persistedOrStagedUriString }) { item ->
                val checked = selectionMap[item.persistedOrStagedUriString] == true
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectionMap[item.persistedOrStagedUriString] = !checked }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(android.net.Uri.parse(item.persistedOrStagedUriString))
                                .crossfade(true)
                                .size(140)
                                .build(),
                            contentDescription = item.fingerprint.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.fingerprint.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.comparisonLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.incomingIsHigherQuality) {
                                    MaterialTheme.colorScheme.primary
                                } else if (item.isDuplicate && !item.incomingIsEqualQuality) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { selectionMap[item.persistedOrStagedUriString] = it }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(
                onClick = {
                    onConfirmImport(
                        selectedPolicy,
                        moveLowerQualityLocalToBin,
                        selectedUris.toSet(),
                        permanentlyDeleteLowerQuality
                    )
                },
                enabled = selectedUris.isNotEmpty(),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .weight(1.5f)
                    .testTag("gp_confirm_import_policy_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudQueue,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importuj (${selectedUris.size})")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun ImportPolicyOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
