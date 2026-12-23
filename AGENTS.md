# Instructions for coding agents

The instructions for any agent working on Reelmark are in [CLAUDE.md](CLAUDE.md). In short:
clean room (use only what the original shows on screen, in your own words), Open Camera's engine
changed only where needed and marked, every screen tested in portrait and both landscape
directions on the emulator, speed measured, findings kept in `ISSUES(N).md` / `FIXED.md`.
Reelmark's own code is Kotlin in `src/main/kotlin/app/reelmark/camera/` (tests in
`src/test/kotlin/`); Open Camera's engine is Java in `src/main/java/net/sourceforge/opencamera/`.
