# Microsoft Edge WebView2 Loader (Windows x64)

The bundled x64 WebView2Loader.dll is from the official
[Microsoft.Web.WebView2 SDK 1.0.2903.40](https://www.nuget.org/packages/Microsoft.Web.WebView2/1.0.2903.40),
entry `build/native/x64/WebView2Loader.dll`. The loader, license, and notices are
embedded in the generated executable. The SDK loader is not the Edge browser
or WebView2 Runtime.

Loader SHA-256: `462b36fd1be6ca9f7563466a89e57c41ef4a4def3e0a84fa885d203aea4a3aaf`.

The app requires the installed Evergreen WebView2 Runtime. See
[Microsoft's deployment documentation](https://learn.microsoft.com/microsoft-edge/webview2/concepts/distribution).
The saved-site mode needs a Runtime exposing ICoreWebView2_22, which supports
resource filters including document and worker requests. The launcher reports
a missing/outdated Runtime rather than launching a browser or downloading it.
The COM interface ordinals and IIDs in main_windows.go are from WebView2.h in
this same SDK. There is no remote-to-native bridge or system browser fallback.
