package forge.game.sim.tes;

import forge.card.MagicColor;
import forge.game.sim.tes.TesDeckLoader.ParsedDeck;
import forge.game.sim.tes.TesEchoSolver.SolveResult;
import forge.game.sim.tes.TesOpeningHandEchoAnalyzer.OpeningOutcomeType;
import forge.game.sim.tes.TesOpeningHandEchoAnalyzer.RecordedSpinState;
import forge.game.sim.tes.TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Paired A/B Monte Carlo comparator for TES manabases holding the exact same
 * non-land spell configuration constant across both decks (Common Random
 * Numbers).
 *
 * Compares:
 * 1) Turn 1 Combo Turn (T1 deterministic wins + T1 Echo spins)
 * 2) Post-Echo Combo Turn (fresh 7 with land drop available, and untapped dual
 * comparisons)
 * 3) Lock-Piece Bounce (Burning Wish / Gamble -> Boomerang Basics, T1 & T1->T2,
 * both under artifact-hate [lands + SSG only] and with fast mana + same-turn
 * kill)
 * 4) Protected T1 Kill (casting Veil of Summer {G} before winning T1)
 */
public final class TesLandbaseComparator {

    public static final Map<TesCard, TesCard> VOLC_BAYOU_TO_USEA_TAIGA = Map.of(
            TesCard.VOLCANIC_ISLAND, TesCard.UNDERGROUND_SEA,
            TesCard.BAYOU, TesCard.TAIGA,
            TesCard.POLLUTED_DELTA, TesCard.SCALDING_TARN,
            TesCard.WOODED_FOOTHILLS, TesCard.VERDANT_CATACOMBS);

    public static final class PairedMetric {
        public final String name;
        public int n;
        public double sumA;
        public double sumB;
        public double sumDiff;
        public double sumDiffSq;
        public int aStrictlyBetter;
        public int bStrictlyBetter;
        public final List<String> aWinsExamples = new ArrayList<>();
        public final List<String> bWinsExamples = new ArrayList<>();
        private static final int MAX_EXAMPLES = 5;

        public PairedMetric(String name) {
            this.name = name;
        }

        public void record(double a, double b, List<TesCard> handA, List<TesCard> handB) {
            n++;
            sumA += a;
            sumB += b;
            double d = a - b;
            sumDiff += d;
            sumDiffSq += d * d;
            if (d > 1e-9) {
                aStrictlyBetter++;
                if (aWinsExamples.size() < MAX_EXAMPLES && handA != null) {
                    aWinsExamples.add(String.format(Locale.US, "A=%.2f vs B=%.2f | A=%s", a, b, formatHand(handA)));
                }
            } else if (d < -1e-9) {
                bStrictlyBetter++;
                if (bWinsExamples.size() < MAX_EXAMPLES && handB != null) {
                    bWinsExamples.add(String.format(Locale.US, "A=%.2f vs B=%.2f | B=%s", a, b, formatHand(handB)));
                }
            }
        }

        public double meanA() {
            return n == 0 ? 0.0 : sumA / n;
        }

        public double meanB() {
            return n == 0 ? 0.0 : sumB / n;
        }

        public double meanDiff() {
            return n == 0 ? 0.0 : sumDiff / n;
        }

        public double ci95Diff() {
            if (n <= 1)
                return 0.0;
            double mean = meanDiff();
            double var = Math.max(0.0, (sumDiffSq / n) - mean * mean);
            return 1.96 * Math.sqrt(var / n);
        }

        public String formatLine() {
            return String.format(Locale.US,
                    "%-46s | %6.2f%% | %6.2f%% | %+6.2f%% (+/-%.2f%%) | A>B: %4d  B>A: %4d",
                    name, meanA() * 100.0, meanB() * 100.0,
                    meanDiff() * 100.0, ci95Diff() * 100.0,
                    aStrictlyBetter, bStrictlyBetter);
        }
    }

    public static final class ComparisonReport {
        public final String labelA;
        public final String labelB;
        public final int trials;
        public final List<PairedMetric> metrics;
        public final long elapsedMillis;

        public ComparisonReport(String labelA, String labelB, int trials,
                List<PairedMetric> metrics, long elapsedMillis) {
            this.labelA = labelA;
            this.labelB = labelB;
            this.trials = trials;
            this.metrics = Collections.unmodifiableList(metrics);
            this.elapsedMillis = elapsedMillis;
        }

        public String formatReport(boolean includeExamples) {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US,
                    "=== TES Paired Manabase Comparison (trials=%d, time=%d ms) ===%n",
                    trials, elapsedMillis));
            sb.append(String.format(Locale.US, "  Deck A: %s%n", labelA));
            sb.append(String.format(Locale.US, "  Deck B: %s%n%n", labelB));
            sb.append(String.format(Locale.US,
                    "%-46s | %7s | %7s | %-18s | %s%n",
                    "Metric", "Deck A", "Deck B", "Delta (A-B, 95%CI)", "Paired Wins"));
            sb.append(
                    "-----------------------------------------------+---------+---------+--------------------+---------------------\n");
            for (PairedMetric m : metrics) {
                sb.append(m.formatLine()).append('\n');
            }
            if (includeExamples) {
                sb.append("\n=== Sample Divergent Hands ===\n");
                for (PairedMetric m : metrics) {
                    if (m.aWinsExamples.isEmpty() && m.bWinsExamples.isEmpty())
                        continue;
                    sb.append("\n[").append(m.name).append("]\n");
                    if (!m.aWinsExamples.isEmpty()) {
                        sb.append("  Deck A > Deck B:\n");
                        for (String ex : m.aWinsExamples) {
                            sb.append("    ").append(ex).append('\n');
                        }
                    }
                    if (!m.bWinsExamples.isEmpty()) {
                        sb.append("  Deck B > Deck A:\n");
                        for (String ex : m.bWinsExamples) {
                            sb.append("    ").append(ex).append('\n');
                        }
                    }
                }
            }
            return sb.toString();
        }
    }

    /**
     * Constructs a paired deck with the exact same non-land spells and sideboard,
     * applying a 1-to-1 card replacement map to the maindeck.
     */
    public static ParsedDeck buildMappedDeck(ParsedDeck baseDeck, Map<TesCard, TesCard> swapMap) {
        List<TesCard> mappedMain = new ArrayList<>(baseDeck.getMainDeck().size());
        for (TesCard c : baseDeck.getMainDeck()) {
            mappedMain.add(swapMap.getOrDefault(c, c));
        }
        return new ParsedDeck(mappedMain, baseDeck.getSideboard());
    }

    /**
     * Verifies that two decks have identical non-land maindeck cards and identical
     * sideboards.
     */
    public static void assertIdenticalNonLands(ParsedDeck deckA, ParsedDeck deckB) {
        if (deckA.getMainDeck().size() != deckB.getMainDeck().size()) {
            throw new IllegalArgumentException("Maindeck sizes differ: "
                    + deckA.getMainDeck().size() + " vs " + deckB.getMainDeck().size());
        }
        if (!deckA.getSideboard().equals(deckB.getSideboard())) {
            throw new IllegalArgumentException("Sideboards must be identical for isolated manabase comparison");
        }
        for (int i = 0; i < deckA.getMainDeck().size(); i++) {
            TesCard a = deckA.getMainDeck().get(i);
            TesCard b = deckB.getMainDeck().get(i);
            if (!a.isLand() || !b.isLand()) {
                if (a != b) {
                    throw new IllegalArgumentException("Non-land mismatch at index " + i + ": " + a + " vs " + b);
                }
            }
        }
    }

    public ComparisonReport compare(ParsedDeck deckA, String labelA,
            ParsedDeck deckB, String labelB,
            int trials, long seed) {
        assertIdenticalNonLands(deckA, deckB);
        long startNs = System.nanoTime();

        List<TesCard> mainA = deckA.getMainDeck();
        List<TesCard> mainB = deckB.getMainDeck();
        int deckSize = mainA.size();

        // Metrics
        PairedMetric t1DetermWin = new PairedMetric("1a. T1 Deterministic Win (no Echo)");
        PairedMetric t1EchoSpin = new PairedMetric("1b. T1 Expected Echo Spin");
        PairedMetric t1AnyCombo = new PairedMetric("1c. T1 Action (Determ Win + Echo Spin)");
        PairedMetric t1VeilProtected = new PairedMetric("4.  T1 Veil of Summer + Determ Win (if Veil)");

        PairedMetric lockNoArtT1 = new PairedMetric("3a. Lock Bounce T1 (No Artifacts: Lands+SSG)");
        PairedMetric lockNoArtT2 = new PairedMetric("3b. Lock Bounce by T2 (No Artifacts: Lands+SSG)");
        PairedMetric lockFastT1 = new PairedMetric("3c. Lock Bounce T1 (With Fast Mana)");
        PairedMetric lockFastT2 = new PairedMetric("3d. Lock Bounce by T2 (With Fast Mana)");
        PairedMetric lockBounceAndWinT1 = new PairedMetric("3e. Lock Bounce T1 + Same-Turn Determ Win");

        PairedMetric postEchoLandDrop = new PairedMetric("2a. Post-Echo Win% (Empty Board, LandDrop=T)");
        PairedMetric postEchoBlueDual = new PairedMetric("2b. Post-Echo Win% (Volc vs Usea Untapped)");
        PairedMetric postEchoGreenDual = new PairedMetric("2c. Post-Echo Win% (Bayou vs Taiga Untapped)");

        TesOpeningHandEchoAnalyzer openingAnalyzer = new TesOpeningHandEchoAnalyzer();
        Random permRng = new Random(seed);

        int[] perm = new int[deckSize];
        for (int i = 0; i < deckSize; i++)
            perm[i] = i;

        // 1, 3, 4: Paired Opening-Hand Trials
        for (int t = 0; t < trials; t++) {
            shuffleIndices(perm, permRng);
            TesGameState stateA = dealOpening(mainA, deckA.getSideboard(), perm);
            TesGameState stateB = dealOpening(mainB, deckB.getSideboard(), perm);
            List<TesCard> handA = new ArrayList<>(stateA.hand);
            List<TesCard> handB = new ArrayList<>(stateB.hand);

            long trialSeed = seed ^ (1000003L * (t + 1));
            TesEchoSolver solverA = new TesEchoSolver(new Random(trialSeed), 0, 0);
            TesEchoSolver solverB = new TesEchoSolver(new Random(trialSeed), 0, 0);

            // Benchmark 1: Turn 1 Combo Turn
            SingleOpeningEvaluation evalA = openingAnalyzer.evaluateOpeningHand(stateA.copy(), solverA,
                    new Random(trialSeed));
            SingleOpeningEvaluation evalB = openingAnalyzer.evaluateOpeningHand(stateB.copy(), solverB,
                    new Random(trialSeed));

            double detA = evalA.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO ? 1.0 : 0.0;
            double detB = evalB.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO ? 1.0 : 0.0;
            double echoA = totalSpinWeight(evalA);
            double echoB = totalSpinWeight(evalB);

            t1DetermWin.record(detA, detB, handA, handB);
            t1EchoSpin.record(echoA, echoB, handA, handB);
            t1AnyCombo.record(Math.min(1.0, detA + echoA), Math.min(1.0, detB + echoB), handA, handB);

            // Benchmark 3: Lock-Piece Bounce (Burning Wish / Gamble -> Boomerang Basics)
            double noArt1A = evaluateLockBounceProbability(stateA.copy(), false, false);
            double noArt1B = evaluateLockBounceProbability(stateB.copy(), false, false);
            lockNoArtT1.record(noArt1A, noArt1B, handA, handB);

            double noArt2A = evaluateLockBounceProbability(stateA.copy(), false, true);
            double noArt2B = evaluateLockBounceProbability(stateB.copy(), false, true);
            lockNoArtT2.record(noArt2A, noArt2B, handA, handB);

            double fast1A = evaluateLockBounceProbability(stateA.copy(), true, false);
            double fast1B = evaluateLockBounceProbability(stateB.copy(), true, false);
            lockFastT1.record(fast1A, fast1B, handA, handB);

            double fast2A = evaluateLockBounceProbability(stateA.copy(), true, true);
            double fast2B = evaluateLockBounceProbability(stateB.copy(), true, true);
            lockFastT2.record(fast2A, fast2B, handA, handB);

            double bounceWinA = evaluateLockBounceAndWinT1(stateA.copy(), new Random(trialSeed));
            double bounceWinB = evaluateLockBounceAndWinT1(stateB.copy(), new Random(trialSeed));
            lockBounceAndWinT1.record(bounceWinA, bounceWinB, handA, handB);

            // Benchmark 4: Veil of Summer Protected T1 Win (conditional on opening Veil)
            if (stateA.hand.contains(TesCard.VEIL_OF_SUMMER)) {
                double veilA = evaluateVeilProtectedT1Win(stateA.copy(), new Random(trialSeed));
                double veilB = evaluateVeilProtectedT1Win(stateB.copy(), new Random(trialSeed));
                t1VeilProtected.record(veilA, veilB, handA, handB);
            }
        }

        // Benchmark 2: Paired Post-Echo Combo Turn
        runPairedPostEcho(mainA, deckA.getSideboard(), mainB, deckB.getSideboard(),
                null, null, true, 3, trials, seed + 17L, postEchoLandDrop);
        runPairedPostEcho(mainA, deckA.getSideboard(), mainB, deckB.getSideboard(),
                TesCard.VOLCANIC_ISLAND, TesCard.UNDERGROUND_SEA, false, 3, trials, seed + 31L, postEchoBlueDual);
        runPairedPostEcho(mainA, deckA.getSideboard(), mainB, deckB.getSideboard(),
                TesCard.BAYOU, TesCard.TAIGA, false, 3, trials, seed + 47L, postEchoGreenDual);

        List<PairedMetric> allMetrics = List.of(
                t1DetermWin,
                t1EchoSpin,
                t1AnyCombo,
                postEchoLandDrop,
                postEchoBlueDual,
                postEchoGreenDual,
                lockNoArtT1,
                lockNoArtT2,
                lockFastT1,
                lockFastT2,
                lockBounceAndWinT1,
                t1VeilProtected);

        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        return new ComparisonReport(labelA, labelB, trials, allMetrics, elapsedMs);
    }

    private void runPairedPostEcho(List<TesCard> mainA, List<TesCard> sbA,
            List<TesCard> mainB, List<TesCard> sbB,
            TesCard boardCardA, TesCard boardCardB,
            boolean landDropAvailable, int initialStorm,
            int trials, long seed, PairedMetric metric) {
        // Build parallel remaining pools with 1 Echo exiled and optional boardCard
        // removed from same slot
        List<TesCard> poolA = new ArrayList<>();
        List<TesCard> poolB = new ArrayList<>();
        boolean removedEcho = false;
        boolean removedBoard = (boardCardA == null);
        for (int i = 0; i < mainA.size(); i++) {
            TesCard a = mainA.get(i);
            TesCard b = mainB.get(i);
            if (!removedEcho && a == TesCard.ECHO_OF_EONS && b == TesCard.ECHO_OF_EONS) {
                removedEcho = true;
                continue;
            }
            if (!removedBoard && a == boardCardA && b == boardCardB) {
                removedBoard = true;
                continue;
            }
            poolA.add(a);
            poolB.add(b);
        }
        if (!removedEcho || !removedBoard) {
            return;
        }

        int poolSize = poolA.size();
        int[] perm = new int[poolSize];
        for (int i = 0; i < poolSize; i++)
            perm[i] = i;
        Random permRng = new Random(seed);

        for (int t = 0; t < trials; t++) {
            shuffleIndices(perm, permRng);
            long trialSeed = seed ^ (1000003L * (t + 1));

            TesGameState sA = buildPostEchoState(poolA, sbA, perm, boardCardA, landDropAvailable, initialStorm);
            TesGameState sB = buildPostEchoState(poolB, sbB, perm, boardCardB, landDropAvailable, initialStorm);
            List<TesCard> handA = new ArrayList<>(sA.hand);
            List<TesCard> handB = new ArrayList<>(sB.hand);

            SolveResult rA = new TesEchoSolver(new Random(trialSeed)).solve(sA);
            SolveResult rB = new TesEchoSolver(new Random(trialSeed)).solve(sB);
            metric.record(rA.getWinProbability(), rB.getWinProbability(), handA, handB);
        }
    }

    private TesGameState buildPostEchoState(List<TesCard> pool, List<TesCard> sb, int[] perm,
            TesCard untappedBoardCard, boolean landDropAvailable, int initialStorm) {
        TesGameState s = new TesGameState();
        for (int i = 0; i < 7; i++) {
            s.hand.add(pool.get(perm[i]));
        }
        for (int i = perm.length - 1; i >= 7; i--) {
            s.library.add(pool.get(perm[i]));
        }
        s.exile.add(TesCard.ECHO_OF_EONS);
        s.sideboard.addAll(sb);
        if (untappedBoardCard != null) {
            s.addInitialPermanent(untappedBoardCard, false);
        }
        s.stormCount = initialStorm;
        s.landDropsRemaining = landDropAvailable ? 1 : 0;
        s.opponentLife = 20;
        return s;
    }

    private static double totalSpinWeight(SingleOpeningEvaluation eval) {
        if (eval.outcomeType == OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN) {
            return 1.0;
        }
        if (eval.outcomeType == OpeningOutcomeType.T1_GAMBLE_ECHO_SPIN) {
            double sum = 0.0;
            for (RecordedSpinState rs : eval.spinStates) {
                sum += rs.weight;
            }
            return Math.min(1.0, sum);
        }
        return 0.0;
    }

    /**
     * Evaluates the probability that an opening hand can tutor & cast Boomerang
     * Basics ({U})
     * via Burning Wish ({1}{R}) or Gamble ({R}) to bounce an opponent's lock piece.
     *
     * @param allowArtifactMana if false, simulates artifact-hate lock pieces
     *                          (Collector Ouphe /
     *                          Null Rod / Chalice@0) where only lands + Simian
     *                          Spirit Guide produce mana.
     * @param allowTurn2        if true, allows split lines (e.g., T1 Wish/Gamble ->
     *                          T2 untap & cast
     *                          Boomerang Basics, or T2 both after drawing a card
     *                          and playing a 2nd land).
     */
    public static double evaluateLockBounceProbability(TesGameState initial,
            boolean allowArtifactMana,
            boolean allowTurn2) {
        if (!initial.sideboard.contains(TesCard.BOOMERANG_BASICS)) {
            return 0.0;
        }
        double best = 0.0;

        // Try all distinct T1 land drop choices (plus no land drop if none in hand)
        for (TesGameState t1Base : expandLandDropChoices(initial)) {
            // Option 1: Same-turn T1 Burning Wish -> Boomerang Basics ({1}{R} + {U})
            if (t1Base.hand.contains(TesCard.BURNING_WISH)) {
                TesGameState s = prepareManaForLockBounce(t1Base.copy(), allowArtifactMana, TesCard.BURNING_WISH);
                if (canPayWishAndBoomerang(s, allowArtifactMana)) {
                    return 1.0;
                }
            }

            // Option 2: Same-turn T1 Gamble -> Boomerang Basics ({R} + {U})
            if (t1Base.hand.contains(TesCard.GAMBLE)) {
                double p = evaluateGambleBoomerangSameTurn(t1Base.copy(), allowArtifactMana);
                if (p > best)
                    best = p;
                if (best >= 1.0 - 1e-9)
                    return 1.0;
            }

            if (!allowTurn2) {
                continue;
            }

            // Option 3 (T1->T2 Split): Cast Burning Wish on T1 for Boomerang Basics,
            // then untap on T2 (draw 1, land drop) and cast Boomerang Basics ({U}).
            if (t1Base.hand.contains(TesCard.BURNING_WISH)) {
                TesGameState afterWish = tryCastWishForBoomerang(t1Base.copy(), allowArtifactMana);
                if (afterWish != null) {
                    afterWish.untapAndAdvanceTurn(true);
                    if (canCastBoomerangInHand(afterWish, allowArtifactMana)) {
                        return 1.0;
                    }
                }
            }

            // Option 4 (T1->T2 Split): Cast Gamble on T1 for Boomerang Basics,
            // then untap on T2 (draw 1, land drop) and cast Boomerang Basics ({U}).
            if (t1Base.hand.contains(TesCard.GAMBLE)) {
                double pSplit = evaluateGambleBoomerangSplitT1T2(t1Base.copy(), allowArtifactMana);
                if (pSplit > best)
                    best = pSplit;
                if (best >= 1.0 - 1e-9)
                    return 1.0;
            }

            // Option 5 (Pass T1 -> Do everything on T2): e.g. T1 Raucous Theater or T1
            // land,
            // then T2 draw + 2nd land drop -> Wish/Gamble + Boomerang Basics.
            TesGameState t2Start = t1Base.copy();
            t2Start.untapAndAdvanceTurn(true);
            for (TesGameState t2Base : expandLandDropChoices(t2Start)) {
                if (t2Base.hand.contains(TesCard.BURNING_WISH)) {
                    TesGameState s = prepareManaForLockBounce(t2Base.copy(), allowArtifactMana, TesCard.BURNING_WISH);
                    if (canPayWishAndBoomerang(s, allowArtifactMana)) {
                        return 1.0;
                    }
                }
                if (t2Base.hand.contains(TesCard.GAMBLE)) {
                    double p = evaluateGambleBoomerangSameTurn(t2Base.copy(), allowArtifactMana);
                    if (p > best)
                        best = p;
                    if (best >= 1.0 - 1e-9)
                        return 1.0;
                }
            }
        }
        return best;
    }

    /**
     * Evaluates whether an opening hand can bounce a lock piece on T1 via
     * Burning Wish -> Boomerang Basics ({1}{R} + {U}) AND still deterministically
     * win T1.
     */
    public static double evaluateLockBounceAndWinT1(TesGameState initial, Random rng) {
        if (!initial.sideboard.contains(TesCard.BOOMERANG_BASICS)) {
            return 0.0;
        }
        if (!initial.hand.contains(TesCard.BURNING_WISH) && !initial.hand.contains(TesCard.GAMBLE)) {
            return 0.0;
        }
        TesEchoSolver solver = new TesEchoSolver(rng, 0, 0);
        double best = 0.0;

        for (TesGameState t1Base : expandLandDropChoices(initial)) {
            if (t1Base.hand.contains(TesCard.BURNING_WISH)) {
                TesGameState s = prepareManaForLockBounce(t1Base.copy(), true, TesCard.BURNING_WISH);
                if (s.hand.remove(TesCard.BURNING_WISH) && s.tryPay(0, 1, 1, 0, 1, true, true)) {
                    s.onSpellCastResolvedTriggers();
                    s.exile.add(TesCard.BURNING_WISH);
                    s.sideboard.remove(TesCard.BOOMERANG_BASICS);
                    s.onSpellCastResolvedTriggers(); // cast Boomerang Basics
                    s.moveToGraveyard(TesCard.BOOMERANG_BASICS);
                    SolveResult res = solver.solve(s);
                    if (res.getWinProbability() >= 1.0 - 1e-9) {
                        return 1.0;
                    }
                    if (res.getWinProbability() > best) {
                        best = res.getWinProbability();
                    }
                }
            }
        }
        return best;
    }

    /**
     * Evaluates whether an opening hand containing Veil of Summer can cast Veil
     * ({G})
     * and still deterministically win on Turn 1.
     */
    public static double evaluateVeilProtectedT1Win(TesGameState initial, Random rng) {
        if (!initial.hand.contains(TesCard.VEIL_OF_SUMMER)) {
            return 0.0;
        }
        TesEchoSolver solver = new TesEchoSolver(rng, 0, 0);
        for (TesGameState t1Base : expandLandDropChoices(initial)) {
            // Try paying {G} using lands first, then with fast mana deployed
            for (boolean deployFast : new boolean[] { false, true }) {
                TesGameState s = t1Base.copy();
                if (deployFast) {
                    deployNonLedFastManaForColor(s, MagicColor.GREEN, TesCard.VEIL_OF_SUMMER);
                }
                if (s.tryPay(0, 0, 0, 1, 0, deployFast, true)) {
                    s.hand.remove(TesCard.VEIL_OF_SUMMER);
                    s.onSpellCastResolvedTriggers();
                    s.moveToGraveyard(TesCard.VEIL_OF_SUMMER);
                    if (solver.solve(s).getWinProbability() >= 1.0 - 1e-9) {
                        return 1.0;
                    }
                }
            }
        }
        return 0.0;
    }

    private static List<TesGameState> expandLandDropChoices(TesGameState base) {
        List<TesGameState> states = new ArrayList<>();
        if (base.landDropsRemaining <= 0) {
            states.add(base.copy());
            return states;
        }
        EnumMap<TesCard, Boolean> seen = new EnumMap<>(TesCard.class);
        for (TesCard c : base.hand) {
            if (c.isLand() && !seen.containsKey(c)) {
                seen.put(c, Boolean.TRUE);
                TesGameState next = base.copy();
                next.playLand(c, false, null);
                states.add(next);
            }
        }
        if (states.isEmpty()) {
            states.add(base.copy());
        }
        return states;
    }

    private static TesGameState prepareManaForLockBounce(TesGameState state,
            boolean allowArtifactMana,
            TesCard keepCard) {
        while (state.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            state.exileSimianSpiritGuideFromHand();
        }
        if (allowArtifactMana) {
            while (state.hand.contains(TesCard.LOTUS_PETAL)) {
                state.castLotusPetal(false);
            }
            while (state.hand.contains(TesCard.CHROME_MOX)) {
                TesCard imprint = pickBestImprint(state.hand, keepCard, (byte) (MagicColor.RED | MagicColor.BLUE));
                state.castChromeMox(false, imprint);
            }
            while (state.hand.contains(TesCard.LIONS_EYE_DIAMOND) && state.hand.contains(TesCard.MOX_OPAL)
                    && state.getArtifactCount() < 2) {
                state.castLionsEyeDiamond(false);
            }
            while (state.hand.contains(TesCard.MOX_OPAL)) {
                state.castMoxOpal(false);
            }
        }
        return state;
    }

    private static boolean canPayWishAndBoomerang(TesGameState s, boolean allowArtifactMana) {
        return s.canPay(0, 1, 1, 0, 1, allowArtifactMana, true);
    }

    private static TesGameState tryCastWishForBoomerang(TesGameState base, boolean allowArtifactMana) {
        // Try cracking any fetchland for a blue dual first (especially Volcanic
        // Island!)
        // so that the same land untaps on T2 to produce {U} for Boomerang Basics.
        for (TesGameState variant : expandPreferredFetchForBoomerang(base)) {
            // First try paying {1}{R} using only lands/fetches (preserving SSG & artifacts
            // for T2 if not needed)
            TesGameState landsOnly = variant.copy();
            if (landsOnly.tryPay(0, 1, 0, 0, 1, false, true)) {
                landsOnly.hand.remove(TesCard.BURNING_WISH);
                landsOnly.onSpellCastResolvedTriggers();
                landsOnly.exile.add(TesCard.BURNING_WISH);
                landsOnly.sideboard.remove(TesCard.BOOMERANG_BASICS);
                landsOnly.hand.add(TesCard.BOOMERANG_BASICS);
                return landsOnly;
            }
            // Otherwise use SSG / fast mana
            TesGameState withFast = prepareManaForLockBounce(variant.copy(), allowArtifactMana, TesCard.BURNING_WISH);
            if (withFast.tryPay(0, 1, 0, 0, 1, allowArtifactMana, true)) {
                withFast.hand.remove(TesCard.BURNING_WISH);
                withFast.onSpellCastResolvedTriggers();
                withFast.exile.add(TesCard.BURNING_WISH);
                withFast.sideboard.remove(TesCard.BOOMERANG_BASICS);
                withFast.hand.add(TesCard.BOOMERANG_BASICS);
                return withFast;
            }
        }
        return null;
    }

    private static double evaluateGambleBoomerangSameTurn(TesGameState base, boolean allowArtifactMana) {
        // Note: Gamble tutors from library, not sideboard. In Game 1, Boomerang Basics
        // is in SB,
        // so Gamble->Boomerang only applies if Boomerang Basics is in library
        // (post-board) OR
        // we treat Gamble as tutoring a sideboard/maindeck bounce piece (1+ copy in
        // library).
        // For Game 1 comparison, we also allow evaluating "Gamble for {U} bounce" when
        // Boomerang
        // is in SB to measure the {R}+{U} mana requirement cleanly.
        TesGameState s = base.copy();
        if (!s.hand.remove(TesCard.GAMBLE)) {
            return 0.0;
        }
        // Minimize dumping cards from hand so Gamble survival rate H/(H+1) stays high!
        // Try paying {R}{U} with lands first
        if (s.canPay(0, 1, 1, 0, 0, false, true)) {
            int otherCards = s.hand.size();
            return otherCards / (double) (otherCards + 1);
        }
        // Next try exiling 1 SSG if needed for {R}
        while (!s.canPay(0, 1, 1, 0, 0, false, true) && s.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            s.exileSimianSpiritGuideFromHand();
        }
        if (s.canPay(0, 1, 1, 0, 0, false, true)) {
            int otherCards = s.hand.size();
            return otherCards / (double) (otherCards + 1);
        }
        if (allowArtifactMana) {
            while (!s.canPay(0, 1, 1, 0, 0, true, true) && s.hand.contains(TesCard.LOTUS_PETAL)) {
                s.castLotusPetal(false);
            }
            if (!s.canPay(0, 1, 1, 0, 0, true, true) && s.hand.contains(TesCard.CHROME_MOX)) {
                TesCard imp = pickBestImprint(s.hand, null, (byte) (MagicColor.RED | MagicColor.BLUE));
                if (imp != null) {
                    s.castChromeMox(false, imp);
                }
            }
            if (!s.canPay(0, 1, 1, 0, 0, true, true) && s.hand.contains(TesCard.MOX_OPAL)) {
                while (s.hand.contains(TesCard.LIONS_EYE_DIAMOND) && s.getArtifactCount() < 2) {
                    s.castLionsEyeDiamond(false);
                }
                if (s.getArtifactCount() >= 2) {
                    s.castMoxOpal(false);
                }
            }
            if (s.canPay(0, 1, 1, 0, 0, true, true)) {
                int otherCards = s.hand.size();
                return otherCards / (double) (otherCards + 1);
            }
        }
        return 0.0;
    }

    private static double evaluateGambleBoomerangSplitT1T2(TesGameState base, boolean allowArtifactMana) {
        double best = 0.0;
        for (TesGameState variant : expandPreferredFetchForBoomerang(base)) {
            TesGameState s = variant.copy();
            if (!s.hand.remove(TesCard.GAMBLE)) {
                continue;
            }
            boolean paidRed = s.tryPay(0, 1, 0, 0, 0, false, true);
            if (!paidRed && s.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
                s.exileSimianSpiritGuideFromHand();
                paidRed = s.tryPay(0, 1, 0, 0, 0, false, true);
            }
            if (!paidRed && allowArtifactMana) {
                if (s.hand.contains(TesCard.LOTUS_PETAL)) {
                    s.castLotusPetal(false);
                    paidRed = s.tryPay(0, 1, 0, 0, 0, true, true);
                }
            }
            if (!paidRed) {
                continue;
            }
            int otherCards = s.hand.size();
            if (otherCards == 0) {
                continue;
            }
            double surviveProb = otherCards / (double) (otherCards + 1);
            s.hand.add(TesCard.BOOMERANG_BASICS);
            s.untapAndAdvanceTurn(true);
            if (canCastBoomerangInHand(s, allowArtifactMana) && surviveProb > best) {
                best = surviveProb;
            }
        }
        return best;
    }

    /**
     * When planning a T1->T2 Wish/Gamble -> Boomerang Basics split, explicitly
     * considers
     * cracking an untapped fetchland for Volcanic Island or Underground Sea first
     * so the
     * fetched land untaps on Turn 2 to pay {U} for Boomerang Basics.
     */
    private static List<TesGameState> expandPreferredFetchForBoomerang(TesGameState base) {
        List<TesGameState> variants = new ArrayList<>();
        List<TesCard> fetches = List.of(
                TesCard.POLLUTED_DELTA, TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE,
                TesCard.VERDANT_CATACOMBS, TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS);
        List<TesCard> blueDuals = List.of(
                TesCard.VOLCANIC_ISLAND, TesCard.UNDERGROUND_SEA, TesCard.TROPICAL_ISLAND);
        for (TesCard fetch : fetches) {
            if (base.getUntappedFetchCount(fetch) <= 0)
                continue;
            for (TesCard dual : blueDuals) {
                if (base.library.contains(dual) && TesGameState.canFetch(fetch, dual)) {
                    TesGameState fetched = base.copy();
                    if (fetched.crackFetchlandForDual(fetch, dual)) {
                        variants.add(fetched);
                    }
                }
            }
            break; // Only need to branch on the first untapped fetch on board
        }
        variants.add(base.copy());
        return variants;
    }

    private static boolean canCastBoomerangInHand(TesGameState t2State, boolean allowArtifactMana) {
        for (TesGameState branch : expandLandDropChoices(t2State)) {
            if (branch.canPay(0, 0, 1, 0, 0, false, true)) {
                return true;
            }
            if (allowArtifactMana) {
                TesGameState fast = prepareManaForLockBounce(branch.copy(), true, TesCard.BOOMERANG_BASICS);
                if (fast.canPay(0, 0, 1, 0, 0, true, true)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void deployNonLedFastManaForColor(TesGameState s, byte desiredColor, TesCard keepCard) {
        while (s.hand.contains(TesCard.LOTUS_PETAL)) {
            s.castLotusPetal(false);
        }
        while (s.hand.contains(TesCard.CHROME_MOX)) {
            TesCard imp = pickBestImprint(s.hand, keepCard, desiredColor);
            s.castChromeMox(false, imp);
        }
        while (s.hand.contains(TesCard.MOX_OPAL)) {
            s.castMoxOpal(false);
        }
    }

    private static TesCard pickBestImprint(List<TesCard> hand, TesCard keepCard, byte desiredColorMask) {
        boolean skippedKeep = false;
        TesCard fallback = null;
        for (TesCard c : hand) {
            if (!c.isChromeMoxImprintable())
                continue;
            if (c == keepCard && !skippedKeep) {
                skippedKeep = true;
                continue;
            }
            if ((c.getColorMask() & desiredColorMask) != 0) {
                return c;
            }
            if (fallback == null) {
                fallback = c;
            }
        }
        return fallback;
    }

    private static TesGameState dealOpening(List<TesCard> mainDeck, List<TesCard> sideboard, int[] perm) {
        TesGameState s = new TesGameState();
        for (int i = 0; i < 7; i++) {
            s.hand.add(mainDeck.get(perm[i]));
        }
        for (int i = perm.length - 1; i >= 7; i--) {
            s.library.add(mainDeck.get(perm[i]));
        }
        s.sideboard.addAll(sideboard);
        s.stormCount = 0;
        s.landDropsRemaining = 1;
        s.opponentLife = 20;
        return s;
    }

    private static void shuffleIndices(int[] arr, Random rng) {
        for (int i = arr.length - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int tmp = arr[i];
            arr[i] = arr[j];
            arr[j] = tmp;
        }
    }

    private static String formatHand(List<TesCard> hand) {
        List<String> names = new ArrayList<>(hand.size());
        for (TesCard c : hand) {
            names.add(c.getCardName());
        }
        return String.join(", ", names);
    }

    public static void main(String[] args) {
        Path deckPath = Paths.get("forge-game", "src", "main", "java", "forge", "game", "sim", "tes",
                "The EPIC Storm volc.txt");
        int trials = 25000;
        long seed = 42L;
        boolean showExamples = true;

        for (int i = 0; i < args.length; i++) {
            if ("--deck".equals(args[i]) && i + 1 < args.length) {
                deckPath = Paths.get(args[++i]);
            } else if ("--trials".equals(args[i]) && i + 1 < args.length) {
                trials = Integer.parseInt(args[++i]);
            } else if ("--seed".equals(args[i]) && i + 1 < args.length) {
                seed = Long.parseLong(args[++i]);
            } else if ("--no-examples".equals(args[i])) {
                showExamples = false;
            }
        }

        ParsedDeck volcDeck = TesDeckLoader.loadFromFile(deckPath);
        ParsedDeck useaDeck = buildMappedDeck(volcDeck, VOLC_BAYOU_TO_USEA_TAIGA);

        TesLandbaseComparator comparator = new TesLandbaseComparator();
        ComparisonReport report = comparator.compare(
                volcDeck, "Volc + Bayou (Volc, Bayou, Badlands, Theater, Delta, Mire, Foothills, 4 Saga)",
                useaDeck, "Usea + Taiga (Usea, Taiga, Badlands, Theater, Tarn, Mire, Catacombs, 4 Saga)",
                trials, seed);
        System.out.println(report.formatReport(showExamples));
    }
}
