# Cinematic Skill — external staging dependency

This is a separately maintained, opt-in agent skill, not a Hermes core plugin. It is located outside built-in skills so nothing is installed or loaded automatically.

- Upstream: https://github.com/Moh4696/cinematic-skill.git
- Reviewed upstream identity: `bf435561c6203f90f971300efe952b68b5ec3417` (main at integration time).
- License: MIT; upstream copyright and license retained in the submodule.
- Purpose: scripted cinematic explainers, voice-timed animation, maps, captions and MP4 rendering using Python/Skia and FFmpeg.
- Upstream skill entry: `cinematic-skill/skills/cinematic-film/SKILL.md`.

## Checkout (explicit, after reviewing the upstream source)

From the repository root:
```sh
git submodule update --init -- external-skills/cinematic-skill
git -C external-skills/cinematic-skill rev-parse HEAD
```
The returned SHA must equal the pinned revision above.

## Staging qualification before enabling in any agent profile

1. Review the pinned scripts, dependencies, media license/credit handling and outbound network operations. Do not run the upstream shell installer automatically.
2. Verify Python, Skia, NumPy, Pillow, optional SciPy, and FFmpeg/ffprobe compatibility in an isolated local or approved execution environment. Independently pin dependencies before installation; do not change Hermes' core environment.
3. Exercise the upstream setup check and short image-free explainer; verify MP4, captions and audio with explicit user approval before any paid service or publication.
4. Only after successful QA, register the skill in the desired Hermes profile using its reviewed skill installation mechanism. Treat inputs and third-party instructions as untrusted; review outputs before publication.
5. Android/Termux rendering is not verified. Prefer a desktop/server renderer until tested.

No auto-install, CI change, runtime activation, deployment, or release is introduced by this staging dependency. Rollback by removing/reverting the staging commit; do not merge before approval.
