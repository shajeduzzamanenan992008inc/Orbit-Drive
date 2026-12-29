# Security Policy

## Reporting a Vulnerability

Please do **not** open a public GitHub issue for security vulnerabilities, leaked tokens, or permission-bypass reports. Report issues privately to the repository maintainer via GitHub Security Advisories or private contact channels.

## Security Model & Defaults

- **No hardcoded secrets**: Never commit API keys, bearer tokens, `.env` files, or release keystores. Release signing uses environment variables (`ORBITDRIVE_KEYSTORE_PATH`, `ORBITDRIVE_KEYSTORE_PASSWORD`, `ORBITDRIVE_KEY_ALIAS`, `ORBITDRIVE_KEY_PASSWORD`).
- **Loopback MCP bridge**: The local MCP server (`McpServer.kt`) binds to `127.0.0.1:8789` and requires a bearer token.
- **Confirmation staging**: Sensitive actions (calls, SMS, WhatsApp messages, file deletion) are designed to stage user confirmation rather than execute silently.
- **Safe default build configuration**: `app/build.gradle.kts` ships with `ALLOW_DYNAMIC_SO_DOWNLOAD = false` and `ENABLE_SCREEN_CONTROL = false`.
- **Backup & network policy**: `app/src/main/AndroidManifest.xml` sets `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, and references `@xml/network_security_config`.

## Scope Note

The `app/src/sideload/` directory contains an alternate manifest from the earlier multi-flavor setup and is not active in the current single-variant Gradle configuration.
