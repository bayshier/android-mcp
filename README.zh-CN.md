<div align="center">

# android-mcp

**Kotlin 原生的 Android 设备自动化 MCP 服务器 —— 给 Agent 眼睛和双手。**

截图以真实图片返回（Agent 能“看见”屏幕）、token 精简的 UI 树、点击/滑动/
输入/按键、安装与启动应用、读取 logcat——直接驱动 adb，真机模拟器皆可。

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![MCP](https://img.shields.io/badge/MCP-SDK%202.0.1-3DDC84?style=flat-square)](https://github.com/modelcontextprotocol/java-sdk)
[![Java](https://img.shields.io/badge/JVM-17%2B-orange?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org)
[![License: MIT](https://img.shields.io/badge/License-MIT-3DDC84?style=flat-square)](LICENSE)

[English](README.md) · [简体中文](README.zh-CN.md)

</div>

---

## 为什么

市面上已有一些 Android/设备类 MCP 服务器——但几乎全是 TS/Python 薄封装，
不少已弃坑，而且大多返回巨大的原始 XML，烧你的上下文窗口。android-mcp
的差异化定位：

1. **Agent 真的能“看见”**——`screenshot` 通过 MCP `ImageContent` 返回真实
   PNG，多模态 Agent 直接看屏幕，而不是靠文本猜测。
2. **token 精简的 UI 树**——`ui_describe` 把 uiautomator dump 压缩成每个
   可交互节点一行、带可直接点击的坐标：
   ```
   [3] TextView text="11.78" @(121,90)
   [4] TextView text="-0.70%" @(275,98) clickable
   ```
3. **Kotlin 原生、除了 adb 零依赖**——没有 Appium、没有 Node、没有内嵌
   驱动。`adb devices` 能用，它就能用。
4. **真机验证**——端到端流程（启动应用 → 截图 → UI 树 → 点击）在真实
   硬件上跑通，不只是模拟器。

## 工具

| 工具 | 功能 |
|---|---|
| `list_devices` | 列出连接设备及状态 |
| `screenshot` | **返回真实 PNG**（MCP ImageContent） |
| `ui_describe` | 精简可交互节点树（带坐标） |
| `ui_resolve` | 文本/描述/id 查询 → 点击坐标 |
| `tap` / `swipe` / `type_text` / `keyevent` | 输入操作（BACK/HOME/ENTER/…） |
| `current_app` | 前台包名 + Activity |
| `launch_app` / `install_app` | 启动/安装应用（校验 monkey 输出——它会用 exit 0 撒谎） |
| `logs` | logcat（行数 + 过滤） |

推荐的 Agent 循环：`ui_describe` → `tap` / `ui_resolve` → `screenshot` 验证。

## 快速开始

依赖：JDK 17+、adb（Android SDK platform-tools）、开了 USB 调试的设备。

```bash
git clone https://github.com/bayshier/android-mcp.git
cd android-mcp
./gradlew installDist
adb devices   # 确认设备在线
```

**Claude Code**：

```bash
claude mcp add android-mcp -- build/install/android-mcp/bin/android-mcp
```

**Cursor**（`.cursor/mcp.json`）：

```json
{
  "mcpServers": {
    "android-mcp": { "command": "build/install/android-mcp/bin/android-mcp" }
  }
}
```

然后对 Agent 说：*“打开设置，进到关于手机页面，截图给我看”*——看它自己
describe → tap → screenshot。

## 架构

```
MCP 客户端 ── stdio JSON-RPC ── MCP Java SDK 2.0
                                 │
                          AndroidTools（12 个工具）
                                 │
                    AdbClient（进程封装，自动发现：
                    ANDROID_HOME / ~/Library/Android/sdk / PATH）
                                 │
                    UiTreeParser（XML → 精简节点列表）
```

## 已验证

- 在真实 OPPO 设备上以原始 stdio JSON-RPC 端到端验证：`list_devices` →
  `launch_app` → `screenshot`（100KB PNG 经 ImageContent 透传）→
  `ui_describe`（13 个可交互节点，文本与坐标正确）

## 路线图

- [ ] 多设备会话粘性
- [ ] `wait_for`——阻塞等待元素出现
- [ ] 录屏（`screenrecord`）作为视频内容返回
- [ ] HTTP (Streamable) 传输

## 许可证

[MIT](LICENSE) © [Easin](https://github.com/bayshier)
