package com.projectprocessor.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.projectprocessor.data.model.*
import com.projectprocessor.data.repository.PreferencesRepository
import com.projectprocessor.util.FileProcessor
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val preferencesRepository = PreferencesRepository(application)
    private val fileProcessor = FileProcessor(application)

    // UI State
    private val _config = MutableStateFlow(ProcessConfig(autoProcess = false)) // 默认关闭
    val config: StateFlow<ProcessConfig> = _config.asStateFlow()

    private val _inputUri = MutableStateFlow<Uri?>(null)
    val inputUri: StateFlow<Uri?> = _inputUri.asStateFlow()

    private val _outputDirUri = MutableStateFlow<Uri?>(null)
    val outputDirUri: StateFlow<Uri?> = _outputDirUri.asStateFlow()

    private val _processState = MutableStateFlow<ProcessState>(ProcessState.Idle)
    val processState: StateFlow<ProcessState> = _processState.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _progress = MutableStateFlow(0 to 0) // current to total
    val progress: StateFlow<Pair<Int, Int>> = _progress.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    // 使用 AtomicBoolean 解决多线程可见性问题
    private val isCancelled = AtomicBoolean(false)

    init {
        viewModelScope.launch {
            preferencesRepository.configFlow.collect { savedConfig ->
                _config.value = savedConfig
            }
        }
    }

    fun showSettingsDialog() { _showSettings.value = true }
    fun dismissSettingsDialog() { _showSettings.value = false }

    // Update functions
    fun updateInputType(type: InputType) {
        _config.update { it.copy(inputType = type) }
        saveConfig()
    }

    fun updateInputUri(uri: Uri?, isDirectory: Boolean) {
        _inputUri.value = uri
        if (uri != null) {
            _config.update { it.copy(inputPath = uri.toString()) }
            // 同步更新输出目录为输入目录
            val parentUri = if (isDirectory) uri else DocumentFile.fromSingleUri(getApplication(), uri)?.parentFile?.uri
            if (parentUri != null) {
                _outputDirUri.value = parentUri
                _config.update { it.copy(outputDir = parentUri.toString()) }
            }
            if (_config.value.autoProcess && _outputDirUri.value != null) {
                startProcess()
            }
        }
        saveConfig()
    }

    fun updateOutputDirUri(uri: Uri?) {
        _outputDirUri.value = uri
        if (uri != null) {
            _config.update { it.copy(outputDir = uri.toString()) }
        }
        saveConfig()
    }

    fun updateSplitMb(mb: Int) {
        _config.update { it.copy(splitMb = mb) }
        saveConfig()
    }

    fun updateProcessCode(enabled: Boolean) {
        _config.update { it.copy(processCode = enabled) }
        saveConfig()
    }

    fun updateProcessXml(enabled: Boolean) {
        _config.update { it.copy(processXml = enabled) }
        saveConfig()
    }

    fun updateXmlMode(mode: XmlMode) {
        _config.update { it.copy(xmlMode = mode) }
        saveConfig()
    }

    fun updateProcessPdf(enabled: Boolean) {
        _config.update { it.copy(processPdf = enabled) }
        saveConfig()
    }

    fun updateProcessWord(enabled: Boolean) {
        _config.update { it.copy(processWord = enabled) }
        saveConfig()
    }

    fun updateUseOcr(enabled: Boolean) {
        _config.update { it.copy(useOcr = enabled) }
        saveConfig()
    }

    fun updateCustomExts(exts: String) {
        _config.update { it.copy(customExts = exts) }
        saveConfig()
    }

    fun updateAutoProcess(enabled: Boolean) {
        _config.update { it.copy(autoProcess = enabled) }
        saveConfig()
    }

    fun updateAutoOpenOutputDir(enabled: Boolean) {
        _config.update { it.copy(autoOpenOutputDir = enabled) }
        saveConfig()
    }

    fun updateAutoOpenTextFile(enabled: Boolean) {
        _config.update { it.copy(autoOpenTextFile = enabled) }
        saveConfig()
    }

    // Processing
    fun startProcess() {
        if (_processState.value == ProcessState.Processing) return

        val input = _inputUri.value
        val output = _outputDirUri.value

        if (input == null) {
            addLog("请先选择输入源", LogType.WARNING)
            _processState.value = ProcessState.Error("请先选择输入源")
            return
        }

        if (output == null) {
            addLog("请先选择输出目录", LogType.WARNING)
            _processState.value = ProcessState.Error("请先选择输出目录")
            return
        }

        // 重置取消标志
        isCancelled.set(false)
        _processState.value = ProcessState.Processing
        _progress.value = 0 to 0
        addLog("开始处理...", LogType.INFO)

        viewModelScope.launch {
            try {
                val result = fileProcessor.process(
                    config = _config.value,
                    inputUri = input,
                    outputDirUri = output,
                    callback = object : FileProcessor.ProgressCallback {
                        override fun onLog(message: String, type: LogType) {
                            addLog(message, type)
                        }

                        override fun onProgress(current: Int, total: Int) {
                            _progress.value = current to total
                        }

                        override fun isCancelled(): Boolean = isCancelled.get()
                    }
                )

                if (isCancelled.get()) {
                    addLog("处理已取消", LogType.WARNING)
                    _processState.value = ProcessState.Idle
                } else {
                    result.fold(
                        onSuccess = { outputPath ->
                            _processState.value = ProcessState.Success(
                                outputPath = outputPath,
                                stats = ProcessStats()
                            )
                            addLog("处理成功完成！", LogType.SUCCESS)
                            
                            // 自动打开输出目录
                            if (_config.value.autoOpenOutputDir && output != null) {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW)
                                    intent.setDataAndType(output, "resource/folder")
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    getApplication<Application>().startActivity(intent)
                                    addLog("已打开输出目录", LogType.INFO)
                                } catch (e: Exception) {
                                    addLog("无法打开输出目录: ${e.message}", LogType.WARNING)
                                }
                            }
                            
                            // 自动打开文本文件
                            if (_config.value.autoOpenTextFile) {
                                try {
                                    val outputFile = DocumentFile.fromTreeUri(getApplication(), output)?.findFile(outputPath.substringAfterLast('/'))
                                    if (outputFile != null) {
                                        val intent = Intent(Intent.ACTION_VIEW)
                                        intent.setDataAndType(outputFile.uri, "text/plain")
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        getApplication<Application>().startActivity(intent)
                                        addLog("已打开文本文件", LogType.INFO)
                                    }
                                } catch (e: Exception) {
                                    addLog("无法打开文本文件: ${e.message}", LogType.WARNING)
                                }
                            }
                        },
                        onFailure = { error ->
                            _processState.value = ProcessState.Error(error.message ?: "未知错误")
                            addLog("处理失败: ${error.message}", LogType.ERROR)
                        }
                    )
                }
            } catch (e: Exception) {
                _processState.value = ProcessState.Error(e.message ?: "未知错误")
                addLog("处理异常: ${e.message}", LogType.ERROR)
            }
        }
    }

    fun stopProcess() {
        isCancelled.set(true)
        addLog("正在停止...", LogType.WARNING)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun resetState() {
        _processState.value = ProcessState.Idle
        _progress.value = 0 to 0
    }

    /**
     * 打开输出文件夹
     */
    fun openOutputFolder() {
        val outputUri = _outputDirUri.value ?: return
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(outputUri, "resource/folder")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        } catch (e: Exception) {
            addLog("无法打开文件夹: ${e.message}", LogType.WARNING)
        }
    }

    private fun addLog(message: String, type: LogType) {
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val entry = LogEntry(
            timestamp = System.currentTimeMillis(),
            message = "[$timestamp] $message",
            type = type
        )
        _logs.update { it + entry }
    }

    private fun saveConfig() {
        viewModelScope.launch {
            try {
                preferencesRepository.saveConfig(_config.value)
            } catch (e: Exception) {
                // 配置保存失败不影响主流程
            }
        }
    }
}
