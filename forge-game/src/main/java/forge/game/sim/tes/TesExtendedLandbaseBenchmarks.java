package forge.game.sim.tes;

import forge.game.sim.tes.TesDeckLoader.ParsedDeck;
import forge.game.sim.tes.TesLandbaseComparator.PairedMetric;
import forge.game.sim.tes.TesOpeningHandEchoAnalyzer.OpeningOutcomeType;
import forge.game.sim.tes.TesOpeningHandEchoAnalyzer.RecordedSpinState;
import forge.game.sim.tes.TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Extended paired A/B manabase benchmarks building on {@link TesLandbaseComparator}:
 *   A) Turn 1 -> Turn 2 -> Turn 3 Goldfish (with Urza's Saga Ch. III & Raucous Theater surveil)
 *   B) London Mulligan Dynamic Programming (V5 -> V6 -> V7) for both Goldfish and Lock-Piece Bounce
 *   C) Post-Sideboard Configuration (+4 Boomerang Basics, +2 Boseiju, Who Endures)
 */
public final class TesExtendedLandbaseBenchmarks {

    private static final double ECHO_SPIN_WIN_WEIGHT = 0.35;

    /**
     * Builds a realistic post-sideboard 60-card configuration by swapping in
     * 4 Boomerang Basics and 2 Boseiju, Who Endures from the sideboard in place of
     * 4 Hexing Squelcher, 1 Giant's Boulder, and 1 Runehorn Hellkite.
     */
    public static ParsedDeck buildPostSideboardDeck(ParsedDeck baseDeck) {
        List<TesCard> main = new ArrayList<>(baseDeck.getMainDeck());
        List<TesCard> sb = new ArrayList<>(baseDeck.getSideboard());

        List<TesCard> cutFromMain = List.of(
                TesCard.HEXING_SQUELCHER, TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER, TesCard.HEXING_SQUELCHER,
                TesCard.GIANTS_BOULDER, TesCard.RUNEHORN_HELLKITE
        );
        List<TesCard> bringInFromSb = List.of(
                TesCard.BOOMERANG_BASICS, TesCard.BOOMERANG_BASICS,
                TesCard.BOOMERANG_BASICS, TesCard.BOOMERANG_BASICS,
                TesCard.BOSEIJU_WHO_ENDURES, TesCard.BOSEIJU_WHO_ENDURES
        );

        for (int i = 0; i < cutFromMain.size(); i++) {
            TesCard out = cutFromMain.get(i);
            TesCard in = bringInFromSb.get(i);
            int mainIdx = main.indexOf(out);
            int sbIdx = sb.indexOf(in);
            if (mainIdx >= 0 && sbIdx >= 0) {
                main.set(mainIdx, in);
                sb.set(sbIdx, out);
            }
        }
        return new ParsedDeck(main, sb);
    }

    /**
     * Benchmark A: Paired Turn 1 -> Turn 2 -> Turn 3 Goldfish
     * Includes Urza's Saga Chapter III (turn 3 artifact tutor) and Raucous Theater surveil.
     */
    public static List<PairedMetric> runMultiTurnGoldfish(ParsedDeck deckA, ParsedDeck deckB,
                                                          int trials, long seed) {
        TesLandbaseComparator.assertIdenticalNonLands(deckA, deckB);
        PairedMetric t1Determ = new PairedMetric("A1. T1 Deterministic Win");
        PairedMetric t2Determ = new PairedMetric("A2. Cumulative Deterministic Win by T2");
        PairedMetric t3Determ = new PairedMetric("A3. Cumulative Deterministic Win by T3 (Saga3)");
        PairedMetric t1Action = new PairedMetric("A4. T1 Goldfish EV (Determ=1, Echo=0.35)");
        PairedMetric t2Action = new PairedMetric("A5. Cumulative Goldfish EV by T2");
        PairedMetric t3Action = new PairedMetric("A6. Cumulative Goldfish EV by T3 (Saga3)");

        List<TesCard> mainA = deckA.getMainDeck();
        List<TesCard> mainB = deckB.getMainDeck();
        int[] perm = identityPerm(mainA.size());
        Random permRng = new Random(seed);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        for (int t = 0; t < trials; t++) {
            shuffle(perm, permRng);
            TesGameState sA = dealOpening(mainA, deckA.getSideboard(), perm);
            TesGameState sB = dealOpening(mainB, deckB.getSideboard(), perm);
            List<TesCard> handA = new ArrayList<>(sA.hand);
            List<TesCard> handB = new ArrayList<>(sB.hand);
            long trialSeed = seed ^ (1000003L * (t + 1));

            double[] resA = evaluateT1T2T3Goldfish(sA, analyzer, trialSeed);
            double[] resB = evaluateT1T2T3Goldfish(sB, analyzer, trialSeed);

            t1Determ.record(resA[0], resB[0], handA, handB);
            t2Determ.record(resA[1], resB[1], handA, handB);
            t3Determ.record(resA[2], resB[2], handA, handB);
            t1Action.record(resA[3], resB[3], handA, handB);
            t2Action.record(resA[4], resB[4], handA, handB);
            t3Action.record(resA[5], resB[5], handA, handB);
        }

        return List.of(t1Determ, t2Determ, t3Determ, t1Action, t2Action, t3Action);
    }

    /**
     * Returns [t1Det, t2Det, t3Det, t1EV, t2EV, t3EV].
     */
    private static double[] evaluateT1T2T3Goldfish(TesGameState opening,
                                                   TesOpeningHandEchoAnalyzer analyzer,
                                                   long seed) {
        TesEchoSolver solver = new TesEchoSolver(new Random(seed), 0, 0);
        SingleOpeningEvaluation eval1 = analyzer.evaluateOpeningHand(opening.copy(), solver, new Random(seed));

        double t1Det = eval1.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO ? 1.0 : 0.0;
        double t1EV = Math.max(t1Det, ECHO_SPIN_WIN_WEIGHT * spinWeight(eval1));
        if (t1Det >= 1.0 - 1e-9) {
            return new double[]{1.0, 1.0, 1.0, 1.0, 1.0, 1.0};
        }

        // Advance T1 -> T2 by testing the best pass-turn land drop(s)
        double t2Det = 0.0;
        double t2EV = t1EV;
        double t3Det = 0.0;
        double t3EV = t1EV;

        List<PassTurnBranch> t1Branches = expandPassTurnBranches(opening, 0);
        for (PassTurnBranch b1 : t1Branches) {
            TesGameState t2 = b1.state.copy();
            t2.untapAndAdvanceTurn(true);

            // Evaluate T2
            SingleOpeningEvaluation eval2 = analyzer.evaluateOpeningHand(t2.copy(),
                    new TesEchoSolver(new Random(seed + 11), 0, 0), new Random(seed + 11));
            double d2 = eval2.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO ? 1.0 : 0.0;
            double ev2 = Math.max(d2, ECHO_SPIN_WIN_WEIGHT * spinWeight(eval2));
            if (d2 > t2Det) t2Det = d2;
            if (ev2 > t2EV) t2EV = ev2;
            if (d2 >= 1.0 - 1e-9) {
                t3Det = 1.0;
                t3EV = 1.0;
                continue;
            }

            // Advance T2 -> T3 (with Urza's Saga Chapter III trigger if Saga was played on T1!)
            List<PassTurnBranch> t2Branches = expandPassTurnBranches(t2, b1.t1SagaCount);
            for (PassTurnBranch b2 : t2Branches) {
                TesGameState t3 = b2.state.copy();
                t3.untapAndAdvanceTurn(true);
                // Resolve Urza's Saga Chapter III for any Saga played on Turn 1
                for (int s = 0; s < b1.t1SagaCount; s++) {
                    resolveUrzasSagaChapter3(t3);
                }
                SingleOpeningEvaluation eval3 = analyzer.evaluateOpeningHand(t3.copy(),
                        new TesEchoSolver(new Random(seed + 23), 0, 0), new Random(seed + 23));
                double d3 = eval3.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO ? 1.0 : 0.0;
                double ev3 = Math.max(d3, ECHO_SPIN_WIN_WEIGHT * spinWeight(eval3));
                if (d3 > t3Det) t3Det = d3;
                if (ev3 > t3EV) t3EV = ev3;
            }
        }

        t2EV = Math.max(t1EV, t2EV);
        t3Det = Math.max(t2Det, t3Det);
        t3EV = Math.max(t2EV, t3EV);
        return new double[]{t1Det, t2Det, t3Det, t1EV, t2EV, t3EV};
    }

    private static final class PassTurnBranch {
        final TesGameState state;
        final int t1SagaCount;

        PassTurnBranch(TesGameState state, int t1SagaCount) {
            this.state = state;
            this.t1SagaCount = t1SagaCount;
        }
    }

    /**
     * Generates up to 2 high-value pass-turn land drop choices:
     *   1) Urza's Saga (if in hand, to tick toward Chapter III)
     *   2) Raucous Theater (enters tapped + surveil 1 so it's untapped next turn)
     *   3) Best colored dual/fetch (if neither Saga nor Theater was played, or as an alternative to Saga)
     */
    private static List<PassTurnBranch> expandPassTurnBranches(TesGameState base, int existingT1Sagas) {
        List<PassTurnBranch> branches = new ArrayList<>();
        if (base.landDropsRemaining <= 0) {
            branches.add(new PassTurnBranch(base.copy(), existingT1Sagas));
            return branches;
        }
        if (base.hand.contains(TesCard.URZAS_SAGA)) {
            TesGameState s = base.copy();
            s.playLand(TesCard.URZAS_SAGA, false, null);
            branches.add(new PassTurnBranch(s, existingT1Sagas + 1));
        }
        if (base.hand.contains(TesCard.RAUCOUS_THEATER)) {
            TesGameState s = base.copy();
            s.playLand(TesCard.RAUCOUS_THEATER, false, null);
            branches.add(new PassTurnBranch(s, existingT1Sagas));
        }
        // Also try 1 untapped colored land/fetch (prefer fetch > dual)
        List<TesCard> coloredPriority = List.of(
                TesCard.POLLUTED_DELTA, TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE,
                TesCard.WOODED_FOOTHILLS, TesCard.VERDANT_CATACOMBS, TesCard.MISTY_RAINFOREST,
                TesCard.BADLANDS, TesCard.UNDERGROUND_SEA, TesCard.VOLCANIC_ISLAND,
                TesCard.BAYOU, TesCard.TAIGA, TesCard.TROPICAL_ISLAND, TesCard.BOSEIJU_WHO_ENDURES
        );
        for (TesCard land : coloredPriority) {
            if (base.hand.contains(land)) {
                TesGameState s = base.copy();
                s.playLand(land, false, null);
                branches.add(new PassTurnBranch(s, existingT1Sagas));
                break;
            }
        }
        if (branches.isEmpty()) {
            branches.add(new PassTurnBranch(base.copy(), existingT1Sagas));
        }
        return branches;
    }

    /**
     * Resolves Urza's Saga Chapter III: sacrifice 1 Urza's Saga and put the best
     * 0- or 1-mana artifact from library directly onto the battlefield.
     */
    private static void resolveUrzasSagaChapter3(TesGameState state) {
        if (state.urzasSagaUntapped > 0) {
            state.urzasSagaUntapped--;
        } else if (state.urzasSagaTapped > 0) {
            state.urzasSagaTapped--;
        } else {
            return;
        }
        state.moveToGraveyard(TesCard.URZAS_SAGA);
        // Priority: LED (enables Echo/Wish/Beseech) > Lotus Petal > Mox Opal > Chrome Mox > Pyrite Spellbomb
        List<TesCard> targets = List.of(
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.LOTUS_PETAL,
                TesCard.MOX_OPAL,
                TesCard.PYRITE_SPELLBOMB,
                TesCard.CHROME_MOX
        );
        for (TesCard t : targets) {
            if (state.library.remove(t)) {
                state.addInitialPermanent(t, false);
                return;
            }
        }
    }

    /**
     * Benchmark B: London Mulligan Dynamic Programming (V5 -> V6 -> V7)
     * Computes exact optimal-mulligan expected value for Deck A and Deck B with zero ad-hoc keep rules.
     */
    public static List<PairedMetric> runLondonMulliganDP(ParsedDeck deckA, ParsedDeck deckB,
                                                         int trialsPerLevel, long seed) {
        TesLandbaseComparator.assertIdenticalNonLands(deckA, deckB);

        // Objective 1: T1-T2 Goldfish EV (T1 Determ=1.0, T2 Determ=0.90, T1 Echo=0.35, T2 Echo=0.30)
        double[] comboA = computeLondonMulliganCurve(deckA, trialsPerLevel, seed, true);
        double[] comboB = computeLondonMulliganCurve(deckB, trialsPerLevel, seed, true);

        // Objective 2: Lock-Piece Bounce by T2 (No Artifacts: Lands + SSG)
        double[] lockA = computeLondonMulliganCurve(deckA, trialsPerLevel, seed + 101L, false);
        double[] lockB = computeLondonMulliganCurve(deckB, trialsPerLevel, seed + 101L, false);

        // Paired evaluation at V7 using each deck's own optimal V6 keep threshold!
        PairedMetric mullGoldfishV7 = new PairedMetric("B1. London Mulligan V7 (T1-T2 Goldfish EV)");
        PairedMetric mullLockV7 = new PairedMetric("B2. London Mulligan V7 (Lock Bounce T2 No Artifacts)");

        List<TesCard> mainA = deckA.getMainDeck();
        List<TesCard> mainB = deckB.getMainDeck();
        int[] perm = identityPerm(mainA.size());
        Random permRng = new Random(seed + 505L);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        double v6ComboA = comboA[1], v6ComboB = comboB[1];
        double v6LockA = lockA[1], v6LockB = lockB[1];

        for (int t = 0; t < trialsPerLevel; t++) {
            shuffle(perm, permRng);
            TesGameState sA = dealOpening(mainA, deckA.getSideboard(), perm);
            TesGameState sB = dealOpening(mainB, deckB.getSideboard(), perm);
            List<TesCard> handA = new ArrayList<>(sA.hand);
            List<TesCard> handB = new ArrayList<>(sB.hand);
            long trialSeed = seed ^ (7919L * (t + 1));

            double cA = Math.max(scoreHandT1T2Goldfish(sA.copy(), analyzer, trialSeed), v6ComboA);
            double cB = Math.max(scoreHandT1T2Goldfish(sB.copy(), analyzer, trialSeed), v6ComboB);
            mullGoldfishV7.record(cA, cB, handA, handB);

            double lA = Math.max(TesLandbaseComparator.evaluateLockBounceProbability(sA.copy(), false, true), v6LockA);
            double lB = Math.max(TesLandbaseComparator.evaluateLockBounceProbability(sB.copy(), false, true), v6LockB);
            mullLockV7.record(lA, lB, handA, handB);
        }

        System.out.printf(Locale.US,
                "  [London Mulligan DP Curve (trials/level=%d)]%n"
                        + "    Goldfish EV : A(V5=%.2f%%, V6=%.2f%%, V7=%.2f%%) vs B(V5=%.2f%%, V6=%.2f%%, V7=%.2f%%)%n"
                        + "    Lock Bounce : A(V5=%.2f%%, V6=%.2f%%, V7=%.2f%%) vs B(V5=%.2f%%, V6=%.2f%%, V7=%.2f%%)%n%n",
                trialsPerLevel,
                comboA[0] * 100, comboA[1] * 100, comboA[2] * 100,
                comboB[0] * 100, comboB[1] * 100, comboB[2] * 100,
                lockA[0] * 100, lockA[1] * 100, lockA[2] * 100,
                lockB[0] * 100, lockB[1] * 100, lockB[2] * 100);

        return List.of(mullGoldfishV7, mullLockV7);
    }

    /**
     * Returns [V5, V6, V7] via bottom-up London Mulligan DP.
     */
    private static double[] computeLondonMulliganCurve(ParsedDeck deck, int trialsPerLevel,
                                                       long seed, boolean goldfishMode) {
        List<TesCard> main = deck.getMainDeck();
        int[] perm = identityPerm(main.size());
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        // Level 5: pick best 5 of 7 (21 subsets)
        Random rng5 = new Random(seed + 1L);
        double sum5 = 0.0;
        for (int t = 0; t < trialsPerLevel; t++) {
            shuffle(perm, rng5);
            TesGameState s = dealOpening(main, deck.getSideboard(), perm);
            sum5 += bestSubsetScore(s, 5, analyzer, seed ^ (1009L * (t + 1)), goldfishMode);
        }
        double v5 = sum5 / trialsPerLevel;

        // Level 6: pick best 6 of 7 (7 subsets), keep if >= V5 else V5
        Random rng6 = new Random(seed + 2L);
        double sum6 = 0.0;
        for (int t = 0; t < trialsPerLevel; t++) {
            shuffle(perm, rng6);
            TesGameState s = dealOpening(main, deck.getSideboard(), perm);
            double score6 = bestSubsetScore(s, 6, analyzer, seed ^ (2003L * (t + 1)), goldfishMode);
            sum6 += Math.max(score6, v5);
        }
        double v6 = sum6 / trialsPerLevel;

        // Level 7: keep 7 if >= V6 else V6
        Random rng7 = new Random(seed + 3L);
        double sum7 = 0.0;
        for (int t = 0; t < trialsPerLevel; t++) {
            shuffle(perm, rng7);
            TesGameState s = dealOpening(main, deck.getSideboard(), perm);
            long tSeed = seed ^ (3001L * (t + 1));
            double score7 = goldfishMode
                    ? scoreHandT1T2Goldfish(s, analyzer, tSeed)
                    : TesLandbaseComparator.evaluateLockBounceProbability(s, false, true);
            sum7 += Math.max(score7, v6);
        }
        double v7 = sum7 / trialsPerLevel;
        return new double[]{v5, v6, v7};
    }

    private static double bestSubsetScore(TesGameState base7, int keepCount,
                                          TesOpeningHandEchoAnalyzer analyzer,
                                          long seed, boolean goldfishMode) {
        double best = 0.0;
        int n = base7.hand.size();
        if (keepCount == 6) {
            for (int drop = 0; drop < n; drop++) {
                TesGameState sub = dropIndicesToBottom(base7, drop, -1);
                double score = goldfishMode
                        ? scoreHandT1T2Goldfish(sub, analyzer, seed)
                        : TesLandbaseComparator.evaluateLockBounceProbability(sub, false, true);
                if (score > best) best = score;
                if (best >= 1.0 - 1e-9) return 1.0;
            }
        } else if (keepCount == 5) {
            for (int d1 = 0; d1 < n; d1++) {
                for (int d2 = d1 + 1; d2 < n; d2++) {
                    TesGameState sub = dropIndicesToBottom(base7, d1, d2);
                    double score = goldfishMode
                            ? scoreHandT1T2Goldfish(sub, analyzer, seed)
                            : TesLandbaseComparator.evaluateLockBounceProbability(sub, false, true);
                    if (score > best) best = score;
                    if (best >= 1.0 - 1e-9) return 1.0;
                }
            }
        }
        return best;
    }

    private static TesGameState dropIndicesToBottom(TesGameState base, int drop1, int drop2) {
        TesGameState s = base.copy();
        List<TesCard> kept = new ArrayList<>(base.hand.size());
        List<TesCard> bottomed = new ArrayList<>(2);
        for (int i = 0; i < base.hand.size(); i++) {
            if (i == drop1 || i == drop2) {
                bottomed.add(base.hand.get(i));
            } else {
                kept.add(base.hand.get(i));
            }
        }
        s.hand.clear();
        s.hand.addAll(kept);
        // Bottom of library is index 0 (top is library.size() - 1)
        s.library.addAll(0, bottomed);
        return s;
    }

    private static double scoreHandT1T2Goldfish(TesGameState opening,
                                                TesOpeningHandEchoAnalyzer analyzer,
                                                long seed) {
        SingleOpeningEvaluation eval1 = analyzer.evaluateOpeningHand(opening.copy(),
                new TesEchoSolver(new Random(seed), 0, 0), new Random(seed));
        if (eval1.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO) {
            return 1.0;
        }
        double best = ECHO_SPIN_WIN_WEIGHT * spinWeight(eval1);

        // Quick T2 check (single best pass-turn land drop)
        List<PassTurnBranch> branches = expandPassTurnBranches(opening, 0);
        if (!branches.isEmpty()) {
            TesGameState t2 = branches.get(0).state.copy();
            t2.untapAndAdvanceTurn(true);
            SingleOpeningEvaluation eval2 = analyzer.evaluateOpeningHand(t2,
                    new TesEchoSolver(new Random(seed + 11), 0, 0), new Random(seed + 11));
            if (eval2.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO) {
                return 0.90;
            }
            best = Math.max(best, 0.30 * spinWeight(eval2));
        }
        return best;
    }

    /**
     * Benchmark C: Post-Sideboard Configuration (+4 Boomerang Basics, +2 Boseiju, Who Endures)
     */
    public static List<PairedMetric> runPostSideboardComparison(ParsedDeck sbDeckA, ParsedDeck sbDeckB,
                                                                int trials, long seed) {
        TesLandbaseComparator.assertIdenticalNonLands(sbDeckA, sbDeckB);

        PairedMetric sbT1Action = new PairedMetric("C1. Post-SB T1 Action (Determ Win + Echo)");
        PairedMetric sbNaturalBounceT1NoArt = new PairedMetric("C2. Post-SB Natural Boomerang T1 (No Artifacts)");
        PairedMetric sbAnyBounceT2NoArt = new PairedMetric("C3. Post-SB Any Bounce by T2 (No Artifacts: Nat+Tutor)");
        PairedMetric sbAnyBounceT2Fast = new PairedMetric("C4. Post-SB Any Bounce by T2 (With Fast Mana)");
        PairedMetric sbBoseijuT2NoArt = new PairedMetric("C5. Post-SB Channel Boseiju by T2 (No Artifacts)");
        PairedMetric sbBoomerangPlusBlack = new PairedMetric("C6. Post-SB Boomerang + {B} by T2 (No Artifacts)");
        PairedMetric sbBoomerangPlusRed = new PairedMetric("C7. Post-SB Boomerang + {R} by T2 (No Artifacts)");

        List<TesCard> mainA = sbDeckA.getMainDeck();
        List<TesCard> mainB = sbDeckB.getMainDeck();
        int[] perm = identityPerm(mainA.size());
        Random permRng = new Random(seed);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        for (int t = 0; t < trials; t++) {
            shuffle(perm, permRng);
            TesGameState sA = dealOpening(mainA, sbDeckA.getSideboard(), perm);
            TesGameState sB = dealOpening(mainB, sbDeckB.getSideboard(), perm);
            List<TesCard> handA = new ArrayList<>(sA.hand);
            List<TesCard> handB = new ArrayList<>(sB.hand);
            long trialSeed = seed ^ (1000003L * (t + 1));

            // C1: Post-SB T1 Action
            SingleOpeningEvaluation eA = analyzer.evaluateOpeningHand(sA.copy(),
                    new TesEchoSolver(new Random(trialSeed), 0, 0), new Random(trialSeed));
            SingleOpeningEvaluation eB = analyzer.evaluateOpeningHand(sB.copy(),
                    new TesEchoSolver(new Random(trialSeed), 0, 0), new Random(trialSeed));
            double actA = eA.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO ? 1.0 : spinWeight(eA);
            double actB = eB.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO ? 1.0 : spinWeight(eB);
            sbT1Action.record(actA, actB, handA, handB);

            // C2: Natural Boomerang Basics T1 (No Artifacts)
            sbNaturalBounceT1NoArt.record(
                    canCastNaturalBoomerang(sA.copy(), false, false) ? 1.0 : 0.0,
                    canCastNaturalBoomerang(sB.copy(), false, false) ? 1.0 : 0.0,
                    handA, handB);

            // C3: Any Bounce by T2 (No Artifacts: Natural Boomerang OR Gamble->Boomerang)
            double b2NoArtA = evaluatePostSbBounceByT2(sA.copy(), false);
            double b2NoArtB = evaluatePostSbBounceByT2(sB.copy(), false);
            sbAnyBounceT2NoArt.record(b2NoArtA, b2NoArtB, handA, handB);

            // C4: Any Bounce by T2 (With Fast Mana)
            double b2FastA = evaluatePostSbBounceByT2(sA.copy(), true);
            double b2FastB = evaluatePostSbBounceByT2(sB.copy(), true);
            sbAnyBounceT2Fast.record(b2FastA, b2FastB, handA, handB);

            // C5: Channel Boseiju ({1}{G}) by T2 (No Artifacts)
            sbBoseijuT2NoArt.record(
                    canChannelBoseijuByT2(sA.copy()) ? 1.0 : 0.0,
                    canChannelBoseijuByT2(sB.copy()) ? 1.0 : 0.0,
                    handA, handB);

            // C6 & C7: Hands with Boomerang Basics that ALSO need {B} or {R} on T2 (lands+SSG)
            if (sA.hand.contains(TesCard.BOOMERANG_BASICS)) {
                sbBoomerangPlusBlack.record(
                        canPayColorsByT2NoArt(sA.copy(), 1, 0, 1, 0) ? 1.0 : 0.0,
                        canPayColorsByT2NoArt(sB.copy(), 1, 0, 1, 0) ? 1.0 : 0.0,
                        handA, handB);
                sbBoomerangPlusRed.record(
                        canPayColorsByT2NoArt(sA.copy(), 0, 1, 1, 0) ? 1.0 : 0.0,
                        canPayColorsByT2NoArt(sB.copy(), 0, 1, 1, 0) ? 1.0 : 0.0,
                        handA, handB);
            }
        }

        return List.of(sbT1Action, sbNaturalBounceT1NoArt, sbAnyBounceT2NoArt,
                sbAnyBounceT2Fast, sbBoseijuT2NoArt, sbBoomerangPlusBlack, sbBoomerangPlusRed);
    }

    private static boolean canCastNaturalBoomerang(TesGameState initial, boolean allowArtifacts, boolean allowT2) {
        if (initial.hand.contains(TesCard.BOOMERANG_BASICS)) {
            for (TesGameState b : expandAllDistinctLandDrops(initial)) {
                if (b.canPay(0, 0, 1, 0, 0, allowArtifacts, true)) return true;
            }
        }
        if (!allowT2) return false;
        for (TesGameState b1 : expandAllDistinctLandDrops(initial)) {
            TesGameState t2 = b1.copy();
            t2.untapAndAdvanceTurn(true);
            if (!t2.hand.contains(TesCard.BOOMERANG_BASICS)) continue;
            for (TesGameState b2 : expandAllDistinctLandDrops(t2)) {
                if (b2.canPay(0, 0, 1, 0, 0, allowArtifacts, true)) return true;
            }
        }
        return false;
    }

    private static double evaluatePostSbBounceByT2(TesGameState initial, boolean allowArtifacts) {
        if (canCastNaturalBoomerang(initial.copy(), allowArtifacts, true)) {
            return 1.0;
        }
        // If Boomerang Basics is in library, Gamble can tutor it (note: Burning Wish can't if all 4 are in main)
        if (initial.library.contains(TesCard.BOOMERANG_BASICS)) {
            // Temporarily ensure Gamble->Boomerang evaluator can run (reuse TesLandbaseComparator's Gamble logic
            // by checking Gamble specifically when no Burning Wish target exists in SB)
            TesGameState gambleOnly = initial.copy();
            gambleOnly.sideboard.add(TesCard.BOOMERANG_BASICS);
            // Remove Burning Wish from hand since all 4 Boomerangs are maindecked (not in SB)
            gambleOnly.hand.removeIf(c -> c == TesCard.BURNING_WISH);
            return TesLandbaseComparator.evaluateLockBounceProbability(gambleOnly, allowArtifacts, true);
        }
        return 0.0;
    }

    private static boolean canChannelBoseijuByT2(TesGameState initial) {
        if (initial.hand.contains(TesCard.BOSEIJU_WHO_ENDURES)) {
            for (TesGameState b : expandAllDistinctLandDrops(initial)) {
                if (!b.hand.contains(TesCard.BOSEIJU_WHO_ENDURES)) continue;
                TesGameState s = b.copy();
                while (s.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) s.exileSimianSpiritGuideFromHand();
                if (s.canPay(0, 0, 0, 1, 1, false, true)) return true;
            }
        }
        for (TesGameState b1 : expandAllDistinctLandDrops(initial)) {
            TesGameState t2 = b1.copy();
            t2.untapAndAdvanceTurn(true);
            if (!t2.hand.contains(TesCard.BOSEIJU_WHO_ENDURES)) continue;
            for (TesGameState b2 : expandAllDistinctLandDrops(t2)) {
                if (!b2.hand.contains(TesCard.BOSEIJU_WHO_ENDURES)) continue;
                TesGameState s = b2.copy();
                while (s.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) s.exileSimianSpiritGuideFromHand();
                if (s.canPay(0, 0, 0, 1, 1, false, true)) return true;
            }
        }
        return false;
    }

    private static boolean canPayColorsByT2NoArt(TesGameState initial, int b, int r, int u, int g) {
        for (TesGameState b1 : expandAllDistinctLandDrops(initial)) {
            TesGameState t2 = b1.copy();
            t2.untapAndAdvanceTurn(true);
            for (TesGameState b2 : expandAllDistinctLandDrops(t2)) {
                TesGameState s = b2.copy();
                while (s.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) s.exileSimianSpiritGuideFromHand();
                if (s.canPay(b, r, u, g, 0, false, true)) return true;
            }
        }
        return false;
    }

    private static List<TesGameState> expandAllDistinctLandDrops(TesGameState base) {
        List<TesGameState> result = new ArrayList<>();
        if (base.landDropsRemaining <= 0) {
            result.add(base.copy());
            return result;
        }
        EnumMap<TesCard, Boolean> seen = new EnumMap<>(TesCard.class);
        for (TesCard c : base.hand) {
            if (c.isLand() && !seen.containsKey(c)) {
                seen.put(c, Boolean.TRUE);
                TesGameState next = base.copy();
                next.playLand(c, false, null);
                result.add(next);
            }
        }
        if (result.isEmpty()) {
            result.add(base.copy());
        }
        return result;
    }

    private static double spinWeight(SingleOpeningEvaluation eval) {
        if (eval.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN) return 1.0;
        if (eval.outcomeType == OpeningOutcomeType.T1_GAMBLE_ECHO_SPIN) {
            double sum = 0.0;
            for (RecordedSpinState rs : eval.spinStates) sum += rs.weight;
            return Math.min(1.0, sum);
        }
        return 0.0;
    }

    private static TesGameState dealOpening(List<TesCard> mainDeck, List<TesCard> sideboard, int[] perm) {
        TesGameState s = new TesGameState();
        for (int i = 0; i < 7; i++) s.hand.add(mainDeck.get(perm[i]));
        for (int i = perm.length - 1; i >= 7; i--) s.library.add(mainDeck.get(perm[i]));
        s.sideboard.addAll(sideboard);
        s.stormCount = 0;
        s.landDropsRemaining = 1;
        s.opponentLife = 20;
        return s;
    }

    private static int[] identityPerm(int n) {
        int[] p = new int[n];
        for (int i = 0; i < n; i++) p[i] = i;
        return p;
    }

    private static void shuffle(int[] arr, Random rng) {
        for (int i = arr.length - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int tmp = arr[i];
            arr[i] = arr[j];
            arr[j] = tmp;
        }
    }

    private static void printSection(String title, List<PairedMetric> metrics) {
        System.out.println("=== " + title + " ===");
        System.out.printf(Locale.US, "%-46s | %7s | %7s | %-18s | %s%n",
                "Metric", "Volc(A)", "Usea(B)", "Delta (A-B, 95%CI)", "Paired Wins");
        System.out.println("-----------------------------------------------+---------+---------+--------------------+---------------------");
        for (PairedMetric m : metrics) {
            System.out.println(m.formatLine());
        }
        System.out.println();
    }

    public static void main(String[] args) {
        Path deckPath = Paths.get("forge-game", "src", "main", "java", "forge", "game", "sim", "tes",
                "The EPIC Storm volc.txt");
        int trials = 10000;
        int mullTrials = 2500;
        long seed = 42L;

        for (int i = 0; i < args.length; i++) {
            if ("--deck".equals(args[i]) && i + 1 < args.length) deckPath = Paths.get(args[++i]);
            else if ("--trials".equals(args[i]) && i + 1 < args.length) trials = Integer.parseInt(args[++i]);
            else if ("--mull-trials".equals(args[i]) && i + 1 < args.length) mullTrials = Integer.parseInt(args[++i]);
            else if ("--seed".equals(args[i]) && i + 1 < args.length) seed = Long.parseLong(args[++i]);
        }

        ParsedDeck volcDeck = TesDeckLoader.loadFromFile(deckPath);
        ParsedDeck useaDeck = TesLandbaseComparator.buildMappedDeck(volcDeck, TesLandbaseComparator.VOLC_BAYOU_TO_USEA_TAIGA);

        long t0 = System.nanoTime();
        System.out.println("Deck A: Volc + Bayou (Volc, Bayou, Badlands, Theater, Delta, Mire, Foothills, 4 Saga)");
        System.out.println("Deck B: Usea + Taiga (Usea, Taiga, Badlands, Theater, Tarn, Mire, Catacombs, 4 Saga)\n");

        List<PairedMetric> multiTurn = runMultiTurnGoldfish(volcDeck, useaDeck, trials, seed);
        printSection("A. Turn 1-3 Goldfish (Urza's Saga Ch. III + Raucous Theater Surveil, trials=" + trials + ")", multiTurn);

        List<PairedMetric> mulligan = runLondonMulliganDP(volcDeck, useaDeck, mullTrials, seed + 1000L);
        printSection("B. London Mulligan DP (V5 -> V6 -> V7, trials/level=" + mullTrials + ")", mulligan);

        ParsedDeck sbVolc = buildPostSideboardDeck(volcDeck);
        ParsedDeck sbUsea = buildPostSideboardDeck(useaDeck);
        List<PairedMetric> postSb = runPostSideboardComparison(sbVolc, sbUsea, trials, seed + 2000L);
        printSection("C. Post-Sideboard (+4 Boomerang Basics, +2 Boseiju, trials=" + trials + ")", postSb);

        System.out.printf(Locale.US, "Total elapsed: %d ms%n", (System.nanoTime() - t0) / 1_000_000L);
    }
}
