# UI and accessibility rules
- Follow `docs/design/UI_GUIDELINES.md` and `ACCESSIBILITY.md`.
- Language selection is the first onboarding step. All user-facing strings live in resource files; no hardcoded text.
- Large tap targets, high contrast, icon + audio cue for every primary action.
- Voice input is push-to-talk with a visible state; always show read-back (audio + text) confirmation before submitting any request.
- Respect low-RAM devices: lazy-load language/ML packs, subset fonts, keep base APK <30 MB.
