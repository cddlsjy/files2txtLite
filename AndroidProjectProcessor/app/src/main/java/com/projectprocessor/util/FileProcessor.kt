package com.projectprocessor.util

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.projectprocessor.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.*
import java.util.zip.ZipInputStream

/**
 * 文件处理器 - 核心处理逻辑（完整实现版）
 */
class FileProcessor(private val context: Context) {

    interface ProgressCallback {
        fun onLog(message: String, type: LogType = LogType.INFO)
        fun onProgress(current: Int, total: Int)
        fun isCancelled(): Boolean
    }

    suspend fun process(
        config: ProcessConfig,
        inputUri: Uri,
        outputDirUri: Uri,
        callback: ProgressCallback
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            callback.onLog("开始处理...")

            val isZip = config.inputType == InputType.ZIP
            val fileEntries = mutableListOf<Pair<String, ByteArray?>>()

            if (isZip) {
                // 读取 ZIP 并缓存内容
                val inputStream = context.contentResolver.openInputStream(inputUri)
                    ?: return@withContext Result.failure(Exception("无法打开输入文件"))
                ZipInputStream(BufferedInputStream(inputStream)).use { zipStream ->
                    var entry = zipStream.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val content = zipStream.readBytes()
                            fileEntries.add(entry.name to content)
                        }
                        entry = zipStream.nextEntry
                    }
                }
                inputStream.close()
            } else {
                // 文件夹模式：遍历 DocumentFile
                val root = DocumentFile.fromTreeUri(context, inputUri)
                    ?: return@withContext Result.failure(Exception("无效的文件夹 URI"))
                fun walk(dir: DocumentFile, basePath: String = "") {
                    dir.listFiles().forEach { file ->
                        if (file.isDirectory) {
                            walk(file, if (basePath.isEmpty()) file.name!! else "$basePath/${file.name}")
                        } else {
                            val path = if (basePath.isEmpty()) file.name!! else "$basePath/${file.name}"
                            fileEntries.add(path to null) // 内容稍后按需读取
                        }
                    }
                }
                walk(root)
            }

            if (fileEntries.isEmpty()) {
                callback.onLog("输入为空", LogType.WARNING)
                return@withContext Result.failure(Exception("输入为空"))
            }

            // 分类
            val customExts = parseCustomExtensions(config.customExts)
            val codeFiles = mutableListOf<Pair<String, ByteArray?>>()
            val xmlFiles = mutableListOf<Pair<String, ByteArray?>>()
            val customFiles = mutableListOf<Pair<String, ByteArray?>>()

            for ((path, content) in fileEntries) {
                val ext = getExtension(path).lowercase()
                when {
                    config.processCode && ext in FileExtensions.CODE_EXTENSIONS -> codeFiles.add(path to content)
                    config.processXml && ext == ".xml" -> {
                        if (shouldIncludeXml(path, config.xmlMode)) xmlFiles.add(path to content)
                    }
                    customExts.contains(ext) -> customFiles.add(path to content)
                }
            }

            val allFiles = codeFiles + xmlFiles + customFiles
            if (allFiles.isEmpty()) {
                callback.onLog("没有符合条件的文件", LogType.WARNING)
                return@withContext Result.failure(Exception("没有符合条件的文件"))
            }

            val stats = ProcessStats(
                codeCount = codeFiles.size,
                xmlCount = xmlFiles.size,
                customCount = customFiles.size
            )
            callback.onLog("扫描完成: 代码${stats.codeCount}个, XML${stats.xmlCount}个, 自定义${stats.customCount}个")

            // 生成目录树
            val treeStr = buildTree(fileEntries.map { it.first })

            // 输出文件
            val outputDir = DocumentFile.fromTreeUri(context, outputDirUri)
                ?: return@withContext Result.failure(Exception("输出目录无效"))
            val baseName = getBaseName(inputUri)
            val outputFile = outputDir.createFile("text/plain", "${baseName}-AI.txt")
                ?: return@withContext Result.failure(Exception("无法创建输出文件"))

            val writer = SplitFileWriter(context.contentResolver, outputFile.uri, config.splitMb * 1024L * 1024L)

            // 写入目录树
            writer.write("=" .repeat(80) + "\n")
            writer.write("项目目录树\n")
            writer.write("=" .repeat(80) + "\n\n")
            writer.write(treeStr)
            writer.write("\n\n")

            // 写入各类型文件
            writeSection(writer, "代码文件内容", codeFiles, isZip, inputUri, callback)
            writeSection(writer, "XML文件内容", xmlFiles, isZip, inputUri, callback)
            writeSection(writer, "自定义文件内容", customFiles, isZip, inputUri, callback)

            writer.close()
            callback.onLog("处理完成！输出文件: ${outputFile.uri.lastPathSegment}", LogType.SUCCESS)
            Result.success(outputFile.uri.toString())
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

    private suspend fun writeSection(
        writer: SplitFileWriter,
        title: String,
        files: List<Pair<String, ByteArray?>>,
        isZip: Boolean,
        inputUri: Uri,
        callback: ProgressCallback
    ) {
        if (files.isEmpty()) return
        writer.write("=" . repeat(80) + "\n")
        writer.write("$title\n")
        writer.write("=" . repeat(80) + "\n\n")
        for (i in files.indices) {
            val (path, cachedContent) = files[i]
            if (callback.isCancelled()) break
            callback.onProgress(i + 1, files.size)
            callback.onLog("处理: $path")
            val ext = getExtension(path)
            val lang = if (ext.isNotEmpty()) ext.substring(1) else "text"
            writer.write("## 文件: $path\n")
            writer.write("```$lang\n")
            val content = if (isZip && cachedContent != null) {
                String(cachedContent, Charsets.UTF_8)
            } else if (!isZip) {
                // 文件夹模式，实时读取
                readFileFromDocument(inputUri, path)
            } else {
                "[无法读取]"
            }
            writer.write(content)
            if (!content.endsWith("\n")) writer.write("\n")
            writer.write("```\n\n")
        }
    }

    private fun readFileFromDocument(rootUri: Uri, relativePath: String): String {
        val root = DocumentFile.fromTreeUri(context, rootUri) ?: return "[无法打开目录]"
        val parts = relativePath.split("/")
        var current = root
        for (part in parts.dropLast(1)) {
            current = current.findFile(part) ?: return "[路径不存在: $part]"
        }
        val file = current.findFile(parts.last()) ?: return "[文件不存在]"
        return try {
            context.contentResolver.openInputStream(file.uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            context.contentResolver.openInputStream(file.uri)!!.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
        } catch (e: Exception) {
            "[读取错误: ${e.message}]"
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

    private fun buildTree(paths: List<String>): String {
        if (paths.isEmpty()) return "(empty)"
        val root = mutableMapOf<String, Any>()
        for (path in paths) {
            val parts = path.split("/", "\\")
            var node = root
            for (part in parts) {
                node = node.getOrPut(part) { mutableMapOf<String, Any>() } as MutableMap<String, Any>
            }
        }
        val lines = mutableListOf<String>()
        fun walk(node: Map<String, Any>, indent: String = "") {
            node.keys.sorted().forEachIndexed { i, name ->
                val isLast = i == node.size - 1
                val prefix = if (isLast) "└── " else "├── "
                lines.add("$indent$prefix$name")
                (node[name] as? Map<String, Any>)?.let { walk(it, indent + if (isLast) "    " else "│   ") }
            }
        }
        walk(root)
        return lines.joinToString("\n")
    }

    private fun getBaseName(uri: Uri): String {
        val path = uri.lastPathSegment ?: "project"
        return path.substringAfterLast("/").substringBeforeLast(".").ifEmpty { "project" }
    }
}
