# M-Scan by Mey Astra

**Scan. Organize. Understand.**

M-Scan is a native Kotlin + Jetpack Compose Android application for document scanning, on-device OCR text extraction, PDF creation and editing, local library management, and cryptographically verified GitHub Release updates.

- **Package / Application ID:** `com.meyastra.mscan`
- **Recommended GitHub Repository Name:** `m-scan-android` (e.g. `https://github.com/meyastra/m-scan-android`)
- **Minimum Android Version:** Android 8.0 (API 26)

---

## Core Capabilities

1. **CameraX Document Scanner** — Live preview, luminance-based document edge detection, stability auto-capture, flash toggle, camera switching, tap-to-focus, exposure slider, Android Photo Picker gallery import, perspective crop, rotation, shadow removal, brightness/contrast, 4 document filters (Original, Enhanced, Grayscale, B&W), multi-page reordering, and export to PDF, JPG, or PNG.
2. **PDF Studio & Reader** — Pinch-to-zoom PDF reader, page thumbnails, full-screen view, Images-to-PDF, Text-to-PDF, Merge PDF, Split/Extract pages, Rotate/Reorder/Delete pages, touch-drawn E-Signature, Watermarks, Text Annotations, Page Numbers, Compress PDF, and PDF-to-Images export (with `%PDF-` + `PdfRenderer` validation on every export).
3. **On-Device OCR (Google ML Kit)** — Offline Latin/English text recognition preserving paragraph blocks, editable text, TXT export, and full-text Room search indexing. Includes an honest language availability indicator (Khmer is not supported by Google ML Kit v2 and is transparently labeled as planned for Tesseract `khm.traineddata`).
4. **Local File Manager & Global Search** — Room + DataStore local-first architecture, folders with live size/file stats, favorites, Trash with restore, grid/list layout, multi-select bulk actions, SAF import/export, and global search across file names, folders, and OCR text.
5. **Verified In-App GitHub Release Updater** — Queries `GET https://api.github.com/repos/{OWNER}/{REPO}/releases/latest` directly inside the app (no browser redirect), parses semantic versions (`1.0.0`, `1.0.1`, `1.1.0`, `2.0.0`), downloads the `.apk` and `.sha256.txt` release assets, and verifies **all 4 security checks** before enabling **Install update**:
   - File size matches GitHub Release metadata
   - SHA-256 digest matches release `.sha256.txt` checksum
   - APK package ID matches `com.meyastra.mscan`
   - APK signing certificate matches the installed app's signing key

---

## GitHub Release Pipeline Setup (Permanent Signing Key)

> **CRITICAL:** Generate ONE permanent upload/release keystore and back it up securely outside Git (e.g., encrypted password manager). **Never commit `.jks` files or passwords to Git.** If you lose or change your signing key, Android will refuse to install future APKs over existing installations.

### 1. Create Your GitHub Repository

Create a repository named **`m-scan-android`** (or update `GITHUB_OWNER` and `GITHUB_REPO` in `app/build.gradle.kts` and in M-Scan **Profile → App Updates → Configure**).

```bash
git init
git add .
git commit -m "Initial M-Scan v1.0.0 release"
git branch -M main
git remote add origin https://github.com/<YOUR_GITHUB_USERNAME>/m-scan-android.git
git push -u origin main
```

### 2. Generate Your Permanent Release Keystore (Once)

```bash
keytool -genkeypair -v \
  -keystore mscan-release.jks \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -alias upload
```

Encode the keystore to Base64 (single line):

```bash
# Linux / macOS
base64 -w 0 mscan-release.jks > keystore.b64
# macOS (if -w is unavailable):
base64 -i mscan-release.jks | tr -d '\n' > keystore.b64
```

### 3. Add GitHub Actions Secrets

In your GitHub repository, navigate to **Settings → Secrets and variables → Actions → New repository secret** and add all four secrets:

| Secret Name | Value |
| :--- | :--- |
| `ANDROID_KEYSTORE_BASE64` | Contents of `keystore.b64` |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | `upload` (or the alias you chose above) |
| `ANDROID_KEY_PASSWORD` | Key password |

Delete `keystore.b64` from your local workspace after saving the secrets, and keep `mscan-release.jks` backed up offline.

### 4. Publish a New Release

1. Update `versionCode` and `versionName` in `app/build.gradle.kts` (e.g., `versionCode = 2`, `versionName = "1.0.1"`).
2. Commit and push to `main`.
3. Create and push a matching semantic version tag:

```bash
git tag v1.0.1
git push origin v1.0.1
```

GitHub Actions (`.github/workflows/android-release.yml`) will automatically:
1. Run unit + Robolectric tests (`./gradlew :app:testDebugUnitTest`) and Android Lint.
2. Build and sign the release APK using your GitHub Secrets.
3. Verify the APK signature with `apksigner verify`.
4. Generate `M-Scan-v1.0.1-sha256.txt`.
5. Publish the GitHub Release attaching `M-Scan-v1.0.1.apk` and `M-Scan-v1.0.1-sha256.txt`.

Existing installations of M-Scan `v1.0.0` will detect `v1.0.1`, download the APK, pass all 4 pre-install verification checks, and hand off cleanly to Android's Package Installer.

---

## Running Local Tests

```bash
./gradlew :app:testDebugUnitTest
```
