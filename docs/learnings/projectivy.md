# Projectivy Launcher: premium and preset import

Target: **Projectivy Launcher 4.73** (`com.spocky.projengmenu`, versionCode 98, TV).

## Premium unlock

The patch is adapted from `johninnld/nl-morphe-patches` (GPL-3), which in turn adapted
`saieshshirodkar/saiesh-morphe-patches` for 4.71.

Three edits in `PTApplication`:

1. `f()Z` — the wrapper around the native `vs(Z)Z` licensing call. It returns `true` unconditionally.
2. `<init>` — the premium `StateFlow` starts with `Boolean.FALSE` (false means unlocked), so every
   feature gate reads unlocked. Re-applying the patch is safe: a build that already reads `FALSE`
   is accepted.
3. `d(Z)V` — the billing callback setter. `p1` is forced to `0` so an unpaid or expired response
   cannot lock features again.

Distribution builds of 4.73 exist with different R8 output (for example the state field is
`Lze4;` in one build and a different class in another), so the setter is pinned by class, name and
signature instead of a field-type check.

## Theme preset import fix

Bundled presets live in `res/raw/theme_*.pltheme`, which are ZIP archives containing
`appearance.plbackup`. Import flow:

`ImportThemeActivity` -> `ImportSettingsActivity.t()` -> `yi3.j(Uri)` -> extracts
`appearance.plbackup` to a temp file -> `yi3.l(fileUri)` -> `os1.B` -> `y71.b(byte[])` -> AES
decrypt.

The blob layout is `key material (16) | IV (16) | AES-CBC ciphertext`, but `y71.b` computes the
material length as `ProjectivyAccessibilityService.s0 + 16`. In the **arm32 distribution build
`<code>s0</code>` is initialised to `2`**, so it consumes 18 + 16 bytes. For a 5,088-byte preset
that leaves 5,054 bytes of ciphertext, which is not block aligned:
`IllegalBlockSizeException: WRONG_FINAL_BLOCK_LENGTH`. The UI reports the generic
"An error occurred" toast.

The `Fix theme preset import` patch replaces the `s0` initialiser with `0` and also prepends an
archive unwrap in `y71.b([B)[B`:

```smali
invoke-static {p0}, Lapp/gogamid/morphed/extension/projectivy/ThemeArchive;->unwrap([B)[B
move-result-object p0
```

`ThemeArchive.unwrap` returns the `appearance.plbackup` entry when the input starts with a ZIP
local-file header and falls back to the original bytes otherwise, so plain settings backups keep
working.

## Do not force the native licensing wrapper

The wrapper is `PTApplication.f()Z` around `vs(Z)Z`. Forcing it to return `true` on the 4.73
arm32 build hides premium-only UI (the Presets/theme page disappears). The usable combination on
this build is the unlocked premium state plus the neutralised billing setter; the wrapper is left
untouched.

## Fingerprint gotcha

jadx displays classes in the default package as `defpackage.*`. The real descriptor has no
package: `Ly71;`, not `Ldefpackage/y71;`. Matching the jadx display name fails with
"Failed to match the fingerprint".

## Status

Patch application is verified against the published 4.73 APK with the Morphe CLI. On-device
verification of preset import and premium unlock is pending.
