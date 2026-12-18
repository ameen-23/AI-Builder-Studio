# AI Builder Studio — Powered by Ameen

Android app (Kotlin, Jetpack Compose, Room), package `com.ameen.aibuilderstudio`, minSdk 26, targetSdk 35.
Four workspaces: **Website Builder**, **Android App Builder**, **File Maker**, **MOD Studio**, one shared AI engine,
Cloudflare hosting, and a remote build server. Home screen links to the [PrimeAPK Store](https://primeapk-store.primeapkstore.workers.dev/).

## Layout
| Path | What |
|---|---|
| `app/.../core` | Pure Kotlin, unit tested: AI file protocol, safe ZIP, DOCX/XLSX/PPTX writer+reader, binary manifest decoder, Worker bundler |
| `app/.../ai` | `AiProvider` interface, Claude streaming provider, `AiEngine` (plan, generate, validate JSON/XML, auto-repair) |
| `app/.../net` | Cloudflare REST client (Workers, D1, R2, custom domains, URL verification), build-server client |
| `app/.../engine` | PDF and file creation, MOD repackaging |
| `app/.../data` | Room: projects, file metadata, preferences, build and deployment records |
| `app/.../security` | Keystore-encrypted secret storage |
| `app/.../ui` | Compose screens and navigation |
| `build-server/` | Node job queue: APK/AAB builds, APK signing, Pages deploys. Timeouts, size limits, cleanup |
| `.github/workflows` | CI |

## Setup
1. Recommended for Android-only users: upload the extracted project to GitHub and enable Actions. The included workflow installs JDK 17, Android SDK 35 and Gradle 8.11.1, runs unit tests, builds the debug APK, and uploads it as a workflow artifact. To build locally, open the project in Android Studio with JDK 17 and Android SDK 35, or install Gradle 8.11.1 and run `gradle assembleDebug`. No Gradle wrapper is included.
2. In the app: Settings → paste your Claude API key. Keys are never in the source.
3. Cloudflare: create an API token (Workers Scripts: Edit, D1: Edit, Workers R2 Storage: Edit, Account Settings: Read; add Zone: Read and Workers Routes: Edit for custom domains, Cloudflare Pages: Edit for Pages). Save it in Settings, then Hosting Dashboard → Connect.
4. Build server: see `build-server/.env.example`. Run `docker build -t abs-build build-server`, then `docker run -p 8787:8787 --env-file build-server/.env abs-build`, and put HTTPS in front of it. Enter the URL and token in Settings.

## How honesty is enforced
* Deployments are saved `VERIFIED` only after the live URL returns HTTP 2xx/3xx; otherwise `UNVERIFIED` or `FAILED`.
* AI output that is cut off, or that still has invalid JSON/XML after two repair rounds, is rejected rather than saved.
* MOD Studio requires an ownership confirmation, never touches licence or security checks, and exports APKs unsigned; signing happens on your build server.

## Testing status (read this)
Verified in the delivery environment:
* `core` unit tests (16) compiled with kotlinc 2.0.21 and run with JUnit: pass.
* Generated DOCX/XLSX/PPTX open in python-docx, openpyxl, python-pptx and convert to PDF in LibreOffice.
* Generated Worker bundle executed under Node and served both a static page and an API route.
* `build-server` tests (7) pass: auth, job types, path traversal, size limit, failure handling.

**Not verified**: the Android Gradle build, Compose UI compilation, Room annotation processing and APK generation could not run because the delivery sandbox cannot reach Google/Maven. **No APK is included.** First build may reveal compile errors in the UI layer; run `gradle testDebugUnitTest assembleDebug` or push to GitHub and let CI do it. Also untested against live services: Claude API, Cloudflare API, Pages deploys, signing. The GitHub Actions workflow has been configured to quote the `on` key explicitly and install Android SDK 35 before building; a successful Android build still needs to be confirmed by running that workflow.

## Known limits
* Website preview is frontend only; `worker/` code and D1 run only after deploying.
* Workers deployment embeds static files in the Worker (7 MB limit); use Pages for larger sites.
* Rollback redeploys the saved files; D1 data is not rolled back.
* APK editing: compiled XML/resources are binary. Edit source ZIPs for layout/theme changes; the manifest of an APK is viewable, not editable.
* Pages deploy sends your Cloudflare token to your own build server over HTTPS.
