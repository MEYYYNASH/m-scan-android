package com.example.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.DocumentEntity
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.components.DocumentItemCard
import com.example.ui.components.GlassEditTagsDialog
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassFolderSummaryCard
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSkeletonCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.StaggeredReveal
import com.example.ui.components.pressScale
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr
import java.io.File

private data class DocumentToolItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tag: String,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    viewModel: MScanAppViewModel,
    onOpenScanner: () -> Unit,
    onOpenIdCardScanner: () -> Unit = onOpenScanner,
    onOpenSearch: () -> Unit,
    onOpenFiles: (Long?) -> Unit,
    onOpenDocument: (Long) -> Unit,
    onOpenOcr: (Long?) -> Unit,
    onOpenAi: (Long?) -> Unit,
    onOpenAiTool: (String) -> Unit = { onOpenAi(null) },
    onOpenPdfStudio: (String) -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val folders by viewModel.foldersWithStats.collectAsStateWithLifecycle()
    val documents by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val storage by viewModel.storageOverview.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isLibraryLoaded by viewModel.isLibraryLoaded.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val appNotifications by viewModel.appNotifications.collectAsStateWithLifecycle()
    val unreadNotificationCount = remember(appNotifications) {
        appNotifications.count { !it.isRead }
    }
    val ext = LocalMScanColors.current
    val context = LocalContext.current

    var showNotificationCenter by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var moveDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var editTagsTarget by remember { mutableStateOf<DocumentEntity?>(null) }

    val appLanguage = LocalAppLanguage.current
    val isKhmer = appLanguage == AppLanguage.KHMER

    val documentTools = remember(documents, isKhmer) {
        listOf(
            DocumentToolItem(
                title = if (isKhmer) "អត្តសញ្ញាណប័ណ្ណ A4" else "ID Card A4",
                subtitle = if (isKhmer) "មុខ-ក្រោយ លើ ១ ទំព័រ" else "Front & back on A4",
                icon = MScanIcons.IdCard,
                tag = "qa_id_card_a4"
            ) {
                onOpenIdCardScanner()
            },
            DocumentToolItem(
                title = if (isKhmer) "បកប្រែផ្ទាល់" else "Live translate",
                subtitle = if (isKhmer) "ខ្មែរ និង English" else "Khmer & English",
                icon = MScanIcons.Translate,
                tag = "qa_live_translate"
            ) {
                onOpenAiTool("translate")
            },
            DocumentToolItem(
                title = if (isKhmer) "វិភាគឯកសារ" else "Analyze files",
                subtitle = "PDF, DOCX, XLSX",
                icon = MScanIcons.UploadFile,
                tag = "qa_analyze_files"
            ) {
                onOpenAiTool("docs")
            },
            DocumentToolItem(
                title = if (isKhmer) "បំប្លែងសំឡេង" else "Transcribe",
                subtitle = if (isKhmer) "សំឡេងទៅជាអក្សរ" else "Voice & audio",
                icon = MScanIcons.AudioWave,
                tag = "qa_transcribe"
            ) {
                onOpenAiTool("transcribe")
            },
            DocumentToolItem(
                title = if (isKhmer) "ស្រាវជ្រាវស៊ីជម្រៅ" else "Deep research",
                subtitle = if (isKhmer) "របាយការណ៍លម្អិត" else "Web report",
                icon = MScanIcons.Globe,
                tag = "qa_deep_research"
            ) {
                onOpenAiTool("research")
            },
            DocumentToolItem(
                title = if (isKhmer) "ស្រង់អក្សរ OCR" else "OCR text",
                subtitle = if (isKhmer) "ស្រង់អត្ថបទពីរូបភាព" else "Extract words",
                icon = MScanIcons.OcrText,
                tag = "qa_ocr"
            ) {
                onOpenOcr(documents.firstOrNull()?.id)
            },
            DocumentToolItem(
                title = if (isKhmer) "បញ្ចូល PDF" else "Merge PDF",
                subtitle = if (isKhmer) "រួមបញ្ចូលឯកសារ" else "Combine files",
                icon = MScanIcons.Merge,
                tag = "qa_merge"
            ) {
                onOpenPdfStudio("merge")
            },
            DocumentToolItem(
                title = if (isKhmer) "បំបែក PDF" else "Split PDF",
                subtitle = if (isKhmer) "ស្រង់ទំព័រចេញ" else "Extract pages",
                icon = MScanIcons.Split,
                tag = "qa_split"
            ) {
                onOpenPdfStudio("split")
            },
            DocumentToolItem(
                title = if (isKhmer) "បង្រួម PDF" else "Compress PDF",
                subtitle = if (isKhmer) "កាត់បន្ថយទំហំ" else "Smaller size",
                icon = MScanIcons.Compress,
                tag = "qa_compress"
            ) {
                onOpenPdfStudio("compress")
            },
            DocumentToolItem(
                title = if (isKhmer) "បង្កើត PDF" else "Create PDF",
                subtitle = if (isKhmer) "ពីរូបភាព ឬអត្ថបទ" else "Images or text",
                icon = MScanIcons.Document,
                tag = "qa_create_pdf"
            ) {
                onOpenPdfStudio("create")
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!isOnline) {
            item(key = "home_offline") {
                GlassOfflineBanner(
                    message = "You are offline. Scanning, reading, and on-device OCR remain ready."
                )
            }
        }

        if (lastError != null) {
            item(key = "home_error") {
                GlassErrorCard(
                    title = "Action could not finish",
                    message = lastError ?: "An unexpected error occurred.",
                    fixLabel = "Dismiss",
                    onFix = { viewModel.clearLastError() }
                )
            }
        }

        // 1. Greeting & library storage header + 1-tap EN/ខ្មែរ pill + circular glass bell button
        item(key = "home_greeting") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Hello, ${prefs.userName}", "សួស្តី, ${prefs.userName}"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val fileCountLabel = if (isKhmer) {
                            "${documents.size} ឯកសារ"
                        } else if (documents.size == 1) {
                            "1 document"
                        } else {
                            "${documents.size} documents"
                        }
                        Text(
                            text = tr(
                                "$fileCountLabel · ${DocumentStorageManager.formatBytes(storage.appUsedBytes)} in library",
                                "$fileCountLabel · ${DocumentStorageManager.formatBytes(storage.appUsedBytes)} ក្នុងបណ្ណាល័យ"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassSurface(
                            shape = MScanRadii.PillShape,
                            strong = false,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .pressScale {
                                    val nextLang = if (isKhmer) AppLanguage.ENGLISH else AppLanguage.KHMER
                                    viewModel.setAppLanguage(nextLang)
                                }
                                .testTag("home_language_toggle_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Globe,
                                    contentDescription = "Switch language",
                                    tint = ext.actionAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isKhmer) "ខ្មែរ" else "EN",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        GlassSurface(
                            shape = MScanRadii.PillShape,
                            strong = false,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .size(48.dp)
                                .pressScale { showNotificationCenter = true }
                                .testTag("home_notifications_button")
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Bell,
                                    contentDescription = "Notification Center",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                                if (unreadNotificationCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 10.dp, end = 10.dp)
                                            .size(9.dp)
                                            .clip(androidx.compose.foundation.shape.CircleShape)
                                            .background(ext.actionAccent)
                                            .testTag("home_notifications_unread_badge")
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = tr("How can I help\nyou today?", "តើខ្ញុំអាចជួយអ្វីអ្នក\nនៅថ្ងៃនេះ?"),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        // 2. Glass pill search field
        item(key = "home_search") {
            GlassSurface(
                shape = MScanRadii.PillShape,
                strong = false,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .pressScale(onClick = onOpenSearch)
                    .testTag("home_search_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = MScanIcons.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = tr(
                            "Search files, OCR text, folders",
                            "ស្វែងរកឯកសារ អត្ថបទ OCR ឬថតឯកសារ"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Orange gradient hero folder card for Project Files and My Scans
        item(key = "home_folders") {
            GlassFolderSummaryCard(
                folders = folders,
                onFolderClick = { folder -> onOpenFiles(folder.id) },
                onCreateFolderClick = { showCreateFolderDialog = true }
            )
        }

        // 4. Ask AI — the ONLY orange-outlined glass card on Home
        item(key = "home_ask_ai") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = false,
                borderColor = ext.actionAccent.copy(alpha = 0.55f),
                borderWidth = 1.2.dp,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale { onOpenAi(documents.firstOrNull()?.id) }
                    .testTag("home_ask_ai_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
                            .background(ext.actionAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MScanIcons.Sparkle,
                            contentDescription = "Ask AI",
                            tint = ext.onActionAccent,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Ask AI", "សួរ AI (Ask AI)"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "Docs, Live Translate, Transcribe & Research",
                                "វិភាគឯកសារ បកប្រែផ្ទាល់ បំប្លែងសំឡេង និងស្រាវជ្រាវ"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 5. Edit and Convert glass tiles (.grid .tile)
        item(key = "home_edit_convert") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassActionTile(
                    title = tr("Edit", "កែសម្រួល PDF"),
                    subtitle = tr("Sign, rotate, split", "ចុះហត្ថលេខា បង្វិល បំបែក"),
                    icon = MScanIcons.Edit,
                    onClick = { onOpenPdfStudio("edit") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_edit_card")
                )
                GlassActionTile(
                    title = tr("Convert", "បំប្លែងឯកសារ"),
                    subtitle = tr("Images, PDF, OCR", "រូបភាព, PDF, OCR"),
                    icon = MScanIcons.Convert,
                    onClick = { onOpenPdfStudio("convert") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_convert_card")
                )
            }
        }

        // 6. Empty library invitation right below Edit/Convert (matches HTML) OR Recent files
        if (!isLibraryLoaded) {
            items(2, key = { "home_skel_$it" }) {
                GlassSkeletonCard()
            }
        } else if (documents.isEmpty()) {
            item(key = "home_empty") {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = false,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScale(onClick = onOpenScanner)
                        .testTag("home_empty_scan_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = MScanIcons.Scan,
                            contentDescription = "Scan",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = tr("Your library is empty", "បណ្ណាល័យរបស់អ្នកនៅទទេ"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tr(
                                "Scan a page or import a PDF to get started.",
                                "ស្កេនទំព័រ ឬបញ្ចូលឯកសារ PDF ដើម្បីចាប់ផ្ដើម។"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item(key = "home_recent_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Recent files", "ឯកសារថ្មីៗ"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    TextButton(
                        onClick = { onOpenFiles(null) },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = tr("See all", "មើលទាំងអស់"),
                            style = MaterialTheme.typography.labelLarge,
                            color = ext.actionAccent
                        )
                    }
                }
            }
            items(documents.take(6), key = { it.id }) { doc ->
                DocumentItemCard(
                    document = doc,
                    modifier = Modifier.animateItem(),
                    onClick = { onOpenDocument(doc.id) },
                    onFavoriteClick = { viewModel.toggleFavorite(doc) },
                    onRenameClick = {
                        renameDocTarget = doc
                        renameText = doc.name.substringBeforeLast('.')
                    },
                    onEditTagsClick = { editTagsTarget = doc },
                    onShareClick = {
                        val file = File(doc.filePath)
                        if (file.exists()) {
                            context.startActivity(viewModel.storageManager.createShareIntent(file, doc.mimeType))
                        }
                    },
                    onOcrClick = { onOpenOcr(doc.id) },
                    onAiClick = { onOpenAi(doc.id) },
                    onMoveClick = { moveDocTarget = doc },
                    onDuplicateClick = { viewModel.duplicateDocument(doc.id) },
                    onDeleteClick = { viewModel.moveToTrash(listOf(doc.id)) }
                )
            }
        }

        // 7. Document tools carousel
        item(key = "home_tools") {
            Column {
                Text(
                    text = tr("Document tools", "ឧបករណ៍គ្រប់គ្រងឯកសារ"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(documentTools, key = { it.tag }) { tool ->
                        GlassSurface(
                            shape = MScanRadii.CardShape,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .width(136.dp)
                                .pressScale(onClick = tool.onClick)
                                .testTag(tool.tag)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(MScanRadii.SmallShape)
                                        .background(ext.selectedTint),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = tool.icon,
                                        contentDescription = tool.title,
                                        tint = ext.onSelectedTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = tool.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tool.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 8. Glass storage bar
        item(key = "home_storage") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Local storage",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${storage.deviceUsedPercent}% device used",
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.actionAccent
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { (storage.deviceUsedPercent / 100f).coerceIn(0f, 1f) },
                        color = ext.actionAccent,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(MScanRadii.PillShape)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${documents.size} ${if (documents.size == 1) "file" else "files"} stored locally (${DocumentStorageManager.formatBytes(storage.appUsedBytes)}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text("New folder", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    shape = MScanRadii.SmallShape,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderName.isNotBlank()) {
                            viewModel.createFolder(newFolderName.trim())
                            newFolderName = ""
                            showCreateFolderDialog = false
                        }
                    },
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier.height(48.dp)
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateFolderDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    renameDocTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameDocTarget = null },
            shape = MScanRadii.CardShape,
            title = { Text("Rename document", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("File name") },
                    singleLine = true,
                    shape = MScanRadii.SmallShape,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameDocument(target.id, renameText.trim())
                        renameDocTarget = null
                    },
                    shape = MScanRadii.PillShape,
                    modifier = Modifier.height(48.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { renameDocTarget = null },
                    modifier = Modifier.height(48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    moveDocTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { moveDocTarget = null },
            shape = MScanRadii.CardShape,
            title = { Text("Move to folder", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { viewModel.moveDocument(target.id, null); moveDocTarget = null },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("All files") }
                    folders.forEach { folder ->
                        TextButton(
                            onClick = { viewModel.moveDocument(target.id, folder.id); moveDocTarget = null },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text(folder.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { moveDocTarget = null },
                    modifier = Modifier.height(48.dp)
                ) { Text("Close") }
            }
        )
    }

    editTagsTarget?.let { target ->
        GlassEditTagsDialog(
            documentName = target.name,
            initialTags = target.tagList,
            availableTags = availableTags,
            onDismiss = { editTagsTarget = null },
            onSaveTags = { updatedTags ->
                viewModel.updateDocumentTags(target.id, updatedTags)
                editTagsTarget = null
            }
        )
    }

    if (showNotificationCenter) {
        NotificationCenterDialog(
            notifications = appNotifications,
            notificationsEnabledPref = prefs.notificationsEnabled,
            onSetNotificationsEnabled = { viewModel.setNotificationsEnabled(it) },
            onMarkRead = { viewModel.markNotificationRead(it) },
            onMarkAllRead = { viewModel.markAllNotificationsRead() },
            onDismissItem = { viewModel.dismissNotification(it) },
            onClearAll = { viewModel.clearAllNotifications() },
            onSendTestAlert = { viewModel.sendTestNotification() },
            onOpenDocument = { docId -> onOpenDocument(docId) },
            onOpenUpdateCheck = { viewModel.openUpdateCheckerAndCheck() },
            onDismiss = { showNotificationCenter = false }
        )
    }
}

@Composable
private fun GlassActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        strong = false,
        shadowElevation = 10.dp,
        modifier = modifier.pressScale(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
