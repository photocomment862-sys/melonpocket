# MelonPocket 0.2.0

Android app for previewing platform links and trimming media files the user owns or is authorized to edit.

## Features
- Recognizes TikTok and YouTube links and opens the official platform page for preview.
- Downloads direct HTTPS media-file URLs (MP3, MP4, M4A, WAV, OGG, AAC) when the host exposes a direct file.
- Imports local audio/video using Android's file picker.
- Plays a local preview and lets the user choose start/end points.
- Exports the selected segment as MP4 to Movies/MelonPocket using AndroidX Media3 Transformer.

## Important limitations
- Does not extract streams, bypass DRM, or download content from TikTok/YouTube.
- Platform links are preview-only. Use the platform's own permitted save/export option, then import the resulting file.
- This version exports MP4 only; MP3 encoding is not implemented yet.
- Export depends on the input codec/container being supported by the device's media stack.

## Build
GitHub Actions builds a debug APK on pushes to main.
