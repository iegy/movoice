# MoVoice Studio

Offline Egyptian Arabic AI voice studio for Android.

**Mohammed Hussein | iegy.net** · info@iegy.net

Status: experimental Android native inference port, not a validated release. Uses VoiceTut-TTS GGUF via audio.cpp. No cloud fallback, no accounts, no telemetry. Model files are imported separately. Upstream model, voice assets and engine retain their own licenses; commercial use requires a separate rights review.

Sources: [VoiceTut-TTS](https://github.com/MohammedAly22/VoiceTuT-TTS), [audio.cpp](https://github.com/0xShug0/audio.cpp), [VoiceTut GGUF](https://huggingface.co/mohammedaly22/VoiceTut-TTS-GGUF).

## 0.2 development performance update

CPU remains the default. 4/8/16/32/48-step presets trade quality for speed; 8 is the default. CPU worker count is selectable. A native session stays warm between requests and can be explicitly unloaded; it is invalidated on model replacement or configuration changes. The app reports elapsed generation time. Experimental Vulkan build is a separate CI artifact and is not device-validated. GPU drivers may fail or be slower than CPU; select CPU if needed. No measured speedup is claimed. Debug builds may have different signing keys across CI runs; back up imported models and exports before reinstalling if Android rejects an update.
