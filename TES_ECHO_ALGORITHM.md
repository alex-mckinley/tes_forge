# TES Echo of Eons — Optimal Pre-Spin & Sequencing Algorithm

*Derived from 25,000–100,000-trial Common Random Numbers (CRN) Monte Carlo + expectimax simulations of Legacy TES (default 20.2 baseline & 4-SSG variant).*

---

## Core Principle
Every decision before flashing back **Echo of Eons** (or activating **Runehorn Hellkite**) is about maximizing post-spin **Tendrils of Agony** kill%. The four levers, in rough order of impact, are:
1. **Color diversity (`{B}` + `{R}` + `{U}`)** — having both `{B}` and `{R}` is worth `+7%` to `+9%` over mono-color.
2. **Untapped board mana (`Lotus Petal`, active `Mox Opal`)** — beats floating mana because it gives `{Any}` flexibility *plus* artifact/Metalcraft/Bargain utility.
3. **Artifact count & Storm** — unlocking Metalcraft (`2 → 3` artifacts) and having `Giant's Boulder` / `Pyrite Spellbomb` on board.
4. **Extra `LED`s** — cracking a 2nd `LED` before spinning is such a massive jump (`+22%` to `+34%`) that `Gamble -> LED` is almost always worth taking.

---

## Step 1: Land & Dual-Land Tapping Order
* **Always tap `Underground Sea` before `Badlands`** whenever paying `{B}` or generic mana, keeping `{R}` open for `Gamble` and `Burning Wish`.
* **Exception:** If `Echo of Eons` is already in your graveyard and you have **`0` `LED`s** on board, preserve `Underground Sea` so you still have `{U}` to flash back `Echo`.

---

## Step 2: Pre-Gamble Sequencing (Play vs. Hold)
Before casting a **spin-setup `Gamble`** (when `Echo of Eons` or `Runehorn Hellkite` is in hand or graveyard):
1. **PLAY all `Lion's Eye Diamond`s first.** Never hold `LED` #1 in hand as "Gamble padding" — putting it on board drops your brick rate from `2/(H+1)` to `1/H` (`+5%` to `+7%` EV across all hand sizes).
2. **PLAY all `0`-mana artifacts** (`Lotus Petal`, `Mox Opal`, `Chrome Mox`) and **castable rituals** (`Dark Ritual`, `Rite of Flame`, `Simian Spirit Guide`) **before** casting `Gamble`, as long as you keep `{R}` available to cast `Gamble`.
   * *Why?* You are about to discard your entire hand to `LED` anyway — every artifact/ritual left in hand is wasted storm and mana, and adds minimal Gamble protection compared to locking in the mana/board state.
   * *Exception:* On a **terminal `Gamble`** (tutoring for `Tendrils` / `Burning Wish` / `Beseech` *without* spinning), keep excess cards in hand to protect the tutor target.
3. **How to pay `{R}` for `Gamble`:**
   * Always pay with **floating `{R}` first**, then **`{Any}`**, then **tap `Mox Opal`**, and **crack `Lotus Petal` last**. Keeping `Petal`/`Opal`/`{Any}` intact is worth `+1%` to `+5%` EV.

---

## Step 3: When to `Gamble` for a 2nd (or 3rd) `LED` Before Spinning
Suppose you already have **`Echo of Eons` + `LED` #1** (and `Gamble` in hand, with at least `1` `LED` still in your library). Let **`H`** = cards in hand *after* `Gamble` puts `LED` #2 into your hand (so `H = 2` is 50% survival, `H = 3` is 67%, `H = 4` is 75%, `H = 5` is 80%).

* **If you do NOT have to crack a `Lotus Petal` to pay `{R}`:**
  * **ALWAYS `Gamble -> LED` whenever `H >= 2`.**
  * Yes — even spending your **last floating `{R}` or `{Any}` mana** is strongly `+EV`:
    * Last `{R}`: `+6.3%` at `H = 2`, `+12.5%` at `H = 3`, `+17.4%` at `H = 5`.
    * Last `{Any}`: `+4.2%` at `H = 2`, `+10.3%` at `H = 3`, `+15.2%` at `H = 5`.
    * Tapping your only active `Mox Opal`: `+1.7%` at `H = 2`, `+9.3%` at `H = 3`.
* **If you MUST crack a `Lotus Petal` to pay `{R}` for `Gamble`:**
  * **`H = 2`:** **Skip `Gamble`** and just spin with the `Petal` (`+0.1%` / break-even at best, high variance).
  * **`H >= 3`:** **Cast `Gamble -> LED`** (`+6.3%` at `H = 3`, `+11.2%` at `H = 5`).
* **Never `Gamble -> Dark Ritual` when `LED` is available:** `Gamble -> LED` crushes `Gamble -> Dark Ritual` by `+9%` to `+15%` EV (and `Dark Ritual` is actually negative EV at `H = 2–3`).
* **If you have `Echo` in hand and `0` `LED`s:** `Gamble -> 1st LED` whenever `H >= 2` (it's your only path to spin: `7.5%–32.8%` vs. `0%`).

---

## Step 4: Pre-Echo `Giant's Boulder` & `Pyrite Spellbomb` Rules
Before cracking `LED`(s) for `Echo`, should you spend floating mana to play a `1`-mana artifact (`Giant's Boulder` or `Pyrite Spellbomb`)?

* **Never crack an untapped `Lotus Petal` or tap an active `Mox Opal` (Metalcraft 3+)** to cast `Boulder` or `Spellbomb` pre-Echo (`-7%` to `-14%` EV).
* **If you have an INACTIVE `Mox Opal` (`1` artifact → `2` artifacts):**
  * **Always spend any `1` floating mana** (`Any`, `B`, `R`, or `U`) on `Spellbomb` (`+3.8%` to `+11.0%`) or `Boulder` (`+1.0%` to `+8.2%`).
* **If you have `0` artifacts on board (standard T1):**
  * **1 floating mana:**
    * **HOLD** `{Any}`, `{R}`, `{B}`.
    * **SPEND `{U}`** (or `{C}`) on `Spellbomb` (`+4.0%`) or `Boulder` (`+3.9%`).
  * **2 floating mana:**
    * **HOLD** `Any+Any`, `Any+B`, `Any+R`, and `B+R` against `Boulder` (and hold `B+R` against `Spellbomb`).
    * **SPEND 1 mana** on `Spellbomb` (or `Boulder` from any other 2-mana pair), keeping your best remaining color (`Any` > `B` ≈ `R` > `U`).
    * **NEVER spend both** mana on `Boulder + Spellbomb` — even from `U+U`, keeping `1` floating mana + `1` artifact beats spending both by `+4.9%`.
  * **3 floating mana:**
    * **ALWAYS spend 1 mana on `Spellbomb`** (positive across all 20 pools: `+4.6%` to `+13.3%`).
    * **Spend 1 mana on `Boulder`** on every 3-mana pool *except* `Any+Any+Any` (`-0.6%`) and `Any+Any+B` (`-0.6%`) on 20.2 *(and on 4-SSG lists, even those two are `+1.2%` to spend on `Boulder`)*.
    * **Color-fixing rule:** When your 3 mana is mono-color (`B+B+U`, `R+R+U`, `U+U+U`), **`Giant's Boulder` beats `Pyrite Spellbomb`** (`+0.5%` to `+6.2%`) because `Boulder` fixes your missing `{B}`/`{R}` color post-Echo.

---

## Step 5: Cracking `LED`(s) & Paying `Echo of Eons` Flashback (`{2}{U}`)
* **Single `LED`:** Crack for `{U}{U}{U}` and pay `{2}{U}` (if you already have floating `{U}` or generic mana, spend that toward the `{2}` so you keep your best colors floating).
* **Double `LED` (`2+` `LED`s on board):**
  1. **Crack ALL `LED`s before flashing back `Echo`** (`1` for `{U}{U}{U}`, the extra(s) for `{R}{R}{R}` or `{B}{B}{B}`).
  2. **ALWAYS pay `{2}{U}` using `{U}{U}` + `{R}` (floating `RRU`) or `{U}{U}` + `{B}` (floating `BBU`).**
     * **NEVER** pay all three `{U}` to float `RRR` or `BBB`! Keeping 1 `{U}` unlocks `Song of Creation` and `Echo` flashback respins, beating `RRR`/`BBB` across every list (`RRU` > `RRR` by `+1.4%`; `BBU` > `BBB` by `+0.6%`).
  3. **Choosing `RRU` vs. `BBU`:**
     * **0-SSG list (e.g., TES 20.2), NO land drop left:** Float **`RRU`** (`45.6%` vs. `BBU 43.1%`).
     * **0-SSG list, land drop STILL available:** Float **`BBU`** (`59.4%` vs. `RRU 57.7%`).
     * **4-SSG list (even with NO land drop left):** Float **`BBU`** (`49.1%` vs. `RRU 47.7%`) — `4 SSG` naturally supplies free `{R}` post-Echo, flipping `{B}` ahead of `{R}`.
     * **If you already have `{B}` floating (or an untapped dual):** Prioritize **`B + R + U`** diversity above all else (`53.3%–55.3%`, a `+8%` to `+9%` jump over mono-color).

---

## Step 6: `Runehorn Hellkite` Lines (Never Cut)
* **Opening hand `Hellkite + LED`:** Deploy `0`-mana and `1`-mana artifacts/rituals, crack `LED` for `{R}{R}{R}` (discarding `Hellkite`), pay `{5}{R}` to exile `Hellkite` and draw 7 **without shuffling your graveyard** — immediately turning on `Gaea's Will` loops.
* **Post-Echo / Mid-Combo `Gamble -> Hellkite`:** With `{5}{R}` available, `Gamble -> Hellkite` is a **100% deterministic respin** (if `Gamble` discards `Hellkite`, activate it directly from the graveyard; if you keep it, discard it to `LED`).
* **Unbargained `Beseech -> Hellkite` + `LED`:** Backup respin line when you lack Bargain fodder or want to keep your graveyard intact.

---

## Quick-Reference: TES 20.2 Floating Mana Tier List (0–3 Mana)
*Baseline: `25,000` CRN trials, `S0 = 3`, `1` tapped `Underground Sea`, `0` artifacts, `landDrop = false`.*

```text
Tier 1 (56%–58%) — Any+Any+X or Any+B+R/U
  Any+Any+Any : 58.17% | Any+Any+B : 58.14% | Any+Any+R : 57.71%
  Any+B+R     : 57.34% | Any+Any+U : 56.56% | Any+B+U   : 55.74%

Tier 2 (52%–55%) — 3 Mana with BOTH {B} and {R} (or Any + double color)
  Any+R+U     : 55.15% | Any+B+B   : 54.52% | Any+R+R   : 54.35%
  B+R+U       : 53.29% | B+R+R     : 52.80% | B+B+R     : 52.79%

Tier 3 (49%) — Any + double U
  Any+U+U     : 49.06%

Tier 4 (42%–46%) — 3 Mono-Color OR 2 Good Mana (CROSSOVER ZONE!)
  R+R+U       : 45.61% | R+R+R     : 44.23% | R+U+U     : 43.98%
  [2m] Any+R  : 43.75% | [2m] Any+Any: 43.54% | [2m] Any+B : 43.22%
  B+B+U       : 43.12% | B+B+B     : 42.52% | [2m] B+R  : 42.42%
  B+U+U       : 42.19%

Tier 5 (31%–39%) — 2 Mono-Color OR U+U+U
  [2m] Any+U  : 38.80% | [2m] R+R  : 35.96% | [2m] R+U  : 35.17%
  [2m] B+U    : 33.63% | [2m] B+B  : 33.52% | [3m] U+U+U: 31.68%

Tier 6 (18%–27%) — 1 Mana OR U+U
  [1m] Any    : 27.30% | [1m] R    : 25.28% | [2m] U+U  : 24.97%
  [1m] B      : 24.40% | [1m] U    : 18.85%

Tier 7 (12%) — Empty Pool
  [0m] None   : 12.27%
```

**Three rules of thumb to memorize from the chart:**
1. **`2` good mana (`Any+Any`, `Any+B`, `Any+R`) beats `3` mono-`B` mana (`B+B+U`, `B+B+B`).**
2. **At `3` mana, `{U}` beats a duplicate `{B}` or `{R}` everywhere** (`B+R+U > B+B+R`, `R+R+U > R+R+R`, `B+B+U > B+B+B`).
3. **1 `{Any}` or 1 `{R}` beats `U+U`, and any 2-mana pool with `{B}` or `{R}` beats `U+U+U`.**
