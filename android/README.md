# Replica Skill AI for Android

Native Android client for the 11 Replica Skill workflows and six executable Python utilities from this repository.

## Build and download
GitHub Actions workflow: **Build Replica Skill Android APK**. Push to `feature/android-ai-agent` or run it manually. Download the `Replica-Skill-Android-debug` artifact from the successful workflow run.

## Setup
In app settings, enter an OpenAI-compatible Chat Completions endpoint, a model name supported by that provider, and your own API key. The model/provider must support function or tool calling. API keys are stored in Android encrypted preferences.

## 11 AI agents
Recon, Architect, Design, Build, Backend, Test, Diff, Entrepreneur, Brand, Launch, and Deploy. Each agent loads its corresponding `SKILL.md` instructions from this repository at runtime.

## Built-in AI plugins

The model can call four additional Android-side plugins through provider tool calling:
- `web_search`: DuckDuckGo Instant Answer API (answer summaries and related topics; not a full search-engine index).
- `read_url`: fetch and extract text from public HTTP/HTTPS pages; local/private network URL targets are blocked.
- `github_repo`: read metadata and README for public GitHub repositories (read-only, unauthenticated GitHub API limits apply).
- `current_datetime`: device-local date, time, and timezone.

These are read-only plugins. They do not log in to accounts, modify repositories, upload files, or deploy services. Dropbox, Notion, and other account-based connectors require a separate OAuth/consent flow and are not enabled yet.

## Six local executable tools
- `contrast_check`: WCAG contrast validation from design token JSON.
- `parity_score`: weighted feature parity from CSV.
- `listing_lint`: App Store / Google Play metadata lint.
- `brand_sweep`: scan supplied project files for prohibited names, domains, and colors.
- `reviews_analyze`: rank themes from user-supplied review CSV with source URLs and exact review text.
- `screenshot_diff`: compare two PNG screenshots. In the chat UI, attach **Original PNG** and **Clone PNG**; the app injects their bytes into the tool call.

The original Python utility modules are bundled in the APK and executed locally using Chaquopy. The workflow runs the repository test suite and builds the Android APK.

## Limits and privacy
- The app does not unlock or bypass official paid ChatGPT features.
- AI responses require a configured provider and API key; provider pricing, free quotas, and model availability are controlled by that provider.
- The six tools run locally on supplied input. They do not automatically browse websites, scrape private data, or deploy projects.
- Screenshot files selected for `screenshot_diff` are read locally and passed to the local Python tool; they are not uploaded to the model provider by the app's tool bridge.
