# 第三方组件与许可

[拾记许可协议](../LICENSE)仅覆盖原作者或贡献者有权按该协议许可的部分。第三方组件保留自己的版权、许可及使用条款。下表用于定位主要直接依赖及构建工具，详细版本见 [应用依赖](../app/build.gradle.kts)与[构建配置](../build.gradle.kts)。

| 组件 | 用途 | 适用条款或来源 |
| --- | --- | --- |
| Kotlin、kotlinx.coroutines | 编译、运行时和异步任务 | [Kotlin](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt)、[Coroutines](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt) 和 [Apache-2.0 正文](licenses/Apache-2.0.txt) |
| AndroidX、Jetpack Compose、Material 3 | 界面、生命周期和系统适配 | [AndroidX](https://github.com/androidx/androidx) 与 [Apache-2.0 正文](licenses/Apache-2.0.txt) |
| Google ML Kit 中文文字识别 16.0.1 | 设备端识字与中文模型 | [ML Kit 服务条款与隐私说明](https://developers.google.com/ml-kit/terms) |
| Shizuku API 与 Provider 13.1.5 | 连接用户可选的 Shizuku 服务 | Copyright (c) 2021 RikkaW · [MIT 授权原文](licenses/Shizuku-API-MIT.txt) · [上游项目](https://github.com/RikkaApps/Shizuku-API) |
| Gradle Wrapper 与 Android Gradle Plugin | 构建工具 | [Gradle](https://github.com/gradle/gradle) 与 [Apache-2.0 正文](licenses/Apache-2.0.txt) |
| JUnit 4.13.2 | 本地测试 | [Eclipse Public License 1.0](https://www.eclipse.org/legal/epl-v10.html) |

## 设备端文字识别

拾记随通用安装包提供中文文字识别模型。根据 [Google 的说明](https://developers.google.com/ml-kit/terms)，ML Kit 在设备端处理图像与识别结果，SDK 仍可能请求更新或兼容性信息，并向 Google 发送性能和使用指标。拾记提供的云端 AI 补全是独立选项，默认关闭，开启前请查看服务提供方的条款。

## 重新构建和分发

- 在项目根目录运行 `sh ./gradlew :app:dependencies --configuration releaseRuntimeClasspath` 可检查正式包的传递依赖。Windows 使用 `.\gradlew.bat`。
- 修改依赖或重新打包时，请按实际版本复查许可、署名、模型分发以及数据披露要求。不要把第三方组件或模型的权利归入拾记的自有许可。
- 第三方应用和服务名称用于说明识别场景和配置项。拾记与这些应用之间没有由此产生的官方合作或背书关系。
