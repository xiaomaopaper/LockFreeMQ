# LockFreeMQ（无锁队列）— ColorOS 17 全局无锁 MessageQueue 模块

基于实机 **ColorOS 17（Android 17 / API 37）** `framework.jar` 逆向分析打造的 LSPosed / Xposed 模块，采用 **ColorOS 17 流体圆角 + 悬浮胶囊导航栏** UI 风格。

## 核心原理（实机精准适配）

通过对 ColorOS 17 `/system/framework/framework.jar` 的类签名分析，Android 17 的 `android.os.MessageQueue` 同时内置了传统有锁队列（Legacy）与原生无锁并发队列（**DeliQueue**，基于 `VarHandle` + `MessageStack`），但系统默认通过 `USE_NEW_MESSAGEQUEUE`（AppCompat ChangeId，通常仅针对 `targetSdk >= 37`）控制开关。

本模块通过以下精准 Hook 实现全局强制开启：

1. **`MessageQueue.computeUseDeliQueue(boolean)`** → 强制返回 `true`
2. **`MessageQueue.setUseDeliQueue(boolean)`** → 拦截 `ActivityThread` 对旧版 App 传入的 `false`，在主线程 `Looper` 初始化前改写为 `true`
3. **`com.android.internal.hidden_from_bootclasspath.android.os.Flags.useConcurrentMessageQueueInApps()`** → 强制返回 `true`
4. **`MessageQueue.setSkipEpollWaitForZeroTimeout(long)`** → 启用零超时 Epoll 跳过优化，减少唤醒开销
5. **自动降级（Fallback）**：若在未内置 DeliQueue 的旧系统上运行，自动切换为轻量级降级优化 Hook，不引发崩溃
6. **应用排除列表（黑名单）**：针对部分使用反射直接访问 `MessageQueue.mMessages` 的旧版 App / APM SDK，可一键排除

## 功能一览

- **概览页**：实时显示 LSPosed 激活状态、`MessageQueue.getImplName()`（`DeliQueue` / `Legacy`）、系统版本与所有核心开关
- **排除列表**：自动扫描已安装应用并标注 `targetSdk`（高亮显示最受益的 `targetSdk < 37` 应用），一键加入/移出黑名单
- **底层诊断与压测**：反射探测 `sUseDeliQueue`、`mStack`、`MessageQueueExtImpl`、`USE_NEW_MESSAGEQUEUE` 等内部字段，并内置 **4 线程 × 10,000 消息** 实时并发压测

## 构建方式

### 方式一：Android Studio / 本地 Gradle
1. 用 Android Studio（Ladybug 或更新版本，JDK 17）打开 `LockFreeMQ` 目录。
2. 等待 Gradle 同步完成后，点击 **Build → Build APK(s)** 或运行：
   ```bash
   ./gradlew assembleDebug
   ```

### 方式二：GitHub Actions 云端自动编译
工程已内置 `.github/workflows/build.yml`，将本目录推送到 GitHub 仓库后，即可在 **Actions** 页面自动编译并下载 Debug / Release APK。

## 使用说明

1. 安装编译好的 APK。
2. 打开 **LSPosed Manager** → 启用 **无锁队列（LockFreeMQ）**。
3. 在作用域中勾选目标应用（可勾选系统框架 `android`、`com.android.systemui` 及任意第三方应用；若需查看本软件自身的激活与压测状态，也请确保本模块自身作用域已生效）。
4. 冷重启目标应用后即可生效；打开本 App 的 **诊断** 页可验证 `MessageQueue.getImplName()` 是否已变为 `DeliQueue`。
