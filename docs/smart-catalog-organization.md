# CineLume — Smart Catalog Organization

Base: cf940276f7744dd1fb7b5c0d9237885eb28573f5 (Smart Quality, Google AI Studio). Reference behavior: Meu IPTV Plus HomeFeedPlan / HomeCategorySearch at 669ba6e9b2e3869aba0aa1f4fc846d38e98a18de. No visual components copied from that project.

## Implemented
- Separate provider category labels from TMDB genres in domain model and Room v6. Migration 5→6 adds a nullable column; prior cache uses legacy genre values until the next valid source refresh. New Xtream series entries store the provider category independently. No destructive migration added.
- Full list of imported categories, typed labels in mixed catalog, accent/case-insensitive search and deduplication, alphabetical presentation, searchable index using CineLume controls. Keep existing chips, hero, cards, themes and navigation structure.
- Category selection exposes complete type-specific rails, including when a Home rail is hidden. Hero and search obey the selected type/category; switching types resets stale selection. Remove hard limit of 120 search matches (existing LazyColumn renders results lazily; not database pagination).
- Deduplicate visible editorial pages and genre previews; do not remove titles from independent favorites, resume or catalog rails. Keep personal rails separate, hide empty sections, exclude live channels from VOD resume rail.
- Remove misleading recent flags without known addition timestamps; Xtream series last_modified is not an addition date. Release section uses current/previous release year, no fallback to arbitrary catalog.
- Kids filter no longer falls back to the full catalog when all titles are excluded.
- Version code 8, package unchanged. No playback/authentication or TMDB transport changes.

## Validation and limits
13 standalone Kotlin checks compiled and passed against actual domain and grouper code with lightweight stubs for Android annotations, resource IDs and Compose Color; includes 100,000 synthetic items and 500 categories, category filtering and four movie variants. Five JUnit regression methods added but Gradle/Android SDK unavailable in this environment. Room migration, Compose UI, D-pad, installation and actual source playback still need Android verification. The existing Xtream ingest caps (15,000 live/VOD each, 8,000 series) remain; category browser exposes all imported categories, not entries beyond those caps. No stable-ID migration or cross-header Xtream series version unification was attempted; those need separate audit to preserve history and episodes. Category favorite/reorder preferences, dedicated recent-history Home rail and SQL pagination remain future work. The previous local feature branch and Studio's canceled unsynced edits were not merged. No GitHub push.
