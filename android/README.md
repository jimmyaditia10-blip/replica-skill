# Replica Skill AI for Android

Native Android client for the 11 Replica Skill workflows. Each agent loads its matching SKILL.md from this repository and uses it as the system instruction for an OpenAI-compatible chat model.

## Build
GitHub Actions workflow: **Build Replica Skill Android APK**. Run it on branch `feature/android-ai-agent`, then download artifact `Replica-Skill-Android-debug`.

## Setup
In app settings, enter an OpenAI-compatible Chat Completions endpoint, a model name supported by that provider, and your own API key. Keys are stored in Android encrypted preferences. Provider pricing, free quotas, and model availability are controlled by that provider.

## Current integration status
- 11 agent workflows selectable in Android UI.
- Skill instructions fetched from this repository at runtime.
- Chat requests sent to configured model provider.
- This is an agent-mode integration, not yet native execution of every Python utility. The six repository Python scripts (image diff, parity, reviews, contrast, brand sweep, listing lint) remain a next integration milestone and are not falsely advertised as already callable in-app.
- No official paid AI plan is unlocked or bypassed.
