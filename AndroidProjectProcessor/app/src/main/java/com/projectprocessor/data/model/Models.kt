package com.projectprocessor.data.model

/**
 * 文件扩展名配置
 */
object FileExtensions {
    val CODE_EXTENSIONS = setOf(
        ".java", ".kt", ".kts", ".ets", ".c", ".h", ".cpp", ".cc", ".cxx", ".hpp", ".hxx",
        ".py", ".js", ".ts", ".go", ".rs", ".swift", ".rb", ".php", ".sql", ".dart"
    )
    val XML_EXTENSIONS = setOf(".xml")
    // PDF/WORD 已移除
}

/**
 * XML 处理模式
 */
enum class XmlMode(val displayName: String, val description: String) {
    DEFAULT("智能", "AndroidManifest.xml + res/layout, res/navigation, res/xml 下的 XML"),
    ALL("全部", "项目中所有 .xml 文件")
}

/**
 * 输入类型
 */
enum class InputType(val displayName: String) {
    ZIP("ZIP 文件"),
    FOLDER("文件夹")
}

/**
 * 处理配置
 */
data class ProcessConfig(
    val inputType: InputType = InputType.ZIP,
    val inputPath: String = "",
    val outputDir: String = "",
    val splitMb: Int = 10,
    val processCode: Boolean = true,
    val processXml: Boolean = true,  // 默认选中XML
    val xmlMode: XmlMode = XmlMode.DEFAULT,
    val processPdf: Boolean = false,
    val processWord: Boolean = false,
    val useOcr: Boolean = false,
    val customExts: String = "",
    val autoProcess: Boolean = true,
    val autoOpenOutputDir: Boolean = false,  // 自动打开输出目录
    val autoOpenTextFile: Boolean = false    // 自动打开文本文件
)

/**
 * 处理结果统计
 */
data class ProcessStats(
    val codeCount: Int = 0,
    val xmlCount: Int = 0,
    val pdfCount: Int = 0,
    val wordCount: Int = 0,
    val customCount: Int = 0
)

/**
 * 处理状态
 */
sealed class ProcessState {
    object Idle : ProcessState()
    object Processing : ProcessState()
    data class Success(val outputPath: String, val stats: ProcessStats) : ProcessState()
    data class Error(val message: String) : ProcessState()
}

/**
 * 日志条目
 */
data class LogEntry(
    val timestamp: Long,
    val message: String,
    val type: LogType = LogType.INFO
)

enum class LogType {
    INFO, WARNING, ERROR, SUCCESS
}
