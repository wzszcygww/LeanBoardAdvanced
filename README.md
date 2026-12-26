# 小游戏合集

Android 原生（Java）棋类、牌类与小游戏合集。离线运行、无广告、不收集数据。

| 版本 | 名称 | 说明 |
| --- | --- | --- |
| 完整版（本仓库） | 小游戏合集 | 内置四个强 AI 引擎，1–100% 强度滑条，arm64-v8a，约 200 MB |
| 精简版 | 小游戏合集 精简版 | 内置轻量 AI，体积小，随 Release 发布 |

## 下载

在 [Releases](../../releases/latest) 下载：

- `MiniGames-1.0.1.apk`：完整版（Android 5.0+，arm64-v8a）
- `MiniGames-Lite-1.2.0.apk`：精简版
- `MiniGames-1.0.1-src.zip` / `MiniGames-Lite-1.2.0-src.zip`：对应源码

## 内容

- **棋类**：五子棋、中国象棋、围棋、国际象棋、斗兽棋、跳棋、军棋
- **牌类**：斗地主（三人联机、叫抢地主、托管、记分）
- **小游戏**：2048、扫雷、数独、数字华容道、俄罗斯方块、贪吃蛇、合成大西瓜
- **功能**：人机、双人同屏、局域网联机；AI 胜率条、历史筛选与回放、深色模式、中英双语

## 强 AI

| 棋种 | 引擎 | 强度 |
| --- | --- | --- |
| 五子棋 | Rapfi | 1–100% |
| 中国象棋 | Pikafish | 1–100% |
| 国际象棋 | Stockfish | 1–100% |
| 围棋 | KataGo（tf2-b10c384） | 9 / 13 / 19 路均 1–100% |

- 双人同屏与联机模式在棋盘上方显示实时双色 AI 胜率条（可在设置关闭）。
- 难度曲线与公式见 App 内「关于」页；引擎失败会自动回退到内置 AI。
- 引擎与权重完全离线，首次使用时从 assets 解压到应用私有目录。

## 构建

需要 JDK 11、Android SDK 33 与 Gradle 7.6+：

```bash
./gradlew assembleDebug
```

完整版构建约 200 MB，Gradle 堆内存建议不少于 2 GB。

## 第三方引擎

| 组件 | 许可证 | 源码 |
| --- | --- | --- |
| Rapfi | GPL-3.0 | https://github.com/dhbloo/rapfi |
| Pikafish | GPL-3.0 | https://github.com/official-pikafish/Pikafish |
| Stockfish | GPL-3.0 | https://github.com/official-stockfish/Stockfish |
| KataGo | MIT | https://github.com/lightvector/KataGo |

许可证全文见 `app/src/main/assets/licenses/`。分发 APK 时请遵守 GPL-3.0 相应义务。

本项目代码以 MIT 许可发布；第三方引擎遵循各自许可证。