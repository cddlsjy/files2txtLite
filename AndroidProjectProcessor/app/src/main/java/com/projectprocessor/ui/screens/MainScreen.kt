package com.projectprocessor.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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

    val context = LocalContext.current

    // File picker for input
    val inputPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            // 持久化权限
            context.contentResolver.takePersistableUriPermission(
                it,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            viewModel.updateInputUri(it)
        }
    }

    // Folder picker for output
    val outputPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            // 持久化权限
            context.contentResolver.takePersistableUriPermission(
                it,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            viewModel.updateOutputDirUri(it)
        }
    }

    val isProcessing = processState is ProcessState.Processing
    val isSuccess = processState is ProcessState.Success

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("项目代码处理器") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                actions = {
                    // Status indicator
                    when (processState) {
                        is ProcessState.Idle -> StatusChip(text = "就绪", color = InfoBlue)
                        is ProcessState.Processing -> StatusChip(text = "处理中", color = WarningOrange)
                        is ProcessState.Success -> StatusChip(text = "成功", color = SuccessGreen)
                        is ProcessState.Error -> StatusChip(text = "错误", color = ErrorRed)
                    }
                    IconButton(onClick = { viewModel.clearLogs() }) {
                        Icon(Icons.Default.Delete, contentDescription = "清空日志")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 输入源选择
            SectionCard(title = "输入源") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = config.inputType == InputType.ZIP,
                        onClick = { viewModel.updateInputType(InputType.ZIP) },
                        label = { Text("ZIP 文件") },
                        enabled = !isProcessing,
                        leadingIcon = if (config.inputType == InputType.ZIP) {
                            { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                        } else null
                    )
                    FilterChip(
                        selected = config.inputType == InputType.FOLDER,
                        onClick = { viewModel.updateInputType(InputType.FOLDER) },
                        label = { Text("文件夹") },
                        enabled = !isProcessing,
                        leadingIcon = if (config.inputType == InputType.FOLDER) {
                            { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                        } else null
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        if (config.inputType == InputType.ZIP) {
                            inputPickerLauncher.launch(arrayOf("application/zip", "*/*"))
                        } else {
                            outputPickerLauncher.launch(null)
                            // For folder mode, we use the same picker but store as input
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isProcessing
                ) {
                    Icon(
                        if (config.inputType == InputType.ZIP) Icons.Default.FolderOpen else Icons.Default.Folder,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (inputUri != null)
                            "已选择: ${inputUri?.lastPathSegment?.substringAfterLast("/")}"
                        else
                            if (config.inputType == InputType.ZIP) "选择 ZIP 文件" else "选择文件夹"
                    )
                }
            }

            // 输出目录选择
            SectionCard(title = "输出目录") {
                OutlinedButton(
                    onClick = { outputPickerLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isProcessing
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (outputDirUri != null) "已选择输出目录" else "选择输出目录")
                }

                // 打开文件夹按钮
                if (outputDirUri != null && isSuccess) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.openOutputFolder() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("打开输出文件夹")
                    }
                }
            }

            // 处理选项
            SectionCard(title = "处理选项") {
                // 文件类型选择
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CheckboxWithLabel(
                        label = "代码文件 (.java, .kt, .py, .js...)",
                        checked = config.processCode,
                        onCheckedChange = { viewModel.updateProcessCode(it) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = config.processXml,
                            onCheckedChange = { viewModel.updateProcessXml(it) }
                        )
                        Text("XML文件", style = MaterialTheme.typography.bodyMedium)
                        if (config.processXml) {
                            Spacer(modifier = Modifier.width(8.dp))
                            XmlModeSelector(
                                selectedMode = config.xmlMode,
                                onModeSelected = { viewModel.updateXmlMode(it) }
                            )
                        }
                    }

                    CheckboxWithLabel(
                        label = "PDF文件 (支持文本提取)",
                        checked = config.processPdf,
                        onCheckedChange = { viewModel.updateProcessPdf(it) }
                    )
                    CheckboxWithLabel(
                        label = "Word文件 (.docx 支持文本提取)",
                        checked = config.processWord,
                        onCheckedChange = { viewModel.updateProcessWord(it) }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 自定义扩展名
                OutlinedTextField(
                    value = config.customExts,
                    onValueChange = { viewModel.updateCustomExts(it) },
                    label = { Text("自定义扩展名 (逗号分隔)") },
                    placeholder = { Text("例如: .yml, .toml, .gradle") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isProcessing
                )

                Spacer(modifier = Modifier.height(8.dp))

                // OCR 选项
                CheckboxWithLabel(
                    label = "启用OCR (图片文字识别，需额外引擎)",
                    checked = config.useOcr,
                    onCheckedChange = { viewModel.updateUseOcr(it) }
                )
            }

            // 分卷设置
            SectionCard(title = "分卷设置") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("文件大小限制:", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = "${config.splitMb} MB",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = config.splitMb.toFloat(),
                    onValueChange = { viewModel.updateSplitMb(it.toInt()) },
                    valueRange = 0f..100f,
                    steps = 19,
                    enabled = !isProcessing
                )
                Text(
                    text = "0 = 不分割 | 输出文件自动防重名",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 自动处理选项
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = config.autoProcess,
                    onCheckedChange = { viewModel.updateAutoProcess(it) },
                    enabled = !isProcessing
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("选择输入后自动开始处理")
            }

            // 进度显示
            if (isProcessing) {
                SectionCard(title = "处理进度") {
                    ProgressSection(
                        current = progress.first,
                        total = progress.second
                    )
                }
            }

            // 操作按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { viewModel.startProcess() },
                    modifier = Modifier.weight(1f),
                    enabled = !isProcessing && inputUri != null && outputDirUri != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SuccessGreen
                    )
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("开始处理")
                }

                if (isProcessing) {
                    OutlinedButton(
                        onClick = { viewModel.stopProcess() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = ErrorRed
                        )
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("停止")
                    }
                } else {
                    OutlinedButton(
                        onClick = { viewModel.resetState() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("重置")
                    }
                }
            }

            // 日志区域
            SectionCard(title = "日志") {
                LogViewer(logs = logs)
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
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
            modifier = Modifier
                .menuAnchor()
                .width(180.dp),
            textStyle = MaterialTheme.typography.bodySmall
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            XmlMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(mode.displayName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = {
                        onModeSelected(mode)
                        expanded = false
                    }
                )
            }
        }
    }
}
