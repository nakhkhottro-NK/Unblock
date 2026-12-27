# DESIGN.md — the Unblock design system

Written by NK (lead) on 25 Nov 2026. **Use these parts, don't invent new ones.**
Reason: five people building five screens must look like one app, and the report needs screenshots
that look consistent.

---

## 1. Palette — `res/values/colors.xml`

| Token | Hex | Used for |
|---|---|---|
| `unblock_primary` | `#17564F` | brand, primary buttons, focus CTA card, nav icons |
| `unblock_primary_dark` | `#0E3A35` | text on soft primary |
| `unblock_primary_soft` | `#E7F1EF` | soft primary backgrounds |
| `unblock_accent` | `#C2410C` | **only** urgency / "needs attention" |
| `unblock_accent_soft` | `#FDF1E8` | urgent banner background |
| `unblock_success` | `#0F7B5F` | "watching is ON" state |
| `unblock_success_soft` | `#EAF6F1` | success banner background |
| `unblock_bg` | `#F5F7F8` | window background |
| `unblock_surface` | `#FFFFFF` | cards |
| `unblock_stroke` | `#E3E8EB` | 1dp card borders |
| `unblock_text` | `#101820` | primary text |
| `unblock_text_muted` | `#5F6B76` | secondary text, captions |
| `unblock_chip` | `#EDF1F3` | inactive pills |

**Rule:** orange appears once per screen at most. If everything is urgent, nothing is.

Dark theme: `values-night/themes.xml` already maps the same roles to dark values — never hardcode
`#FFFFFF` or `#000000` in a layout; use `@color/unblock_surface` / `@color/unblock_text`.

## 2. Type scale — `res/values/styles.xml`

| Style | Size / weight | Use |
|---|---|---|
| `Unblock.Text.Title` | 27sp bold, −0.01 letter spacing | screen title ("Digest") |
| `Unblock.Text.Section` | 12sp bold, ALL CAPS, +0.09 spacing | section labels ("RIGHT NOW") |
| `Unblock.Text.RowTitle` | 16sp bold | list row title |
| `Unblock.Text.Body` | 14sp | body copy |
| `Unblock.Text.Caption` | 13sp muted | subtitles, metadata |

## 3. Spacing — `res/values/dimens.xml`

`screen_padding` 20dp · `card_padding` 18dp · `card_radius` 20dp · `gap` 12dp · `gap_large` 24dp
`icon_nav` 26dp · `icon_badge` 42dp

Never use a number that is not a multiple of 4, except text sizes.

## 4. Components you must reuse

| Need | Use |
|---|---|
| White container | `style="@style/Unblock.Card"` |
| Tappable white row | `style="@style/Unblock.Card.Clickable"` |
| The one green CTA | `@drawable/bg_card_primary` (white text) |
| Filled pill / inactive pill | `@drawable/bg_pill_active` / `@drawable/bg_pill` |
| Status banner | `@drawable/bg_banner_on` + `unblock_success` text, or `@drawable/bg_banner_off` + `unblock_accent` |
| Primary button | `style="@style/Unblock.Button.Primary"` |
| Icon in a nav row | `style="@style/Unblock.Icon.Nav"` |
| Chevron | `@drawable/ic_chevron` |
| Empty state | `txtDigestEmpty` pattern: muted text + `drawableTop` icon, centered |

## 5. Per-module checklist

**Siam (M1 · permission wizard)** — the permission card in `activity_main.xml` is yours. Keep the
two banner states; use `ic_bell` (tinted `unblock_primary`) for the normal state.

**Fahim (M2 · focus screen)** — use `bg_card`, the duration options as `bg_pill_active` /
`bg_pill` pairs, and the big Start button as `Unblock.Button.Primary`. The running timer should be
`Unblock.Text.Title` size, numbers only.

**Kenza (M3 · digest)** — `item_digest_header.xml` and `item_digest_row.xml` are ready for your
grouped adapter. Row = white card, 14dp padding, title bold 15sp, time 12sp muted right, body 2 lines
max, and the `txtUrgent` chip for messages that were passed through. Empty state already styled.

**Akib (M5/M6 · stats + rules)** — chart bars: `unblock_primary`; the passed-through bar:
`unblock_accent`. Rules rows: `bg_card` with a `Switch`. Quiet hours: two `MaterialTimePicker`s.

**NK (M4 · urgency)** — when a message passes through, its row in the digest shows the orange
"Passed through — urgent" chip. That chip is the visual proof of the novelty in every screenshot.

## 6. Screenshot rules (for the report)

- Take screenshots on the `Pixel_7_Pro` emulator, portrait, light theme.
- Crop out the Mac menu bar; never include your own desktop.
- Status bar may stay (it looks real), but set the clock to a believable time — it is fine as is.
- Same screen, same crop for the "before/after" pairs.
