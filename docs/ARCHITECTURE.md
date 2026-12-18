# Architecture
Prompt → `AiEngine` (system prompt per workspace) → Claude stream → `FileProtocol.parse` → validate JSON/XML → up to 2 repair rounds → files written to the project folder → Room metadata.
Android builds: project ZIP → build server queue (one job at a time, 20 queued max, timeout, size cap) → Gradle → artifact download. On failure with auto-repair on, the log tail goes back to the AI engine, files are rewritten and the build retried (max 3 attempts).
Websites: `WorkerBundle` embeds `public/` into one ES module with optional `worker/index.js`; D1 is created from `schema.sql` only if present; deploy is verified by polling the URL.
Secrets: AES-GCM key in Android Keystore; ciphertext in private SharedPreferences; backup excluded.
