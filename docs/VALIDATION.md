# Release gates

This is an experimental native port. A successful compile is not a successful TTS test. Before release:

1. Build arm64 Android APK; verify native library loads.
2. Import original VoiceTut Q8_0 GGUF from the upstream model card. Confirm hash and license independently.
3. Enable airplane mode, disable Wi-Fi and generate Egyptian Arabic and mixed Arabic/English; listen for intelligible speech.
4. Test consent-based WAV cloning and compare to original VoiceTut Python baseline. Reference WAV must be PCM16 and transcript accurate.
5. Measure latency, peak RSS, temperature, and battery on 6/8/12 GB devices; test invalid file, insufficient storage, backgrounding and OOM.
6. Add built-in authorized speaker library, full Egyptian normalization, recording, project persistence, streaming, segmentation, audio editing, document import, multi-format export, UI localization, instrumentation tests and signed release only after baseline works.

No network permission is declared. Model import is local. No model weights or third-party voice recordings are bundled. Review all upstream licensing and voice rights before distribution.
