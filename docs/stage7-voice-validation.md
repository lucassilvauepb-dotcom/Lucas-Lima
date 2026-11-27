# CineLume — Stage 7 Voice Controls

Base: 2da4064 (performance polish). Package unchanged, versionCode 4.

Implemented: foreground Android MediaSession with transport callbacks, explicit
play/pause, seek only in seekable on-demand streams, next episode if available,
next/previous channel via existing navigation. A microphone button in the TV
and mobile search fields invokes the installed speech recognition activity in
pt-BR, without background microphone access. If no recognition activity exists,
the existing keyboard search remains available. Only the app label is published
in media metadata; no stream URLs or credentials are published.

The existing Android launcher and Leanback entry are preserved. Google or Alexa
app launch depends on the device's installed assistant and app discovery.
Alexa's full Video Skill integration and Google Assistant global content search
are not implemented; neither is guaranteed for sideloaded APKs or TCL Google TV.
No remote account management, skill registration, or cloud service is added.

Device acceptance (not yet executed):
- TCL P7K: try opening CineLume IPTV from the system assistant.
- Phone and TV: open search, tap microphone, dictate a title in Portuguese,
  check results; cancel and verify keyboard search still works.
- Play an authorized VOD stream; try system media pause, play, skip forward/back;
  check progress and that a paused stream remains paused after switching apps.
- Play authorized live channels; try next/previous media commands; do not offer
  seeking for live streams. Try next episode on a series with another episode.
- Close player, switch screens quickly, then verify no stale media session.
- Test Alexa independently on the paired device; document unsupported commands.
- Run assembleDebug, lintDebug and unit tests on supported Android build host.
  Termux/Robolectric native runtime failures must not be counted as test passes.
