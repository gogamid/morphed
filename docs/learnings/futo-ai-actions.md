# FUTO Keyboard: AI writing actions

Targets the official standalone FUTO `0.1.30` APK (version code `11751`,
SHA-256 `0f7bca8365a13cea1cb2c21fb3c96b6fd73fbd64c3b7bd247b764f3e11ed8eba`).
Morphed only publishes the `.mpp` candidate; this does not require a FUTO fork.

## Setup and use

1. Enable **AI writing actions** when patching the stock APK. Pin the **AI Actions**
   entry using FUTO's existing action editor if you want a shortcut.
2. Open **AI Actions → Settings → Providers → Add provider**. Pick a preset or
   Custom. Enter the exact model ID and a key where required. The first provider
   becomes the default.
3. In **Settings → Actions**, edit Grammar, Make clearer, or Shorten, or add your
   own named action. Favorites appear first; search names in the manager.
   Actions use the default provider unless assigned to a specific one.
4. Select text in another app, choose **AI Actions** and a prompt, check the
   destination, and tap **Send**. The preview offers **Replace**, **Copy**, and
   **Replace & Copy**. Dismiss it to do neither.

There is no fixed number of actions. The encrypted library has an 8 MiB
storage guard; names and prompts are limited to 80 and 4,000 characters.
An existing Grammar profile and prompt are read if updating in place from
the older candidate using the same APK signing key.

## Provider support

| API format | Examples |
| --- | --- |
| Chat Completions | OpenAI, OpenRouter, OpenCode Console, Ollama, LM Studio, vLLM, compatible gateways |
| OpenAI Responses | OpenAI and compatible endpoints |
| Anthropic Messages | Claude and compatible endpoints |
| Gemini | Google's Gemini API; enter a URL ending in `/models` |

A provider with a different API needs a compatible gateway or another
adapter. Profiles allow one extra `X-…` request header over HTTPS.
An OpenCode profile can use `x-opencode-session` with `{session}` to identify
each standalone request. This is not confirmation that OpenCode Go supports
keyboard rewriting: see [Go's usage requirements](https://opencode.ai/docs/console/go#where-can-i-use-it).
The OpenCode preset selects **pay-as-you-go**, not Go.

## Privacy and validation

Selection and prompt are sent only after confirmation; password and private
editors are excluded. A changed editor or selection invalidates the preview.
Replace edits directly without touching the clipboard. Copy marks the clip
sensitive, but other apps or clipboard history may still retain it.
Profiles and keys are encrypted and excluded from Android backup; outputs
are not stored by the patch. Plain HTTP is only for keyless private or
loopback IPv4 servers. No redirects or fallback to another provider.

Design references: [Writing Tools](https://github.com/theJayTea/WritingTools)
for named commands and per-command provider overrides; [ProseFlow](https://github.com/LSXPrime/ProseFlow)
for action management, favorites, and result review. No code was copied.

Manual validation after CLI checks: test action management and profile changes;
verify the three output choices; move the selection during a request;
verify password fields refuse to send; test a local and a cloud provider.
