# ArcFlow — Fast Material You Archive Manager for Android

ArcFlow is a high-performance native Android file and archive manager inspired by ZArchiver, designed with **Google Material 3 (Material You) Dynamic Color** and real multi-threaded I/O optimizations.

## Performance & Architecture Optimizations
- **Multi-threaded ZIP Extraction**: Uses random-access `ZipFile` central directory reads across a bounded coroutine pool (`Dispatchers.IO.limitedParallelism(workers)`), eliminating sequential `ZipInputStream` bottlenecks. Each parallel worker holds its own `ZipFile` handle to avoid internal lock contention.
- **Lock-Free Buffer Pool (`BufferPool`)**: Reuses configurable 64 KB – 1 MB byte arrays across extraction, compression, and hashing tasks to minimize GC pauses.
- **Directory Creation Cache**: Tracks created parent directories in a `ConcurrentHashMap` set to eliminate redundant `mkdirs()` syscalls.
- **NIO Directory Scanning & Zero-Copy Transfers**: Uses `Files.newDirectoryStream` + `BasicFileAttributes`, an `LruCache` for child counts, and `FileChannel.transferTo` for fast local file copies.
- **Single-Pass Checksums**: Computes `CRC32`, `MD5`, and `SHA-256` simultaneously in a single read pass.
- **Throttled Progress Telemetry**: Emits live speed (`MB/s`), peak throughput, rolling sparkline points, and ETA at ~65 ms intervals so Jetpack Compose stays silky smooth.
- **Security Guards**: Built-in **Zip Slip** canonical path traversal defense and **Zip Bomb** compression ratio guard.
- **On-Device Speed Benchmark**: Run a real 12 MB comparison inside **Settings** between single-threaded 8 KB extraction and ArcFlow's tuned parallel pooled engine.

## Supported Archive Formats
- **Read / Extract / Test**: `ZIP`, `APK`, `JAR`, `AAB`, `CBZ`, `7Z`, `TAR`, `TAR.GZ` / `TGZ`, `TAR.BZ2` / `TBZ2`, `TAR.XZ` / `TXZ`, `GZ`, `BZ2`, `XZ`
- **Create**: `ZIP` (with optional **AES-256** encryption & split volumes), `7Z`, `TAR.GZ`, `TAR.XZ`, `TAR.BZ2`, `TAR`

## Material You UI (Google Style)
- **Dynamic Color** on Android 12+ (`dynamicLightColorScheme` / `dynamicDarkColorScheme`) with Google-style tonal fallback palette on Android 8–11.
- Toggleable **System / Light / Dark** themes and **Pure Black AMOLED** mode.
- Edge-to-edge layout, expressive rounded shapes, pill search bar, breadcrumb navigation, List/Grid toggle, contextual selection bar, and live Canvas MB/s sparklines.
- First-launch **ArcFlow Workspace** demo folder with real sample `.zip` and `.tar.gz` archives so you can test immediately even before granting All Files Access.

## Build & Run
Open `/home/antigravity/ArcFlow` in Android Studio (JDK 17 / Android SDK 35) or build from CLI:

```bash
gradle testDebugUnitTest assembleDebug
```
