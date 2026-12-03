# Release notes

One file per release, named `note-<major>-<minor>-<patch>v.md` (e.g. `note-1-1-0v.md` for 1.1.0).
The files are bundled into the app (offline) and shown on the Updates page, newest first.
An installed build only shows notes up to its own version.
When an update is available, the app also fetches its note from this repo at the release tag (Contents API), so the notes file must be committed BEFORE the `vX.Y.Z` tag is created.

Format:

```
date: 2026-12-03

## مميزات جديدة
- ...

## تحسينات
- ...

## إصلاحات
- ...
```

Sections are optional. Never edit or delete the notes of older versions.
