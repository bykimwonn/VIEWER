# BT Documents

**Ultra-lightweight, blazing-fast, zero-ads Android document viewer & book reader.**
By **Bongani Tshuma** · **BT Company**

BT Documents opens PDFs, Word docs, spreadsheets, slides, EPUB books and plain text
instantly on low-RAM devices (tuned for phones like the Redmi 14C) — with **no ads, no
trackers, and no internet permission at all**. Everything is parsed locally with native
Android APIs and fast streaming XML/ZIP readers instead of multi-hundred-MB office engines.

---

## Highlights

- **View-only by default (instant launch).** Every document opens read-only; editing
  buffers are never initialized until you tap the edit icon. Global setting:
  *“Open documents in View Mode by default”* (ON).
- **Dedicated Reading Mode.** A bookshelf tab remembers your **exact page/scroll
  position** for every document (coalesced, throttled writes — never janks the UI).
- **Reader comfort HUD** (single tap on the center of the screen):
  - Themes: **Day · Sepia · Dark · AMOLED**
  - Typography: font size, line spacing, page margins (sliders)
  - In-app brightness (overrides system only while reading, one-tap reset to system)
  - Orientation lock: Auto / Portrait / Landscape
  - Reflow (mobile view) toggle, distraction-free fullscreen with tap-to-show HUD
- **Lightweight format engines:**
  | Format | Engine |
  |---|---|
  | PDF | Native `PdfRenderer` + LRU bitmap cache (1/8 heap, recycle-on-evict) + pinch zoom + vertical/horizontal scroll + page jumper |
  | DOCX | Streaming `ZipInputStream` + `XmlPullParser` (headings, marks, lists via `numbering.xml`, tables) |
  | ODT | Streaming `content.xml` parser |
  | RTF | Compact control-word converter |
  | XLSX | Workbook + shared-strings + worksheet parser → virtualized grid with sheet tabs |
  | CSV/TSV | Quote-aware streaming parser → virtualized grid |
  | PPTX | Slide-by-slide text/outline + lazily extracted embedded images |
  | EPUB | Container/OPF/NCX pass, chapters stream one at a time, book-wide search |
  | TXT/MD/JSON/XML | Charset-detected streaming readers (markdown → styled blocks) |
  | DOC/XLS/PPT (legacy) | Best-effort text recovery (no OLE/BIFF engine bundled) |
- **Home / Files tab** — recents with search, format filter chips (All · PDF · Word ·
  Sheets · Slides · Books), swipe-to-pin favorites, SAF multi-picker.
- **3-tab bottom navigation** — Files · Reading · Settings.
- **`ACTION_VIEW` intent filters** for PDF, DOCX/DOC/ODT/RTF, XLSX/XLS/CSV, PPTX/PPT,
  EPUB, TXT/MD/JSON/XML — BT Documents appears in the system *Open with…* menu
  (extension fallbacks included for providers with odd MIME types).
- **Edit Mode** (explicit toggle, clear Save button) for TXT, MD, JSON, XML, CSV and
  DOCX — DOCX save-back rewrites only paragraph text inside `word/document.xml`,
  preserving styles, numbering and media.
- **Search** with match counter and next/prev navigation across text documents and
  whole EPUBs (cross-chapter).
- **Performance** — all decode work on `Dispatchers.IO`, lazy page caching, virtualized
  grids, cold start target **< 1 s**, MVVM + StateFlow + DataStore.

## Privacy & footprint

- **No `INTERNET` permission** is declared — the app physically cannot phone home.
- No ad SDKs, no analytics, no login, no telemetry.
- Persistence is two tiny Preferences DataStore files (settings + reading progress) —
  no Room/KSP overhead.
- R8 minification + resource shrinking enabled for release builds.

## Architecture

```
app/src/main/java/com/btcompany/btdocuments/
├── BTApp.kt                  # Application + manual DI container
├── MainActivity.kt           # Single activity, ACTION_VIEW → OpenRequest
├── data/
│   ├── settings/             # SettingsRepository (Preferences DataStore)
│   ├── progress/             # ReadingProgressRepository (recents + positions + pins)
│   └── files/                # DocumentOpenBus (intent/tap → viewer hand-off)
├── domain/
│   ├── model/                # DocFormat, Block/Span content model, LoadedDocument
│   ├── router/               # DocumentRouter (extension/MIME → format)
│   ├── parser/               # Docx/Odt/Rtf/Xlsx/Csv/Pptx/Epub/Text/Legacy parsers
│   ├── loader/               # DocumentLoader (format → parser, Dispatchers.IO)
│   ├── pdf/                  # PdfSession + PdfPageCache (LRU, recycle-on-evict)
│   └── edit/                 # DocumentSaver (text write + DOCX zip rewrite)
├── util/                     # StreamUtil (charset detection, capped reads, zip helpers)
└── ui/
    ├── AppRoot.kt            # NavHost + bottom bar + intent routing
    ├── home/  reading/  settings/     # MVVM screens
    ├── theme/                # App theme + ReaderColors (Day/Sepia/Dark/AMOLED)
    └── viewer/               # ViewerScreen, PdfViewer, TextReader, SheetGrid,
                              # SlideViewer, ReaderHud, ViewerViewModel
```

## Building

Requirements: **Android Studio Ladybug+** (or JDK 17 + Android SDK 35).

```bash
./gradlew assembleDebug      # debug APK
./gradlew assembleRelease    # minified release (needs signing config)
```

- `minSdk 26`, `targetSdk 35`, Kotlin 2.1, Compose BOM 2024.12, Material 3.
- First Gradle run downloads the distribution declared in
  `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.9) and dependencies from
  `google()` + `mavenCentral()`.

## Known limitations (deliberate trade-offs)

- Legacy `.doc` / `.xls` / `.ppt` use best-effort text recovery (no binary OLE engine).
- DOCX editing keeps paragraph-level formatting; inline run styling collapses to the
  paragraph's first run on save.
- XLSX dates show the raw serial value (no styles engine bundled).
- Images outside the document archive (http sources) are never fetched — offline first.

---

© 2026 Bongani Tshuma · BT Company
