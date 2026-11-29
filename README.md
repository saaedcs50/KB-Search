# KB Search — Offline Arabic Knowledge-Base Search (Android)

**KB Search** is a native Kotlin + Jetpack Compose Android application designed for searching large Arabic (Egyptian dialect) YouTube transcript SQLite knowledge bases **100% offline** on a phone (tested for one-hand use on large OLED screens like Samsung Note20).

- **100% Free & Offline**: Zero cloud dependencies, zero login, zero analytics, zero `INTERNET` permission in `AndroidManifest.xml` (YouTube links open externally via `Intent.ACTION_VIEW`).
- **Guaranteed On-Device FTS5**: Bundles Jetpack's `androidx.sqlite:sqlite-bundled` (`BundledSQLiteDriver`) so SQLite FTS5 + `bm25()` works identically across every Android OEM/device.
- **Strict Source Fidelity**: Never modifies `text_original` and never invents end timestamps, IDs, quotes, or URLs.

---

## 1. Supported SQLite Schema

### Recommended Full Schema
```sql
CREATE TABLE videos (
    video_id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    channel TEXT,
    youtube_url TEXT
);

CREATE TABLE segments (
    segment_id TEXT PRIMARY KEY,
    video_id TEXT NOT NULL,
    text_original TEXT NOT NULL,       -- Displayed verbatim (never modified)
    start_seconds REAL,                -- Also accepts start_sec / start_time / start_timestamp / start
    timestamp TEXT,                    -- Optional formatted start timestamp (exact start only; no end timestamp invented)
    youtube_timestamp_url TEXT
);

CREATE TABLE retrieval_chunks (
    chunk_id TEXT PRIMARY KEY,
    video_id TEXT NOT NULL,
    segment_ids_json TEXT NOT NULL,    -- Also accepts segment_ids / segments / seg_ids (JSON array '["seg_1","seg_2"]' or CSV)
    search_text TEXT NOT NULL          -- Normalized Arabic text for retrieval
);

-- Stored-content FTS5 virtual table (REQUIRED; external/contentless FTS5 is detected and reported cleanly)
CREATE VIRTUAL TABLE chunks_fts USING fts5(
    chunk_id UNINDEXED,
    video_id UNINDEXED,
    search_text,
    tokenize='unicode61'
);
```

### Generic Auto-Detection & Fallback Behavior
- **FTS5 Auto-Detection**: Inspects `sqlite_master` for `USING fts5` virtual tables, prioritizing `chunks_fts`, then `segments_fts`, then any other stored-content FTS5 table.
- **Chunk → Segment Expansion**: Hits in `chunks_fts` join `retrieval_chunks` -> `segments` (+ `videos` if present), expanding each matched chunk into its original segments with exact timestamps and links, deduplicated by `segment_id`.
- **Missing Optional Tables**: If `videos`, `segments`, or `retrieval_chunks` are absent, the app still searches the detected FTS5 table and displays all non-empty text columns cleanly.
- **Unsupported External / Contentless FTS5**: If a virtual table uses `content=...` or `content=''`, the app detects it at inspection/search time and displays a clear unsupported warning instead of crashing.

---

## 2. How to Add New Series (On-Device, No Computer Required)

Open the side drawer → **Knowledge Bases (قواعد المعرفة)** → **Import (`.sqlite` / `.db` / `.zip`)**:

1. **Direct SQLite file (`.sqlite` / `.db`)**: Selected via Android Storage Access Framework (SAF) and streamed into app storage so the next launch opens straight into Search.
2. **ZIP containing a SQLite database (`.zip`)**: Extracted directly on-device via streaming `ZipInputStream` — no manual unzipping needed.
3. **Raw Series Bundle (`.zip` with JSONL + CSV)**: Drop a ZIP containing:
   - `video_manifest.csv` (`video_id,title,channel,youtube_url`)
   - `segments.jsonl` (`{"segment_id","video_id","text_original","start_sec","youtube_timestamp_url"}`)
   - `retrieval_chunks.jsonl` (`{"chunk_id","video_id","segment_ids","search_text"}`)
   KB Search builds the SQLite tables and stored-content FTS5 (`chunks_fts` + `segments_fts`) directly on your phone in batched transactions!
4. **Multi-Series Search**: Tap the KB pill at the top of Search to switch to any imported series or select **All Series (كل السلاسل)** to search across all saved knowledge bases simultaneously (each card displays its series badge).
5. **Forget Saved Database**: Tap **Forget saved database** on any KB card to remove the app's local copy without touching your original file.

---

## 3. Limits & Honest Technical Notes

- **Large Databases (Up to ~150 MB)**: Imports stream using 64 KB buffers on `Dispatchers.IO` with live progress updates and explicit `OutOfMemoryError` error handling. Ensure at least ~2× the database file size of free internal storage during import.
- **Dense Semantic Search (`.npy` + RRF K=60) — Feature-Flagged**:
  - Enable in **Settings → Future-Ready (Feature Flags)**.
  - Includes a lazy `RandomAccessFile` NumPy `.npy` (`float16` & `float32`) reader, exact cosine similarity top-K, and weighted Reciprocal Rank Fusion (`K = 60`).
  - **Honest limitation on live query encoding**: Running a multilingual Arabic sentence-embedding neural model (500 MB–2 GB of model weights) inside a lightweight offline APK is impractical without external model downloads.
  - **Free On-Device Alternatives Built In**:
    1. Load a precomputed query vector (`.npy` or `.json`) from phone storage.
    2. Tap **Similar (مشابه)** on any search result card to find semantically similar chunks using that chunk's existing vector inside your attached `.npy` file.

---

## 4. Bundled Sample Database

The app ships with `app/src/main/assets/sample_seerah_kb.sqlite` pre-loaded automatically on first launch:
- **3 videos** (Seerah lessons in Egyptian-dialect commentary)
- **30 segments** with exact start timestamps and YouTube timestamp URLs
- **12 retrieval chunks**
- **Stored-content `chunks_fts`** FTS5 table

---

## 5. Manual Test Checklist

### Core Search & Arabic Normalization
- [ ] Launch app fresh in Airplane Mode → opens directly to Search in Arabic RTL with OLED dark theme and pre-loaded sample Seerah DB.
- [ ] Search `مكه` (no ta marbuta) → matches `مكة` and highlights `مكة` inside unmodified `text_original`.
- [ ] Search `غار حراء` with diacritic-heavy passages (`يتفكَّر`, `التحنُّث`) → matches and highlights accurately without mutating source text.
- [ ] Toggle **AND / OR** and test `"أبو بكر"` quoted phrase search.
- [ ] Tap **Load More** when results exceed default page size (set page size to `10` in Settings to verify easily on the sample DB).
- [ ] Tap **YouTube** button on a result card → opens external browser/YouTube app at exact start timestamp.
- [ ] Test **Copy text**, **Copy link**, and **Share** actions.

### KB Management & Multi-Series
- [ ] Import a `.sqlite`, `.db`, or `.zip` containing a `.sqlite` via SAF → progress bar updates, counts appear, persists after killing and relaunching the app.
- [ ] Import a second series → switch between single KB and **All Series**, verify series badge appears on results.
- [ ] Test **Forget saved database** → removes local copy; test **Restore Sample Arabic DB**.
- [ ] Test an external/contentless FTS5 SQLite file → displays clear unsupported banner without crashing.

### Video Browser, Favorites, Collections & Script Builder
- [ ] Open **Video Browser** → filter video titles, open a lesson, read all 10 segments in chronological order with exact start timestamps.
- [ ] Save favorites, add personal notes, create a collection ("Topic"), assign segments, and export to **Markdown**, **CSV**, and **JSON** verifying `segment_id`, video title, start timestamp, and exact YouTube URL are present.
- [ ] Add segments to **Script Builder**, add a section heading, reorder up/down, and export Markdown/JSON outline.

### Review Modes
- [ ] **Topic Review Mode**: Import a `.jsonl` or `.csv` topics file → verify cards show title, core question, main idea, hook, status badge, and resolved cited segments; mark Approve / Needs Edit / Reject + note; export `topic_id,decision,note` CSV.
- [ ] **Gold-Set Review Mode**: Import `gold_set_review.csv` → rate candidates `2`, `1`, `0`; filter Unrated; export completed CSV verifying identical original columns.

### Settings, Stats & Experimental Flags
- [ ] Switch Language between Arabic (RTL) and English (LTR), switch Theme between OLED Dark and Light, and adjust Transcript Font Size.
- [ ] Open **Stats & History** → verify counts, tap a previous search query to re-run, test **Clear history**.
- [ ] Enable **Semantic & Hybrid Search** flag in Settings → attach `.npy` float16 + metadata JSON/CSV on a KB and test Dense / Hybrid RRF search.


## Importing Seerah Closeout v1.0.0 Review Files

In Topic Review, import `topics/topic_review_master.jsonl` for the 150 Seerah candidates. Import `supplemental_political/supplemental_topics.jsonl` separately for the two political topics. The combined `topics_human_review/review_decisions.csv` is also supported; its `scope` field is retained and the screen provides separate Seerah, Political, and All filters.

The importer reads `auto_status`, `scope`, `cluster`, `unique_segment_ids`, `references`, `status_reason`, `low_confidence`, `possible_duplicate_with`, `editorial_angle`, `reel_value`, `human_decision`, and `human_note`. Reference quotes, timestamps, video IDs, and YouTube links are preserved as inline fallbacks while Segment IDs are resolved against locally imported knowledge bases.

Topic-decision CSV exports retain scope, original status, and cited Segment IDs for round-trip import. Room schema migration 1→2 preserves existing decisions, notes, favorites, collections, and script items; destructive migration is disabled.
