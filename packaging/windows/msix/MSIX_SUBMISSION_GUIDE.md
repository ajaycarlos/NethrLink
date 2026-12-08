# Microsoft Store MSIX Packaging & Submission Guide

`scripts/build_windows.sh` populates `dist/windows/msix-staging/` with the complete Desktop Bridge (`runFullTrust`) MSIX layout:
- `nethrlink.exe` (statically linked x64 binary)
- `assets/` (bundled Inter & JetBrains Mono fonts + Nether Portal icons)
- `AppxManifest.xml` (configured with `internetClient`, `privateNetworkClientServer`, and `runFullTrust`)
- `Assets/` (`StoreLogo.png`, `Square44x44Logo.png`, `Square150x150Logo.png`, `Wide310x150Logo.png` + `@2x`/`@4x` scale variants)

## Creating & Signing the `.msix` / `.msixbundle` on Windows 10/11 SDK

1. Update `<Identity Publisher="CN=..." />` in `AppxManifest.xml` to match your Partner Center Publisher ID.
2. Pack the MSIX archive using Windows SDK `makeappx.exe`:
   ```powershell
   makeappx.exe pack /d dist\windows\msix-staging /p NethrLink_3.5.0.0_x64.msix /o
   ```
3. (Optional for sideloading; Partner Center re-signs Store submissions automatically):
   ```powershell
   signtool.exe sign /fd SHA256 /a /f YourCert.pfx NethrLink_3.5.0.0_x64.msix
   ```
4. Upload `NethrLink_3.5.0.0_x64.msix` (or an `msixbundle` combining `x64` and `x86` packages) in **Microsoft Partner Center -> Packages**, noting the `runFullTrust` restricted capability declaration (low-level `WH_MOUSE_LL` / `WH_KEYBOARD_LL` hooks and ADB USB integration).
