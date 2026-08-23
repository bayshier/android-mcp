package com.bayshier.androidmcp.server

import com.bayshier.androidmcp.adb.AdbClient
import com.bayshier.androidmcp.adb.UiTreeParser
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest
import io.modelcontextprotocol.spec.McpSchema.CallToolResult
import io.modelcontextprotocol.spec.McpSchema.ImageContent
import io.modelcontextprotocol.spec.McpSchema.TextContent
import io.modelcontextprotocol.spec.McpSchema.Tool
import java.util.Base64

/**
 * Device-automation tools exposed to AI agents. Design rules:
 *  - screenshot returns real PNG bytes via MCP ImageContent (agents can SEE)
 *  - UI trees are compacted to one line per interactive node (token economy)
 *  - every action echoes what it did so the agent can self-correct
 */
object AndroidTools {

    private val adb = AdbClient()

    private fun schema(properties: Map<String, Any>, required: List<String> = emptyList()): Map<String, Any> =
        buildMap {
            put("type", "object")
            put("properties", properties)
            if (required.isNotEmpty()) put("required", required)
        }

    private fun p(desc: String, type: String = "string", enum: List<String>? = null, default: Any? = null): Map<String, Any> =
        buildMap {
            put("type", type)
            put("description", desc)
            enum?.let { put("enum", it) }
            default?.let { put("default", it) }
        }

    private fun text(msg: String): CallToolResult =
        CallToolResult(listOf(TextContent(msg)), false, null, null)

    private fun err(msg: String): CallToolResult =
        CallToolResult(listOf(TextContent("""{"error": "$msg"}""")), true, null, null)

    private fun CallToolRequest.s(): String? = arguments()["serial"]?.toString()
    private fun CallToolRequest.num(name: String): Int? = (arguments()[name] as? Number)?.toInt()

    private fun dev(req: CallToolRequest): String =
        try { adb.requireDevice(req.s()) } catch (e: Exception) { throw ToolError(e.message ?: "device error") }

    private class ToolError(msg: String) : Exception(msg)

    private fun handle(block: () -> CallToolResult): CallToolResult =
        try { block() } catch (e: ToolError) { err(e.message ?: "tool failed") }

    fun all(): List<SyncToolSpecification> = listOf(
        toolDevices(), toolScreenshot(), toolUiDescribe(), toolUiResolve(),
        toolTap(), toolSwipe(), toolType(), toolKeyevent(), toolCurrentApp(),
        toolLaunch(), toolInstall(), toolLogs(),
    )

    // ---- 1. list_devices ------------------------------------------------

    private fun toolDevices() = SyncToolSpecification(
        Tool("list_devices", "列出连接的 Android 设备（真机/模拟器）及状态", null,
            schema(mapOf()), null, null, null),
    ) { _, _ -> handle {
        val ds = adb.devices()
        if (ds.isEmpty()) return@handle text("未发现设备。检查 USB 调试是否开启，或运行 adb devices 确认。")
        text(ds.joinToString("\n") { "${it.serial}  ${it.state}  ${it.description}" })
    } }

    // ---- 2. screenshot ----------------------------------------------------

    private fun toolScreenshot() = SyncToolSpecification(
        Tool("screenshot", "截取设备当前屏幕，返回 PNG 图片（Agent 可以直接看到屏幕内容）", null,
            schema(mapOf("serial" to p("设备序列号，单设备时可省略"))), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val png = adb.shellBytes(d, "screencap", "-p")
        CallToolResult(
            listOf(
                TextContent("""{"size_bytes": ${png.size}, "mime": "image/png"}"""),
                ImageContent(null, Base64.getEncoder().encodeToString(png), "image/png"),
            ),
            false, null, null,
        )
    } }

    // ---- 3. ui_describe ---------------------------------------------------

    private fun toolUiDescribe() = SyncToolSpecification(
        Tool("ui_describe", "获取当前屏幕的精简 UI 元素树（每行一个可交互节点：文本/id/坐标/可点击），token 友好", null,
            schema(mapOf("serial" to p("设备序列号，可省略"))), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        adb.shell(d, "uiautomator", "dump", "/sdcard/window_dump.xml")
        val xml = adb.shell(d, "cat", "/sdcard/window_dump.xml")
        val nodes = UiTreeParser.parse(xml)
        text("共 ${nodes.size} 个可交互节点（格式: [序号] 控件 text/desc/id @(x,y)）：\n" +
            UiTreeParser.render(nodes))
    } }

    // ---- 4. ui_resolve ------------------------------------------------------

    private fun toolUiResolve() = SyncToolSpecification(
        Tool("ui_resolve", "按文本/描述/id 关键词查找屏幕元素，返回中心坐标（供 tap 使用）", null,
            schema(mapOf(
                "query" to p("要查找的元素文本、content-desc 或 resource-id 关键词"),
                "serial" to p("设备序列号，可省略"),
            ), listOf("query")), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val query = req.arguments()["query"]?.toString()
            ?: return@handle err("missing query")
        adb.shell(d, "uiautomator", "dump", "/sdcard/window_dump.xml")
        val nodes = UiTreeParser.parse(adb.shell(d, "cat", "/sdcard/window_dump.xml"))
        val b = UiTreeParser.resolve(nodes, query) ?: return@handle err("屏幕上未找到匹配 '$query' 的元素")
        text("""{"x": ${b.centerX}, "y": ${b.centerY}, "bounds": "[${b.x1},${b.y1}][${b.x2},${b.y2}]"}""")
    } }

    // ---- 5-8. input actions ------------------------------------------------

    private fun toolTap() = SyncToolSpecification(
        Tool("tap", "点击屏幕坐标", null,
            schema(mapOf(
                "x" to p("X 坐标", "integer"), "y" to p("Y 坐标", "integer"),
                "serial" to p("设备序列号，可省略"),
            ), listOf("x", "y")), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        adb.shell(d, "input", "tap", req.num("x").toString(), req.num("y").toString())
        text("tapped (${req.num("x")}, ${req.num("y")})")
    } }

    private fun toolSwipe() = SyncToolSpecification(
        Tool("swipe", "从 (x1,y1) 滑动到 (x2,y2)", null,
            schema(mapOf(
                "x1" to p("起点 X", "integer"), "y1" to p("起点 Y", "integer"),
                "x2" to p("终点 X", "integer"), "y2" to p("终点 Y", "integer"),
                "duration_ms" to p("滑动时长，默认 300", "integer", default = 300),
                "serial" to p("设备序列号，可省略"),
            ), listOf("x1", "y1", "x2", "y2")), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        adb.shell(d, "input", "swipe",
            req.num("x1").toString(), req.num("y1").toString(),
            req.num("x2").toString(), req.num("y2").toString(),
            (req.num("duration_ms") ?: 300).toString())
        text("swiped")
    } }

    private fun toolType() = SyncToolSpecification(
        Tool("type_text", "向当前焦点输入框输入文本（需先 tap 聚焦）", null,
            schema(mapOf(
                "text" to p("要输入的文本（空格会自动转义）"),
                "serial" to p("设备序列号，可省略"),
            ), listOf("text")), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val t = req.arguments()["text"]?.toString() ?: return@handle err("missing text")
        adb.shell(d, "input", "text", t.replace(" ", "%s"))
        text("typed: $t")
    } }

    private fun toolKeyevent() = SyncToolSpecification(
        Tool("keyevent", "发送按键：BACK / HOME / ENTER / APP_SWITCH / MENU / VOLUME_UP / VOLUME_DOWN", null,
            schema(mapOf(
                "key" to p("按键名", enum = listOf("BACK", "HOME", "ENTER", "APP_SWITCH", "MENU", "VOLUME_UP", "VOLUME_DOWN", "DEL")),
                "serial" to p("设备序列号，可省略"),
            ), listOf("key")), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val key = req.arguments()["key"]?.toString() ?: return@handle err("missing key")
        val code = mapOf(
            "BACK" to 4, "HOME" to 3, "ENTER" to 66, "APP_SWITCH" to 187,
            "MENU" to 82, "VOLUME_UP" to 24, "VOLUME_DOWN" to 25, "DEL" to 67,
        )[key.uppercase()] ?: return@handle err("未知按键: $key")
        adb.shell(d, "input", "keyevent", code.toString())
        text("keyevent $key sent")
    } }

    // ---- 9. current_app --------------------------------------------------

    private fun toolCurrentApp() = SyncToolSpecification(
        Tool("current_app", "查询前台应用包名与当前 Activity", null,
            schema(mapOf("serial" to p("设备序列号，可省略"))), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val out = adb.shell(d, "dumpsys", "activity", "top")
        val line = out.lineSequence().firstOrNull { it.trim().startsWith("ACTIVITY") }
            ?: return@handle err("无法解析前台 Activity")
        text(line.trim())
    } }

    // ---- 10. launch --------------------------------------------------------

    private fun toolLaunch() = SyncToolSpecification(
        Tool("launch_app", "启动指定包名的应用", null,
            schema(mapOf(
                "application_id" to p("应用包名，如 com.example.app"),
                "activity" to p("可选：完整 Activity 名，缺省用 monkey 启动"),
                "serial" to p("设备序列号，可省略"),
            ), listOf("application_id")), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val pkg = req.arguments()["application_id"]?.toString() ?: return@handle err("missing application_id")
        val activity = req.arguments()["activity"]?.toString()
        if (activity != null) {
            adb.shell(d, "am", "start", "-n", "$pkg/$activity")
        } else {
            val out = adb.shell(d, "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1")
            // monkey exits 0 even when the package is missing — verify output
            if (!out.contains("Events injected")) {
                throw ToolError("monkey 启动失败: ${out.lineSequence().lastOrNull()?.take(120)}")
            }
        }
        text("launched $pkg")
    } }

    // ---- 11. install ---------------------------------------------------------

    private fun toolInstall() = SyncToolSpecification(
        Tool("install_app", "安装 APK 到设备", null,
            schema(mapOf(
                "apk_path" to p("APK 文件本地路径"),
                "serial" to p("设备序列号，可省略"),
            ), listOf("apk_path")), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val apk = req.arguments()["apk_path"]?.toString() ?: return@handle err("missing apk_path")
        if (!java.io.File(apk).canRead()) return@handle err("APK 不存在或不可读: $apk")
        adb.run("-s", d, "install", "-r", apk).require()
        text("installed: $apk")
    } }

    // ---- 12. logs ------------------------------------------------------------

    private fun toolLogs() = SyncToolSpecification(
        Tool("logs", "读取 logcat（默认最近 100 行），可按包名过滤", null,
            schema(mapOf(
                "lines" to p("行数，默认 100", "integer", default = 100),
                "filter" to p("过滤关键词（如包名或 tag）"),
                "serial" to p("设备序列号，可省略"),
            )), null, null, null),
    ) { _, req -> handle {
        val d = dev(req)
        val n = (req.num("lines") ?: 100).coerceIn(1, 2000)
        val filter = req.arguments()["filter"]?.toString()
        val raw = adb.shell(d, "logcat", "-d", "-t", n.toString())
        val lines = if (filter != null) raw.lineSequence().filter { it.contains(filter) } else raw.lineSequence()
        text(lines.joinToString("\n").takeLast(30_000))
    } }
}
