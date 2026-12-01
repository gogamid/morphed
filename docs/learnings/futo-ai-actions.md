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
4. Select text in another app, or copy text and leave the cursor where you
   want the result. Open **AI Actions**. Check the source and provider shown
   in the picker; tapping a prompt sends the request immediately.
5. The compact result card previews the answer as Markdown without correction
   highlights. It supports headings, emphasis, lists, quotes, code, and pipe
   tables. Swipe wide tables sideways. Drag the result card by its title bar
   or grip; its position is kept for the current action. HTML is
   not executed, links are not clickable, and images are not loaded. The preview
   scrolls independently of **Try again**, **Copy**, and **Replace** (or **Insert**).
   Copy and Replace preserve the original response, including Markdown syntax.
   **⋯** contains **Replace & copy** and **Refine with a prompt…**.
   Refine sends the current draft with your instruction to the same provider.
   Try again starts from the
   original input. Both can consume additional provider usage.
6. **Settings → Actions → Edit action → Thinking level** sets reasoning effort
   for that prompt, including retries and refinements. **Provider default**
   sends no effort parameter. Supported values depend on the model and API.
   In the result card, **⋯ → Retry with thinking level** repeats the request
   behind the displayed draft (including a refinement) with a one-time
   override. It does not change the saved action.

There is no fixed number of actions. The encrypted library has an 8 MiB
storage guard; names and prompts are limited to 80 and 4,000 characters.
An existing Grammar profile and prompt are read if updating in place from
the older candidate using the same APK signing key.

## One-tap FUTO shortcuts

Turn on **Show in FUTO actions** when editing any saved prompt. Save and accept
**Restart FUTO**, or use that button later on the AI Actions settings home
screen. Tap a text field to reopen the keyboard if needed. In FUTO's own **Edit actions** screen, put the named prompt in
**Favorites**, the pinned slot, or the action key. Tapping it directly runs
the preset against the current selection or clipboard and opens the usual
result card, without opening the AI Actions picker. It uses the preset's
assigned provider or the configured default provider.

FUTO snapshots its registry at startup. Restart after adding or removing
shortcuts; editing a prompt or its provider does not require a restart.
Choose a **Keyboard icon** for each prompt on its edit screen. Restart FUTO
after changing the icon of an enabled shortcut. Shortcuts keep a stable string ID when renamed. Up to 64 saved prompts can
be exposed in FUTO at once; the management library can hold more.
Until restart, a removed shortcut does not send a request if tapped.
The picker exposes 56 built-in vector drawables and **Import PNG**. Choose a
PNG with a visible symbol and transparent background, at most 2 MiB and
1024 × 1024 pixels. A simple, square 96 × 96 image is ideal. The importer
centers and pads the silhouette on a square canvas; source colors are discarded
so the keyboard can tint it with the active theme. Only the normalized image is
saved locally with the prompt. Choose a built-in icon again to replace it.

**Ask AI** is a separate built-in action in FUTO's Edit actions. It opens an
instruction box instead of running a saved prompt. It reads the current selection
or clipboard and uses the default provider. If neither has text, it can answer
the instruction directly. No request is sent before tapping
**Run**. The same compact result card, retry, and refinement options apply.

Some rich-text editors do not expose the full selection to the Android IME.
The patch checks the selected text, then tries Android's surrounding and
extracted text APIs without sending surrounding content. If the editor still
does not expose the selection, copy the text and collapse the selection first.
An editor explicitly marked private remains blocked.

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

The selection takes precedence. If there is no selection, the picker snapshots
plain clipboard text (not clipboard items marked sensitive). No clipboard
listener or background sending is used. Tapping a named action is the send
step; password and private editors are excluded. Changing editor closes the
result. If the cursor or selection moves within the same editor, the draft
remains available to copy, but the patch will not insert or replace it.
A different clipboard item is not picked up mid-session. Input is capped at
32,000 UTF-16 units; model context and output limits can be lower.
Replace edits directly without touching the clipboard. Copy marks the clip
sensitive, but other apps or clipboard history may still retain it.
Profiles and keys are encrypted and excluded from Android backup; outputs
are not stored by the patch. Plain HTTP is only for keyless private or
loopback IPv4 servers. No redirects or fallback to another provider.

Design references: [Writing Tools](https://github.com/theJayTea/WritingTools)
for named commands and per-command provider overrides; [ProseFlow](https://github.com/LSXPrime/ProseFlow)
for action management, favorites, and result review. No code was copied.
The review panel uses FUTO's active Material color roles with a light/dark
fallback, and settings uses the APK's existing Material3 DayNight style.
The card and prompt fields use opaque surfaces and validate foreground contrast
against each background, including the background of inline highlights.

Manual validation after CLI checks: test action management and profile changes;
verify the three output choices; move the selection during a request;
verify password fields refuse to send; test a local and a cloud provider.
