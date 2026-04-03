package com.projectprocessor.util

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.projectprocessor.data.model.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.docx4j.openpackaging.packages.WordprocessingMLPackage
import java.io.*
import java.util.zip.ZipInputStream

/**
 * 文件处理器 - 核心处理逻辑（完整实现版）
 */
class FileProcessor(private val context: Context) {

    companion object {
        private const val BUFFER_SIZE = 8192
    }

    interface ProgressCallback {
        fun onLog(message: String, type: LogType = LogType.INFO)
        fun onProgress(current: Int, total: Int)
        fun isCancelled(): Boolean
    }

    /**
     * 分卷文件写入器 - 完整移植自 Python 版本
     */
    inner class SplitFileWriter(
        private val outputDirUri: Uri,
        private val baseName: String,
        private val maxBytes: Long
    ) {
        private var part = 1
        private var currentFile: BufferedWriter? = null
        private var currentSize = 0L
        private var outputPaths = mutableListOf<String>()

        fun openNewFile(): Uri {
            currentFile?.close()
            val fileName = if (part == 1) "${baseName}-AI.txt" else "${baseName}-AI_part${part}.txt"

            // Check if file exists and get unique name (防重名)
            val uniqueUri = getUniqueFileUri(outputDirUri, fileName)
            outputPaths.add(uniqueUri.second)

            val outputStream = context.contentResolver.openOutputStream(uniqueUri.first, "wt")
                ?: throw IOException("无法创建输出文件")
            currentFile = BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8), BUFFER_SIZE)
            currentSize = 0
            return uniqueUri.first
        }

        private fun getUniqueFileUri(dirUri: Uri, fileName: String): Pair<Uri, String> {
            var currentName = fileName
            var currentUri = Uri.withAppendedPath(dirUri, currentName)
            var counter = 1

            // Check if file exists by trying to open it
            while (context.contentResolver.openInputStream(currentUri)?.use { true } == true) {
                val dotIndex = fileName.lastIndexOf('.')
                val base = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
                val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""
                currentName = "${base}_${String.format("%02d", counter)}${ext}"
                currentUri = Uri.withAppendedPath(dirUri, currentName)
                counter++
            }

            return currentUri to currentName
        }

        private fun checkRotate(additionalBytes: Long) {
            if (currentSize + additionalBytes > maxBytes && maxBytes > 0) {
                part++
                openNewFile()
            }
        }

        fun write(data: String) {
            val bytes = data.toByteArray(Charsets.UTF_8)
            checkRotate(bytes.size.toLong())
            currentFile?.write(data)
            currentFile?.flush()
            currentSize += bytes.size
        }

        fun getOutputPaths(): List<String> = outputPaths.toList()

        fun close() {
            currentFile?.close()
            currentFile = null
        }
    }

    /**
     * 处理输入文件或目录
     */
    suspend fun process(
        config: ProcessConfig,
        inputUri: Uri,
        outputDirUri: Uri,
        callback: ProgressCallback
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            // Initialize PDF library
            try {
                PDFBoxResourceLoader.init(context)
            } catch (e: Exception) {
                callback.onLog("PDF库初始化: ${e.message}", LogType.WARNING)
            }

            callback.onLog("开始处理...")

            // ZIP 内容缓存 - 解决 O(N²) 问题
            val zipContentCache = mutableMapOf<String, ByteArray>()

            // 解析输入
            val filePaths = mutableListOf<String>()
            val isZip = config.inputType == InputType.ZIP

            if (isZip) {
                // 从 ZIP 读取并缓存内容
                zipContentCache.putAll(readZipWithCache(inputUri, callback))
                filePaths.addAll(zipContentCache.keys)
            } else {
                // 从文件夹读取
                filePaths.addAll(readFolder(inputUri, callback))
            }

            if (filePaths.isEmpty()) {
                callback.onLog("输入为空", LogType.WARNING)
                return@withContext Result.failure(Exception("输入为空"))
            }

            // 分类文件
            val customExts = parseCustomExtensions(config.customExts)
            val codeFiles = mutableListOf<String>()
            val xmlFiles = mutableListOf<String>()
            val pdfFiles = mutableListOf<String>()
            val wordFiles = mutableListOf<String>()
            val customFiles = mutableListOf<String>()

            for (path in filePaths) {
                val ext = getExtension(path).lowercase()
                when {
                    config.processCode && ext in FileExtensions.CODE_EXTENSIONS -> codeFiles.add(path)
                    config.processXml && ext in FileExtensions.XML_EXTENSIONS ->
                        if (shouldIncludeXml(path, config.xmlMode)) xmlFiles.add(path)
                    config.processPdf && ext in FileExtensions.PDF_EXTENSIONS -> pdfFiles.add(path)
                    config.processWord && ext in FileExtensions.WORD_EXTENSIONS -> wordFiles.add(path)
                    customExts.contains(ext) -> customFiles.add(path)
                }
            }

            val allFiles = codeFiles + xmlFiles + pdfFiles + wordFiles + customFiles
            if (allFiles.isEmpty()) {
                callback.onLog("没有符合条件的文件", LogType.WARNING)
                return@withContext Result.failure(Exception("没有符合条件的文件"))
            }

            val stats = ProcessStats(
                codeCount = codeFiles.size,
                xmlCount = xmlFiles.size,
                pdfCount = pdfFiles.size,
                wordCount = wordFiles.size,
                customCount = customFiles.size
            )
            callback.onLog("扫描完成: 代码${stats.codeCount}个, XML${stats.xmlCount}个, PDF${stats.pdfCount}个, Word${stats.wordCount}个, 自定义${stats.customCount}个")

            // 生成目录树
            val treeStr = generateTreeStructure(filePaths)

            // 生成输出文件名
            val baseName = getBaseName(inputUri)
            val maxBytes = config.splitMb * 1024 * 1024L

            // 创建分卷写入器
            val writer = SplitFileWriter(outputDirUri, baseName, maxBytes)
            writer.openNewFile()

            // 写入目录树
            writer.write("=" .repeat(80) + "\n")
            writer.write("项目目录树\n")
            writer.write("=" . repeat(80) + "\n\n")
            writer.write(treeStr)
            writer.write("\n\n")

            // 写入代码文件
            if (codeFiles.isNotEmpty()) {
                writeSection(writer, "代码文件内容", codeFiles, zipContentCache, isZip, inputUri, callback) { path ->
                    zipContentCache[path]?.toString(Charsets.UTF_8) ?: String(readFileFromZip(path, inputUri) ?: return@writeSection "[无法读取]")
                }
            }

            // 写入 XML 文件
            if (xmlFiles.isNotEmpty()) {
                writeSection(writer, "XML文件内容", xmlFiles, zipContentCache, isZip, inputUri, callback) { path ->
                    zipContentCache[path]?.toString(Charsets.UTF_8) ?: String(readFileFromZip(path, inputUri) ?: return@writeSection "[无法读取]")
                }
            }

            // 写入 PDF 文件（实际提取）
            if (pdfFiles.isNotEmpty()) {
                writeSection(writer, "PDF文件内容", pdfFiles, zipContentCache, isZip, inputUri, callback) { path ->
                    extractPdfText(path, zipContentCache, isZip, inputUri, config.useOcr)
                }
            }

            // 写入 Word 文件（实际提取）
            if (wordFiles.isNotEmpty()) {
                writeSection(writer, "Word文件内容", wordFiles, zipContentCache, isZip, inputUri, callback) { path ->
                    extractWordText(path, zipContentCache, isZip, inputUri, config.useOcr)
                }
            }

            // 写入自定义文件
            if (customFiles.isNotEmpty()) {
                writeSection(writer, "自定义文件内容", customFiles, zipContentCache, isZip, inputUri, callback) { path ->
                    zipContentCache[path]?.toString(Charsets.UTF_8) ?: String(readFileFromZip(path, inputUri) ?: return@writeSection "[无法读取]")
                }
            }

            writer.close()

            val outputPaths = writer.getOutputPaths()
            val resultMsg = if (outputPaths.size > 1) {
                "处理完成！输出文件: ${outputPaths.joinToString(", ")}"
            } else {
                "处理完成！输出文件: ${outputPaths.firstOrNull() ?: "未知"}"
            }
            callback.onLog(resultMsg, LogType.SUCCESS)
            Result.success(outputPaths.joinToString("; "))
        } catch (e: Exception) {
            callback.onLog("错误: ${e.message}", LogType.ERROR)
            e.printStackTrace()
            Result.failure(e)
        }
    }

    /**
     * 带缓存的 ZIP 读取 - 解决 O(N²) 问题
     */
    private fun readZipWithCache(
        inputUri: Uri,
        callback: ProgressCallback
    ): Map<String, ByteArray> {
        val cache = mutableMapOf<String, ByteArray>()
        return runCatching {
            val inputStream = context.contentResolver.openInputStream(inputUri)
                ?: return cache

            ZipInputStream(BufferedInputStream(inputStream)).use { zipStream ->
                var entry = zipStream.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val content = zipStream.readBytes()
                        cache[entry.name] = content
                    }
                    entry = zipStream.nextEntry
                }
            }
            inputStream.close()
            callback.onLog("ZIP缓存完成: ${cache.size} 个文件", LogType.INFO)
            cache
        }.getOrElse { 
            callback.onLog("ZIP读取失败: ${it.message}", LogType.ERROR)
            cache 
        }
    }

    /**
     * 使用 DocumentFile 读取文件夹
     */
    private fun readFolder(folderUri: Uri, callback: ProgressCallback): List<String> {
        val files = mutableListOf<String>()
        val documentFile = DocumentFile.fromTreeUri(context, folderUri) ?: return files

        fun traverse(dir: DocumentFile, basePath: String = "") {
            dir.listFiles().forEach { file ->
                if (file.isDirectory) {
                    val fileName = file.name ?: "unknown"
                    val newPath = if (basePath.isEmpty()) fileName else "$basePath/$fileName"
                    traverse(file, newPath)
                } else if (file.name != null) {
                    val fileName = file.name ?: "unknown"
                    val fullPath = if (basePath.isEmpty()) fileName else "$basePath/$fileName"
                    files.add(fullPath)
                }
            }
        }

        traverse(documentFile)
        callback.onLog("文件夹扫描完成: ${files.size} 个文件", LogType.INFO)
        return files
    }

    /**
     * 从 ZIP 读取单个文件
     */
    private fun readFileFromZip(path: String, zipUri: Uri): ByteArray? {
        val inputStream = context.contentResolver.openInputStream(zipUri) ?: return null
        return ZipInputStream(BufferedInputStream(inputStream)).use { zipStream ->
            var entry = zipStream.nextEntry
            while (entry != null) {
                if (entry.name == path) {
                    return@use zipStream.readBytes()
                }
                entry = zipStream.nextEntry
            }
            null
        }
    }

    /**
     * 从 ZIP 读取 PDF 文件（提取文本）
     */
    private suspend fun extractPdfText(
        path: String,
        cache: Map<String, ByteArray>,
        isZip: Boolean,
        zipUri: Uri,
        useOcr: Boolean
    ): String = withContext(Dispatchers.IO) {
        try {
            val tempFile = File.createTempFile("pdf_", ".pdf")
            tempFile.deleteOnExit()

            if (isZip) {
                val content = cache[path]
                if (content != null) {
                    tempFile.writeBytes(content)
                } else {
                    return@withContext "[无法读取PDF内容]"
                }
            } else {
                val fileUri = Uri.withAppendedPath(zipUri, path)
                val inputStream = context.contentResolver.openInputStream(fileUri)
                    ?: return@withContext "[无法读取PDF文件]"
                tempFile.outputStream().use { outputStream -> inputStream.copyTo(outputStream) }
                inputStream.close()
            }

            return@withContext extractPdfFromFile(tempFile, useOcr)
        } catch (e: Exception) {
            "[PDF提取错误: ${e.message}]"
        }
    }

    /**
     * 从文件提取 PDF 文本
     */
    private fun extractPdfFromFile(file: File, useOcr: Boolean): String {
        return try {
            PDDocument.load(file).use { document ->
                val textStripper = com.tom_roush.pdfbox.text.PDFTextStripper()
                val text = textStripper.getText(document)
                text.ifEmpty {
                    if (useOcr) "[PDF无文本内容，OCR需要Tesseract引擎]" else "[PDF无文本内容]"
                }
            }
        } catch (e: Exception) {
            "[PDF解析错误: ${e.message}]"
        }
    }

    /**
     * 从 ZIP 读取 Word 文件（提取文本）
     */
    private suspend fun extractWordText(
        path: String,
        cache: Map<String, ByteArray>,
        isZip: Boolean,
        zipUri: Uri,
        useOcr: Boolean
    ): String = withContext(Dispatchers.IO) {
        try {
            val tempFile = File.createTempFile("doc_", ".docx")
            tempFile.deleteOnExit()

            if (isZip) {
                val content = cache[path]
                if (content != null) {
                    tempFile.writeBytes(content)
                } else {
                    return@withContext "[无法读取Word内容]"
                }
            } else {
                val fileUri = Uri.withAppendedPath(zipUri, path)
                val inputStream = context.contentResolver.openInputStream(fileUri)
                    ?: return@withContext "[无法读取Word文件]"
                tempFile.outputStream().use { outputStream -> inputStream.copyTo(outputStream) }
                inputStream.close()
            }

            return@withContext extractWordFromFile(tempFile, useOcr)
        } catch (e: Exception) {
            "[Word提取错误: ${e.message}]"
        }
    }

    /**
     * 从文件提取 Word 文本
     */
    private fun extractWordFromFile(file: File, useOcr: Boolean): String {
        return try {
            val wordMLPackage = WordprocessingMLPackage.load(file)
            val body = wordMLPackage.mainDocumentPart.jaxbElement.body

            val textBuilder = StringBuilder()
            body.content.forEach { element ->
                // Extract text from paragraph elements
                if (element is org.docx4j.wml.P) {
                    element.content.forEach { content ->
                        if (content is org.docx4j.wml.R) {
                            content.content.forEach { rContent ->
                                if (rContent is org.docx4j.wml.Text) {
                                    textBuilder.append(rContent.value)
                                }
                            }
                        }
                    }
                    textBuilder.append("\n")
                }
            }

            textBuilder.toString().trim().ifEmpty { "[Word文档无文本内容]" }
        } catch (e: Exception) {
            // Fallback: try simple zip reading for docx
            try {
                val zip = java.util.zip.ZipFile(file)
                val entry = zip.getEntry("word/document.xml")
                if (entry != null) {
                    val content = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                    // Simple XML text extraction
                    val text = content.replace(Regex("<[^>]*>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    zip.close()
                    text.ifEmpty { "[Word文档无文本内容]" }
                } else {
                    "[Word解析错误: ${e.message}]"
                }
            } catch (e2: Exception) {
                "[Word解析错误: ${e.message}]"
            }
        }
    }

    private fun parseCustomExtensions(customExts: String): Set<String> {
        if (customExts.isBlank()) return emptySet()
        return customExts.split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .map { if (it.startsWith(".")) it else ".$it" }
            .toSet()
    }

    private fun getExtension(path: String): String {
        val lastDot = path.lastIndexOf('.')
        val lastSep = maxOf(path.lastIndexOf('/'), path.lastIndexOf('\\'))
        return if (lastDot > lastSep) path.substring(lastDot) else ""
    }

    private fun shouldIncludeXml(path: String, mode: XmlMode): Boolean {
        val pathLower = path.lowercase()
        return when (mode) {
            XmlMode.DEFAULT -> pathLower.endsWith("androidmanifest.xml") ||
                    pathLower.endsWith("activity_main.xml")
            XmlMode.LAYOUT -> pathLower.endsWith("androidmanifest.xml") ||
                    pathLower.endsWith("activity_main.xml") ||
                    pathLower.contains("/res/layout/") || pathLower.contains("\\res\\layout\\")
            XmlMode.ALL -> true
        }
    }

    private fun generateTreeStructure(filePaths: List<String>): String {
        if (filePaths.isEmpty()) return "(empty)"

        // 使用安全的树结构构建
        val tree = mutableMapOf<String, MutableList<String>>()
        for (path in filePaths) {
            val parts = path.split("/", "\\")
            var currentPath = ""
            for ((i, part) in parts.withIndex()) {
                if (i < parts.size - 1) {
                    if (currentPath.isEmpty()) {
                        currentPath = part
                    } else {
                        currentPath += "/$part"
                    }
                    tree.getOrPut(currentPath) { mutableListOf() }
                }
            }
        }

        val lines = mutableListOf<String>()
        val sortedPaths = filePaths.sorted()

        fun walk(paths: List<String>, prefix: String = "", isLast: Boolean = true) {
            if (paths.isEmpty()) return

            // 按目录层级分组
            val grouped = paths.groupBy { path ->
                val firstSlash = path.indexOf('/')
                val firstBackslash = path.indexOf('\\')
                val sepIndex = if (firstSlash < 0) firstBackslash else if (firstBackslash < 0) firstSlash else minOf(firstSlash, firstBackslash)
                if (sepIndex < 0) path else path.substring(0, sepIndex)
            }

            val sortedKeys = grouped.keys.sorted()
            for ((index, key) in sortedKeys.withIndex()) {
                val isLastItem = index == sortedKeys.size - 1
                val childPrefix = if (isLastItem) "    " else "|   "
                val linePrefix = if (isLast) "`-- " else "|-- "
                lines.add("$prefix$linePrefix$key")

                val children = grouped[key] ?: continue
                val childPaths = children.mapNotNull { path ->
                    val sepIndex = path.indexOf('/').let { if (it < 0) path.indexOf('\\') else it }
                    if (sepIndex > 0) path.substring(sepIndex + 1) else null
                }

                if (childPaths.isNotEmpty()) {
                    walk(childPaths.sorted(), prefix + childPrefix, isLastItem)
                }
            }
        }

        walk(sortedPaths, "", true)
        return lines.joinToString("\n")
    }

    private fun getBaseName(uri: Uri): String {
        val path = uri.lastPathSegment ?: "project"
        return path
            .substringAfterLast("/")
            .substringBeforeLast(".")
            .substringBeforeLast("_")
            .ifEmpty { "project" }
    }

    private suspend fun writeSection(
        writer: SplitFileWriter,
        title: String,
        files: List<String>,
        zipCache: Map<String, ByteArray>,
        isZip: Boolean,
        inputUri: Uri,
        callback: ProgressCallback,
        reader: suspend (String) -> String
    ) {
        writer.write("=" .repeat(80) + "\n")
        writer.write("$title\n")
        writer.write("=" .repeat(80) + "\n\n")

        for ((index, path) in files.withIndex()) {
            if (callback.isCancelled()) break

            callback.onProgress(index + 1, files.size)
            callback.onLog("处理: $path")

            val ext = getExtension(path).lowercase()
            val lang = when {
                ext == ".pdf" || ext == ".doc" || ext == ".docx" -> "text"
                ext.isNotEmpty() && ext.startsWith(".") -> ext.substring(1)
                else -> "text"
            }

            writer.write("## 文件: $path\n")
            writer.write("```$lang\n")

            val content = reader(path)
            writer.write(content)
            if (!content.endsWith("\n")) {
                writer.write("\n")
            }
            writer.write("```\n\n")
        }
    }
}
