package forge.game.sim.tes;

import forge.card.MagicColor;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Evaluates post-Echo of Eons TES hands using deterministic line search,
 * exact expectimax over Gamble random discards, and unbiased Monte Carlo rollouts
 * for draw chains (Echo re-spin, Runehorn Hellkite, Song of Creation, Peer into the Abyss).
 */
public final class TesEchoSolver {

    public enum WinCategory {
        DIRECT_NATURAL_TENDRILS("Direct Natural Tendrils"),
        DIRECT_BESEECH_TENDRILS("Direct Beseech -> Tendrils"),
        BESEECH_CHAIN_TENDRILS("Beseech Chain -> Tendrils"),
        DIRECT_WISH_TENDRILS("Direct Burning Wish -> Tendrils"),
        BESEECH_WISH_TENDRILS("Beseech -> Burning Wish -> Tendrils"),
        GAEAS_WILL_LOOP("Gaea's Will Loop"),
        SONG_OF_CREATION_CHAIN("Song of Creation Chain"),
        PEER_INTO_THE_ABYSS("Peer into the Abyss"),
        ECHO_RESPIN("Echo of Eons Re-Spin"),
        RUNEHORN_HELLKITE_RESPIN("Runehorn Hellkite Re-Spin"),
        GAMBLE_LINE("Gamble Line"),
        CANTRIP_DRAW_LINE("Spellbomb / Boomerang Draw Line"),
        LOSS("No Tendrils Win");

        private final String displayName;

        WinCategory(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    public static final class SolveResult {
        private final double winProbability;
        private final WinCategory category;

        public SolveResult(double winProbability, WinCategory category) {
            this.winProbability = winProbability;
            this.category = category;
        }

        public double getWinProbability() {
            return winProbability;
        }

        public WinCategory getCategory() {
            return category;
        }
    }

    private static final double EPS = 1e-9;

    private final Random rng;
    private final int maxRespins;
    private final int maxGambleDepth;

    public TesEchoSolver(Random rng) {
        this(rng, 2, 2);
    }

    public TesEchoSolver(Random rng, int maxRespins, int maxGambleDepth) {
        this.rng = rng;
        this.maxRespins = maxRespins;
        this.maxGambleDepth = maxGambleDepth;
    }

    public SolveResult solve(TesGameState initialState) {
        return solveInternal(initialState, 0, 0, 0);
    }

    private SolveResult solveInternal(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (state.deckedOut) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        // 1. Try deterministic / setup lines first (can short-circuit at 1.0)
        SolveResult best = exploreSetupBranches(state.copy(), respinDepth, gambleDepth, drawChainDepth, 0);
        if (best.getWinProbability() >= 1.0 - EPS) {
            return best;
        }

        // 2. Try Song of Creation lines while intentionally holding a 0-mana artifact in hand
        // so Song immediately triggers +2 cards after entering the battlefield.
        if (drawChainDepth < 12 && state.songOfCreationOnBoard == 0) {
            SolveResult songHeld = trySongOfCreationHoldingArtifacts(state, respinDepth, gambleDepth, drawChainDepth);
            if (songHeld.getWinProbability() >= 1.0 - EPS) {
                return songHeld;
            }
            if (songHeld.getWinProbability() > best.getWinProbability()) {
                best = songHeld;
            }
        }

        // 3. Also evaluate Gamble lines WITHOUT dumping excess cards from hand first
        // so hand size H is maximized before Gamble resolves (only when initial state had
        // fast-mana or land plays that setup consumed).
        if (gambleDepth == 0 && maxGambleDepth > 0 && hasGambleAccess(state) && hasHoldableSetupForGamble(state)) {
            SolveResult gambleBest = evaluateGambleHoldingHand(state, respinDepth, gambleDepth, drawChainDepth);
            if (gambleBest.getWinProbability() > best.getWinProbability()) {
                best = gambleBest;
            }
        }

        return best;
    }

    private boolean hasHoldableSetupForGamble(TesGameState state) {
        return state.landDropsRemaining > 0
                || state.lotusPetals > 0
                || state.hand.contains(TesCard.DARK_RITUAL)
                || state.hand.contains(TesCard.RITE_OF_FLAME)
                || state.hand.contains(TesCard.LOTUS_PETAL)
                || state.hand.contains(TesCard.MOX_OPAL)
                || state.hand.contains(TesCard.MOX_DIAMOND)
                || state.hand.contains(TesCard.CHROME_MOX)
                || state.hand.contains(TesCard.LIONS_EYE_DIAMOND)
                || state.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE);
    }

    /**
     * Explores optimal land drops and Chrome Mox imprint variants, then plays free/ritual mana
     * and evaluates all deterministic kills, engines, re-spins, and fallbacks.
     */
    private SolveResult exploreSetupBranches(TesGameState state, int respinDepth, int gambleDepth,
                                             int drawChainDepth, int setupBranchDepth) {
        if (state.deckedOut) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        // If Song of Creation is already on board, cast spells one by one so each +2 draw updates decisions
        if (state.songOfCreationOnBoard > 0 && drawChainDepth < 16) {
            return evaluateUnderSongOfCreation(state, respinDepth, gambleDepth, drawChainDepth);
        }

        // Always play Mox Diamond before a land drop when a land is available to discard
        while (hasCastableCard(state, TesCard.MOX_DIAMOND)) {
            TesCard discardLand = TesGameState.pickBestLandToDiscardForMoxDiamond(state.hand);
            if (discardLand == null) {
                break;
            }
            state.castMoxDiamond(!state.hand.contains(TesCard.MOX_DIAMOND), discardLand);
        }

        // Branch on land drop if available and meaningful choice exists
        if (state.landDropsRemaining > 0 && setupBranchDepth < 3) {
            List<LandPlayChoice> landChoices = enumerateMeaningfulLandPlays(state);
            if (!landChoices.isEmpty()) {
                int maxLands = (gambleDepth > 0 || respinDepth > 0) ? 1 : landChoices.size();
                SolveResult best = new SolveResult(0.0, WinCategory.LOSS);
                for (int i = 0; i < maxLands; i++) {
                    LandPlayChoice choice = landChoices.get(i);
                    TesGameState next = state.copy();
                    next.playLand(choice.card, choice.fromGraveyard, rng);
                    SolveResult r = exploreSetupBranches(next, respinDepth, gambleDepth, drawChainDepth, setupBranchDepth + 1);
                    if (r.getWinProbability() >= 1.0 - EPS) {
                        return r;
                    }
                    if (r.getWinProbability() > best.getWinProbability()) {
                        best = r;
                    }
                }
                return best;
            }
        }

        // Cast 0-mana non-Chrome-Mox artifacts (Petal, LED, and first Mox Opal).
        // Defer duplicate Mox Opal until after Chrome Mox so Metalcraft can be reached first!
        playFreeZeroManaArtifacts(state, false);

        // If Chrome Mox is available, consider useful imprint choices vs unimprinted
        if (hasCastableCard(state, TesCard.CHROME_MOX) && setupBranchDepth < 4) {
            boolean fromGy = !state.hand.contains(TesCard.CHROME_MOX);
            List<TesCard> imprintChoices = enumerateChromeMoxImprints(state);
            int maxImprints = (gambleDepth > 0 || respinDepth > 0) ? Math.min(2, imprintChoices.size()) : imprintChoices.size();
            SolveResult best = new SolveResult(0.0, WinCategory.LOSS);
            for (int i = 0; i < maxImprints; i++) {
                TesCard imprint = imprintChoices.get(i);
                TesGameState next = state.copy();
                next.castChromeMox(fromGy, imprint);
                SolveResult r = exploreSetupBranches(next, respinDepth, gambleDepth, drawChainDepth, setupBranchDepth + 1);
                if (r.getWinProbability() >= 1.0 - EPS) {
                    return r;
                }
                if (r.getWinProbability() > best.getWinProbability()) {
                    best = r;
                }
            }
            return best;
        }

        // Now cast any duplicate Mox Opal(s) after Chrome Moxes are on the battlefield
        playFreeZeroManaArtifacts(state, true);

        // Exile Simian Spirit Guide from hand for {R} (mana ability; does not add storm)
        while (state.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            state.exileSimianSpiritGuideFromHand();
        }

        // Cast mana-positive rituals (Dark Ritual, Cabal Ritual, Rite of Flame)
        boolean castRitual;
        do {
            castRitual = playOneManaPositiveRitual(state);
        } while (castRitual);

        // Metalcraft bridge: if Mox Opal is untapped at 2 artifacts and we have {1} + a {1}-mana artifact,
        // cast it to unlock Metalcraft (Mox Opal refunds the {1} as any color + +1 storm + +1 Bargain!).
        if (state.moxOpalOnBoard == 1 && !state.moxOpalTapped && state.getArtifactCount() == 2
                && state.canPay(0, 0, 0, 0, 1, false, true)) {
            castOneManaBridgeArtifact(state, false);
        }

        // Now evaluate terminal lines, engines, re-spins, and draw fallbacks on this prepared state
        return evaluatePreparedState(state, respinDepth, gambleDepth, drawChainDepth);
    }

    private boolean castOneManaBridgeArtifact(TesGameState state, boolean allowSacrificePetals) {
        for (TesCard art : List.of(TesCard.PYRITE_SPELLBOMB, TesCard.GIANTS_BOULDER, TesCard.HAYWIRE_MITE)) {
            if (hasCastableCard(state, art) && state.canPay(0, 0, 0, 0, 1, allowSacrificePetals, true)) {
                boolean fromGy = !state.hand.contains(art);
                state.tryPay(0, 0, 0, 0, 1, allowSacrificePetals, true);
                state.removeCardFromZone(art, fromGy);
                state.onSpellCastResolvedTriggers();
                if (art == TesCard.PYRITE_SPELLBOMB) {
                    state.pyriteSpellbombs++;
                } else if (art == TesCard.GIANTS_BOULDER) {
                    state.giantsBoulderUntapped++;
                    state.scryTwo();
                } else {
                    state.haywireMites++;
                }
                return true;
            }
        }
        return false;
    }

    private SolveResult evaluatePreparedState(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        // Check direct lethal Tendrils lines immediately
        SolveResult direct = checkDirectTendrilsLines(state);
        if (direct != null) {
            return direct;
        }

        // Check if casting cheap storm/damage cards (Pyrite Spellbomb, Veil, Boulder, Squelcher, Gamble, Thoughtseize)
        // unlocks a direct Tendrils kill
        SolveResult withExtraStorm = tryReachLethalViaCheapSpells(state, 0);
        if (withExtraStorm != null) {
            return withExtraStorm;
        }

        SolveResult best = new SolveResult(0.0, WinCategory.LOSS);

        // Bargain fodder bridge: if Beseech is available with 5+ mana ({1}{B}{B}{B} + {1}) and 0 Bargain fodder,
        // deploy a {1}-mana artifact so Beseech can be bargained into Tendrils or Gaea's Will.
        if (hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)
                && !state.hasBargainFodder(true, false, false)
                && state.canPay(3, 0, 0, 0, 2, true, true)) {
            TesGameState bridged = state.copy();
            if (castOneManaBridgeArtifact(bridged, true)) {
                SolveResult bridgeRes = evaluatePreparedState(bridged, respinDepth, gambleDepth, drawChainDepth);
                if (bridgeRes.getWinProbability() >= 1.0 - EPS) {
                    return bridgeRes;
                }
                if (bridgeRes.getWinProbability() > best.getWinProbability()) {
                    best = bridgeRes;
                }
            }
        }

        // Engine 1: Bargained Beseech (or Burning Wish -> SB Beseech) -> Gaea's Will
        if (!state.gaeaWillActive && drawChainDepth < 12) {
            SolveResult gaeaResult = tryGaeasWillEngine(state, respinDepth, gambleDepth, drawChainDepth);
            if (gaeaResult.getWinProbability() >= 1.0 - EPS) {
                return gaeaResult;
            }
            if (gaeaResult.getWinProbability() > best.getWinProbability()) {
                best = gaeaResult;
            }
        }

        // Engine 2: Song of Creation (from hand or via Bargained Beseech)
        if (drawChainDepth < 12) {
            SolveResult songResult = trySongOfCreationEngine(state, respinDepth, gambleDepth, drawChainDepth);
            if (songResult.getWinProbability() >= 1.0 - EPS) {
                return songResult;
            }
            if (songResult.getWinProbability() > best.getWinProbability()) {
                best = songResult;
            }
        }

        // Engine 3: Burning Wish -> Peer into the Abyss
        if (drawChainDepth < 10 && state.sideboard.contains(TesCard.PEER_INTO_THE_ABYSS)) {
            SolveResult peerResult = tryPeerIntoTheAbyss(state, respinDepth, gambleDepth, drawChainDepth);
            if (peerResult.getWinProbability() >= 1.0 - EPS) {
                return peerResult;
            }
            if (peerResult.getWinProbability() > best.getWinProbability()) {
                best = peerResult;
            }
        }

        // Engine 4: Burning Wish -> Boomerang Basics (draw + recast 0-mana artifact)
        if (drawChainDepth < 10 && state.sideboard.contains(TesCard.BOOMERANG_BASICS)) {
            SolveResult boomResult = tryBoomerangBasics(state, respinDepth, gambleDepth, drawChainDepth);
            if (boomResult.getWinProbability() >= 1.0 - EPS) {
                return boomResult;
            }
            if (boomResult.getWinProbability() > best.getWinProbability()) {
                best = boomResult;
            }
        }

        // Engine 5: Pyrite Spellbomb draw 1 / Giant's Boulder scry 2
        if (drawChainDepth < 10) {
            SolveResult drawArtifactResult = tryDrawArtifacts(state, respinDepth, gambleDepth, drawChainDepth);
            if (drawArtifactResult.getWinProbability() >= 1.0 - EPS) {
                return drawArtifactResult;
            }
            if (drawArtifactResult.getWinProbability() > best.getWinProbability()) {
                best = drawArtifactResult;
            }
        }

        // Engine 6: Echo of Eons Re-Spin or Runehorn Hellkite Re-Spin
        if (respinDepth < maxRespins) {
            SolveResult echoRespin = tryEchoRespin(state, respinDepth, gambleDepth, drawChainDepth);
            if (echoRespin.getWinProbability() >= 1.0 - EPS) {
                return echoRespin;
            }
            if (echoRespin.getWinProbability() > best.getWinProbability()) {
                best = echoRespin;
            }

            SolveResult hellkiteRespin = tryRunehornHellkiteRespin(state, respinDepth, gambleDepth, drawChainDepth);
            if (hellkiteRespin.getWinProbability() >= 1.0 - EPS) {
                return hellkiteRespin;
            }
            if (hellkiteRespin.getWinProbability() > best.getWinProbability()) {
                best = hellkiteRespin;
            }
        }

        // Engine 7: Gamble from prepared state (e.g. after Dark Ritual or Chrome Mox made {R} or after LEDs are set up)
        if (gambleDepth < maxGambleDepth && hasCastableCard(state, TesCard.GAMBLE)) {
            SolveResult gambleFromPrepared = evaluateGambleOnCurrentState(state, respinDepth, gambleDepth, drawChainDepth);
            if (gambleFromPrepared.getWinProbability() > best.getWinProbability()) {
                best = gambleFromPrepared;
            }
        }

        // Last resort cantrip: Malevolent Rumble ({1}{G})
        if (drawChainDepth < 10 && best.getWinProbability() < 1.0 - EPS
                && hasCastableCard(state, TesCard.MALEVOLENT_RUMBLE)
                && state.canPay(0, 0, 0, 1, 1, true, true)) {
            SolveResult rumbleResult = tryMalevolentRumble(state, respinDepth, gambleDepth, drawChainDepth);
            if (rumbleResult.getWinProbability() > best.getWinProbability()) {
                best = rumbleResult;
            }
        }

        return best;
    }

    // -------------------------------------------------------------------------
    // Direct Tendrils of Agony Lethal Checks
    // -------------------------------------------------------------------------

    private boolean isTendrilsLethal(int stormBeforeTendrils, int opponentLife) {
        return 2 * (stormBeforeTendrils + 1) >= opponentLife;
    }

    private SolveResult checkDirectTendrilsLines(TesGameState state) {
        // 1. Natural Tendrils from hand or graveyard (if Gaea's Will active)
        if (isTendrilsLethal(state.stormCount, state.opponentLife)) {
            if (hasCastableCard(state, TesCard.TENDRILS_OF_AGONY)) {
                if (state.canPay(2, 0, 0, 0, 2, true, true)) {
                    return new SolveResult(1.0, WinCategory.DIRECT_NATURAL_TENDRILS);
                }
            }
            // Note: If Tendrils is in graveyard and Gaea's Will active, we CAN crack LED to pay {2}{B}{B}
            if (state.gaeaWillActive && state.graveyard.contains(TesCard.TENDRILS_OF_AGONY) && state.lionsEyeDiamonds > 0) {
                TesGameState probe = state.copy();
                while (probe.lionsEyeDiamonds > 0 && !probe.canPay(2, 0, 0, 0, 2, true, true)) {
                    probe.crackLionsEyeDiamond(MagicColor.BLACK);
                }
                if (probe.canPay(2, 0, 0, 0, 2, true, true)) {
                    return new SolveResult(1.0, WinCategory.DIRECT_NATURAL_TENDRILS);
                }
            }
        }

        // 2. Bargained Beseech -> maindeck Tendrils (storm +2: Beseech + Tendrils)
        if (state.library.contains(TesCard.TENDRILS_OF_AGONY)
                && isTendrilsLethal(state.stormCount + 1, state.opponentLife)
                && hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)) {
            if (canCastBargainedBeseech(state, true)) {
                return new SolveResult(1.0, WinCategory.DIRECT_BESEECH_TENDRILS);
            }
        }

        // 3. Bargained Beseech Chain (Beseech -> Beseech -> ... -> Tendrils)
        if (state.library.contains(TesCard.TENDRILS_OF_AGONY)
                && hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)) {
            int extraBeseechsInLib = countIn(state.library, TesCard.BESEECH_THE_MIRROR);
            for (int chainLen = 2; chainLen <= extraBeseechsInLib + 1; chainLen++) {
                if (isTendrilsLethal(state.stormCount + chainLen, state.opponentLife)
                        && canCastBargainedBeseechChain(state, chainLen)) {
                    return new SolveResult(1.0, WinCategory.BESEECH_CHAIN_TENDRILS);
                }
            }
        }

        // 4. Burning Wish -> Sideboard Tendrils (storm +2: Wish + Tendrils)
        if (state.sideboard.contains(TesCard.TENDRILS_OF_AGONY)
                && isTendrilsLethal(state.stormCount + 1, state.opponentLife)
                && hasCastableCard(state, TesCard.BURNING_WISH)) {
            if (canWishForTendrils(state)) {
                return new SolveResult(1.0, WinCategory.DIRECT_WISH_TENDRILS);
            }
        }

        // 5. Bargained Beseech -> free Burning Wish -> Sideboard Tendrils (storm +3)
        if (state.library.contains(TesCard.BURNING_WISH)
                && state.sideboard.contains(TesCard.TENDRILS_OF_AGONY)
                && isTendrilsLethal(state.stormCount + 2, state.opponentLife)
                && hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)) {
            if (canBeseechIntoWishIntoTendrils(state)) {
                return new SolveResult(1.0, WinCategory.BESEECH_WISH_TENDRILS);
            }
        }

        // 6. Burning Wish -> Sideboard Beseech -> Maindeck Tendrils (storm +3)
        if (state.sideboard.contains(TesCard.BESEECH_THE_MIRROR)
                && state.library.contains(TesCard.TENDRILS_OF_AGONY)
                && isTendrilsLethal(state.stormCount + 2, state.opponentLife)
                && hasCastableCard(state, TesCard.BURNING_WISH)) {
            if (canWishIntoBeseechIntoTendrils(state)) {
                return new SolveResult(1.0, WinCategory.BESEECH_WISH_TENDRILS);
            }
        }

        // 7. Burning Wish -> Sideboard Beseech -> Library Burning Wish -> Sideboard Tendrils (storm +4)
        if (state.sideboard.contains(TesCard.BESEECH_THE_MIRROR)
                && state.library.contains(TesCard.BURNING_WISH)
                && state.sideboard.contains(TesCard.TENDRILS_OF_AGONY)
                && isTendrilsLethal(state.stormCount + 3, state.opponentLife)
                && hasCastableCard(state, TesCard.BURNING_WISH)) {
            if (canWishIntoBeseechIntoWishIntoTendrils(state)) {
                return new SolveResult(1.0, WinCategory.BESEECH_WISH_TENDRILS);
            }
        }

        return null;
    }

    private boolean canCastBargainedBeseech(TesGameState state, boolean allowCrackLedBeforeBeseech) {
        TesGameState probe = state.copy();
        if (allowCrackLedBeforeBeseech && probe.gaeaWillActive && probe.graveyard.contains(TesCard.BESEECH_THE_MIRROR)) {
            while (probe.lionsEyeDiamonds > 0 && !probe.canPay(3, 0, 0, 0, 1, true, true)) {
                probe.crackLionsEyeDiamond(MagicColor.BLACK);
            }
        }
        if (!probe.tryPay(3, 0, 0, 0, 1, true, true)) {
            return false;
        }
        return probe.sacrificeBestBargainFodder(true, true, true);
    }

    private boolean canCastBargainedBeseechChain(TesGameState state, int totalBeseechs) {
        TesGameState probe = state.copy();
        if (probe.gaeaWillActive && probe.graveyard.contains(TesCard.BESEECH_THE_MIRROR)) {
            while (probe.lionsEyeDiamonds > 0 && !probe.canPay(3, 0, 0, 0, 1, true, true)) {
                probe.crackLionsEyeDiamond(MagicColor.BLACK);
            }
        }
        if (!probe.tryPay(3, 0, 0, 0, 1, true, true)) {
            return false;
        }
        for (int i = 0; i < totalBeseechs; i++) {
            if (!probe.sacrificeBestBargainFodder(true, true, true)) {
                return false;
            }
        }
        return true;
    }

    private boolean canWishForTendrils(TesGameState state) {
        // Option A: pay {3}{B}{B}{R} directly without needing LED
        if (state.canPay(2, 1, 0, 0, 3, true, true)) {
            return true;
        }
        // Option B: cast Burning Wish ({1}{R}), hold priority, crack LED(s) for {B}{B}{B}, then pay {2}{B}{B}
        if (state.lionsEyeDiamonds > 0) {
            TesGameState probe = state.copy();
            if (probe.tryPay(0, 1, 0, 0, 1, true, true)) {
                while (probe.lionsEyeDiamonds > 0 && !probe.canPay(2, 0, 0, 0, 2, true, true)) {
                    probe.crackLionsEyeDiamond(MagicColor.BLACK);
                }
                if (probe.canPay(2, 0, 0, 0, 2, true, true)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean canBeseechIntoWishIntoTendrils(TesGameState state) {
        // Pay {1}{B}{B}{B} + Bargain for Beseech, hold priority to crack LED(s) if available, then pay {2}{B}{B} for Tendrils
        TesGameState probe = state.copy();
        if (probe.gaeaWillActive && probe.graveyard.contains(TesCard.BESEECH_THE_MIRROR)) {
            while (probe.lionsEyeDiamonds > 0 && !probe.canPay(3, 0, 0, 0, 1, true, true)) {
                probe.crackLionsEyeDiamond(MagicColor.BLACK);
            }
        }
        if (!probe.tryPay(3, 0, 0, 0, 1, true, true)) {
            return false;
        }
        if (!probe.sacrificeBestBargainFodder(true, true, false)) {
            // Try allowing sacrificing LED if we don't need LED for {2}{B}{B}
            TesGameState probeSacLed = state.copy();
            if (probeSacLed.tryPay(3, 0, 0, 0, 1, true, true)
                    && probeSacLed.sacrificeBestBargainFodder(true, true, true)
                    && probeSacLed.canPay(2, 0, 0, 0, 2, true, true)) {
                return true;
            }
            return false;
        }
        // Now crack remaining LEDs in response to Beseech before Wish resolves
        while (probe.lionsEyeDiamonds > 0 && !probe.canPay(2, 0, 0, 0, 2, true, true)) {
            probe.crackLionsEyeDiamond(MagicColor.BLACK);
        }
        return probe.canPay(2, 0, 0, 0, 2, true, true);
    }

    private boolean canWishIntoBeseechIntoTendrils(TesGameState state) {
        TesGameState probe = state.copy();
        if (probe.gaeaWillActive && probe.graveyard.contains(TesCard.BURNING_WISH)) {
            while (probe.lionsEyeDiamonds > 0 && !probe.canPay(0, 1, 0, 0, 1, true, true)) {
                probe.crackLionsEyeDiamond(MagicColor.BLACK);
            }
        }
        if (!probe.tryPay(0, 1, 0, 0, 1, true, true)) {
            return false;
        }
        // Hold priority on Burning Wish and crack LED(s) for {B}{B}{B}
        while (probe.lionsEyeDiamonds > 0 && !probe.canPay(3, 0, 0, 0, 1, true, true)) {
            probe.crackLionsEyeDiamond(MagicColor.BLACK);
        }
        if (!probe.tryPay(3, 0, 0, 0, 1, true, true)) {
            return false;
        }
        return probe.sacrificeBestBargainFodder(true, true, true);
    }

    private boolean canWishIntoBeseechIntoWishIntoTendrils(TesGameState state) {
        TesGameState probe = state.copy();
        if (!probe.tryPay(0, 1, 0, 0, 1, true, true)) {
            return false;
        }
        // Crack LEDs before paying for SB Beseech
        while (probe.lionsEyeDiamonds > 0 && !probe.canPay(5, 0, 0, 0, 3, true, true)) {
            probe.crackLionsEyeDiamond(MagicColor.BLACK);
        }
        if (!probe.tryPay(3, 0, 0, 0, 1, true, true)) {
            return false;
        }
        if (!probe.sacrificeBestBargainFodder(true, true, true)) {
            return false;
        }
        return probe.canPay(2, 0, 0, 0, 2, true, true);
    }

    /**
     * Tries casting cheap non-tutor spells (Pyrite Spellbomb, Veil of Summer, Giant's Boulder,
     * Hexing Squelcher, Gamble, Thoughtseize, or Pyrite shock for 2 damage) to build storm / drop life.
     */
    private SolveResult tryReachLethalViaCheapSpells(TesGameState state, int depth) {
        if (depth >= 4) {
            return null;
        }
        // Activate Pyrite Spellbomb for 2 damage ({R}, Sac) to reduce Tendrils storm threshold by 1
        if (state.pyriteSpellbombs > 0 && state.canPay(0, 1, 0, 0, 0, true, true)) {
            TesGameState next = state.copy();
            next.tryPay(0, 1, 0, 0, 0, true, true);
            if (next.getArtifactCount() == 3) next.tapMoxOpalIfMetalcraftUntapped();
            next.pyriteSpellbombs--;
            next.moveToGraveyard(TesCard.PYRITE_SPELLBOMB);
            next.opponentLife = Math.max(0, next.opponentLife - 2);
            SolveResult r = checkDirectTendrilsLines(next);
            if (r != null) return r;
            r = tryReachLethalViaCheapSpells(next, depth + 1);
            if (r != null) return r;
        }

        // Cast 1-mana storm boosters: Veil of Summer ({G}), Gamble ({R}), Pyrite Spellbomb ({1}), Giant's Boulder ({1}),
        // Thoughtseize ({B}), Haywire Mite ({1}), Hexing Squelcher ({1}{R})
        record CheapCast(TesCard card, int b, int r, int u, int g, int gen) { }
        List<CheapCast> candidates = List.of(
                new CheapCast(TesCard.VEIL_OF_SUMMER, 0, 0, 0, 1, 0),
                new CheapCast(TesCard.PYRITE_SPELLBOMB, 0, 0, 0, 0, 1),
                new CheapCast(TesCard.GIANTS_BOULDER, 0, 0, 0, 0, 1),
                new CheapCast(TesCard.HAYWIRE_MITE, 0, 0, 0, 0, 1),
                new CheapCast(TesCard.THOUGHTSEIZE, 1, 0, 0, 0, 0),
                new CheapCast(TesCard.HEXING_SQUELCHER, 0, 1, 0, 0, 1)
        );
        for (CheapCast c : candidates) {
            if (!hasCastableCard(state, c.card)) continue;
            if (!state.canPay(c.b, c.r, c.u, c.g, c.gen, true, true)) continue;
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(c.card);
            next.tryPay(c.b, c.r, c.u, c.g, c.gen, true, true);
            next.removeCardFromZone(c.card, fromGy);
            next.onSpellCastResolvedTriggers();
            if (c.card == TesCard.PYRITE_SPELLBOMB) next.pyriteSpellbombs++;
            else if (c.card == TesCard.GIANTS_BOULDER) {
                next.giantsBoulderUntapped++;
                next.scryTwo();
            }
            else if (c.card == TesCard.HAYWIRE_MITE) next.haywireMites++;
            else if (c.card.isInstant() || c.card.isSorcery()) next.moveToGraveyard(c.card);
            // Note: Hexing Squelcher stays on board as creature (non-artifact)

            SolveResult r = checkDirectTendrilsLines(next);
            if (r != null) return r;
            r = tryReachLethalViaCheapSpells(next, depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Engine 1: Gaea's Will Loop
    // -------------------------------------------------------------------------

    private SolveResult tryGaeasWillEngine(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (!state.library.contains(TesCard.GAEAS_WILL)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        SolveResult best = new SolveResult(0.0, WinCategory.LOSS);

        // Path A: Cast Beseech (Bargained) -> Gaea's Will
        if (hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)) {
            boolean fromGy = !state.hand.contains(TesCard.BESEECH_THE_MIRROR);
            TesGameState base = state.copy();
            if (base.tryPay(3, 0, 0, 0, 1, true, true)
                    && base.sacrificeBestBargainFodder(true, true, false)) {
                base.removeCardFromZone(TesCard.BESEECH_THE_MIRROR, fromGy);
                // Beseech resolves -> casts Gaea's Will from library without paying mana cost
                base.library.remove(TesCard.GAEAS_WILL);
                SolveResult r = evaluatePostGaeasWillWithLedChoices(base, true, respinDepth, gambleDepth, drawChainDepth);
                if (r.getWinProbability() >= 1.0 - EPS) {
                    return r;
                }
                if (r.getWinProbability() > best.getWinProbability()) {
                    best = r;
                }
            }
            // Fallback allowing sacrificing LED as Bargain fodder if no other fodder exists
            TesGameState baseSacLed = state.copy();
            if (baseSacLed.tryPay(3, 0, 0, 0, 1, true, true)
                    && baseSacLed.sacrificeBestBargainFodder(true, true, true)) {
                baseSacLed.removeCardFromZone(TesCard.BESEECH_THE_MIRROR, fromGy);
                baseSacLed.library.remove(TesCard.GAEAS_WILL);
                SolveResult r = evaluatePostGaeasWillWithLedChoices(baseSacLed, true, respinDepth, gambleDepth, drawChainDepth);
                if (r.getWinProbability() >= 1.0 - EPS) {
                    return r;
                }
                if (r.getWinProbability() > best.getWinProbability()) {
                    best = r;
                }
            }
        }

        // Path B: Burning Wish -> Sideboard Beseech -> Library Gaea's Will
        if (hasCastableCard(state, TesCard.BURNING_WISH)
                && state.sideboard.contains(TesCard.BESEECH_THE_MIRROR)) {
            boolean wishFromGy = !state.hand.contains(TesCard.BURNING_WISH);
            TesGameState wishPaid = state.copy();
            if (wishPaid.tryPay(0, 1, 0, 0, 1, true, true)) {
                wishPaid.removeCardFromZone(TesCard.BURNING_WISH, wishFromGy);
                wishPaid.exile.add(TesCard.BURNING_WISH);
                wishPaid.onSpellCastResolvedTriggers();
                wishPaid.sideboard.remove(TesCard.BESEECH_THE_MIRROR);
                wishPaid.hand.add(TesCard.BESEECH_THE_MIRROR);

                // Crack 1 LED in response to Burning Wish if needed to pay {1}{B}{B}{B}
                if (wishPaid.canPay(3, 0, 0, 0, 1, true, true)
                        && wishPaid.hasBargainFodder(true, true, false)) {
                    TesGameState postWish = wishPaid.copy();
                    postWish.tryPay(3, 0, 0, 0, 1, true, true);
                    postWish.sacrificeBestBargainFodder(true, true, false);
                    postWish.hand.remove(TesCard.BESEECH_THE_MIRROR);
                    postWish.library.remove(TesCard.GAEAS_WILL);
                    SolveResult r = evaluatePostGaeasWillWithLedChoices(postWish, true, respinDepth, gambleDepth, drawChainDepth);
                    if (r.getWinProbability() >= 1.0 - EPS) return r;
                    if (r.getWinProbability() > best.getWinProbability()) best = r;
                }
                if (wishPaid.lionsEyeDiamonds > 0) {
                    TesGameState postLedWish = state.copy();
                    postLedWish.tryPay(0, 1, 0, 0, 1, true, true);
                    postLedWish.removeCardFromZone(TesCard.BURNING_WISH, wishFromGy);
                    postLedWish.exile.add(TesCard.BURNING_WISH);
                    postLedWish.onSpellCastResolvedTriggers();
                    postLedWish.crackLionsEyeDiamond(MagicColor.BLACK);
                    postLedWish.sideboard.remove(TesCard.BESEECH_THE_MIRROR);
                    postLedWish.hand.add(TesCard.BESEECH_THE_MIRROR);
                    if (postLedWish.tryPay(3, 0, 0, 0, 1, true, true)
                            && postLedWish.sacrificeBestBargainFodder(true, true, true)) {
                        postLedWish.hand.remove(TesCard.BESEECH_THE_MIRROR);
                        postLedWish.library.remove(TesCard.GAEAS_WILL);
                        SolveResult r = evaluatePostGaeasWillWithLedChoices(postLedWish, true, respinDepth, gambleDepth, drawChainDepth);
                        if (r.getWinProbability() >= 1.0 - EPS) return r;
                        if (r.getWinProbability() > best.getWinProbability()) best = r;
                    }
                }
            }
        }

        return best;
    }

    private SolveResult evaluatePostGaeasWillWithLedChoices(TesGameState postBeseechCost, boolean viaBeseech,
                                                            int respinDepth, int gambleDepth, int drawChainDepth) {
        List<Byte> ledColorCandidates = new ArrayList<>();
        ledColorCandidates.add(MagicColor.BLACK);
        if (postBeseechCost.lionsEyeDiamonds > 0) {
            if (postBeseechCost.hand.contains(TesCard.BURNING_WISH)
                    || postBeseechCost.graveyard.contains(TesCard.BURNING_WISH)
                    || postBeseechCost.hand.contains(TesCard.GAMBLE)
                    || postBeseechCost.graveyard.contains(TesCard.GAMBLE)) {
                ledColorCandidates.add(MagicColor.RED);
            }
        }

        SolveResult best = new SolveResult(0.0, WinCategory.LOSS);
        int loops = postBeseechCost.lionsEyeDiamonds > 0 ? ledColorCandidates.size() : 1;
        for (int i = 0; i < loops; i++) {
            byte ledColor = ledColorCandidates.get(i);
            TesGameState next = postBeseechCost.copy();
            next.tapMoxOpalIfMetalcraftUntapped();
            while (next.lotusPetals > 0) {
                next.sacrificeLotusPetal(MagicColor.BLACK);
            }
            // Hold priority on Beseech, crack all LEDs before Gaea's Will resolves so discarded hand lands in GY
            while (next.lionsEyeDiamonds > 0) {
                next.crackLionsEyeDiamond(ledColor);
            }
            if (viaBeseech) {
                // Beseech cast + Gaea's Will cast (Beseech goes to GY before Gaea's Will resolves!)
                next.onSpellCastResolvedTriggers(); // Beseech cast
                next.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);
            }
            next.onSpellCastResolvedTriggers(); // Gaea's Will cast
            next.gaeaWillActive = true;
            next.exile.add(TesCard.GAEAS_WILL);

            SolveResult r = solveInternal(next, respinDepth, gambleDepth, drawChainDepth + 1);
            if (r.getWinProbability() >= 1.0 - EPS) {
                return new SolveResult(1.0, WinCategory.GAEAS_WILL_LOOP);
            }
            if (r.getWinProbability() > best.getWinProbability()) {
                best = new SolveResult(r.getWinProbability(),
                        r.getWinProbability() > 0.0 ? WinCategory.GAEAS_WILL_LOOP : WinCategory.LOSS);
            }
        }
        return best;
    }

    // -------------------------------------------------------------------------
    // Engine 2: Song of Creation
    // -------------------------------------------------------------------------

    private SolveResult trySongOfCreationEngine(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        SolveResult best = new SolveResult(0.0, WinCategory.LOSS);

        // Cast Song of Creation directly ({1}{G}{U}{R})
        if (hasCastableCard(state, TesCard.SONG_OF_CREATION) && state.canPay(0, 1, 1, 1, 1, true, true)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.SONG_OF_CREATION);
            next.tryPay(0, 1, 1, 1, 1, true, true);
            next.removeCardFromZone(TesCard.SONG_OF_CREATION, fromGy);
            next.onSpellCastResolvedTriggers();
            next.songOfCreationOnBoard++;
            next.landDropsRemaining++;
            SolveResult r = evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
            if (r.getWinProbability() >= 1.0 - EPS) {
                return new SolveResult(1.0, WinCategory.SONG_OF_CREATION_CHAIN);
            }
            if (r.getWinProbability() > best.getWinProbability()) {
                best = r;
            }
        }

        // Cast Bargained Beseech -> Song of Creation (MV 4 <= 4!)
        if (state.library.contains(TesCard.SONG_OF_CREATION)
                && hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)
                && canCastBargainedBeseech(state, true)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.BESEECH_THE_MIRROR);
            if (fromGy) {
                while (next.lionsEyeDiamonds > 0 && !next.canPay(3, 0, 0, 0, 1, true, true)) {
                    next.crackLionsEyeDiamond(MagicColor.BLACK);
                }
            }
            if (next.tryPay(3, 0, 0, 0, 1, true, true)
                    && next.sacrificeBestBargainFodder(false, true, true)) {
                next.removeCardFromZone(TesCard.BESEECH_THE_MIRROR, fromGy);
                next.onSpellCastResolvedTriggers();
                next.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);

                next.library.remove(TesCard.SONG_OF_CREATION);
                next.onSpellCastResolvedTriggers();
                next.songOfCreationOnBoard++;
                next.landDropsRemaining++;
                SolveResult r = evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
                if (r.getWinProbability() >= 1.0 - EPS) {
                    return new SolveResult(1.0, WinCategory.SONG_OF_CREATION_CHAIN);
                }
                if (r.getWinProbability() > best.getWinProbability()) {
                    best = r;
                }
            }
        }

        // Cast Burning Wish -> Sideboard Beseech -> Song of Creation
        if (state.library.contains(TesCard.SONG_OF_CREATION)
                && state.sideboard.contains(TesCard.BESEECH_THE_MIRROR)
                && hasCastableCard(state, TesCard.BURNING_WISH)
                && canWishIntoBeseechIntoTendrils(state)) {
            TesGameState next = state.copy();
            boolean wishFromGy = !next.hand.contains(TesCard.BURNING_WISH);
            if (next.tryPay(0, 1, 0, 0, 1, true, true)) {
                next.removeCardFromZone(TesCard.BURNING_WISH, wishFromGy);
                next.exile.add(TesCard.BURNING_WISH);
                next.onSpellCastResolvedTriggers();
                while (next.lionsEyeDiamonds > 0 && !next.canPay(3, 0, 0, 0, 1, true, true)) {
                    next.crackLionsEyeDiamond(MagicColor.BLACK);
                }
                next.sideboard.remove(TesCard.BESEECH_THE_MIRROR);
                if (next.tryPay(3, 0, 0, 0, 1, true, true)
                        && next.sacrificeBestBargainFodder(false, true, true)) {
                    next.onSpellCastResolvedTriggers();
                    next.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);

                    next.library.remove(TesCard.SONG_OF_CREATION);
                    next.onSpellCastResolvedTriggers();
                    next.songOfCreationOnBoard++;
                    next.landDropsRemaining++;
                    SolveResult r = evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
                    if (r.getWinProbability() >= 1.0 - EPS) {
                        return new SolveResult(1.0, WinCategory.SONG_OF_CREATION_CHAIN);
                    }
                    if (r.getWinProbability() > best.getWinProbability()) {
                        best = r;
                    }
                }
            }
        }

        return best;
    }

    private SolveResult trySongOfCreationHoldingArtifacts(TesGameState rawState, int respinDepth,
                                                            int gambleDepth, int drawChainDepth) {
        boolean canReachSong = hasCastableCard(rawState, TesCard.SONG_OF_CREATION)
                || (rawState.library.contains(TesCard.SONG_OF_CREATION)
                    && (hasCastableCard(rawState, TesCard.BESEECH_THE_MIRROR)
                        || (rawState.sideboard.contains(TesCard.BESEECH_THE_MIRROR)
                            && hasCastableCard(rawState, TesCard.BURNING_WISH))));
        if (!canReachSong) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        List<TesCard> holdOrder = List.of(
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.MOX_OPAL,
                TesCard.CHROME_MOX,
                TesCard.LOTUS_PETAL
        );
        TesCard held = null;
        for (TesCard candidate : holdOrder) {
            if (rawState.hand.contains(candidate)) {
                held = candidate;
                break;
            }
        }
        if (held == null) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        TesGameState prep = rawState.copy();
        prep.hand.remove(held);
        if (prep.landDropsRemaining > 0) {
            List<LandPlayChoice> lands = enumerateMeaningfulLandPlays(prep);
            if (!lands.isEmpty()) {
                prep.playLand(lands.get(0).card, lands.get(0).fromGraveyard, rng);
            }
        }
        playFreeZeroManaArtifacts(prep, false);
        if (hasCastableCard(prep, TesCard.CHROME_MOX)) {
            boolean fromGy = !prep.hand.contains(TesCard.CHROME_MOX);
            List<TesCard> imprints = enumerateChromeMoxImprints(prep);
            prep.castChromeMox(fromGy, imprints.get(0));
        }
        playFreeZeroManaArtifacts(prep, true);
        boolean castRitual;
        do {
            castRitual = playOneManaPositiveRitual(prep);
        } while (castRitual);

        prep.hand.add(held);
        return trySongOfCreationEngine(prep, respinDepth, gambleDepth, drawChainDepth);
    }

    private SolveResult evaluateUnderSongOfCreation(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (state.deckedOut) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        // Check if we can already win right now (note: sacrificing Song to Bargain Beseech avoids drawing 2)
        SolveResult direct = checkDirectTendrilsLines(state);
        if (direct != null) {
            return new SolveResult(1.0, WinCategory.SONG_OF_CREATION_CHAIN);
        }
        if (drawChainDepth >= 16) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        // Play land drop if available (prefers colored duals or Urza's Saga)
        if (state.landDropsRemaining > 0) {
            List<LandPlayChoice> lands = enumerateMeaningfulLandPlays(state);
            if (!lands.isEmpty()) {
                TesGameState next = state.copy();
                next.playLand(lands.get(0).card, lands.get(0).fromGraveyard, rng);
                return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth);
            }
        }
        if (state.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            TesGameState next = state.copy();
            next.exileSimianSpiritGuideFromHand();
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth);
        }

        // Check library size before triggering Song's draw 2
        int drawNeeded = 2 * state.songOfCreationOnBoard;
        if (state.library.size() < drawNeeded) {
            // Sacrifice Song of Creation to Bargain Beseech so Song doesn't deck us
            if (hasCastableCard(state, TesCard.BESEECH_THE_MIRROR) && state.songOfCreationOnBoard > 0) {
                TesGameState probe = state.copy();
                if (probe.tryPay(3, 0, 0, 0, 1, true, true)) {
                    boolean fromGy = !probe.hand.contains(TesCard.BESEECH_THE_MIRROR);
                    probe.songOfCreationOnBoard--;
                    probe.moveToGraveyard(TesCard.SONG_OF_CREATION);
                    probe.removeCardFromZone(TesCard.BESEECH_THE_MIRROR, fromGy);
                    probe.onSpellCastResolvedTriggers();
                    probe.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);
                    if (probe.library.contains(TesCard.TENDRILS_OF_AGONY)
                            && isTendrilsLethal(probe.stormCount, probe.opponentLife)) {
                        return new SolveResult(1.0, WinCategory.SONG_OF_CREATION_CHAIN);
                    }
                    if (probe.library.contains(TesCard.BURNING_WISH)
                            && probe.sideboard.contains(TesCard.TENDRILS_OF_AGONY)
                            && isTendrilsLethal(probe.stormCount + 1, probe.opponentLife)
                            && probe.canPay(2, 0, 0, 0, 2, true, true)) {
                        return new SolveResult(1.0, WinCategory.SONG_OF_CREATION_CHAIN);
                    }
                }
            }
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        // Cast next free/cheap spell to trigger Song of Creation (+2 cards)
        // Priority: Lotus Petal, Mox Opal, Chrome Mox, LED, Dark Ritual, Veil, Pyrite, Giant's Boulder, Gamble, Burning Wish -> Boomerang
        if (hasCastableCard(state, TesCard.LOTUS_PETAL)) {
            TesGameState next = state.copy();
            next.castLotusPetal(!next.hand.contains(TesCard.LOTUS_PETAL));
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.MOX_OPAL)) {
            TesGameState next = state.copy();
            next.castMoxOpal(!next.hand.contains(TesCard.MOX_OPAL));
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.MOX_DIAMOND)) {
            TesGameState next = state.copy();
            TesCard discardLand = TesGameState.pickBestLandToDiscardForMoxDiamond(next.hand);
            next.castMoxDiamond(!next.hand.contains(TesCard.MOX_DIAMOND), discardLand);
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.CHROME_MOX)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.CHROME_MOX);
            List<TesCard> imprints = enumerateChromeMoxImprints(next);
            TesCard chosen = imprints.get(0);
            next.castChromeMox(fromGy, chosen);
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.LIONS_EYE_DIAMOND)) {
            TesGameState next = state.copy();
            next.castLionsEyeDiamond(!next.hand.contains(TesCard.LIONS_EYE_DIAMOND));
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.DARK_RITUAL) && state.canPay(1, 0, 0, 0, 0, true, true)) {
            TesGameState next = state.copy();
            playOneManaPositiveRitual(next);
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.VEIL_OF_SUMMER) && state.canPay(0, 0, 0, 1, 0, true, true)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.VEIL_OF_SUMMER);
            next.tryPay(0, 0, 0, 1, 0, true, true);
            next.removeCardFromZone(TesCard.VEIL_OF_SUMMER, fromGy);
            next.moveToGraveyard(TesCard.VEIL_OF_SUMMER);
            next.onSpellCastResolvedTriggers();
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.PYRITE_SPELLBOMB) && state.canPay(0, 0, 0, 0, 1, true, true)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.PYRITE_SPELLBOMB);
            next.tryPay(0, 0, 0, 0, 1, true, true);
            next.removeCardFromZone(TesCard.PYRITE_SPELLBOMB, fromGy);
            next.pyriteSpellbombs++;
            next.onSpellCastResolvedTriggers();
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.GIANTS_BOULDER) && state.canPay(0, 0, 0, 0, 1, true, true)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.GIANTS_BOULDER);
            next.tryPay(0, 0, 0, 0, 1, true, true);
            next.removeCardFromZone(TesCard.GIANTS_BOULDER, fromGy);
            next.giantsBoulderUntapped++;
            next.onSpellCastResolvedTriggers();
            next.scryTwo();
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.GAMBLE) && state.canPay(0, 1, 0, 0, 0, true, true)) {
            // Even if Gamble discards randomly, Song triggers +2 cards first!
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.GAMBLE);
            next.tryPay(0, 1, 0, 0, 0, true, true);
            next.removeCardFromZone(TesCard.GAMBLE, fromGy);
            next.moveToGraveyard(TesCard.GAMBLE);
            next.onSpellCastResolvedTriggers();
            // Tutor LED or Lotus Petal or Beseech into hand and discard random card
            TesCard target = next.library.contains(TesCard.LIONS_EYE_DIAMOND) ? TesCard.LIONS_EYE_DIAMOND
                    : (next.library.contains(TesCard.LOTUS_PETAL) ? TesCard.LOTUS_PETAL
                    : (next.library.contains(TesCard.BESEECH_THE_MIRROR) ? TesCard.BESEECH_THE_MIRROR : null));
            if (target != null) {
                next.library.remove(target);
                next.hand.add(target);
            }
            if (!next.hand.isEmpty()) {
                TesCard discarded = next.hand.remove(rng.nextInt(next.hand.size()));
                next.moveToGraveyard(discarded);
            }
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }
        if (hasCastableCard(state, TesCard.HEXING_SQUELCHER) && state.canPay(0, 1, 0, 0, 1, true, true)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.HEXING_SQUELCHER);
            next.tryPay(0, 1, 0, 0, 1, true, true);
            next.removeCardFromZone(TesCard.HEXING_SQUELCHER, fromGy);
            next.onSpellCastResolvedTriggers();
            return evaluateUnderSongOfCreation(next, respinDepth, gambleDepth, drawChainDepth + 1);
        }

        // Cast Burning Wish -> Boomerang Basics under Song (2 + 2 + 1 + 2 = 7 cards drawn!)
        if (hasCastableCard(state, TesCard.BURNING_WISH)
                && state.sideboard.contains(TesCard.BOOMERANG_BASICS)
                && state.getArtifactCount() > 0
                && state.library.size() >= 6 * state.songOfCreationOnBoard + 1
                && state.canPay(0, 1, 1, 0, 1, true, true)) {
            SolveResult boomRes = tryBoomerangBasics(state, respinDepth, gambleDepth, drawChainDepth + 1);
            if (boomRes.getWinProbability() >= 1.0 - EPS) {
                return new SolveResult(1.0, WinCategory.SONG_OF_CREATION_CHAIN);
            }
        }

        // If out of cheap spells under Song, try Beseech -> Gaea's Will or Echo re-spin
        if (!state.gaeaWillActive) {
            SolveResult gaea = tryGaeasWillEngine(state, respinDepth, gambleDepth, drawChainDepth + 1);
            if (gaea.getWinProbability() > 0.0) return gaea;
        }
        return new SolveResult(0.0, WinCategory.LOSS);
    }

    // -------------------------------------------------------------------------
    // Engine 3 & 4 & 5: Peer into the Abyss, Boomerang Basics, Spellbomb/Boulder
    // -------------------------------------------------------------------------

    private SolveResult tryPeerIntoTheAbyss(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        SolveResult best = new SolveResult(0.0, WinCategory.LOSS);

        // Path A: Cast Burning Wish -> Sideboard Peer into the Abyss
        if (hasCastableCard(state, TesCard.BURNING_WISH)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.BURNING_WISH);
            if (next.tryPay(0, 1, 0, 0, 1, true, true)) {
                next.removeCardFromZone(TesCard.BURNING_WISH, fromGy);
                next.exile.add(TesCard.BURNING_WISH);
                next.onSpellCastResolvedTriggers();
                next.sideboard.remove(TesCard.PEER_INTO_THE_ABYSS);

                // Hold priority on Burning Wish and crack LEDs for {4}{B}{B}{B}
                while (next.lionsEyeDiamonds > 0 && !next.canPay(3, 0, 0, 0, 4, true, true)) {
                    next.crackLionsEyeDiamond(MagicColor.BLACK);
                }
                if (next.tryPay(3, 0, 0, 0, 4, true, true)) {
                    next.onSpellCastResolvedTriggers();
                    next.moveToGraveyard(TesCard.PEER_INTO_THE_ABYSS);
                    int cardsToDraw = (next.library.size() + 1) / 2;
                    if (next.drawCards(cardsToDraw)) {
                        SolveResult res = solveInternal(next, respinDepth, gambleDepth, drawChainDepth + 1);
                        if (res.getWinProbability() >= 1.0 - EPS) {
                            return new SolveResult(1.0, WinCategory.PEER_INTO_THE_ABYSS);
                        }
                        if (res.getWinProbability() > best.getWinProbability()) {
                            best = new SolveResult(res.getWinProbability(), WinCategory.PEER_INTO_THE_ABYSS);
                        }
                    }
                }
            }
        }

        // Path B: Bargained Beseech -> free Burning Wish -> Sideboard Peer into the Abyss
        if (state.library.contains(TesCard.BURNING_WISH)
                && hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.BESEECH_THE_MIRROR);
            if (next.tryPay(3, 0, 0, 0, 1, true, true)
                    && (next.sacrificeBestBargainFodder(true, true, false)
                        || next.sacrificeBestBargainFodder(true, true, true))) {
                next.removeCardFromZone(TesCard.BESEECH_THE_MIRROR, fromGy);
                next.onSpellCastResolvedTriggers(); // Beseech cast
                next.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);
                while (next.lionsEyeDiamonds > 0 && !next.canPay(3, 0, 0, 0, 4, true, true)) {
                    next.crackLionsEyeDiamond(MagicColor.BLACK);
                }
                next.library.remove(TesCard.BURNING_WISH);
                next.exile.add(TesCard.BURNING_WISH);
                next.onSpellCastResolvedTriggers(); // Free Burning Wish cast
                next.sideboard.remove(TesCard.PEER_INTO_THE_ABYSS);

                if (next.tryPay(3, 0, 0, 0, 4, true, true)) {
                    next.onSpellCastResolvedTriggers();
                    next.moveToGraveyard(TesCard.PEER_INTO_THE_ABYSS);
                    int cardsToDraw = (next.library.size() + 1) / 2;
                    if (next.drawCards(cardsToDraw)) {
                        SolveResult res = solveInternal(next, respinDepth, gambleDepth, drawChainDepth + 1);
                        if (res.getWinProbability() >= 1.0 - EPS) {
                            return new SolveResult(1.0, WinCategory.PEER_INTO_THE_ABYSS);
                        }
                        if (res.getWinProbability() > best.getWinProbability()) {
                            best = new SolveResult(res.getWinProbability(), WinCategory.PEER_INTO_THE_ABYSS);
                        }
                    }
                }
            }
        }

        return best;
    }

    private SolveResult tryBoomerangBasics(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (!hasCastableCard(state, TesCard.BURNING_WISH)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        // Need at least one nonland permanent to bounce for card draw + recast
        if (state.getArtifactCount() == 0 && state.songOfCreationOnBoard == 0) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        TesGameState next = state.copy();
        boolean fromGy = !next.hand.contains(TesCard.BURNING_WISH);
        if (!next.tryPay(0, 1, 0, 0, 1, true, true)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        next.removeCardFromZone(TesCard.BURNING_WISH, fromGy);
        next.exile.add(TesCard.BURNING_WISH);
        next.onSpellCastResolvedTriggers();
        next.sideboard.remove(TesCard.BOOMERANG_BASICS);

        if (!next.tryPay(0, 0, 1, 0, 0, true, true)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        next.onSpellCastResolvedTriggers();
        next.moveToGraveyard(TesCard.BOOMERANG_BASICS);

        // Bounce tapped or spare 0-mana artifact back to hand so it can be replayed for +1 storm + mana!
        TesCard bounced = bounceBestNonlandPermanent(next);
        if (bounced == null) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        next.hand.add(bounced);
        if (!next.drawCards(1)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        SolveResult res = solveInternal(next, respinDepth, gambleDepth, drawChainDepth + 1);
        return res.getWinProbability() > 0.0
                ? new SolveResult(res.getWinProbability(), WinCategory.CANTRIP_DRAW_LINE)
                : new SolveResult(0.0, WinCategory.LOSS);
    }

    private TesCard bounceBestNonlandPermanent(TesGameState state) {
        if (state.chromeMoxTappedCount > 0) {
            state.chromeMoxTappedCount--;
            return TesCard.CHROME_MOX;
        }
        if (state.moxOpalOnBoard > 0 && state.moxOpalTapped) {
            state.moxOpalOnBoard = 0;
            state.moxOpalTapped = false;
            return TesCard.MOX_OPAL;
        }
        if (state.lotusPetals > 0) {
            if (state.getArtifactCount() == 3) state.tapMoxOpalIfMetalcraftUntapped();
            state.lotusPetals--;
            return TesCard.LOTUS_PETAL;
        }
        if (state.lionsEyeDiamonds > 0) {
            if (state.getArtifactCount() == 3) state.tapMoxOpalIfMetalcraftUntapped();
            state.lionsEyeDiamonds--;
            return TesCard.LIONS_EYE_DIAMOND;
        }
        if (state.moxOpalOnBoard > 0) {
            state.tapMoxOpalIfMetalcraftUntapped();
            state.moxOpalOnBoard = 0;
            state.moxOpalTapped = false;
            return TesCard.MOX_OPAL;
        }
        if (!state.chromeMoxUntappedMasks.isEmpty()) {
            if (state.getArtifactCount() == 3) state.tapMoxOpalIfMetalcraftUntapped();
            state.chromeMoxUntappedMasks.remove(state.chromeMoxUntappedMasks.size() - 1);
            return TesCard.CHROME_MOX;
        }
        if (state.giantsBoulderTapped > 0) {
            state.giantsBoulderTapped--;
            return TesCard.GIANTS_BOULDER;
        }
        if (state.giantsBoulderUntapped > 0) {
            if (state.getArtifactCount() == 3) state.tapMoxOpalIfMetalcraftUntapped();
            state.giantsBoulderUntapped--;
            return TesCard.GIANTS_BOULDER;
        }
        if (state.pyriteSpellbombs > 0) {
            if (state.getArtifactCount() == 3) state.tapMoxOpalIfMetalcraftUntapped();
            state.pyriteSpellbombs--;
            return TesCard.PYRITE_SPELLBOMB;
        }
        return null;
    }

    private SolveResult tryDrawArtifacts(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (state.pyriteSpellbombs > 0 && state.canPay(0, 0, 0, 0, 1, true, true) && !state.library.isEmpty()) {
            TesGameState next = state.copy();
            next.tryPay(0, 0, 0, 0, 1, true, true);
            if (next.getArtifactCount() == 3) next.tapMoxOpalIfMetalcraftUntapped();
            next.pyriteSpellbombs--;
            next.moveToGraveyard(TesCard.PYRITE_SPELLBOMB);
            if (next.drawCards(1)) {
                SolveResult res = solveInternal(next, respinDepth, gambleDepth, drawChainDepth + 1);
                if (res.getWinProbability() > 0.0) {
                    return new SolveResult(res.getWinProbability(), WinCategory.CANTRIP_DRAW_LINE);
                }
            }
        }
        if (hasCastableCard(state, TesCard.PYRITE_SPELLBOMB)
                && state.canPay(0, 0, 0, 0, 2, true, true)
                && !state.library.isEmpty()) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.PYRITE_SPELLBOMB);
            next.tryPay(0, 0, 0, 0, 2, true, true);
            next.removeCardFromZone(TesCard.PYRITE_SPELLBOMB, fromGy);
            next.onSpellCastResolvedTriggers();
            next.moveToGraveyard(TesCard.PYRITE_SPELLBOMB);
            if (next.drawCards(1)) {
                SolveResult res = solveInternal(next, respinDepth, gambleDepth, drawChainDepth + 1);
                if (res.getWinProbability() > 0.0) {
                    return new SolveResult(res.getWinProbability(), WinCategory.CANTRIP_DRAW_LINE);
                }
            }
        }
        return new SolveResult(0.0, WinCategory.LOSS);
    }

    private SolveResult tryMalevolentRumble(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (!hasCastableCard(state, TesCard.MALEVOLENT_RUMBLE) || !state.canPay(0, 0, 0, 1, 1, true, true)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        TesGameState next = state.copy();
        boolean fromGy = !next.hand.contains(TesCard.MALEVOLENT_RUMBLE);
        if (!next.tryPay(0, 0, 0, 1, 1, true, true)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        next.removeCardFromZone(TesCard.MALEVOLENT_RUMBLE, fromGy);
        next.onSpellCastResolvedTriggers();
        next.moveToGraveyard(TesCard.MALEVOLENT_RUMBLE);

        int revealCount = Math.min(4, next.library.size());
        List<TesCard> permanents = new ArrayList<>(revealCount);
        for (int i = 0; i < revealCount; i++) {
            TesCard revealed = next.library.remove(next.library.size() - 1);
            if (revealed.isPermanent()) {
                permanents.add(revealed);
            } else {
                next.moveToGraveyard(revealed);
            }
        }
        next.eldraziSpawnTokens++;

        if (permanents.isEmpty()) {
            SolveResult res = solveInternal(next, respinDepth, gambleDepth, drawChainDepth + 1);
            return res.getWinProbability() > 0.0
                    ? new SolveResult(res.getWinProbability(), WinCategory.CANTRIP_DRAW_LINE)
                    : new SolveResult(0.0, WinCategory.LOSS);
        }

        double bestProb = 0.0;
        EnumSet<TesCard> triedPicks = EnumSet.noneOf(TesCard.class);
        for (int i = 0; i < permanents.size(); i++) {
            TesCard pick = permanents.get(i);
            if (!triedPicks.add(pick)) {
                continue;
            }
            TesGameState branch = next.copy();
            branch.hand.add(pick);
            for (int j = 0; j < permanents.size(); j++) {
                if (j != i) {
                    branch.moveToGraveyard(permanents.get(j));
                }
            }
            SolveResult res = solveInternal(branch, respinDepth, gambleDepth, drawChainDepth + 1);
            if (res.getWinProbability() >= 1.0 - EPS) {
                return new SolveResult(1.0, WinCategory.CANTRIP_DRAW_LINE);
            }
            if (res.getWinProbability() > bestProb) {
                bestProb = res.getWinProbability();
            }
        }
        return bestProb > 0.0
                ? new SolveResult(bestProb, WinCategory.CANTRIP_DRAW_LINE)
                : new SolveResult(0.0, WinCategory.LOSS);
    }

    // -------------------------------------------------------------------------
    // Engine 6: Echo of Eons & Runehorn Hellkite Re-Spins
    // -------------------------------------------------------------------------

    private boolean crackLedsAndPayEchoFlashback(TesGameState next) {
        while (next.lionsEyeDiamonds > 0 && !next.canPay(0, 0, 1, 0, 2, true, true)) {
            next.crackLionsEyeDiamond(MagicColor.BLUE);
        }
        while (next.lionsEyeDiamonds > 0) {
            boolean preferBlack = next.landDropsRemaining > 0
                    || next.red > 0
                    || next.badlandsUntapped > 0
                    || next.taigaUntapped > 0
                    || next.volcanicIslandUntapped > 0;
            next.crackLionsEyeDiamond(preferBlack ? MagicColor.BLACK : MagicColor.RED);
        }
        if (next.blue >= 3 && (next.black >= 3 || next.red >= 3)) {
            next.blue -= 2;
            if (next.black >= 3) {
                next.black--;
            } else {
                next.red--;
            }
            return true;
        }
        return next.tryPay(0, 0, 1, 0, 2, true, true);
    }

    private SolveResult tryEchoRespin(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        SolveResult best = new SolveResult(0.0, WinCategory.LOSS);

        // Case 1: Echo already in graveyard -> Flashback {2}{U} (crack LEDs -> BBU / RRU)
        if (state.graveyard.contains(TesCard.ECHO_OF_EONS)) {
            TesGameState next = state.copy();
            if (crackLedsAndPayEchoFlashback(next)) {
                SolveResult r = executeEchoFlashback(next, respinDepth, gambleDepth, drawChainDepth);
                if (r.getWinProbability() > best.getWinProbability()) best = r;
                if (best.getWinProbability() >= 1.0 - EPS) return best;
            }
        }

        // Case 2: Echo in hand + LED on board -> crack LEDs (discarding Echo), float BBU/RRU, Flashback {2}{U}
        if (state.hand.contains(TesCard.ECHO_OF_EONS) && state.lionsEyeDiamonds > 0) {
            TesGameState next = state.copy();
            if (crackLedsAndPayEchoFlashback(next)) {
                SolveResult r = executeEchoFlashback(next, respinDepth, gambleDepth, drawChainDepth);
                if (r.getWinProbability() > best.getWinProbability()) best = r;
                if (best.getWinProbability() >= 1.0 - EPS) return best;
            }
        }

        // Case 3: Hardcast Echo from hand ({4}{U}{U}) -> shuffles hand+GY, draws 7, puts Echo in GY
        if (state.hand.contains(TesCard.ECHO_OF_EONS) && state.canPay(0, 0, 2, 0, 4, true, true)) {
            TesGameState next = state.copy();
            next.tryPay(0, 0, 2, 0, 4, true, true);
            next.hand.remove(TesCard.ECHO_OF_EONS);
            next.onSpellCastResolvedTriggers();
            next.commitAnyManaToColor(MagicColor.BLACK);
            next.shuffleHandAndGraveyardIntoLibrary(rng);
            next.moveToGraveyard(TesCard.ECHO_OF_EONS);
            if (next.drawCards(7)) {
                SolveResult res = solveInternal(next, respinDepth + 1, gambleDepth, drawChainDepth + 1);
                if (res.getWinProbability() > best.getWinProbability()) {
                    best = res.getWinProbability() > 0.0
                            ? new SolveResult(res.getWinProbability(), WinCategory.ECHO_RESPIN)
                            : res;
                }
            }
        }

        // Case 4: Burning Wish -> Sideboard Echo (if present in SB) + LED or {4}{U}{U}
        if (state.sideboard.contains(TesCard.ECHO_OF_EONS) && hasCastableCard(state, TesCard.BURNING_WISH)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.BURNING_WISH);
            if (next.tryPay(0, 1, 0, 0, 1, true, true)) {
                next.removeCardFromZone(TesCard.BURNING_WISH, fromGy);
                next.exile.add(TesCard.BURNING_WISH);
                next.onSpellCastResolvedTriggers();
                next.sideboard.remove(TesCard.ECHO_OF_EONS);
                next.hand.add(TesCard.ECHO_OF_EONS);
                if (next.lionsEyeDiamonds > 0 && crackLedsAndPayEchoFlashback(next)) {
                    SolveResult r = executeEchoFlashback(next, respinDepth, gambleDepth, drawChainDepth);
                    if (r.getWinProbability() > best.getWinProbability()) best = r;
                }
            }
        }

        // Case 5: Unbargained Beseech -> Echo of Eons into hand + LED crack -> Flashback {2}{U}
        if (!state.gaeaWillActive
                && state.library.contains(TesCard.ECHO_OF_EONS)
                && state.lionsEyeDiamonds > 0
                && hasCastableCard(state, TesCard.BESEECH_THE_MIRROR)) {
            TesGameState next = state.copy();
            boolean fromGy = !next.hand.contains(TesCard.BESEECH_THE_MIRROR);
            if (next.tryPay(3, 0, 0, 0, 1, true, true)) {
                next.removeCardFromZone(TesCard.BESEECH_THE_MIRROR, fromGy);
                next.onSpellCastResolvedTriggers();
                next.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);
                next.library.remove(TesCard.ECHO_OF_EONS);
                next.hand.add(TesCard.ECHO_OF_EONS);
                if (crackLedsAndPayEchoFlashback(next)) {
                    SolveResult r = executeEchoFlashback(next, respinDepth, gambleDepth, drawChainDepth);
                    if (r.getWinProbability() > best.getWinProbability()) best = r;
                }
            }
        }

        return best;
    }

    private SolveResult executeEchoFlashback(TesGameState next, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (!next.graveyard.remove(TesCard.ECHO_OF_EONS)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        next.onSpellCastResolvedTriggers();
        next.exile.add(TesCard.ECHO_OF_EONS);
        next.commitAnyManaToColor(MagicColor.BLACK);
        next.shuffleHandAndGraveyardIntoLibrary(rng);
        if (!next.drawCards(7)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        SolveResult res = solveInternal(next, respinDepth + 1, gambleDepth, drawChainDepth + 1);
        return res.getWinProbability() > 0.0
                ? new SolveResult(res.getWinProbability(), WinCategory.ECHO_RESPIN)
                : new SolveResult(0.0, WinCategory.LOSS);
    }

    private SolveResult tryRunehornHellkiteRespin(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        // Need Runehorn Hellkite in graveyard (or in hand with LED, or Beseech -> Hellkite + LED) and {5}{R}
        TesGameState next = state.copy();
        if (!next.graveyard.contains(TesCard.RUNEHORN_HELLKITE)) {
            if (!next.gaeaWillActive && next.hand.contains(TesCard.RUNEHORN_HELLKITE) && next.lionsEyeDiamonds > 0) {
                next.crackLionsEyeDiamond(MagicColor.RED);
            } else if (!next.gaeaWillActive
                    && next.library.contains(TesCard.RUNEHORN_HELLKITE)
                    && next.lionsEyeDiamonds > 0
                    && hasCastableCard(next, TesCard.BESEECH_THE_MIRROR)
                    && next.tryPay(3, 0, 0, 0, 1, true, true)) {
                boolean fromGy = !next.hand.contains(TesCard.BESEECH_THE_MIRROR);
                next.removeCardFromZone(TesCard.BESEECH_THE_MIRROR, fromGy);
                next.onSpellCastResolvedTriggers();
                next.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);
                if (next.library.remove(TesCard.RUNEHORN_HELLKITE)) {
                    next.hand.add(TesCard.RUNEHORN_HELLKITE);
                }
                next.crackLionsEyeDiamond(MagicColor.RED);
            } else {
                return new SolveResult(0.0, WinCategory.LOSS);
            }
        }
        while (next.lionsEyeDiamonds > 0 && !next.canPay(0, 1, 0, 0, 5, true, true)) {
            next.crackLionsEyeDiamond(MagicColor.RED);
        }
        if (!next.tryPay(0, 1, 0, 0, 5, true, true)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        if (!next.graveyard.remove(TesCard.RUNEHORN_HELLKITE)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        next.exile.add(TesCard.RUNEHORN_HELLKITE);
        for (TesCard c : next.hand) {
            next.moveToGraveyard(c);
        }
        next.hand.clear();
        next.commitAnyManaToColor(MagicColor.BLACK);
        if (!next.drawCards(7)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        SolveResult res = solveInternal(next, respinDepth + 1, gambleDepth, drawChainDepth + 1);
        return res.getWinProbability() > 0.0
                ? new SolveResult(res.getWinProbability(), WinCategory.RUNEHORN_HELLKITE_RESPIN)
                : new SolveResult(0.0, WinCategory.LOSS);
    }

    // -------------------------------------------------------------------------
    // Engine 7: Probabilistic Gamble Expectimax
    // -------------------------------------------------------------------------

    private boolean hasGambleAccess(TesGameState state) {
        if (hasCastableCard(state, TesCard.GAMBLE)) {
            return true;
        }
        return false;
    }

    /**
     * Evaluates Gamble while holding non-essential cards in hand to maximize hand size H.
     * Plays only minimal land / 0-mana mana sources needed to produce {R}.
     */
    private SolveResult evaluateGambleHoldingHand(TesGameState rawState, int respinDepth, int gambleDepth, int drawChainDepth) {
        TesGameState prep = rawState.copy();
        // Deploy LED(s) before casting Gamble so existing LEDs sit safely on board (1/H discard risk instead of 2/(H+1))
        while (!prep.gaeaWillActive && prep.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            prep.castLionsEyeDiamond(false);
        }
        boolean spinSetupGamble = respinDepth < maxRespins
                && (prep.hand.contains(TesCard.ECHO_OF_EONS)
                    || prep.graveyard.contains(TesCard.ECHO_OF_EONS)
                    || (!prep.gaeaWillActive && (prep.hand.contains(TesCard.RUNEHORN_HELLKITE)
                        || prep.graveyard.contains(TesCard.RUNEHORN_HELLKITE))));
        if (spinSetupGamble) {
            while (prep.hand.contains(TesCard.LOTUS_PETAL)) {
                prep.castLotusPetal(false);
            }
            while (prep.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
                prep.exileSimianSpiritGuideFromHand();
            }
            if (prep.landDropsRemaining > 0 && prep.hand.contains(TesCard.DARK_RITUAL)
                    && !prep.canPay(1, 0, 0, 0, 0, false, true)) {
                for (TesCard land : List.of(TesCard.UNDERGROUND_SEA, TesCard.BADLANDS, TesCard.BAYOU,
                        TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS,
                        TesCard.POLLUTED_DELTA, TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS)) {
                    if (prep.hand.contains(land)) {
                        prep.playLand(land, false, rng);
                        break;
                    }
                }
            }
            if (prep.landDropsRemaining > 0 && !prep.hand.contains(TesCard.DARK_RITUAL)
                    && prep.hand.contains(TesCard.RITE_OF_FLAME)
                    && !prep.canPay(0, 1, 0, 0, 0, false, true)) {
                for (TesCard land : List.of(TesCard.BADLANDS, TesCard.TAIGA, TesCard.VOLCANIC_ISLAND,
                        TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS,
                        TesCard.POLLUTED_DELTA, TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS)) {
                    if (prep.hand.contains(land)) {
                        prep.playLand(land, false, rng);
                        break;
                    }
                }
            }
            boolean redWasPayable = prep.canPay(0, 1, 0, 0, 0, true, true);
            while (prep.hand.contains(TesCard.DARK_RITUAL) && prep.canPay(1, 0, 0, 0, 0, false, true)) {
                TesGameState nextRit = prep.copy();
                if (nextRit.tryPay(1, 0, 0, 0, 0, false, true)) {
                    nextRit.hand.remove(TesCard.DARK_RITUAL);
                    nextRit.onSpellCastResolvedTriggers();
                    nextRit.moveToGraveyard(TesCard.DARK_RITUAL);
                    nextRit.black += 3;
                    if (!redWasPayable || nextRit.canPay(0, 1, 0, 0, 0, true, true)) {
                        prep = nextRit;
                        continue;
                    }
                }
                break;
            }
            while (prep.hand.contains(TesCard.RITE_OF_FLAME) && prep.canPay(0, 1, 0, 0, 0, false, true)) {
                int ritesInGy = countIn(prep.graveyard, TesCard.RITE_OF_FLAME);
                prep.tryPay(0, 1, 0, 0, 0, false, true);
                prep.hand.remove(TesCard.RITE_OF_FLAME);
                prep.onSpellCastResolvedTriggers();
                prep.moveToGraveyard(TesCard.RITE_OF_FLAME);
                prep.red += 2 + ritesInGy;
            }
        }
        if (prep.canPay(0, 1, 0, 0, 0, true, true)) {
            return evaluateGambleOnCurrentState(prep, respinDepth, gambleDepth, drawChainDepth);
        }

        // Otherwise try minimal fast mana to pay {R}: play a red dual/fetch if land drop available,
        // or cast Chrome Mox imprinting red, or cast Mox Opal (if Metalcraft reachable), or Lotus Petal.
        if (!prep.canPay(0, 1, 0, 0, 0, true, true) && prep.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            prep.exileSimianSpiritGuideFromHand();
        }
        if (prep.landDropsRemaining > 0 && !prep.canPay(0, 1, 0, 0, 0, true, true)) {
            List<TesCard> redLands = List.of(TesCard.BADLANDS, TesCard.TAIGA, TesCard.VOLCANIC_ISLAND,
                    TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS,
                    TesCard.POLLUTED_DELTA, TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS);
            for (TesCard land : redLands) {
                if (hasPlayableLand(prep, land)) {
                    prep.playLand(land, !prep.hand.contains(land), rng);
                    break;
                }
            }
        }
        while (!prep.canPay(0, 1, 0, 0, 0, true, true) && hasCastableCard(prep, TesCard.LOTUS_PETAL)) {
            prep.castLotusPetal(!prep.hand.contains(TesCard.LOTUS_PETAL));
        }
        if (!prep.canPay(0, 1, 0, 0, 0, true, true) && hasCastableCard(prep, TesCard.CHROME_MOX)) {
            TesCard redImprint = findRedImprint(prep.hand);
            if (redImprint != null) {
                prep.castChromeMox(!prep.hand.contains(TesCard.CHROME_MOX), redImprint);
            }
        }
        if (!prep.canPay(0, 1, 0, 0, 0, true, true) && hasCastableCard(prep, TesCard.MOX_OPAL)) {
            while (!prep.hasMetalcraft() && hasCastableCard(prep, TesCard.LIONS_EYE_DIAMOND)) {
                prep.castLionsEyeDiamond(!prep.hand.contains(TesCard.LIONS_EYE_DIAMOND));
            }
            if (!prep.hasMetalcraft() && hasCastableCard(prep, TesCard.CHROME_MOX)) {
                prep.castChromeMox(!prep.hand.contains(TesCard.CHROME_MOX), null);
            }
            if (prep.getArtifactCount() >= 2) {
                prep.castMoxOpal(!prep.hand.contains(TesCard.MOX_OPAL));
            }
        }
        if (!prep.canPay(0, 1, 0, 0, 0, true, true)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        return evaluateGambleOnCurrentState(prep, respinDepth, gambleDepth, drawChainDepth);
    }

    private SolveResult evaluateGambleOnCurrentState(TesGameState state, int respinDepth, int gambleDepth, int drawChainDepth) {
        TesGameState baseAfterPay = state.copy();
        boolean fromGy = !baseAfterPay.hand.contains(TesCard.GAMBLE);
        if (!baseAfterPay.tryPay(0, 1, 0, 0, 0, true, true)) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }
        baseAfterPay.removeCardFromZone(TesCard.GAMBLE, fromGy);
        baseAfterPay.onSpellCastResolvedTriggers();
        baseAfterPay.moveToGraveyard(TesCard.GAMBLE);

        SolveResult best = evaluateGambleAfterRedPaid(baseAfterPay, respinDepth, gambleDepth, drawChainDepth);

        // Alternative {R} source fork: if floating red > 0 AND another {R}/{Any} source (e.g. Metalcraft Opal,
        // anyMana, Chrome Mox, red dual, or Petal) can pay {R}, preserve floating {R} and compare EV.
        if (best.getWinProbability() < 1.0 - EPS && gambleDepth == 0 && state.red > 0) {
            TesGameState alt = state.copy();
            int savedRed = alt.red;
            alt.red = 0;
            if (alt.tryPay(0, 1, 0, 0, 0, true, true)) {
                alt.red = savedRed;
                boolean altFromGy = !alt.hand.contains(TesCard.GAMBLE);
                alt.removeCardFromZone(TesCard.GAMBLE, altFromGy);
                alt.onSpellCastResolvedTriggers();
                alt.moveToGraveyard(TesCard.GAMBLE);
                SolveResult altRes = evaluateGambleAfterRedPaid(alt, respinDepth, gambleDepth, drawChainDepth);
                if (altRes.getWinProbability() > best.getWinProbability()) {
                    best = altRes;
                }
            }
        }
        return best;
    }

    private SolveResult evaluateGambleAfterRedPaid(TesGameState baseAfterPay, int respinDepth, int gambleDepth, int drawChainDepth) {
        if (baseAfterPay.library.isEmpty()) {
            return new SolveResult(0.0, WinCategory.LOSS);
        }

        // Candidate Gamble targets present in library (pruned for speed & dominance)
        List<TesCard> candidateTargets = new ArrayList<>();
        if (respinDepth < maxRespins
                && baseAfterPay.library.contains(TesCard.ECHO_OF_EONS)
                && (baseAfterPay.lionsEyeDiamonds > 0 || baseAfterPay.canPay(0, 0, 1, 0, 2, true, true))) {
            candidateTargets.add(TesCard.ECHO_OF_EONS);
        }
        if (respinDepth < maxRespins
                && !baseAfterPay.gaeaWillActive
                && baseAfterPay.library.contains(TesCard.RUNEHORN_HELLKITE)
                && (baseAfterPay.lionsEyeDiamonds > 0 || baseAfterPay.canPay(0, 1, 0, 0, 5, true, true))) {
            candidateTargets.add(TesCard.RUNEHORN_HELLKITE);
        }
        if (baseAfterPay.library.contains(TesCard.LIONS_EYE_DIAMOND)) {
            candidateTargets.add(TesCard.LIONS_EYE_DIAMOND);
        }
        if (baseAfterPay.library.contains(TesCard.BESEECH_THE_MIRROR)) {
            candidateTargets.add(TesCard.BESEECH_THE_MIRROR);
        }
        if (baseAfterPay.library.contains(TesCard.BURNING_WISH)) {
            candidateTargets.add(TesCard.BURNING_WISH);
        }
        if (baseAfterPay.library.contains(TesCard.DARK_RITUAL)) {
            candidateTargets.add(TesCard.DARK_RITUAL);
        }
        if (baseAfterPay.library.contains(TesCard.LOTUS_PETAL)) {
            candidateTargets.add(TesCard.LOTUS_PETAL);
        } else if (gambleDepth == 0) {
            if (baseAfterPay.library.contains(TesCard.MOX_OPAL)) {
                candidateTargets.add(TesCard.MOX_OPAL);
            }
            if (baseAfterPay.library.contains(TesCard.CHROME_MOX)) {
                candidateTargets.add(TesCard.CHROME_MOX);
            }
        }
        if (baseAfterPay.library.contains(TesCard.TENDRILS_OF_AGONY)
                && isTendrilsLethal(baseAfterPay.stormCount, baseAfterPay.opponentLife)
                && baseAfterPay.canPay(2, 0, 0, 0, 2, true, true)) {
            candidateTargets.add(TesCard.TENDRILS_OF_AGONY);
        }

        double bestProb = 0.0;
        for (TesCard target : candidateTargets) {
            TesGameState afterTutor = baseAfterPay.copy();
            afterTutor.library.remove(target);
            afterTutor.hand.add(target);

            // Special deterministic shortcut: Gamble for Echo when LED is on board OR {2}{U} is payable -> 100% Echo spin!
            if (target == TesCard.ECHO_OF_EONS && respinDepth < maxRespins) {
                if (afterTutor.lionsEyeDiamonds > 0) {
                    // Regardless of which card Gamble discards (Echo or other), Echo can be flashed back via LED for {U}{U}{U}!
                    TesGameState sample = afterTutor.copy();
                    TesCard discarded = sample.hand.remove(rng.nextInt(sample.hand.size()));
                    sample.moveToGraveyard(discarded);
                    SolveResult respinRes = tryEchoRespin(sample, respinDepth, gambleDepth + 1, drawChainDepth);
                    if (respinRes.getWinProbability() > bestProb) {
                        bestProb = respinRes.getWinProbability();
                    }
                    if (bestProb >= 1.0 - EPS) {
                        return new SolveResult(bestProb, WinCategory.GAMBLE_LINE);
                    }
                    continue;
                }
            }

            // Deterministic shortcut: Gamble for Runehorn Hellkite when LED on board & cracking LED is mandatory anyway
            if (target == TesCard.RUNEHORN_HELLKITE
                    && respinDepth < maxRespins
                    && !afterTutor.gaeaWillActive
                    && afterTutor.lionsEyeDiamonds > 0
                    && !afterTutor.canPay(0, 1, 0, 0, 5, true, true)) {
                TesGameState sample = afterTutor.copy();
                TesCard discarded = sample.hand.remove(rng.nextInt(sample.hand.size()));
                sample.moveToGraveyard(discarded);
                SolveResult respinRes = tryRunehornHellkiteRespin(sample, respinDepth, gambleDepth + 1, drawChainDepth);
                if (respinRes.getWinProbability() > bestProb) {
                    bestProb = respinRes.getWinProbability();
                }
                if (bestProb >= 1.0 - EPS) {
                    return new SolveResult(bestProb, WinCategory.GAMBLE_LINE);
                }
                continue;
            }

            // Group identical cards in hand to evaluate each unique discard outcome once, weighted by multiplicity
            int handSize = afterTutor.hand.size();
            if (handSize == 0) continue;

            Map<TesCard, Integer> counts = new LinkedHashMap<>();
            for (TesCard c : afterTutor.hand) {
                counts.merge(c, 1, Integer::sum);
            }

            double expectedProb = 0.0;
            for (Map.Entry<TesCard, Integer> entry : counts.entrySet()) {
                TesCard discardCard = entry.getKey();
                int weight = entry.getValue();
                TesGameState branch = afterTutor.copy();
                branch.hand.remove(discardCard);
                branch.moveToGraveyard(discardCard);

                SolveResult outcome = solveInternal(branch, respinDepth, gambleDepth + 1, drawChainDepth);
                expectedProb += (weight / (double) handSize) * outcome.getWinProbability();
            }

            if (expectedProb > bestProb) {
                bestProb = expectedProb;
                if (bestProb >= 1.0 - EPS) {
                    return new SolveResult(1.0, WinCategory.GAMBLE_LINE);
                }
            }
        }

        return bestProb > 0.0
                ? new SolveResult(bestProb, WinCategory.GAMBLE_LINE)
                : new SolveResult(0.0, WinCategory.LOSS);
    }

    // -------------------------------------------------------------------------
    // Setup Helpers (Lands, Artifacts, Rituals, Chrome Mox Imprint)
    // -------------------------------------------------------------------------

    private static final class LandPlayChoice {
        final TesCard card;
        final boolean fromGraveyard;

        LandPlayChoice(TesCard card, boolean fromGraveyard) {
            this.card = card;
            this.fromGraveyard = fromGraveyard;
        }
    }

    private List<LandPlayChoice> enumerateMeaningfulLandPlays(TesGameState state) {
        List<LandPlayChoice> result = new ArrayList<>();
        EnumSet<TesCard> seen = EnumSet.noneOf(TesCard.class);

        // Priority order for colored duals / fetchlands / Saga / Boseiju / Raucous Theater
        List<TesCard> order = List.of(
                TesCard.UNDERGROUND_SEA,
                TesCard.BADLANDS,
                TesCard.TAIGA,
                TesCard.SCALDING_TARN,
                TesCard.BLOODSTAINED_MIRE,
                TesCard.VERDANT_CATACOMBS,
                TesCard.POLLUTED_DELTA,
                TesCard.MISTY_RAINFOREST,
                TesCard.WOODED_FOOTHILLS,
                TesCard.VOLCANIC_ISLAND,
                TesCard.TROPICAL_ISLAND,
                TesCard.BAYOU,
                TesCard.URZAS_SAGA,
                TesCard.BOSEIJU_WHO_ENDURES,
                TesCard.RAUCOUS_THEATER
        );

        boolean addedColoredUntapped = false;
        boolean addedSaga = false;
        for (TesCard land : order) {
            if (seen.contains(land)) continue;
            boolean inHand = state.hand.contains(land);
            boolean inGy = state.gaeaWillActive && state.graveyard.contains(land);
            if (!inHand && !inGy) continue;

            if (land == TesCard.URZAS_SAGA) {
                if (!addedSaga) {
                    result.add(new LandPlayChoice(land, !inHand));
                    addedSaga = true;
                }
            } else if (land == TesCard.RAUCOUS_THEATER) {
                if (!addedColoredUntapped && !addedSaga) {
                    result.add(new LandPlayChoice(land, !inHand));
                }
            } else if (land.isFetchland()) {
                // Only add fetch if a dual exists in library and we haven't already picked an identical-coverage land
                if (!addedColoredUntapped) {
                    result.add(new LandPlayChoice(land, !inHand));
                    addedColoredUntapped = true;
                } else {
                    // Add fetch only if it covers a color our first dual didn't cover (e.g., Underground Sea vs Badlands)
                    result.add(new LandPlayChoice(land, !inHand));
                }
            } else {
                // Dual land or Boseiju
                result.add(new LandPlayChoice(land, !inHand));
                addedColoredUntapped = true;
            }
            seen.add(land);
            if (result.size() >= 3) {
                break;
            }
        }
        return result;
    }

    private void playFreeZeroManaArtifacts(TesGameState state, boolean allowDuplicateMoxOpal) {
        while (hasCastableCard(state, TesCard.LOTUS_PETAL)) {
            state.castLotusPetal(!state.hand.contains(TesCard.LOTUS_PETAL));
        }
        while (hasCastableCard(state, TesCard.LIONS_EYE_DIAMOND)) {
            state.castLionsEyeDiamond(!state.hand.contains(TesCard.LIONS_EYE_DIAMOND));
        }
        while (hasCastableCard(state, TesCard.MOX_DIAMOND)) {
            TesCard discardLand = TesGameState.pickBestLandToDiscardForMoxDiamond(state.hand);
            state.castMoxDiamond(!state.hand.contains(TesCard.MOX_DIAMOND), discardLand);
        }
        while (hasCastableCard(state, TesCard.MOX_OPAL)) {
            if (!allowDuplicateMoxOpal && state.moxOpalOnBoard == 1 && !state.hasMetalcraft()) {
                break;
            }
            state.castMoxOpal(!state.hand.contains(TesCard.MOX_OPAL));
        }
    }

    private List<TesCard> enumerateChromeMoxImprints(TesGameState state) {
        List<TesCard> choices = new ArrayList<>();
        // Prefer low-opportunity-cost imprints first per distinct color mask, plus unimprinted (null)
        List<TesCard> preferredOrder = List.of(
                TesCard.HEXING_SQUELCHER,
                TesCard.RUNEHORN_HELLKITE,
                TesCard.GAEAS_WILL,
                TesCard.VEIL_OF_SUMMER,
                TesCard.MALEVOLENT_RUMBLE,
                TesCard.SONG_OF_CREATION,
                TesCard.ECHO_OF_EONS,
                TesCard.GAMBLE,
                TesCard.THOUGHTSEIZE,
                TesCard.BOOMERANG_BASICS,
                TesCard.BURNING_WISH,
                TesCard.DARK_RITUAL,
                TesCard.BESEECH_THE_MIRROR,
                TesCard.SIMIAN_SPIRIT_GUIDE,
                TesCard.TENDRILS_OF_AGONY
        );
        int seenMasks = 0;
        for (TesCard c : preferredOrder) {
            if (!state.hand.contains(c) || !c.isChromeMoxImprintable()) continue;
            // Don't imprint our sole win/tutor unless no other imprint of that mask exists
            int mask = c.getColorMask() & 0x1F;
            if ((seenMasks & (1 << mask)) != 0) continue;
            // Only imprint Tendrils if SB Tendrils still exists, and don't imprint last Beseech/Wish unless desperate
            if (c == TesCard.TENDRILS_OF_AGONY && !state.sideboard.contains(TesCard.TENDRILS_OF_AGONY)) {
                continue;
            }
            seenMasks |= (1 << mask);
            choices.add(c);
            if (choices.size() >= 3) break;
        }
        // Always include unimprinted Chrome Mox (gives +1 storm, +1 artifact for Metalcraft & Bargain, keeps card)
        choices.add(null);
        return choices;
    }

    private boolean playOneManaPositiveRitual(TesGameState state) {
        if (hasCastableCard(state, TesCard.DARK_RITUAL) && state.canPay(1, 0, 0, 0, 0, true, true)) {
            boolean fromGy = !state.hand.contains(TesCard.DARK_RITUAL);
            state.tryPay(1, 0, 0, 0, 0, true, true);
            state.removeCardFromZone(TesCard.DARK_RITUAL, fromGy);
            state.onSpellCastResolvedTriggers();
            state.moveToGraveyard(TesCard.DARK_RITUAL);
            state.black += 3;
            return true;
        }
        if (hasCastableCard(state, TesCard.CABAL_RITUAL) && state.canPay(1, 0, 0, 0, 1, true, true)) {
            boolean threshold = state.graveyard.size() >= 7;
            boolean fromGy = !state.hand.contains(TesCard.CABAL_RITUAL);
            state.tryPay(1, 0, 0, 0, 1, true, true);
            state.removeCardFromZone(TesCard.CABAL_RITUAL, fromGy);
            state.onSpellCastResolvedTriggers();
            state.moveToGraveyard(TesCard.CABAL_RITUAL);
            state.black += threshold ? 5 : 3;
            return true;
        }
        if (hasCastableCard(state, TesCard.RITE_OF_FLAME) && state.canPay(0, 1, 0, 0, 0, true, true)) {
            int ritesInGy = countIn(state.graveyard, TesCard.RITE_OF_FLAME);
            boolean fromGy = !state.hand.contains(TesCard.RITE_OF_FLAME);
            state.tryPay(0, 1, 0, 0, 0, true, true);
            state.removeCardFromZone(TesCard.RITE_OF_FLAME, fromGy);
            state.onSpellCastResolvedTriggers();
            state.moveToGraveyard(TesCard.RITE_OF_FLAME);
            state.red += 2 + ritesInGy;
            return true;
        }
        return false;
    }

    private boolean hasCastableCard(TesGameState state, TesCard card) {
        return state.hand.contains(card) || (state.gaeaWillActive && state.graveyard.contains(card));
    }

    private boolean hasPlayableLand(TesGameState state, TesCard land) {
        return state.hand.contains(land) || (state.gaeaWillActive && state.graveyard.contains(land));
    }

    private TesCard findRedImprint(List<TesCard> hand) {
        List<TesCard> order = List.of(
                TesCard.HEXING_SQUELCHER, TesCard.RUNEHORN_HELLKITE,
                TesCard.SONG_OF_CREATION, TesCard.BURNING_WISH, TesCard.SIMIAN_SPIRIT_GUIDE
        );
        for (TesCard c : order) {
            if (hand.contains(c) && (c.getColorMask() & MagicColor.RED) != 0) {
                return c;
            }
        }
        if (countIn(hand, TesCard.GAMBLE) >= 2) {
            return TesCard.GAMBLE;
        }
        return null;
    }

    private int countIn(List<TesCard> zone, TesCard card) {
        int count = 0;
        for (TesCard c : zone) {
            if (c == card) count++;
        }
        return count;
    }
}
