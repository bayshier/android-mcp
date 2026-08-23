package com.bayshier.androidmcp

import com.bayshier.androidmcp.server.AndroidTools
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper
import io.modelcontextprotocol.server.McpServer
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider
import tools.jackson.databind.json.JsonMapper

/**
 * android-mcp — Kotlin-native Android device automation MCP server.
 *
 * Give your AI agent eyes (screenshots as real images) and hands (tap/swipe/
 * type) on any adb-connected device or emulator.
 */
fun main() {
    val mapper = JacksonMcpJsonMapper(JsonMapper.builder().build())

    McpServer.sync(StdioServerTransportProvider(mapper))
        .serverInfo("android-mcp", "0.1.0")
        .instructions(
            "Android 设备自动化 MCP：截图（返回真实图片）、精简 UI 树、坐标点击/滑动/" +
                "输入、按键、安装/启动应用、读取 logcat。单设备时 serial 可省略。" +
                "典型循环：ui_describe → tap/ui_resolve → screenshot 验证。",
        )
        .tools(*AndroidTools.all().toTypedArray())
        .build()

    Runtime.getRuntime().addShutdownHook(Thread { })
}
