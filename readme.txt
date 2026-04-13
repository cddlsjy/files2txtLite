
我们收到了用户提供的一个图片描述（虽然实际是文本描述），描述了一个“项目代码处理器”的界面，包含多个控件和状态显示。用户指出：他们需要实现类似图像中的功能，即一个更复杂的工具，可以处理压缩包或目录，并控制各种选项，最终让AI能够基于提取的代码文件进行竞争性分析。

回顾之前的对话：我们给出了一个Android Kotlin应用的基本实现，包括选择ZIP、选择模式、分割大小、处理进度等。但用户现在提供了一个更复杂的界面需求，显然希望工具功能更强大，例如：

可以选择压缩包或“日代问查”（可能是“目录”或“文件”的误写？）

有“浏览”按钮选择输入和输出路径

单个文件限制（可设置）

处理代码文件、处理XML文件、处理设置条件（可能指其他类型的文件）

进度显示：百分比、当前文件序号

还有很多细节：处理时间、文件大小、状态等

包含开始处理、停止、清句日志等按钮

用户说：“用了这个工具，各个AI又和minmax站在同一个起跑线了，就比赛自己的能力了。” 意思是，这个工具可以把项目代码提取成文本，供AI分析，这样不同AI的能力就只取决于它们自己的理解能力。

所以我们需要对之前的Android应用进行扩展，实现更多功能，满足用户界面描述中的需求。

我们需要设计一个更完善的Android应用，功能包括：

选择输入源：可以是ZIP压缩包或一个目录（文件夹）。用户需要浏览选择。

选择输出目录：输出生成文件的目录。

单个文件限制：即分割大小（以MB为单位），用户可设置。

处理类型选项：至少包括“处理代码文件”、“处理XML文件”、“处理设置条件”（这个可能是指其他类型文件，或者是一个开关？用户描述中还有“处理条件”等选项）。可能需要多个复选框，让用户选择提取哪些类型的文件。

进度显示：进度条百分比、当前处理的文件序号/总数。

状态显示：当前处理状态（如“处理代码文件”、“处理XML文件”等）。

控制按钮：开始处理、停止（中断）、清空日志（清除显示）。

日志显示区域：显示处理过程中的详细信息（如文件名、大小、时间等）。用户描述中有一系列类似“295B:000”、“2603:000”等，可能是文件大小和某种序号？不太清楚，但可能有日志显示。

我们需要设计界面布局，并提供Kotlin实现。

此外，用户可能希望支持处理普通目录（文件夹）而不是仅仅ZIP。所以我们需要添加对目录的支持，递归遍历目录，收集所有文件。

另外，“处理设置条件”可能是指处理某些特定条件（如只处理特定扩展名、排除某些文件等），但我们可以先实现基本的文件类型过滤。

我们需要在原有代码基础上添加这些功能。由于对话上下文，之前已经提供了完整的Kotlin代码，现在需要扩展。

我们将提供一个更新版本的MainActivity.kt，以及对应的布局XML，并添加必要的组件。

需要注意的是，处理目录时，我们需要使用File遍历，这可能比ZIP更简单。

我们将保留对ZIP的支持，同时增加对目录的支持。用户通过“选择输入”可以选择文件（ZIP）或目录（文件夹）。我们可以使用Intent.ACTION_OPEN_DOCUMENT_TREE来选择目录。

我们还需要一个输出目录选择器（使用Intent.ACTION_OPEN_DOCUMENT_TREE或直接让用户输入路径）。

另外，停止功能：由于处理是异步的（协程），我们需要能够取消协程。可以使用Job的cancel。

清空日志：清空显示日志的TextView或ListView。

我们还需要一个日志显示区域，滚动显示处理过程中的信息。

我们将设计一个相对完整的应用，尽量模拟用户图片中的功能。

注意：用户图片中的文字有些模糊，但我们可以基于常见需求来设计。

我们将编写更新后的代码，包括：

修改布局文件，增加更多的控件：输入源选择区域、输出目录选择区域、单个文件限制输入框、处理选项（复选框）、进度条、日志显示区、开始/停止/清空日志按钮。

修改MainActivity，实现所有功能。

由于代码量较大，我们将给出关键部分的代码，并提供说明。

我们还需要考虑文件大小限制，对于目录中的文件，我们需要根据扩展名判断是否处理，并写入到输出文件。

输出文件格式应与之前一致：每个文件内容以代码块形式写入，包含文件路径和语言标记，并生成目录树。

我们将实现一个统一的处理函数，可以处理ZIP或目录。

我们将继续使用SplitFileWriter来实现自动分割。

我们还要实现停止功能：通过一个标志位来中断处理循环。

由于Android的文件访问权限（特别是目录遍历），我们需要处理权限请求。

考虑到用户的设备是Android平板，我们应当使用SAF来访问目录，以避免存储权限问题。

我们将使用ActivityResultContracts.OpenDocumentTree来获取目录URI，然后使用DocumentFile来遍历。

对于ZIP文件，我们仍使用之前的Uri复制到临时文件的方式。

处理过程中，我们需要实时更新UI（进度、状态、日志）。

我们将添加一个日志缓冲区，在协程中使用withContext(Dispatchers.Main)更新UI。

现在开始编写扩展后的应用代码。

我们根据用户提供的界面描述，设计了一个功能更全面的 Android 应用。主要新增特性：

支持 ZIP 压缩包或文件夹目录 作为输入源

可单独设置代码文件、XML 文件、其他条件文件的处理开关

可单独选择输出目录

实时显示处理进度（百分比 + 文件序号）

日志区域滚动显示详细处理信息

开始/停止/清空日志 控制按钮

以下为完整实现。

1. 更新 AndroidManifest.xml（权限与特性）
xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.example.zipextractor">

    <!-- 读写外部存储（用于临时文件复制和访问下载目录等） -->
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />
    <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE"
        android:maxSdkVersion="29" />

    <!-- 对于 Android 11+，声明管理外部存储（仅当需要访问其他应用目录时） -->
    <uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE"
        tools:ignore="ScopedStorage" />

    <application
        android:allowBackup="true"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:theme="@style/Theme.ZipExtractor"
        android:requestLegacyExternalStorage="true">
        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>

</manifest>
2. 布局文件 activity_main.xml（完整版）
xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical"
    android:padding="16dp">

    <!-- 输入源区域 -->
    <TextView
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="输入源"
        android:textStyle="bold"
        android:layout_marginTop="8dp"/>

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="horizontal"
        android:gravity="center_vertical">

        <Button
            android:id="@+id/btnSelectInput"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:text="浏览" />

        <TextView
            android:id="@+id/tvInputPath"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="3"
            android:layout_marginStart="8dp"
            android:ellipsize="end"
            android:maxLines="2"
            android:text="未选择" />
    </LinearLayout>

    <!-- 输出目录区域 -->
    <TextView
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="输出目录"
        android:textStyle="bold"
        android:layout_marginTop="12dp"/>

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="horizontal"
        android:gravity="center_vertical">

        <Button
            android:id="@+id/btnSelectOutput"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:text="浏览" />

        <TextView
            android:id="@+id/tvOutputPath"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="3"
            android:layout_marginStart="8dp"
            android:ellipsize="end"
            android:maxLines="2"
            android:text="未选择" />
    </LinearLayout>

    <!-- 单个文件限制（分割大小） -->
    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="12dp"
        android:orientation="horizontal"
        android:gravity="center_vertical">

        <TextView
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:text="单个文件限制 (MB)" />

        <EditText
            android:id="@+id/etSplitSize"
            android:layout_width="100dp"
            android:layout_height="wrap_content"
            android:inputType="numberDecimal"
            android:text="10" />

        <TextView
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="MB" />
    </LinearLayout>

    <!-- 处理选项：复选框 -->
    <TextView
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="处理选项"
        android:textStyle="bold"
        android:layout_marginTop="12dp"/>

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="horizontal"
        android:weightSum="3">

        <CheckBox
            android:id="@+id/cbCode"
            android:layout_width="0dp"
            android:layout_weight="1"
            android:layout_height="wrap_content"
            android:text="代码文件"
            android:checked="true" />

        <CheckBox
            android:id="@+id/cbXml"
            android:layout_width="0dp"
            android:layout_weight="1"
            android:layout_height="wrap_content"
            android:text="XML文件"
            android:checked="true" />

        <CheckBox
            android:id="@+id/cbOther"
            android:layout_width="0dp"
            android:layout_weight="1"
            android:layout_height="wrap_content"
            android:text="其他条件"
            android:checked="false" />
    </LinearLayout>

    <!-- 进度条和状态 -->
    <ProgressBar
        android:id="@+id/progressBar"
        style="?android:attr/progressBarStyleHorizontal"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="12dp"
        android:visibility="gone" />

    <TextView
        android:id="@+id/tvStatus"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="4dp"
        android:text="状态: 就绪"
        android:textSize="12sp" />

    <TextView
        android:id="@+id/tvProgressDetail"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:text=""
        android:textSize="12sp" />

    <!-- 日志区域 -->
    <TextView
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="日志"
        android:textStyle="bold"
        android:layout_marginTop="12dp"/>

    <ScrollView
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1"
        android:layout_marginTop="4dp"
        android:background="#f5f5f5"
        android:padding="4dp">

        <TextView
            android:id="@+id/tvLog"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:textSize="10sp"
            android:fontFamily="monospace"
            android:text="[日志区域]" />
    </ScrollView>

    <!-- 控制按钮区域 -->
    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="horizontal"
        android:layout_marginTop="12dp"
        android:gravity="center">

        <Button
            android:id="@+id/btnStart"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:text="开始处理"
            android:layout_marginEnd="8dp"
            android:enabled="false" />

        <Button
            android:id="@+id/btnStop"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:text="停止"
            android:layout_marginStart="8dp"
            android:enabled="false" />

        <Button
            android:id="@+id/btnClearLog"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:text="清空日志"
            android:layout_marginStart="8dp" />
    </LinearLayout>

</LinearLayout>
3. MainActivity.kt（完整实现）
kotlin
package com.example.zipextractor

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import kotlin.coroutines.cancellation.CancellationException

class MainActivity : AppCompatActivity() {

    private lateinit var btnSelectInput: Button
    private lateinit var tvInputPath: TextView
    private lateinit var btnSelectOutput: Button
    private lateinit var tvOutputPath: TextView
    private lateinit var etSplitSize: EditText
    private lateinit var cbCode: CheckBox
    private lateinit var cbXml: CheckBox
    private lateinit var cbOther: CheckBox
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView
    private lateinit var tvProgressDetail: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button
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
        cbOther = findViewById(R.id.cbOther)
        progressBar = findViewById(R.id.progressBar)
        tvStatus = findViewById(R.id.tvStatus)
        tvProgressDetail = findViewById(R.id.tvProgressDetail)
        tvLog = findViewById(R.id.tvLog)
        btnStart = findViewById(R.id.btnStart)
        btnStop = findViewById(R.id.btnStop)
        btnClearLog = findViewById(R.id.btnClearLog)

        btnSelectInput.setOnClickListener {
            showInputSelectionDialog()
        }

        btnSelectOutput.setOnClickListener {
            selectOutputLauncher.launch(null)
        }

        btnStart.setOnClickListener {
            startProcessing()
        }

        btnStop.setOnClickListener {
            stopProcessing()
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

        stopRequested = false
        btnStart.isEnabled = false
        btnStop.isEnabled = true
        progressBar.visibility = android.view.View.VISIBLE
        progressBar.progress = 0
        tvStatus.text = "状态: 处理中..."
        tvProgressDetail.text = ""
        clearLog()  // 可选清空旧日志

        processingJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (isDirectoryInput) {
                    processDirectory(inputUri!!, outputDirUri!!, maxBytes, processCode, processXml, processOther)
                } else {
                    processZip(inputUri!!, outputDirUri!!, maxBytes, processCode, processXml, processOther)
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
                    btnStop.isEnabled = false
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
        processOther: Boolean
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
                val otherFiles = mutableListOf<ZipEntry>()
                for (entry in entries) {
                    val ext = getExtension(entry.name)
                    when {
                        processCode && CODE_EXTENSIONS.contains(ext) -> codeFiles.add(entry)
                        processXml && XML_EXTENSIONS.contains(ext) -> xmlFiles.add(entry)
                        processOther -> otherFiles.add(entry) // 其他条件文件暂作简单处理
                        else -> {}
                    }
                }

                val allFiles = codeFiles + xmlFiles + otherFiles
                if (allFiles.isEmpty()) {
                    addLog("未找到符合条件的文件")
                    return
                }

                val tree = buildTree(entries.map { it.name })
                val baseName = tempFile.nameWithoutExtension
                val outputDir = DocumentFile.fromTreeUri(this, outputDirUri) ?: throw Exception("输出目录无效")

                // 创建输出文件（根据模式）
                if (processCode || processXml || processOther) {
                    // 合并模式（总是输出一个文件，但可分离）
                    val outputFile = outputDir.createFile("text/plain", "${baseName}_output.txt")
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
                    if (processOther && otherFiles.isNotEmpty()) {
                        writer.write("=".repeat(80) + "\n")
                        writer.write("其他文件内容\n")
                        writer.write("=".repeat(80) + "\n\n")
                        writeFiles(writer, otherFiles, zip)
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
        processOther: Boolean
    ) {
        val root = DocumentFile.fromTreeUri(this, dirUri) ?: throw Exception("无效的目录")
        val allFiles = mutableListOf<DocumentFile>()
        collectFiles(root, allFiles)

        if (allFiles.isEmpty()) {
            addLog("目录为空")
            return
        }

        val codeFiles = allFiles.filter { CODE_EXTENSIONS.contains(getExtension(it.name)) }
        val xmlFiles = allFiles.filter { XML_EXTENSIONS.contains(getExtension(it.name)) }
        val otherFiles = if (processOther) allFiles.filter { !CODE_EXTENSIONS.contains(getExtension(it.name)) && !XML_EXTENSIONS.contains(getExtension(it.name)) } else emptyList()

        val selectedFiles = when {
            processCode && processXml && processOther -> allFiles
            processCode && processXml -> codeFiles + xmlFiles
            processCode && processOther -> codeFiles + otherFiles
            processXml && processOther -> xmlFiles + otherFiles
            processCode -> codeFiles
            processXml -> xmlFiles
            processOther -> otherFiles
            else -> emptyList()
        }

        if (selectedFiles.isEmpty()) {
            addLog("未找到符合条件的文件")
            return
        }

        val tree = buildTree(allFiles.map { it.uri.toString() }) // 简化树结构
        val baseName = "project"
        val outputDir = DocumentFile.fromTreeUri(this, outputDirUri) ?: throw Exception("输出目录无效")
        val outputFile = outputDir.createFile("text/plain", "${baseName}_output.txt") ?: throw Exception("无法创建输出文件")
        val writer = SplitFileWriter(contentResolver, outputFile.uri, maxBytes)

        writer.write("=".repeat(80) + "\n")
        writer.write("项目目录树\n")
        writer.write("=".repeat(80) + "\n\n")
        writer.write(tree)
        writer.write("\n\n")

        if (processCode && codeFiles.isNotEmpty()) {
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

        if (processOther && otherFiles.isNotEmpty()) {
            writer.write("=".repeat(80) + "\n")
            writer.write("其他文件内容\n")
            writer.write("=".repeat(80) + "\n\n")
            for (file in otherFiles) {
                writeDocumentFile(writer, file)
                if (stopRequested) throw CancellationException()
            }
        }

        writer.close()
        addLog("输出文件: ${outputFile.uri}")
    }

    private fun writeFiles(writer: SplitFileWriter, files: List<ZipEntry>, zip: ZipFile) {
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
        writer.write("## 文件: ${file.name}\n")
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

    private fun collectFiles(dir: DocumentFile, out: MutableList<DocumentFile>) {
        dir.listFiles().forEach { child ->
            if (child.isDirectory) {
                collectFiles(child, out)
            } else {
                out.add(child)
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

    private fun getExtension(filename: String): String {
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
        withContext(Dispatchers.Main) {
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

    private fun stopProcessing() {
        stopRequested = true
        processingJob?.cancel()
        processingJob = null
        addLog("停止请求已发送")
    }

    companion object {
        val CODE_EXTENSIONS = setOf(
            ".java", ".kt", ".kts", ".ets", ".c", ".h", ".cpp", ".cc", ".cxx", ".hpp", ".hxx",
            ".py", ".js", ".ts", ".go", ".rs", ".swift", ".rb", ".php", ".sql"
        )
        val XML_EXTENSIONS = setOf(".xml")
    }
}
4. SplitFileWriter.kt（支持 ContentResolver 写入）
kotlin
package com.example.zipextractor

import android.content.ContentResolver
import android.net.Uri
import java.io.OutputStreamWriter

class SplitFileWriter(
    private val contentResolver: ContentResolver,
    private val uri: Uri,
    private val maxBytes: Long,
    private val encoding: String = "UTF-8"
) {
    private var part = 1
    private var currentWriter: OutputStreamWriter? = null
    private var currentSize = 0L
    private var currentUri: Uri = uri

    init {
        openNewFile()
    }

    private fun openNewFile() {
        close()
        if (part > 1) {
            val base = uri.toString()
            val newUri = Uri.parse(base.replace(".txt", "_part$part.txt"))
            currentUri = newUri
        }
        currentWriter = OutputStreamWriter(contentResolver.openOutputStream(currentUri)!!, encoding)
        currentSize = 0
    }

    private fun checkRotate(additionalBytes: Int) {
        if (currentSize + additionalBytes > maxBytes) {
            part++
            openNewFile()
        }
    }

    fun write(data: String) {
        val bytes = data.toByteArray(Charsets.UTF_8).size
        checkRotate(bytes)
        currentWriter?.write(data)
        currentWriter?.flush()
        currentSize += bytes
    }

    fun close() {
        currentWriter?.close()
        currentWriter = null
    }
}
5. 关键功能说明