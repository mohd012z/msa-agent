# MSA Android — 0.1 staging source module

**Target repository:** mohd012z/msa-agent, PR #8 staging/msa-unified-rea-perf-20261212, reviewed head `2d0aec54f603f2cb550e4f3d2e126e8552d0e476`. Additive module only. No LOLA source, package, storage, or repository modifications. The desktop agent remains unchanged. The module is not a full port of the Hermes Python runtime; it implements a separate native Android text-chat adapter sharing MSA's REA policy from the same checkout.

- App name MSA; package `com.ifxhelper.msa`; arm64-v8a; Android 13+; no INTERNET permission, no cloud fallback or executable agent tools. New app installation is independent of LOLA.
- Pin llama.cpp to `a48159cd9903ccaaa585f393ec086a0a921d89b5`; C++ JNI; Jinja chat templates; actual token admission; a single warm model/context, exact token-prefix reuse for non-recurrent, non-hybrid, non-SWA models; full reset for all other models and probes; deterministic greedy baseline; cooperative stop; strict UTF-8 final output; exact-OK probe. No claim of Qwen3.5 compatibility or full quality verification. Full Jinja parsing, special-token treatment, model resource requirements, native ABI and cancellation behavior require integration testing. No streaming yet.
- SAF model picker, one private content-addressed model (5 GiB cap), SHA-256 at import (identity only, not verification against publisher digest); conservative RAM admission; SQLite per-model chat history, latest four complete turns admitted subject to byte and token limits. No cross-chat memory or semantic retrieval. No automatic learning, photos, video, folder/OCR, FrugalGPT cascade or skill execution. History UI shows latest 50 turns; older entries stay in DB unless user clears them. Model copy uses temporary disk space; storage provider access may involve a cloud-backed picker, so select a local file in airplane mode for the offline test.
- Numeric metadata log with 32 KiB rotation; manual Share only; no chat text, paths, credentials or automatic uploads. Native/internal library logging is not fully audited. User content in SQLite is local plaintext in app-private storage; clearing is not guaranteed forensic erasure.
- REA policy asset is copied from `skills/software-development/msa-rea/SKILL.md` at build, not a duplicate skill. Source blob checked in audit: `4501e188ed8069c7db62c5c0bdd32244005650d8`. Runtime compact prompt adapts policy for text-only/no tools.

## Build gate

Apply additive patch in the actual repository at the reviewed revision after checking conflicts. Staging workflow `.github/workflows/android-hybrid.yml` calls `.github/workflows/msa-android-native-build.yml` for MSA Native only; no Hybrid app is built. A CI run is not yet observed. A staging push may trigger CI, so do not push or run it without specific authorization and confirmed RM0 runner quota. It provisions pinned source and Android SDK 36, NDK 29.0.14206865, CMake 3.31.6, Gradle 8.13, JDK 17. CPU baseline is default; KleidiAI is an opt-in separate build experiment, not a measured speedup. Build-time dependency downloads are separate from runtime offline mode. Workflow builds and checks package/permissions/signature/ABI, not device inference. Direct SDK provisioning checks the selected SDK root, installed packages and compiler, including an ARM64 C++ shared-library link probe, before Gradle. SDK licenses must already be accepted on the authorized runner. A debug signature is for staging; no release-signing keys included.

Host verification: `bash mobile/android/tests/run-host-tests.sh`. Requires JDK 17+. Android acceptance: install alongside LOLA; open local GGUF picker; test exact OK, Malay greeting, coding, follow-up, Stop, restart, log; test airplane mode; check actual APK permissions; test small known-good and Qwen3.5 model separately, compare actual memory and speed before enabling KleidiAI. No external telemetry or billing.

## Source evidence

- `hermes_cli/local_runtime/__init__.py` blob `6aafeb1e0729f6217b38586069de1240d1e9b8e7` describes managed llama-server runtime on desktop.
- `hermes_cli/local_runtime/context_policy.py` blob `61d0438bf787fd698323a8beeba492ab27efbb64` has 64K floor. Android text-only 4K path does not change this desktop requirement.
- Upstream `include/llama.h`, `common/chat.h`, `common/common.h`, `common/CMakeLists.txt` read at pinned llama.cpp revision. Native source is written against those interfaces, not compiled here.

## Rollback and limits

Remove these added paths or revert the isolated commit; no existing core file modified. SDK/NDK/Gradle and complete Git checkout absent in this environment (GitHub DNS resolution failed); cannot certify Android compilation or device compatibility. Only JVM policy, C++ prefix helper, and static checks executed. Native llama.cpp integration, speed, model quality and APK remain unverified. Do not present this package as an APK or an implemented full agent.

## Build repair
Optimize C/C++ debug configurations with -O3 while retaining debug symbols and assertions. Re-decode the last prompt token for fresh logits; partial memory removal failure falls back to full clear. Invalidate cache on cancellation, errors, model unload, and additional stop strings. Do not unload a warm model for a context-limit rejection. Cache correctness must be compared to fresh context on actual models before release. No change to desktop runtime.

## CI gate audit
Pin Ubuntu 24.04 and Build Tools 36.0.0. Print installed toolchain versions; preserve Gradle stacktrace on failure with seven-day artifact retention. Check all packaged native libraries for AArch64 ELF64 ET_DYN and 16 KiB LOAD segment alignment, separately from APK zipalign and signature checks. Python gate tests use synthetic ELF and ZIP fixtures; they do not prove actual APK validity. SDK provisioning, real compile, emulator and phone tests are still unexecuted. Debug signing keys may differ across runners; do not uninstall an existing app without exporting data. No paid runner or deployment.
