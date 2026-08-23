<div align="center">

# android-mcp

**Kotlin-native Android device automation MCP server — give your agent eyes and hands.**

Screenshots returned as real images (agents *see* the screen), token-efficient
UI trees, tap/swipe/type/keyevent, install & launch apps, read logcat —
over plain adb, on any real device or emulator.

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![MCP](https://img.shields.io/badge/MCP-SDK%202.0.1-3DDC84?style=flat-square)](https://github.com/modelcontextprotocol/java-sdk)
[![Java](https://img.shields.io/badge/JVM-17%2B-orange?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org)
[![License: MIT](https://img.shields.io/badge/License-MIT-3DDC84?style=flat-square)](LICENSE)

[English](README.md) · [简体中文](README.zh-CN.md)

</div>

---

## Why

There are a handful of Android/device MCP servers already — nearly all are
TypeScript/Python thin wrappers, several are abandoned, and most return giant
raw XML dumps that burn your context window. android-mcp takes a different
position:

1. **Agents can actually SEE** — `screenshot` returns a real PNG via MCP
   `ImageContent`, so multimodal agents inspect the screen directly instead of
   guessing from text dumps.
2. **Token-efficient UI trees** — `ui_describe` compacts the uiautomator dump
   into one line per interactive node with tap-ready coordinates:
   ```
   [3] TextView text="11.78" @(121,90)
   [4] TextView text="-0.70%" @(275,98) clickable
   ```
3. **Kotlin-native, zero deps beyond adb** — no Appium, no Node, no embedded
   drivers. If `adb devices` works, this works.
4. **Verified on a real device** — the e2e flow (launch app → screenshot →
   UI tree → tap) runs against live hardware, not just emulators.

## Tools

| Tool | What it does |
|---|---|
| `list_devices` | Connected devices + state |
| `screenshot` | **Returns real PNG** via MCP ImageContent |
| `ui_describe` | Compact interactive-node tree with coordinates |
| `ui_resolve` | Text/desc/id query → tap coordinates |
| `tap` / `swipe` / `type_text` / `keyevent` | Input actions (BACK/HOME/ENTER/…) |
| `current_app` | Foreground package + activity |
| `launch_app` / `install_app` | Start or install apps (monkey-launch output is verified — it lies with exit 0) |
| `logs` | logcat with line count + filter |

The recommended agent loop: `ui_describe` → `tap` / `ui_resolve` → `screenshot` to verify.

## Quick start

Requires: JDK 17+, adb (Android SDK platform-tools), a device with USB debugging.

```bash
git clone https://github.com/bayshier/android-mcp.git
cd android-mcp
./gradlew installDist
adb devices   # make sure your device shows up
```

**Claude Code**:

```bash
claude mcp add android-mcp -- build/install/android-mcp/bin/android-mcp
```

**Cursor** (`.cursor/mcp.json`):

```json
{
  "mcpServers": {
    "android-mcp": { "command": "build/install/android-mcp/bin/android-mcp" }
  }
}
```

Then ask your agent: *"打开设置，打开关于手机页面，截图给我看"* — and watch it
describe → tap → screenshot on its own.

## Architecture

```
MCP client ── stdio JSON-RPC ── MCP Java SDK 2.0
                                 │
                          AndroidTools (12 tools)
                                 │
                    AdbClient (process wrapper, auto-discovery:
                    ANDROID_HOME / ~/Library/Android/sdk / PATH)
                                 │
                    UiTreeParser (XML → compact node list)
```

## Verified

- E2E on a real OPPO device over raw stdio JSON-RPC: `list_devices` →
  `launch_app` → `screenshot` (100 KB PNG through ImageContent) →
  `ui_describe` (13 interactive nodes, correct text & coordinates)

## Roadmap

- [ ] Multi-device session stickiness
- [ ] `wait_for` — block until an element appears
- [ ] Screen recording (`screenrecord`) as video content
- [ ] HTTP (Streamable) transport

## License

[MIT](LICENSE) © [Easin](https://github.com/bayshier)
