# UI Hierarchy Inspector (Android)

Pick any installed app → open it → its accessibility UI tree is captured and saved as JSON → view / download / share from inside the app.

## Get the APK (GitHub Actions)
1. Create a new GitHub repo and upload everything in this folder (keep `.github/workflows/build-apk.yml`).
2. Go to **Actions → Build APK → Run workflow** (it also runs on every push to `main`).
3. When it finishes, open the run → **Artifacts → UiHierarchyInspector-debug-apk** → download, unzip, copy `app-debug.apk` to the phone and install (allow "install unknown apps").

## Use
1. Open the app → **Enable accessibility service**. On Android 13+ for sideloaded APKs: Settings → Apps → UI Hierarchy Inspector → ⋮ → **Allow restricted settings**, then Accessibility → UI Hierarchy Inspector → ON.
2. Tap an app in the list (it becomes the *target*).
3. Open the target app and use it. Captures are saved automatically when the screen changes (deduplicated). A floating button appears over the target app for manual capture (drag it anywhere) – use it for dialogs, menus, bottom sheets, keyboards-open states, etc.
4. Back in the inspector: **Target captures** → tap to view, ⋮ for Download (.json, via the system "Save to…" picker) / Share / Delete. Toolbar menu: download or share everything as a ZIP.

## JSON schema (schemaVersion 1)
```
{
  "schemaVersion": 1, "capturedAt": "ISO-8601", "capturedAtMillis": 0,
  "trigger": "manual | window_state_changed | content_changed | scrolled",
  "activity": "last window class reported by the app" ,
  "app":    { "package", "label", "versionName", "versionCode" },
  "device": { "manufacturer", "model", "androidRelease", "sdkInt", "locale", "screen": {widthPx,heightPx,densityDpi,orientation} },
  "stats":  { "nodeCount", "maxDepth", "windowCount", "truncated", "includeInvisible" },
  "contentHash": "sha1 of windows (used for de-duplication)",
  "windows": [ { "id","type","layer","title","active","focused","bounds":{...}, "root": NODE } ]
}
NODE = { "path":"0.2.1", "depth", "class", "resourceId", "text", "contentDescription",
         "hintText?", "stateDescription?", "paneTitle?", "tooltipText?", "error?", "roleDescription?",
         "bounds":{left,top,right,bottom,width,height,centerX,centerY},
         "state":{visibleToUser,enabled,clickable,longClickable,focusable,focused,checkable,checked,selected,scrollable,editable,password,...},
         "actions":["CLICK","SCROLL_FORWARD",...],
         "collection?","collectionItem?","range?","inputType?","maxTextLength?","textSelection?",
         "childCount", "children":[NODE...] }
```
Files live in the app's private storage at `files/snapshots/<package>/<millis>_<nodeCount>.json`.

## Scenarios covered / limits
* Multiple windows of the same app (dialogs, popups, split-screen, PiP) → each is a separate entry in `windows`; keyboard/system UI are excluded.
* Password fields are always masked (`[MASKED_PASSWORD]`).
* Android 14 "accessibility data sensitive" views are readable (service is declared `isAccessibilityTool`).
* Huge trees are capped at 8000 nodes / depth 100 (`stats.truncated` tells you).
* Scrolling lists only expose the rows currently materialised by the app – scroll and capture again (auto-capture does this for you).
* WebView / Flutter / Compose are readable; Compose test tags show up as `resourceId` only if the app enables `testTagsAsResourceId`.
* Games / Unity / canvas-only UIs expose almost no nodes – nothing the service can do.
* `FLAG_SECURE` apps (banking etc.) still expose nodes (only screenshots are blocked); some apps deliberately hide nodes from accessibility services.
* Max 300 captures kept per app (oldest are pruned).
* Some OEMs (Xiaomi, Oppo, Vivo, Samsung…) kill accessibility services – set the app to "No restrictions"/"Auto-start" in battery settings if the service turns itself off.
* Only apps with a launcher icon are listed.
