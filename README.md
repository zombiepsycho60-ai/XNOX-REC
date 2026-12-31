# XNOX REC 0.2 (source only: never compiled or run)

## Build
- Phone: put this folder's contents, including `.github`, at a GitHub repo root. Actions > apk > Run workflow; download the artifact.
- PC: JDK 17, Android SDK 35, Gradle 8.9: `gradle assembleDebug`.

## Root
KernelSU/APatch: enable superuser for XNOX REC in the manager app (KernelSU shows no prompt). Magisk: accept the prompt.
Capture runs as uid 2000 using a hidden mirroring API. Android 14+ only; 10-13 is unsupported.

## Written, needs device testing
Root capture, hardware H.264/H.265, pause/resume, finalisation (.part.mp4 renamed on success), black-and-gold panel
(drag; tap the timer to collapse; size, opacity, position saved), stars, system splash with your icon, library
(play/share/delete), diagnostics with last-recording fps/bitrate, About.

## Not implemented
Internal audio, microphone and their toggles (recordings are silent). Rename, thumbnails, live preview,
button order/visibility, colour/glow/spacing options, live performance screen, density/speed controls.

## Test order
1. Diagnostics: helper identity must show uid=2000 and the probe line must say accepted.
2. Record 30 s of motion at 60, then 120. Check: `ffprobe -count_frames -select_streams v -show_entries stream=nb_read_frames,duration,width,height FILE`
3. Pause 10 s, resume: no gap or corruption. Repeat on a still screen.
4. Press ✕ while recording; revoke root; force-stop the app (the file may be left unplayable).
