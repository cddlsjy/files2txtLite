package com.projectprocessor.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.projectprocessor.data.model.*
import com.projectprocessor.ui.components.*
import com.projectprocessor.ui.theme.*
import com.projectprocessor.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel = viewModel()
) {
    val config by viewModel.config.collectAsState()
    val inputUri by viewModel.inputUri.collectAsState()
    val outputDirUri by viewModel.outputDirUri.collectAsState()
    val processState by viewModel.processState.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val showSettings by viewModel.showSettings.collectAsState()

    val context = LocalContext.current
    var logExpanded by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

    val isProcessing = processState is ProcessState.Processing

    // 自动展开日志当处理开始
    LaunchedEffect(processState) {
        if (processState is ProcessState.Processing) {
            logExpanded = true
        }
    }

    // 文件选择器
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.updateInputUri(it, false) }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.updateInputUri(uri, true) }
    }
    val outputPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.updateOutputDirUri(uri) }
    }

    var showInputDialog by remember { mutableStateOf(false) }

    @Composable
    fun InputSourceDialog(
        onDismiss: () -> Unit,
        onZipSelected: () -> Unit,
        onFolderSelected: () -> Unit
    ) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("选择输入源") },
            text = {
                Column {
                    Button(
                        onClick = {
                            onZipSelected()
                            onDismiss()
                        }
                    ) {
                        Text("ZIP 文件")
                    }
                    Button(
                        onClick = {
                            onFolderSelected()
                            onDismiss()
                        }
                    ) {
                        Text("文件夹")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "文件处理器",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                actions = {
                    IconButton(onClick = { viewModel.showSettingsDialog() }) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                }
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(it)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 80.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // ========== 输入源 ==========
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OutlinedButton(
                            onClick = {
                                showInputDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FolderOpen, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (inputUri != null) "已选: ${inputUri?.lastPathSegment}" else "选择 ZIP 或文件夹")
                        }
                    }
                }

                // ========== 输出目录 ==========
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OutlinedButton(
                            onClick = { outputPicker.launch(null) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.SaveAlt, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (outputDirUri != null) "输出: ${outputDirUri?.lastPathSegment}" else "选择输出目录")
                        }
                    }
                }

                // ========== 处理选项 ==========
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // 代码文件（始终显示）
                        CheckboxWithLabel(
                            label = "代码文件 (.java, .kt, .py, .js...)",
                            checked = config.processCode,
                            onCheckedChange = { viewModel.updateProcessCode(it) }
                        )


                        // XML 文件 + 模式选择
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = config.processXml,
                                onCheckedChange = { viewModel.updateProcessXml(it) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("XML")
                            if (config.processXml) {
                                Spacer(Modifier.width(8.dp))
                                XmlModeSelector(
                                    selectedMode = config.xmlMode,
                                    onModeSelected = { viewModel.updateXmlMode(it) }
                                )
                            }
                        }

                        // PDF / Word / OCR 已移除，此处省略
                        // 如需保留可取消注释，但体积会增大

                        Spacer(Modifier.height(12.dp))

                        // 自定义扩展名（简单输入框，非 Chip）
                        OutlinedTextField(
                            value = config.customExts,
                            onValueChange = { viewModel.updateCustomExts(it) },
                            label = { Text("自定义") },
                            placeholder = { Text("例如: .yml, .toml") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                }

                // ========== 分卷设置 ==========
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("文件大小")
                            OutlinedTextField(
                                value = config.splitMb.toString(),
                                onValueChange = { newValue ->
                                    newValue.toIntOrNull()?.let { viewModel.updateSplitMb(it.coerceIn(0, 100)) }
                                },
                                modifier = Modifier.width(80.dp),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium
                            )
                            Text("MB")
                        }
                        Slider(
                            value = config.splitMb.toFloat(),
                            onValueChange = { viewModel.updateSplitMb(it.toInt()) },
                            valueRange = 0f..100f,
                            steps = 0
                        )
                        Text("0 = 不分割", style = MaterialTheme.typography.bodySmall)
                    }
                }

                // ========== 日志区域（可折叠） ==========
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { logExpanded = !logExpanded }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("日志", style = MaterialTheme.typography.titleSmall)
                            Icon(
                                if (logExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = null
                            )
                        }
                        AnimatedVisibility(visible = logExpanded || logs.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF1E1E1E))
                                    .padding(12.dp)
                                    .heightIn(min = 120.dp, max = 250.dp)
                            ) {
                                logs.takeLast(50).forEach { entry ->
                                    val color = when (entry.type) {
                                        LogType.INFO -> Color.White
                                        LogType.WARNING -> WarningOrange
                                        LogType.ERROR -> ErrorRed
                                        LogType.SUCCESS -> SuccessGreen
                                    }
                                    Text(
                                        text = entry.message,
                                        color = color,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp
                                    )
                                }
                                if (logs.isEmpty()) {
                                    Text("暂无日志", color = Color.Gray)
                                }
                            }
                        }
                    }
                }
            }

            // ========== 底部悬浮按钮 ==========
            Button(
                onClick = { viewModel.startProcess() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .height(56.dp),
                enabled = inputUri != null && outputDirUri != null && !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = Purple40)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("处理中...")
                } else {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("开始处理")
                }
            }
        }
    }

    // 输入源选择对话框
    if (showInputDialog) {
        InputSourceDialog(
            onDismiss = { showInputDialog = false },
            onZipSelected = { zipPicker.launch(arrayOf("application/zip")) },
            onFolderSelected = { folderPicker.launch(null) }
        )
    }

    // 设置弹窗
    if (showSettings) {
        SettingsDialog(
            autoProcess = config.autoProcess,
            onAutoProcessChange = { viewModel.updateAutoProcess(it) },
            autoOpenOutputDir = config.autoOpenOutputDir,
            onAutoOpenOutputDirChange = { viewModel.updateAutoOpenOutputDir(it) },
            autoOpenTextFile = config.autoOpenTextFile,
            onAutoOpenTextFileChange = { viewModel.updateAutoOpenTextFile(it) },
            onReset = { viewModel.resetState() },
            onDismiss = { viewModel.dismissSettingsDialog() }
        )
    }
}

@Composable
private fun SettingsDialog(
    autoProcess: Boolean,
    onAutoProcessChange: (Boolean) -> Unit,
    autoOpenOutputDir: Boolean,
    onAutoOpenOutputDirChange: (Boolean) -> Unit,
    autoOpenTextFile: Boolean,
    onAutoOpenTextFileChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = autoProcess,
                        onCheckedChange = onAutoProcessChange
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("自动")
                }
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = autoOpenOutputDir,
                        onCheckedChange = onAutoOpenOutputDirChange
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("自动打开输出目录")
                }
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = autoOpenTextFile,
                        onCheckedChange = onAutoOpenTextFileChange
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("自动打开文本文件")
                }
                
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = { onReset(); onDismiss() }) {
                    Text("重置所有配置")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun XmlModeSelector(
    selectedMode: XmlMode,
    onModeSelected: (XmlMode) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selectedMode.displayName,
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().width(160.dp),
            textStyle = MaterialTheme.typography.bodySmall
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            XmlMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode.displayName) },
                    onClick = {
                        onModeSelected(mode)
                        expanded = false
                    }
                )
            }
        }
    }
}
