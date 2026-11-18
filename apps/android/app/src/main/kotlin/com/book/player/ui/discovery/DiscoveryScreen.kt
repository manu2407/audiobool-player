package com.book.player.ui.discovery

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.book.player.discovery.BookDetailsState
import com.book.player.discovery.DiscoveryBook
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.DiscoveryPlugins
import com.book.player.discovery.DiscoveryViewModel
import com.book.player.discovery.DownloadUiState
import com.book.player.discovery.download.ArchiveFiles
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Clean-V0 Discover: explicit search across enabled sources.
 * No auto-fetch, no background traffic — one query, one source at a time.
 * Single-file LibriVox/Archive.org items download into the library folder;
 * multi-part items and metadata-only sources are browse-only.
 */
@Composable
fun DiscoveryScreen(
    viewModel: DiscoveryViewModel,
    enabledPluginIds: Set<String>,
    onOpenPlugins: () -> Unit,
    onPickFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val confirm by viewModel.confirm.collectAsState()
    val details by viewModel.details.collectAsState()
    // Sources the user enabled. RaveBSD needs pairing but is still searchable once enabled;
    // the bridge is only a pairing hint in V0.
    val searchable = DiscoveryPlugins.CLEAN.filter { plugin ->
        plugin.id in enabledPluginIds &&
            (!plugin.needsPairing || plugin.id == DiscoveryKeys.PLUGIN_RAVEBSD)
    }
    val bridgeOn = DiscoveryKeys.PLUGIN_BRIDGE in enabledPluginIds

    // Keep selection valid when plugins change behind this screen.
    val selected = uiState.selectedSource.takeIf { id ->
        searchable.any { it.id == id } || (bridgeOn && id == DiscoveryKeys.PLUGIN_BRIDGE)
    } ?: searchable.firstOrNull()?.id ?: DiscoveryKeys.PLUGIN_BRIDGE

    // The ViewModel's default source may be disabled (e.g. only RaveBSD is on),
    // so keep its idea of the selection in step with the chip shown here.
    LaunchedEffect(selected) { viewModel.onSourceSelected(selected) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = BookPlayerTheme.spacing.medium)
            .padding(top = BookPlayerTheme.spacing.xlarge)
    ) {
        Text(
            text = "Discover",
            style = BookPlayerTheme.typography.serifHeader,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = "Free sources, on your terms",
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

        if (searchable.isEmpty() && !bridgeOn) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(BookPlayerTheme.spacing.large),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "No search sources connected",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = "Enable a source in API Plugins to search here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted,
                        textAlign = TextAlign.Center
                    )
                    Surface(
                        onClick = onOpenPlugins,
                        shape = RoundedCornerShape(50),
                        color = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "Open API Plugins",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.accentSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
            return@Column
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(searchable, key = { it.id }) { plugin ->
                val isSelected = selected == plugin.id
                Surface(
                    onClick = { viewModel.onSourceSelected(plugin.id) },
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) BookPlayerTheme.colors.accentSecondary
                    else BookPlayerTheme.colors.bgCard
                ) {
                    Text(
                        text = plugin.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) BookPlayerTheme.colors.onAccentSecondary else BookPlayerTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            if (bridgeOn) {
                item(key = DiscoveryKeys.PLUGIN_BRIDGE) {
                    val isSelected = selected == DiscoveryKeys.PLUGIN_BRIDGE
                    Surface(
                        onClick = { viewModel.onSourceSelected(DiscoveryKeys.PLUGIN_BRIDGE) },
                        shape = RoundedCornerShape(50),
                        color = if (isSelected) BookPlayerTheme.colors.accentSecondary
                        else BookPlayerTheme.colors.bgCard
                    ) {
                        Text(
                            text = "Bridge",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) BookPlayerTheme.colors.onAccentSecondary else BookPlayerTheme.colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

        if (selected == DiscoveryKeys.PLUGIN_BRIDGE) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Bridge search arrives with pairing validation in the next update. Manage the address and key in Settings → API Plugins.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.padding(BookPlayerTheme.spacing.large)
                )
            }
            return@Column
        }

        TextField(
            value = uiState.query,
            onValueChange = viewModel::onQueryChanged,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    when (selected) {
                        DiscoveryKeys.PLUGIN_GUTENDEX -> "Search Gutenberg — title or author…"
                        DiscoveryKeys.PLUGIN_OPEN_LIBRARY -> "Search Open Library — title or author…"
                        DiscoveryKeys.PLUGIN_ARCHIVE_ORG -> "Search Archive audio — title or creator…"
                        DiscoveryKeys.PLUGIN_RAVEBSD -> "Search RaveBSD — title or author…"
                        else -> "Search LibriVox — title…"
                    },
                    color = BookPlayerTheme.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.textMuted
                )
            },
            trailingIcon = {
                if (uiState.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQueryChanged("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = BookPlayerTheme.colors.textMuted
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = BookPlayerTheme.colors.bgCard,
                unfocusedContainerColor = BookPlayerTheme.colors.bgCard,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = BookPlayerTheme.colors.textPrimary,
                unfocusedTextColor = BookPlayerTheme.colors.textPrimary,
                cursorColor = BookPlayerTheme.colors.accentPrimary
            )
        )
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

        when {
            uiState.isLoading -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = BookPlayerTheme.colors.accentPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Searching…",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
            }
            uiState.error != null -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = uiState.error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary,
                        modifier = Modifier.padding(BookPlayerTheme.spacing.large)
                    )
                }
            }
            !uiState.searched -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(BookPlayerTheme.spacing.large),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Explore,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Type a title or author, then search. Results stay here — nothing is added to your library until you choose it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            uiState.results.isEmpty() -> {
                Text(
                    text = "No matches. Try a different spelling or another source.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            }
            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar)
                ) {
                    items(uiState.results, key = { it.sourceId + ":" + it.remoteId }) { book ->
                        DiscoveryRow(
                            book = book,
                            downloadState = downloads[viewModel.downloadKey(book)],
                            onDownload = { viewModel.onDownloadClick(book, onPickFolder) },
                            onDismissState = { viewModel.dismissDownloadState(book) },
                            onClick = { viewModel.onBookClick(book) }
                        )
                    }
                }
            }
        }

        confirm?.let { pending ->
            AlertDialog(
                onDismissRequest = viewModel::dismissConfirm,
                containerColor = BookPlayerTheme.colors.bgElevated,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.dialog),
                title = {
                    Text(
                        text = "Download to library?",
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "${pending.book.title}\n${pending.file.name} · ${pending.sizeLabel}\n\nSaves into your library folder and appears in Library when the scan finishes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::confirmDownload) {
                        Text("Download", color = BookPlayerTheme.colors.accentPrimary, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissConfirm) {
                        Text("Not now", color = BookPlayerTheme.colors.textSecondary)
                    }
                }
            )
        }

        details?.let { state ->
            RavebsdDetailsSheet(
                state = state,
                onDismiss = viewModel::dismissDetails,
                onRetry = { viewModel.onBookClick(state.book) }
            )
        }
    }
}

@Composable
private fun DiscoveryRow(
    book: DiscoveryBook,
    downloadState: DownloadUiState?,
    onDownload: () -> Unit,
    onDismissState: () -> Unit,
    onClick: () -> Unit
) {
    val downloadable = book.sourceId == DiscoveryKeys.PLUGIN_LIBRIVOX ||
        book.sourceId == DiscoveryKeys.PLUGIN_ARCHIVE_ORG
    val ravebsd = book.sourceId == DiscoveryKeys.PLUGIN_RAVEBSD
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (ravebsd) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (book.coverUrl != null) {
                    AsyncImage(
                        model = book.coverUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (book.description.isNotBlank()) {
                        Text(
                            text = book.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (downloadable) {
                    Spacer(modifier = Modifier.width(8.dp))
                    DownloadAction(state = downloadState, onClick = onDownload)
                } else if (ravebsd) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open links",
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            when (downloadState) {
                is DownloadUiState.Downloading -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    if (downloadState.fraction >= 0f) {
                        LinearProgressIndicator(
                            progress = downloadState.fraction,
                            modifier = Modifier.fillMaxWidth(),
                            color = BookPlayerTheme.colors.accentPrimary,
                            trackColor = BookPlayerTheme.colors.bgCard
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = BookPlayerTheme.colors.accentPrimary,
                            trackColor = BookPlayerTheme.colors.bgCard
                        )
                    }
                    Text(
                        text = "Downloading… tap the icon to cancel.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                is DownloadUiState.Done ->
                    Text(
                        text = "In your library — open Library to play it.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.statusSuccess,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                is DownloadUiState.Failed ->
                    Text(
                        text = downloadState.message + " Tap the icon to retry.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.statusError,
                        modifier = Modifier.padding(top = 8.dp).clickable { onDismissState() }
                    )
                is DownloadUiState.MultiPart ->
                    Text(
                        text = "${downloadState.parts} audio parts — multi-part downloads land in a later update.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                else -> {}
            }
        }
    }
}

@Composable
private fun DownloadAction(state: DownloadUiState?, onClick: () -> Unit) {
    when (state) {
        is DownloadUiState.Resolving ->
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = BookPlayerTheme.colors.accentPrimary,
                strokeWidth = 2.dp
            )
        is DownloadUiState.Downloading ->
            IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cancel download",
                    tint = BookPlayerTheme.colors.textSecondary
                )
            }
        is DownloadUiState.Done ->
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Downloaded",
                tint = BookPlayerTheme.colors.statusSuccess,
                modifier = Modifier.size(24.dp)
            )
        else ->
            IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Download to library",
                    tint = BookPlayerTheme.colors.accentPrimary
                )
            }
    }
}

/**
 * RaveBSD detail sheet. The search response only says *how* an item is
 * delivered (`linkType`), so opening this sheet calls /resolve to get the
 * actual magnet or direct URL, then offers the matching action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RavebsdDetailsSheet(
    state: BookDetailsState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val book = state.book
    val resolved = state.resolved
    var notice by remember(book.remoteId) { mutableStateOf<SheetNotice?>(null) }
    // Guards against tapping Download twice: a second enqueue for the same file
    // name is rejected by DownloadManager, so the download would fail silently.
    var downloadQueued by remember(book.remoteId) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BookPlayerTheme.colors.bgElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = BookPlayerTheme.spacing.large)
                .padding(bottom = BookPlayerTheme.spacing.xlarge)
                .navigationBarsPadding()
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                if (book.coverUrl != null) {
                    AsyncImage(
                        model = book.coverUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                    if (book.description.isNotBlank()) {
                        Text(
                            text = book.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

            if (state.loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = BookPlayerTheme.colors.accentPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Looking up the download link…",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                }
                book.linkType?.let { hint ->
                    Text(
                        text = when (hint) {
                            "magnet" -> "This item is delivered as a torrent magnet."
                            "direct" -> "This item has a direct file link."
                            else -> "This item links to its source page."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            state.error?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.statusError
                )
                // Only offer a retry when repeating the request can actually help.
                if (state.canRetry) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = BookPlayerTheme.colors.accentSecondary
                        )
                    ) {
                        Text("Try again")
                    }
                }
            }

            if (resolved != null) {
                val sizeLabel = if (resolved.filesize > 0) ArchiveFiles.formatBytes(resolved.filesize) else ""
                val facts = listOfNotNull(
                    when (resolved.linkType) {
                        "magnet" -> "Torrent"
                        "direct" -> "Direct file"
                        else -> null
                    },
                    resolved.format.takeIf { it.isNotBlank() }?.uppercase(),
                    sizeLabel.takeIf { it.isNotBlank() },
                    resolved.length.takeIf { it.isNotBlank() },
                    if (resolved.tracks > 0) "${resolved.tracks} tracks" else null
                ).joinToString(" · ")
                if (facts.isNotBlank()) {
                    Text(
                        text = facts,
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                }

                if (resolved.magnet.isNotBlank()) {
                    Button(
                        onClick = {
                            if (!openLink(context, resolved.magnet)) {
                                copyText(context, "RaveBSD magnet", resolved.magnet)
                                notice = SheetNotice("No torrent app found — magnet copied instead")
                            }
                        },
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentSecondary,
                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open in torrent app", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            copyText(context, "RaveBSD magnet", resolved.magnet)
                            notice = SheetNotice("Magnet copied — paste it into your torrent client")
                        },
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = BookPlayerTheme.colors.accentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Copy magnet")
                    }
                    Text(
                        text = "Torrents need a torrent client on this device.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                } else if (resolved.directUrl.isNotBlank()) {
                    val label = buildString {
                        append("Download ")
                        if (resolved.format.isNotBlank()) append(resolved.format.uppercase()) else append("file")
                        if (sizeLabel.isNotBlank()) append(" ($sizeLabel)")
                    }
                    Button(
                        onClick = {
                            val started = enqueueDownload(context, book, resolved.directUrl, resolved.format)
                            if (started) downloadQueued = true
                            notice = if (started) {
                                SheetNotice("Download started — check your notifications")
                            } else {
                                SheetNotice("Couldn't start the download", error = true)
                            }
                        },
                        enabled = !downloadQueued,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentSecondary,
                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (downloadQueued) "Download started" else label, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Saves as a file download; it is not imported into your library.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                } else {
                    Text(
                        text = "No direct link for this item — open its source page below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }

                val page = listOf(resolved.downloadUrl, book.detailUrl)
                    .firstOrNull { !it.isNullOrBlank() }
                if (page != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = { openLink(context, page) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open source page", color = BookPlayerTheme.colors.accentSecondary)
                    }
                }
            } else if (!state.loading) {
                book.detailUrl?.let { page ->
                    OutlinedButton(
                        onClick = { openLink(context, page) },
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = BookPlayerTheme.colors.accentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open source page")
                    }
                }
            }

            notice?.let { message ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.error) BookPlayerTheme.colors.statusError
                    else BookPlayerTheme.colors.statusSuccess
                )
            }
        }
    }
}

private data class SheetNotice(val text: String, val error: Boolean = false)

private fun copyText(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}

/** Returns false when nothing on the device can handle the URI (no torrent app). */
private fun openLink(context: Context, uri: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
    true
} catch (_: Exception) {
    false
}

private fun enqueueDownload(
    context: Context,
    book: DiscoveryBook,
    url: String,
    format: String
): Boolean = try {
    // Only use the server's format when it is a clean extension ("zip", "mp3");
    // otherwise fall back to the URL, stopping before any query string.
    val ext = format.trim().lowercase()
        .takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() } }
        ?: url.substringAfterLast('.', "")
            .takeWhile { it.isLetterOrDigit() }
            .take(5)
            .lowercase()
            .takeIf { it.isNotBlank() }
    val fileName = ArchiveFiles.safeSegment(book.title, 80) + if (ext != null) ".$ext" else ""
    val request = DownloadManager.Request(Uri.parse(url))
        .setTitle(book.title)
        .setDescription("RaveBSD")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
    // Public Downloads needs no permission from Android 10 on; below that it
    // needs WRITE_EXTERNAL_STORAGE, which this app never requests, so keep the
    // file in the app's own external folder instead.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
    } else {
        request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
    }
    val manager = context.getSystemService(DownloadManager::class.java)
    if (manager == null) false else {
        manager.enqueue(request)
        true
    }
} catch (_: Exception) {
    false
}
