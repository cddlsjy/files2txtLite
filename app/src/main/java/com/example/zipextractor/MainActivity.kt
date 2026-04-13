package com.example.zipextractor

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.nameWithoutExtension

class MainActivity : AppCompatActivity() {

    private lateinit var btnSelectInput: Button
    private lateinit var tvInputPath: TextView
    private lateinit var btnSelectOutput: Button
    private lateinit var tvOutputPath: TextView
    private lateinit var etSplitSize: EditText
    private lateinit var cbCode: Switch
    private lateinit var cbXml: Switch
    private lateinit var spXmlMode: Spinner
    private lateinit var tvXmlModeHint: TextView
    private lateinit var llXmlMode: LinearLayout
    private lateinit var cbOther: Switch
    private lateinit var etCustomExtensions: EditText
    private lateinit var llAdvancedHeader: LinearLayout
    private lateinit var llAdvancedContent: LinearLayout
    private lateinit var ivArrow: ImageView
    private lateinit var swLimitSize: Switch
    private lateinit var llSizeControl: LinearLayout

    private val xmlModes = arrayOf("默认模式 (仅核心文件)", "Layout模式 (res/layout下所有)", "全部模式 (所有XML)")
    private var currentXmlMode = 0  // 0=default, 1=layout, 2=all

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView
    private lateinit var tvProgressDetail: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnStart: Button
    private lateinit var btnClearLog: Button

    private var inputUri: Uri? = null      // 输入的 ZIP 或 目录 URI
    private var outputDirUri: Uri? = null   // 输出目录 URI
    private var isDirectoryInput = false    // true=目录，false=ZIP文件

    private var processingJob: Job? = null
    private var stopRequested = false

    private val logBuffer = StringBuilder()

    // 选择输入源的启动器（支持文件和目录）
    private val selectInputLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            inputUri = uri
            isDirectoryInput = false
            tvInputPath.text = uri.toString()
            checkStartEnabled()
        }
    }
    private val selectDirectoryLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            inputUri = uri
            isDirectoryInput = true
            tvInputPath.text = uri.toString()
            checkStartEnabled()
        }
    }

    // 选择输出目录的启动器
    private val selectOutputLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            outputDirUri = uri
            tvOutputPath.text = uri.toString()
            checkStartEnabled()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnSelectInput = findViewById(R.id.btnSelectInput)
        tvInputPath = findViewById(R.id.tvInputPath)
        btnSelectOutput = findViewById(R.id.btnSelectOutput)
        tvOutputPath = findViewById(R.id.tvOutputPath)
        etSplitSize = findViewById(R.id.etSplitSize)
        cbCode = findViewById(R.id.cbCode)
        cbXml = findViewById(R.id.cbXml)
        spXmlMode = findViewById(R.id.spXmlMode)
        tvXmlModeHint = findViewById(R.id.tvXmlModeHint)
        llXmlMode = findViewById(R.id.llXmlMode)
        cbOther = findViewById(R.id.cbOther)
        etCustomExtensions = findViewById(R.id.etCustomExtensions)
        llAdvancedHeader = findViewById(R.id.llAdvancedHeader)
        llAdvancedContent = findViewById(R.id.llAdvancedContent)
        ivArrow = findViewById(R.id.ivArrow)
        swLimitSize = findViewById(R.id.swLimitSize)
        llSizeControl = findViewById(R.id.llSizeControl)

        // 设置窗口标题
        supportActionBar?.title = "安卓处理器精简版"

        // 设置 Spinner 适配器
        spXmlMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, xmlModes).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spXmlMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                currentXmlMode = position
                updateXmlModeHint()
                prefs.edit().putInt("xml_mode", currentXmlMode).apply()
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        }

        cbXml.setOnCheckedChangeListener { _, isChecked ->
            llXmlMode.visibility = if (isChecked) android.view.View.VISIBLE else android.view.View.GONE
            tvXmlModeHint.visibility = if (isChecked) android.view.View.VISIBLE else android.view.View.GONE
            prefs.edit().putBoolean("cbXml", isChecked).apply()
        }

        cbOther.setOnCheckedChangeListener { _, isChecked ->
            etCustomExtensions.visibility = if (isChecked) android.view.View.VISIBLE else android.view.View.GONE
            prefs.edit().putBoolean("cbOther", isChecked).apply()
        }

        // 高级设置折叠功能
        var isAdvancedExpanded = false
        llAdvancedHeader.setOnClickListener {
            isAdvancedExpanded = !isAdvancedExpanded
            llAdvancedContent.visibility = if (isAdvancedExpanded) android.view.View.VISIBLE else android.view.View.GONE
            ivArrow.rotation = if (isAdvancedExpanded) 180f else 0f
        }

        // 大小限制开关
        swLimitSize.setOnCheckedChangeListener { _, isChecked ->
            llSizeControl.visibility = if (isChecked) android.view.View.VISIBLE else android.view.View.GONE
        }

        progressBar = findViewById(R.id.progressBar)
        tvStatus = findViewById(R.id.tvStatus)
        tvProgressDetail = findViewById(R.id.tvProgressDetail)
        tvLog = findViewById(R.id.tvLog)
        btnStart = findViewById(R.id.btnStart)
        btnClearLog = findViewById(R.id.btnClearLog)

        // 恢复保存的状态
        cbXml.isChecked = prefs.getBoolean("cbXml", false)
        currentXmlMode = prefs.getInt("xml_mode", 0)
        spXmlMode.setSelection(currentXmlMode)
        val isOtherChecked = prefs.getBoolean("cbOther", false)
        cbOther.isChecked = isOtherChecked
        etCustomExtensions.visibility = if (isOtherChecked) android.view.View.VISIBLE else android.view.View.GONE

        btnSelectInput.setOnClickListener {
            showInputSelectionDialog()
        }

        btnSelectOutput.setOnClickListener {
            selectOutputLauncher.launch(null)
        }

        btnStart.setOnClickListener {
            startProcessing()
        }



        btnClearLog.setOnClickListener {
            clearLog()
        }

        checkStartEnabled()
    }

    private fun showInputSelectionDialog() {
        val options = arrayOf("选择 ZIP 文件", "选择文件夹目录")
        AlertDialog.Builder(this)
            .setTitle("选择输入源")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> selectInputLauncher.launch(arrayOf("application/zip"))
                    1 -> selectDirectoryLauncher.launch(null)
                }
            }
            .show()
    }

    private fun checkStartEnabled() {
        val hasInput = inputUri != null
        val hasOutput = outputDirUri != null
        btnStart.isEnabled = hasInput && hasOutput
    }

    private fun updateXmlModeHint() {
        val hint = when (currentXmlMode) {
            0 -> "仅提取 activity_main.xml 和 AndroidManifest.xml"
            1 -> "提取 res/layout/ 目录下所有 XML 文件及核心文件"
            else -> "提取项目中所有 .xml 文件"
        }
        tvXmlModeHint.text = hint
    }

    private fun isDefaultXml(path: String): Boolean {
        val name = path.substringAfterLast('/')
        return name.equals("activity_main.xml", ignoreCase = true) ||
                name.equals("androidmanifest.xml", ignoreCase = true)
    }

    private fun isLayoutXml(path: String): Boolean {
        return path.contains("/res/layout/", ignoreCase = true)
    }

    private fun startProcessing() {
        if (processingJob != null && processingJob!!.isActive) {
            addLog("已有任务正在运行，请先停止")
            return
        }

        val splitSizeStr = etSplitSize.text.toString()
        val splitSizeMB = splitSizeStr.toDoubleOrNull()
        if (splitSizeMB == null || splitSizeMB < 0) {
            Toast.makeText(this, "分割大小必须是非负数", Toast.LENGTH_SHORT).show()
            return
        }
        val maxBytes = if (splitSizeMB == 0.0) Long.MAX_VALUE else (splitSizeMB * 1024 * 1024).toLong()

        val processCode = cbCode.isChecked
        val processXml = cbXml.isChecked
        val processOther = cbOther.isChecked

        // 自定义扩展名处理
        val customExtensions = if (processOther) {
            val input = etCustomExtensions.text.toString()
            if (input.isNotBlank()) {
                input.split(",")
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .map { ext ->
                        // 自动补全点号
                        if (ext.startsWith(".")) ext else ".$ext"
                    }
                    .filter { it != ".xml" } // 排除 XML
                    .toSet() // 去重
            } else emptySet()
        } else emptySet()

        stopRequested = false
        btnStart.isEnabled = false
        progressBar.visibility = android.view.View.VISIBLE
        progressBar.progress = 0
        tvStatus.text = "状态: 处理中..."
        tvProgressDetail.text = ""
        clearLog()  // 可选清空旧日志

        processingJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (isDirectoryInput) {
                    processDirectory(inputUri!!, outputDirUri!!, maxBytes, processCode, processXml, customExtensions)
                } else {
                    processZip(inputUri!!, outputDirUri!!, maxBytes, processCode, processXml, customExtensions)
                }
                withContext(Dispatchers.Main) {
                    if (!stopRequested) {
                        tvStatus.text = "状态: 完成"
                        addLog("处理完成")
                    } else {
                        tvStatus.text = "状态: 已停止"
                        addLog("处理已被用户停止")
                    }
                }
            } catch (e: CancellationException) {
                withContext(Dispatchers.Main) {
                    tvStatus.text = "状态: 已取消"
                    addLog("处理已取消")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tvStatus.text = "状态: 错误"
                    addLog("错误: ${e.message}")
                    e.printStackTrace()
                }
            } finally {
                withContext(Dispatchers.Main) {
                    btnStart.isEnabled = true
                    progressBar.visibility = android.view.View.GONE
                }
            }
        }
    }

    private suspend fun processZip(
        zipUri: Uri,
        outputDirUri: Uri,
        maxBytes: Long,
        processCode: Boolean,
        processXml: Boolean,
        customExtensions: Set<String>
    ) {
        // 将 ZIP 复制到临时文件
        val tempFile = copyUriToTempFile(zipUri) ?: throw Exception("无法复制 ZIP 文件")
        try {
            ZipFile(tempFile).use { zip ->
                val entries = zip.entries().toList().filter { !it.isDirectory }
                if (entries.isEmpty()) {
                    addLog("ZIP 为空")
                    return
                }

                // 分类
                val codeFiles = mutableListOf<ZipEntry>()
                val xmlFiles = mutableListOf<ZipEntry>()
                val customFiles = mutableListOf<ZipEntry>()
                for (entry in entries) {
                    val ext = getExtension(entry.name)
                    when {
                        processCode && CODE_EXTENSIONS.contains(ext) -> codeFiles.add(entry)
                        processXml && ext == ".xml" -> {
                            when (currentXmlMode) {
                                0 -> if (isDefaultXml(entry.name)) xmlFiles.add(entry)
                                1 -> if (isLayoutXml(entry.name) || isDefaultXml(entry.name)) xmlFiles.add(entry)
                                else -> xmlFiles.add(entry)  // 全部模式
                            }
                        }
                        customExtensions.contains(ext) -> customFiles.add(entry)
                        else -> {}
                    }
                }

                val allFiles = codeFiles + xmlFiles + customFiles
                if (allFiles.isEmpty()) {
                    addLog("未找到符合条件的文件")
                    return
                }

                val tree = buildTree(entries.map { it.name })
                // 获取原始文件名（不含扩展名）作为输出基名
                val inputDoc = DocumentFile.fromSingleUri(this, zipUri)
                val baseName = inputDoc?.name?.let { name ->
                    val lastDot = name.lastIndexOf('.')
                    if (lastDot > 0) name.substring(0, lastDot) else name
                } ?: File(tempFile).nameWithoutExtension
                val outputDir = DocumentFile.fromTreeUri(this, outputDirUri) ?: throw Exception("输出目录无效")

                // 创建输出文件
                if (processCode || processXml || customExtensions.isNotEmpty()) {
                    val outputFile = outputDir.createFile("text/plain", "${baseName}-AI.txt")
                        ?: throw Exception("无法创建输出文件")
                    val writer = SplitFileWriter(contentResolver, outputFile.uri, maxBytes)

                    // 写入目录树
                    writer.write("=".repeat(80) + "\n")
                    writer.write("项目目录树\n")
                    writer.write("=".repeat(80) + "\n\n")
                    writer.write(tree)
                    writer.write("\n\n")

                    // 写入各类型文件
                    if (processCode && codeFiles.isNotEmpty()) {
                        writer.write("=".repeat(80) + "\n")
                        writer.write("代码文件内容\n")
                        writer.write("=".repeat(80) + "\n\n")
                        writeFiles(writer, codeFiles, zip)
                    }
                    if (processXml && xmlFiles.isNotEmpty()) {
                        writer.write("=".repeat(80) + "\n")
                        writer.write("XML 文件内容\n")
                        writer.write("=".repeat(80) + "\n\n")
                        writeFiles(writer, xmlFiles, zip)
                    }
                    if (customFiles.isNotEmpty()) {
                        writer.write("=".repeat(80) + "\n")
                        writer.write("自定义文件内容\n")
                        writer.write("=".repeat(80) + "\n\n")
                        writeFiles(writer, customFiles, zip)
                    }

                    writer.close()
                    addLog("输出文件: ${outputFile.uri}")
                }
            }
        } finally {
            File(tempFile).delete()
        }
    }

    private suspend fun processDirectory(
        dirUri: Uri,
        outputDirUri: Uri,
        maxBytes: Long,
        processCode: Boolean,
        processXml: Boolean,
        customExtensions: Set<String>
    ) {
        val root = DocumentFile.fromTreeUri(this, dirUri) ?: throw Exception("无效的目录")
        val allFiles = mutableListOf<Pair<DocumentFile, String>>()
        collectFiles(root, allFiles)

        if (allFiles.isEmpty()) {
            addLog("目录为空")
            return
        }

        val codeFiles = mutableListOf<DocumentFile>()
        val xmlFiles = mutableListOf<DocumentFile>()
        val customFiles = mutableListOf<DocumentFile>()

        for ((file, relPath) in allFiles) {
            val ext = getExtension(file.name)
            when {
                processCode && CODE_EXTENSIONS.contains(ext) -> codeFiles.add(file)
                processXml && ext == ".xml" -> {
                    when (currentXmlMode) {
                        0 -> if (isDefaultXml(relPath)) xmlFiles.add(file)
                        1 -> if (isLayoutXml(relPath) || isDefaultXml(relPath)) xmlFiles.add(file)
                        else -> xmlFiles.add(file)  // 全部模式
                    }
                }
                customExtensions.contains(ext) -> customFiles.add(file)
                else -> {}
            }
        }

        val selectedFiles = codeFiles + xmlFiles + customFiles

        if (selectedFiles.isEmpty()) {
            addLog("未找到符合条件的文件")
            return
        }

        val tree = buildTree(allFiles.map { it.second }) // 使用相对路径构建树
        // 使用文件夹名作为输出基名
        val baseName = root.name ?: "project"
        val outputDir = DocumentFile.fromTreeUri(this, outputDirUri) ?: throw Exception("输出目录无效")
        val outputFile = outputDir.createFile("text/plain", "${baseName}-AI.txt") ?: throw Exception("无法创建输出文件")
        val writer = SplitFileWriter(contentResolver, outputFile.uri, maxBytes)

        writer.write("=".repeat(80) + "\n")
        writer.write("项目目录树\n")
        writer.write("=".repeat(80) + "\n\n")
        writer.write(tree)
        writer.write("\n\n")

        if (codeFiles.isNotEmpty()) {
            writer.write("=".repeat(80) + "\n")
            writer.write("代码文件内容\n")
            writer.write("=".repeat(80) + "\n\n")
            for (file in codeFiles) {
                writeDocumentFile(writer, file)
                if (stopRequested) throw CancellationException()
            }
        }

        if (processXml && xmlFiles.isNotEmpty()) {
            writer.write("=".repeat(80) + "\n")
            writer.write("XML 文件内容\n")
            writer.write("=".repeat(80) + "\n\n")
            for (file in xmlFiles) {
                writeDocumentFile(writer, file)
                if (stopRequested) throw CancellationException()
            }
        }

        if (customFiles.isNotEmpty()) {
            writer.write("=".repeat(80) + "\n")
            writer.write("自定义文件内容\n")
            writer.write("=".repeat(80) + "\n\n")
            for (file in customFiles) {
                writeDocumentFile(writer, file)
                if (stopRequested) throw CancellationException()
            }
        }

        writer.close()
        addLog("输出文件: ${outputFile.uri}")
    }

    private suspend fun writeFiles(writer: SplitFileWriter, files: List<ZipEntry>, zip: ZipFile) {
        for ((index, entry) in files.withIndex()) {
            if (stopRequested) throw CancellationException()
            writer.write("## 文件: ${entry.name}\n")
            val ext = getExtension(entry.name)
            val lang = ext.removePrefix(".").takeIf { it.isNotEmpty() } ?: "text"
            writer.write("```$lang\n")
            val content = readTextSafe(zip, entry)
            writer.write(content)
            if (!content.endsWith("\n")) writer.write("\n")
            writer.write("```\n\n")

            // 更新进度
            withContext(Dispatchers.Main) {
                val percent = ((index + 1) * 100 / files.size)
                progressBar.progress = percent
                tvProgressDetail.text = "文件: ${index+1}/${files.size}"
            }
        }
    }

    private fun writeDocumentFile(writer: SplitFileWriter, file: DocumentFile) {
        writer.write("## 文件: ${file.name ?: "unknown"}\n")
        val ext = getExtension(file.name)
        val lang = ext.removePrefix(".").takeIf { it.isNotEmpty() } ?: "text"
        writer.write("```$lang\n")
        val content = readTextSafe(file)
        writer.write(content)
        if (!content.endsWith("\n")) writer.write("\n")
        writer.write("```\n\n")
    }

    private fun readTextSafe(zip: ZipFile, entry: ZipEntry): String {
        return try {
            zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            zip.getInputStream(entry).bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
        }
    }

    private fun readTextSafe(file: DocumentFile): String {
        return try {
            contentResolver.openInputStream(file.uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            contentResolver.openInputStream(file.uri)!!.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
        }
    }

    private fun collectFiles(dir: DocumentFile, out: MutableList<Pair<DocumentFile, String>>, currentPath: String = "") {
        dir.listFiles().forEach { child ->
            if (child.isDirectory) {
                collectFiles(child, out, "$currentPath/${child.name}")
            } else {
                out.add(child to "$currentPath/${child.name}")
            }
        }
    }

    private fun buildTree(paths: List<String>): String {
        // 简化树构建
        if (paths.isEmpty()) return "(empty)"
        val root = mutableMapOf<String, Any>()
        for (path in paths) {
            val parts = path.split("/")
            var current = root
            for (part in parts) {
                current = current.getOrPut(part) { mutableMapOf<String, Any>() } as MutableMap<String, Any>
            }
        }
        val lines = mutableListOf<String>()
        fun walk(node: Map<String, Any>, indent: String = "") {
            val items = node.keys.sorted()
            for ((i, name) in items.withIndex()) {
                val isLast = i == items.size - 1
                val prefix = if (isLast) "└── " else "├── "
                lines.add("$indent$prefix$name")
                val child = node[name] as? Map<String, Any>
                if (child != null && child.isNotEmpty()) {
                    walk(child, indent + if (isLast) "    " else "│   ")
                }
            }
        }
        walk(root)
        return lines.joinToString("\n")
    }

    private fun getExtension(filename: String?): String {
        if (filename == null) return ""
        val dot = filename.lastIndexOf('.')
        return if (dot > 0) filename.substring(dot).lowercase() else ""
    }

    private fun copyUriToTempFile(uri: Uri): String? {
        return try {
            contentResolver.openInputStream(uri)?.use { input ->
                val tempFile = File(cacheDir, "temp_${System.currentTimeMillis()}.zip")
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
                tempFile.absolutePath
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun addLog(msg: String) {
        runOnUiThread {
            logBuffer.append(msg).append("\n")
            tvLog.text = logBuffer.toString()
            // 自动滚动到底部
            val scrollView = tvLog.parent as? ScrollView
            scrollView?.post { scrollView.fullScroll(android.view.View.FOCUS_DOWN) }
        }
    }

    private fun clearLog() {
        logBuffer.clear()
        tvLog.text = "[日志区域]"
    }



    companion object {
        val CODE_EXTENSIONS = setOf(
            ".java", ".kt", ".kts", ".ets", ".c", ".h", ".cpp", ".cc", ".cxx", ".hpp", ".hxx",
            ".py", ".js", ".ts", ".go", ".rs", ".swift", ".rb", ".php", ".sql"
        )
    }
}