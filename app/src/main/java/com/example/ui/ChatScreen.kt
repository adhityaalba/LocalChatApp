package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.text.format.Formatter
import androidx.compose.ui.platform.LocalContext
import com.example.data.ChatMessage
import com.example.data.EngineStatus
import com.example.data.LocalModel
import com.example.viewmodel.ChatViewModel
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onNavigateToSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val registeredModels by viewModel.registeredModels.collectAsState()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsState()

    var textInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val keyboardController = LocalSoftwareKeyboardController.current

    // Auto-scroll to bottom of conversation whenever history changes
    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size - 1)
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "LocalChatApp",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = SleekText
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = uiState.activeModel?.displayName ?: "Tidak Ada Model Terpilih",
                                style = MaterialTheme.typography.labelSmall,
                                color = SleekPlaceholder
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = SleekBackground,
                        titleContentColor = SleekText,
                        actionIconContentColor = SleekPlaceholder
                    ),
                    actions = {
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = "Pengaturan",
                                tint = SleekPlaceholder
                            )
                        }
                    }
                )
                HorizontalDivider(color = SleekBorder.copy(alpha = 0.5f), thickness = 1.dp)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {

            // Engine status indicator banner
            StatusBanner(
                status = uiState.status,
                errorText = uiState.error,
                registeredModels = registeredModels,
                activeModel = uiState.activeModel,
                onSelectModel = { viewModel.selectActiveModel(it.id) },
                onRefreshModels = { viewModel.refreshModels() }
            )

            // Chat conversation area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(SleekBackground)
            ) {
                if (uiState.messages.isEmpty()) {
                    EmptyHistoryPlaceholder()
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(uiState.messages) { message ->
                            ChatBubble(message = message)
                        }
                    }
                }
            }

            // Footer with Action Bar and main input (Sleek Interface)
            Surface(
                color = SleekBackground,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Small Tool Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // CLEAR CHAT
                        Button(
                            onClick = { viewModel.clearChat() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SleekSecondaryBg,
                                contentColor = SleekSecondaryText
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = SleekSecondaryText
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "CLEAR CHAT",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // STOP GEN
                        OutlinedButton(
                            onClick = { viewModel.stopGeneration() },
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (uiState.isGenerating) SleekError else SleekError.copy(alpha = 0.3f)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (uiState.isGenerating) SleekError else SleekError.copy(alpha = 0.3f)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            enabled = uiState.isGenerating
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(
                                        color = if (uiState.isGenerating) SleekError else SleekError.copy(alpha = 0.3f),
                                        shape = RoundedCornerShape(1.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "STOP GEN",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Main Input field Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text("Ketik pesan offline...") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(24.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = SleekSurfaceVariant,
                                unfocusedContainerColor = SleekSurfaceVariant,
                                disabledContainerColor = SleekSurfaceVariant.copy(alpha = 0.5f),
                                focusedTextColor = SleekText,
                                unfocusedTextColor = SleekText,
                                focusedPlaceholderColor = SleekPlaceholder,
                                unfocusedPlaceholderColor = SleekPlaceholder,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            ),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (textInput.trim().isNotEmpty() && !uiState.isGenerating) {
                                        viewModel.sendMessage(textInput)
                                        textInput = ""
                                        keyboardController?.hide()
                                    }
                                }
                            ),
                            singleLine = false,
                            maxLines = 4,
                            enabled = uiState.status == EngineStatus.READY || uiState.status == EngineStatus.GENERATING
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        IconButton(
                            onClick = {
                                if (textInput.trim().isNotEmpty() && !uiState.isGenerating) {
                                    viewModel.sendMessage(textInput)
                                    textInput = ""
                                    keyboardController?.hide()
                                }
                            },
                            enabled = (uiState.status == EngineStatus.READY || uiState.status == EngineStatus.GENERATING) && textInput.trim()
                                .isNotEmpty(),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    if ((uiState.status == EngineStatus.READY || uiState.status == EngineStatus.GENERATING) && textInput.trim()
                                            .isNotEmpty()
                                    ) {
                                        SleekPurple
                                    } else {
                                        SleekSurfaceVariant
                                    }
                                )
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Kirim",
                                tint = if ((uiState.status == EngineStatus.READY || uiState.status == EngineStatus.GENERATING) && textInput.trim()
                                        .isNotEmpty()
                                ) {
                                    Color.White
                                } else {
                                    SleekPlaceholder.copy(alpha = 0.3f)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Interactive Action confirmation dialog for Security Guardrails
    pendingConfirmation?.let { conf ->
        AlertDialog(
            onDismissRequest = { conf.onResult(false) },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Konfirmasi Tindakan") },
            text = { Text(conf.description) },
            confirmButton = {
                Button(
                    onClick = { conf.onResult(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Izinkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { conf.onResult(false) }) {
                    Text("Tolak", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

@Composable
fun StatusBanner(
    status: EngineStatus,
    errorText: String?,
    registeredModels: List<LocalModel>,
    activeModel: LocalModel?,
    onSelectModel: (LocalModel) -> Unit,
    onRefreshModels: () -> Unit
) {
    val context = LocalContext.current
    var dropdownExpanded by remember { mutableStateOf(false) }

    val dotColor = when (status) {
        EngineStatus.BELUM_DIPILIH -> Color(0xFFC62828)
        EngineStatus.LOADING -> Color(0xFFEF6C00)
        EngineStatus.READY, EngineStatus.GENERATING -> Color(0xFF2E7D32)
        EngineStatus.ERROR -> Color(0xFFC62828)
    }

    val bannerLabel = when (status) {
        EngineStatus.BELUM_DIPILIH -> "STATUS ENGINE: MODEL BELUM DIMUAT"
        EngineStatus.LOADING -> "STATUS ENGINE: LOADING MODEL"
        EngineStatus.READY -> "STATUS ENGINE: OFFLINE Ready"
        EngineStatus.GENERATING -> "STATUS ENGINE: PROCESSING TOKENS"
        EngineStatus.ERROR -> "STATUS ENGINE: GAGAL"
    }

    val bannerDescription = when (status) {
        EngineStatus.BELUM_DIPILIH -> "Pilih model dari dropdown di kanan"
        EngineStatus.LOADING -> "Sedang menginisialisasi LiteRT-LM di thread background..."
        EngineStatus.READY -> "Model offline aktif dan siap menerima obrolan aman Anda"
        EngineStatus.GENERATING -> "Sedang berpikir & stream token lokal secara real-time..."
        EngineStatus.ERROR -> "Kesalahan: ${errorText ?: "Gagal memuat model lokal"}"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SleekSurfaceVariant, shape = RoundedCornerShape(16.dp))
                .border(1.dp, SleekBorderLight, shape = RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Kiri: dot + status
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = bannerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = SleekPurple
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = bannerDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = SleekText,
                        maxLines = 2
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Kanan: dropdown pilih model
            Box {
                OutlinedButton(
                    onClick = { dropdownExpanded = true },
                    border = androidx.compose.foundation.BorderStroke(1.dp, SleekBorder),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = activeModel?.displayName?.take(14) ?: "Pilih Model",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = SleekPurple,
                            maxLines = 1
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = SleekPlaceholder,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${registeredModels.size} model",
                                style = MaterialTheme.typography.labelSmall,
                                color = SleekPlaceholder
                            )
                        }
                    }
                }

                DropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    // Header
                    Text(
                        text = "Model Lokal (/data/local/tmp/llm/)",
                        style = MaterialTheme.typography.labelSmall,
                        color = SleekPlaceholder,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    HorizontalDivider()

                    if (registeredModels.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("Belum ada model ditemukan", style = MaterialTheme.typography.bodySmall) },
                            onClick = {}
                        )
                    } else {
                        registeredModels.forEach { model ->
                            val isActive = model.id == activeModel?.id
                            val sizeMb = try {
                                Formatter.formatShortFileSize(context, model.sizeBytes)
                            } catch (_: Exception) {
                                "${model.sizeBytes / (1024 * 1024)} MB"
                            }

                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = model.displayName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isActive) SleekPurple else SleekText
                                            )
                                            Text(
                                                text = sizeMb,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SleekPlaceholder
                                            )
                                        }
                                        if (isActive) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = SleekPurple,
                                                modifier = Modifier
                                                    .padding(start = 8.dp)
                                                    .size(16.dp)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onSelectModel(model)
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }

                    HorizontalDivider()
                    // Refresh button
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = SleekPlaceholder
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Scan ulang model lokal",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SleekPlaceholder
                                )
                            }
                        },
                        onClick = {
                            onRefreshModels()
                            dropdownExpanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyHistoryPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Icon(
                Icons.Default.Face,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                modifier = Modifier.size(72.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Mulai Obrolan Offline Anda",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Pesan diproses lokal oleh Gemma 3 1B melalui LiteRT-LM. Ketik pesan saat status engine siap.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ChatBubble(message: ChatMessage) {
    val isUser = message.role == "user"
    val isSystemTool = message.isToolResponse

    val bubbleColor = when {
        isUser -> SleekUserBubble
        isSystemTool -> SleekSecondaryBg
        else -> Color.White
    }

    val contentColor = when {
        isUser -> SleekUserText
        isSystemTool -> SleekSecondaryText
        else -> SleekText
    }

    val bubbleShape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomStart = if (isUser) 16.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 16.dp
    )

    val arrangement = if (isUser) Arrangement.End else Arrangement.Start

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = arrangement
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .padding(vertical = 4.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            Text(
                text = if (isUser) "Anda" else if (isSystemTool) "Sistem Fungsi" else "Model Offline",
                style = MaterialTheme.typography.labelSmall,
                color = SleekPlaceholder,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )

            Box(
                modifier = Modifier
                    .clip(bubbleShape)
                    .then(
                        if (!isUser) {
                            Modifier.border(1.dp, SleekBorder.copy(alpha = 0.6f), bubbleShape)
                        } else Modifier
                    )
                    .background(bubbleColor)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = message.content,
                    style = if (isSystemTool || message.isToolCall) {
                        MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = contentColor
                )
            }
        }
    }
}
