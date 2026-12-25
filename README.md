# 小游戏合集

Android 原生（Java）棋类、牌类与小游戏合集。完全离线、无广告、不收集任何数据。

| 版本 | 名称 | 说明 |
| --- | --- | --- |
| 完整版（本仓库） | 小游戏合集 | 四个外部强引擎，1–100% 强度滑条，仅 arm64-v8a，约 200 MB |
| 精简版 | 小游戏合集 精简版 | 内置 AI，体积小、全机型通用，随 Release 一同发布 |

## 下载

在 [Releases](../../releases/latest) 下载：

- `小游戏合集-1.0.0.apk`：完整版安装包（Android 5.0+，arm64-v8a）
- `小游戏合集-精简版-1.2.0.apk`：精简版安装包
- `小游戏合集-1.0.0-源码.zip` / `小游戏合集-精简版-1.2.0-源码.zip`：对应源码

APK 路径：`app/build/outputs/apk/debug/app-debug.apk`（构建后）。

## 内容

- **棋类**：五子棋、中国象棋、围棋、国际象棋、斗兽棋、跳棋、军棋
- **牌类**：斗地主（三人联机、叫抢地主、托管）
- **小游戏**：2048、扫雷、数独、数字华容道、俄罗斯方块、贪吃蛇、合成大西瓜
- **模式**：人机对战、双人同屏、局域网联机（自动发现 / 手动直连）；AI 胜率预测条、历史记录与回放、深色模式、中英双语

## 完整版强 AI

| 棋种 | 引擎 | 强度 |
| --- | --- | --- |
| 五子棋 | Rapfi | 1–100% |
| 中国象棋 | Pikafish | 1–100% |
| 国际象棋 | Stockfish | 1–100% |
| 围棋 | KataGo（tf2-b10c384） | 9 路 1–100%、13 路 1–50%、19 路 1–10% |

- 双人同屏 / 联机模式下，四个棋种在棋盘上方显示实时双色 AI 胜率条。
- 引擎启动失败或超时会自动回退到内置 AI，不会卡死。
- 引擎和权重全部离线运行，首次使用时从 assets 解压到应用私有目录。

## 构建

需要 JDK 11、Android SDK 33 与 Gradle 7.6+：

```bash
./gradlew assembleDebug
```

完整版构建约 200 MB，请保证 Gradle 堆内存不少于 2 GB（`gradle.properties` 已设置）。

## 目录

```
app/src/main/java/com/lean/board/
├── MainActivity.java / PlayActivity.java / SquareActivity.java   入口与对局页
├── WinRateBar.java          双色 AI 胜率条
├── engine/                  Rapfi / Pikafish / Stockfish / KataGo 引擎层
├── gomoku/ xiangqi/ board/  棋类规则、AI 与棋盘视图
├── ddz/ mini/ net/          斗地主、小游戏、局域网联机
└── HistoryStore.java 等     存档、设置、历史
app/src/main/jniLibs/arm64-v8a/   引擎二进制
app/src/main/assets/engines/      引擎权重与配置
```

## 第三方引擎

| 组件 | 许可证 | 源码 |
| --- | --- | --- |
| Rapfi | GPL-3.0 | https://github.com/dhbloo/rapfi |
| Pikafish | GPL-3.0 | https://github.com/official-pikafish/Pikafish |
| Stockfish | GPL-3.0 | https://github.com/official-stockfish/Stockfish |
| KataGo | MIT | https://github.com/lightvector/KataGo |

许可证全文见 `app/src/main/assets/licenses/`。分发 APK 时请遵守 GPL-3.0 的相应义务。

## License

本项目代码以 MIT 许可发布；第三方引擎遵循各自许可证。
