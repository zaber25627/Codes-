# NEXA CODE STUDIO — Architecture, Runtime & Setup Guide

NEXA CODE STUDIO is a native Kotlin + Jetpack Compose mobile web development IDE and Android packaging studio (`com.aistudio.nexacodestudio.kxmrpv`).

## Architecture Overview

- **UI Layer (`com.example.ui.*`)**: Material 3 Obsidian Dark (and optional Light) theme with 6 primary tabs (`Home`, `Projects`, `Editor`, `Preview`, `Tools`, `Settings`), adaptive `NavigationBar` / `NavigationRail`, and `BackHandler`-protected tool panels.
- **Code Editor (`assets/editor/*`)**: Offline CodeMirror-compatible WebView editor with syntax highlighting (PHP, HTML, CSS, JS, TS, JSX, TSX, JSON, SQL, XML, Markdown, Python), line numbers, code folding, auto-indent, bracket/tag pairing, autocomplete, find & replace, go-to-line, formatting, and undo/redo.
- **Live Preview & Local HTTP (`com.example.runtime.*`)**:
  - `LocalStaticHttpServer`: Loopback (`127.0.0.1`) HTTP server with MIME types, directory defaults, and live request/status traffic logging.
  - `PreviewScreen`: Hardened `WebView` that never launches camera intents or external browsers; file inputs route exclusively to SAF `OpenMultipleDocuments`.
- **Hybrid PHP 8.x Engine (`PhpRuntimeEngine.kt`)**:
  - Probes for a device-compatible bundled PHP binary (`libphp.so` / `filesDir/bin/php`) and executes real `php -S` / `php` CLI processes when present.
  - Supports an isolated Remote PHP 8.x HTTP Runner (`OkHttp`) configured in **Settings** (`phpRemoteEndpoint` + encrypted `php_runner_token`).
  - Never fakes PHP output inside WebView when neither binary nor remote runner is configured.
- **Developer Tools (`com.example.tools.*`)**:
  - **Database Studio (`SqliteManager`)**: Real on-device Android SQLite execution, `PRAGMA` schema/index/foreign-key inspection, SQL dump export, plus optional HTTPS SQL Bridge for MySQL/MariaDB/PostgreSQL.
  - **Git & GitHub (`GitEngine`)**: `.git`-compatible local repository init, status, diff, branching, commit snapshots, plus GitHub REST API v3 repo browsing, ZIP cloning, and file push (PAT stored in AES-256-GCM Vault).
  - **Terminal**: Multi-session scoped workspace shell supporting `ls`, `pwd`, `cat`, `php`, `git status`, `git log`, `json-format`, `html-check`, and `clear`.
  - **Design Studio**: Responsive HTML/CSS blocks, SVG snippets, CSS gradient/button/keyframe generators.
  - **AI Assistant (`AiAssistantRepository`)**: Built-in Gemini via **Firebase AI Logic** (`Firebase.ai` + App Check, zero client API key), plus optional user-provided OpenAI-compatible BYOK key stored in `EncryptedVault`.
  - **Deployment (`DeploymentEngine`)**: Real FTP/FTPS uploader and HTTPS hosting webhook ZIP deployer.
- **Module 23 APK & AAB Builder (`com.example.builder.*`)**:
  - `ProjectAnalyzer`: Static project scanner (+ optional Gemini structured compatibility check).
  - `SigningKeyManager`: Real 2048-bit RSA self-signed X.509 certificate & PKCS12/JKS keystore generator/validator (`KeyStore`).
  - `GradleProjectGenerator`: Pre-build QA validator, full Android Studio Gradle/Kotlin project generator (exported as `.zip` via SAF), and HTTPS Cloud Build Worker dispatcher.

## External Optional Endpoints

The core IDE (projects, editor, static HTTP preview, SQLite, local Git, Design Studio, keystore generation, and Gradle project export) works **100% offline with zero external credentials**.

Optional integrations configurable inside **Settings**:
1. **Remote PHP 8.x Runner**: Set an HTTPS endpoint implementing `GET /health`, `POST /execute`, and `POST /cli` (Bearer token in Encrypted Vault).
2. **Remote SQL Bridge**: Per-connection HTTPS SQL bridge URL for MySQL/MariaDB/PostgreSQL.
3. **GitHub PAT**: Personal Access Token in Encrypted Vault for cloning private repos and pushing commits.
4. **Module 23 Cloud Build Worker**: HTTPS worker URL accepting multipart `project.zip` + `config` JSON at `POST /builds` to compile signed APKs/AABs remotely.
5. **Firebase Cloud Sync & Built-in Gemini AI**: Provisioned via Firebase (`ai-studio-android-nexastud-97ee41a6-04b3-4920-acde-b40518cd6271`) with App Check and Google Sign-In (`CredentialManager`).

## Build & Verification Commands

```bash
gradle :app:compileDebugKotlin
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```
