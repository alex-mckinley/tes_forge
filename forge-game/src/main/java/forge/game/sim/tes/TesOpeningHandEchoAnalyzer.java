package forge.game.sim.tes;

import forge.card.MagicColor;
import forge.game.sim.tes.TesDeckLoader.ParsedDeck;
import forge.game.sim.tes.TesEchoMonteCarloSimulator.SimulationReport;
import forge.game.sim.tes.TesEchoSolver.SolveResult;
import forge.game.sim.tes.TesEchoSolver.WinCategory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Simulates Turn 1 opening hands from a TES decklist:
 * 1) Filters out deterministic Turn 1 wins (which strictly dominate spinning Echo).
 * 2) Identifies remaining hands that can put Echo of Eons on the stack on Turn 1
 *    (deterministic Echo+LED / Gamble+LED / Beseech+LED / hardcast, and probabilistic Gamble->LED).
 * 3) Sequences optimal pre-Echo fast mana, land drops, and rituals, records the exact
 *    post-Echo state left behind, groups those post-Echo states, and simulates 25,000
 *    post-Echo games per grouping.
 */
public final class TesOpeningHandEchoAnalyzer {

    public enum OpeningOutcomeType {
        T1_DETERMINISTIC_WIN_NO_ECHO,
        T1_DETERMINISTIC_ECHO_SPIN,
        T1_GAMBLE_ECHO_SPIN,
        NO_ECHO
    }

    public enum PostEchoGroup {
        NO_LAND_DROP_OR_EMPTY("No Land in Hand (LandDrop=true), 0 Artifacts"),
        NO_LAND_WITH_ARTIFACTS("No Land in Hand (LandDrop=true), 1+ Artifacts"),
        UNTAPPED_LAND_0_ARTS("Untapped Land, 0 Artifacts"),
        TAPPED_LAND_0_ARTS("Tapped Land, 0 Artifacts"),
        UNTAPPED_LAND_1_ART("Untapped Land + 1 Artifact"),
        TAPPED_LAND_1_ART("Tapped Land + 1 Artifact"),
        ANY_LAND_2PLUS_ARTS("Land + 2+ Artifacts (Metalcraft/Multi-Art)"),
        RITUAL_FLOATING_MANA("Pre-Echo Ritual/SSG ({B}{B}+/{R} Floating) + Board");

        private final String displayName;

        PostEchoGroup(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    public static final class RecordedSpinState {
        public final TesGameState postEchoTemplate; // Everything ready EXCEPT drawing 7 from library
        public final double weight;
        public final PostEchoGroup group;
        public final String boardSignature;

        public RecordedSpinState(TesGameState postEchoTemplate, double weight,
                                 PostEchoGroup group, String boardSignature) {
            this.postEchoTemplate = postEchoTemplate;
            this.weight = weight;
            this.group = group;
            this.boardSignature = boardSignature;
        }
    }

    public static final class GroupSimulationStats {
        public final PostEchoGroup group;
        public final double rawSpinCount;
        public final double shareOfSpins;
        public final double avgStorm0;
        public final SimulationReport report;

        public GroupSimulationStats(PostEchoGroup group, double rawSpinCount, double shareOfSpins,
                                    double avgStorm0, SimulationReport report) {
            this.group = group;
            this.rawSpinCount = rawSpinCount;
            this.shareOfSpins = shareOfSpins;
            this.avgStorm0 = avgStorm0;
            this.report = report;
        }
    }

    public static final class SignatureSimulationStats {
        public final String boardSignature;
        public final double shareOfSpins;
        public final SimulationReport report;

        public SignatureSimulationStats(String boardSignature, double shareOfSpins, SimulationReport report) {
            this.boardSignature = boardSignature;
            this.shareOfSpins = shareOfSpins;
            this.report = report;
        }
    }

    public static final class OpeningAnalysisReport {
        public final int openingTrials;
        public final int gamesPerGroup;
        public final int t1DetermWins;
        public final Map<WinCategory, Integer> t1WinBreakdown;
        public final int t1DetermEchoHands;
        public final int t1GambleEchoHands;
        public final double t1ExpectedGambleEchoSpins;
        public final double t1ExpectedTotalEchoSpins;
        public final List<GroupSimulationStats> groupStats;
        public final List<SignatureSimulationStats> topSignatureStats;
        public final double overallPostEchoWinRate;
        public final double combinedT1WinRate;
        public final long elapsedMillis;

        public OpeningAnalysisReport(int openingTrials,
                                     int gamesPerGroup,
                                     int t1DetermWins,
                                     Map<WinCategory, Integer> t1WinBreakdown,
                                     int t1DetermEchoHands,
                                     int t1GambleEchoHands,
                                     double t1ExpectedGambleEchoSpins,
                                     double t1ExpectedTotalEchoSpins,
                                     List<GroupSimulationStats> groupStats,
                                     List<SignatureSimulationStats> topSignatureStats,
                                     double overallPostEchoWinRate,
                                     double combinedT1WinRate,
                                     long elapsedMillis) {
            this.openingTrials = openingTrials;
            this.gamesPerGroup = gamesPerGroup;
            this.t1DetermWins = t1DetermWins;
            this.t1WinBreakdown = Collections.unmodifiableMap(t1WinBreakdown);
            this.t1DetermEchoHands = t1DetermEchoHands;
            this.t1GambleEchoHands = t1GambleEchoHands;
            this.t1ExpectedGambleEchoSpins = t1ExpectedGambleEchoSpins;
            this.t1ExpectedTotalEchoSpins = t1ExpectedTotalEchoSpins;
            this.groupStats = Collections.unmodifiableList(groupStats);
            this.topSignatureStats = Collections.unmodifiableList(topSignatureStats);
            this.overallPostEchoWinRate = overallPostEchoWinRate;
            this.combinedT1WinRate = combinedT1WinRate;
            this.elapsedMillis = elapsedMillis;
        }

        public String formatReport() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US,
                    "=== TES Turn 1 Opening Hand -> Echo Analysis (openingHands=%d, postEchoGamesPerGroup=%d, time=%d ms) ===%n",
                    openingTrials, gamesPerGroup, elapsedMillis));
            sb.append(String.format(Locale.US,
                    "1. T1 Deterministic Wins (no Echo needed) : %5d / %d (%5.2f%%)%n",
                    t1DetermWins, openingTrials, 100.0 * t1DetermWins / openingTrials));
            for (Map.Entry<WinCategory, Integer> e : t1WinBreakdown.entrySet()) {
                sb.append(String.format(Locale.US, "     - %-34s : %5d (%5.2f%%)%n",
                        e.getKey().getDisplayName(), e.getValue(), 100.0 * e.getValue() / openingTrials));
            }
            sb.append(String.format(Locale.US,
                    "2. T1 Deterministic Echo Spins            : %5d / %d (%5.2f%%)%n",
                    t1DetermEchoHands, openingTrials, 100.0 * t1DetermEchoHands / openingTrials));
            sb.append(String.format(Locale.US,
                    "3. T1 Gamble -> LED Echo Spins (hands)    : %5d / %d (%5.2f%% hands, expected %.2f spins = %.2f%%)%n",
                    t1GambleEchoHands, openingTrials, 100.0 * t1GambleEchoHands / openingTrials,
                    t1ExpectedGambleEchoSpins, 100.0 * t1ExpectedGambleEchoSpins / openingTrials));
            sb.append(String.format(Locale.US,
                    "   Total Expected T1 Echo Spins           : %7.2f / %d (%5.2f%%)%n",
                    t1ExpectedTotalEchoSpins, openingTrials, 100.0 * t1ExpectedTotalEchoSpins / openingTrials));

            sb.append("\n=== Post-Echo Game State Groupings ===\n");
            sb.append(String.format(Locale.US, "%-50s | %7s | %6s | %7s | %7s | %7s%n",
                    "Left-Behind Post-Echo State Group", "Spin%", "Storm0", "Win%", "Det%", "Gam%"));
            sb.append("---------------------------------------------------+---------+--------+---------+---------+--------\n");
            for (GroupSimulationStats gs : groupStats) {
                sb.append(String.format(Locale.US, "%-50s | %6.2f%% | %6.2f | %6.2f%% | %6.2f%% | %6.2f%%%n",
                        gs.group.getDisplayName(),
                        gs.shareOfSpins * 100.0,
                        gs.avgStorm0,
                        gs.report.getExpectedWinRate() * 100.0,
                        gs.report.getDeterministicWinRate() * 100.0,
                        gs.report.getGamblePartialWinRate() * 100.0));
            }

            sb.append("\n=== Top Left-Behind Concrete Game States (25k Post-Echo Games Each) ===\n");
            sb.append(String.format(Locale.US, "%-42s | %7s | %7s | %7s | %7s%n",
                    "Concrete Left-Behind State", "Spin%", "Win%", "Det%", "Gam%"));
            sb.append("-------------------------------------------+---------+---------+---------+--------\n");
            for (SignatureSimulationStats ss : topSignatureStats) {
                sb.append(String.format(Locale.US, "%-42s | %6.2f%% | %6.2f%% | %6.2f%% | %6.2f%%%n",
                        ss.boardSignature,
                        ss.shareOfSpins * 100.0,
                        ss.report.getExpectedWinRate() * 100.0,
                        ss.report.getDeterministicWinRate() * 100.0,
                        ss.report.getGamblePartialWinRate() * 100.0));
            }

            sb.append(String.format(Locale.US,
                    "%nWeighted Post-Echo Tendrils Win%% (given T1 Echo resolves): %.2f%%%n",
                    overallPostEchoWinRate * 100.0));
            sb.append(String.format(Locale.US,
                    "Combined Turn 1 Win%% (T1 Determ + T1 Echo -> Tendrils)   : %.2f%%%n",
                    combinedT1WinRate * 100.0));
            return sb.toString();
        }
    }

    public static final class SingleOpeningEvaluation {
        public final OpeningOutcomeType outcomeType;
        public final WinCategory t1WinCategory;
        public final List<RecordedSpinState> spinStates;

        public SingleOpeningEvaluation(OpeningOutcomeType outcomeType,
                                       WinCategory t1WinCategory,
                                       List<RecordedSpinState> spinStates) {
            this.outcomeType = outcomeType;
            this.t1WinCategory = t1WinCategory;
            this.spinStates = spinStates;
        }
    }

    public OpeningAnalysisReport analyze(ParsedDeck deck, int openingTrials, int gamesPerGroup, long seed) {
        long startNs = System.nanoTime();
        Random rng = new Random(seed);
        TesEchoSolver t1NoSpinSolver = new TesEchoSolver(rng, 0, 0);
        TesEchoSolver postEchoSolver = new TesEchoSolver(rng);

        int t1DetermWins = 0;
        EnumMap<WinCategory, Integer> t1WinBreakdown = new EnumMap<>(WinCategory.class);
        int t1DetermEchoHands = 0;
        int t1GambleEchoHands = 0;
        double t1ExpectedGambleEchoSpins = 0.0;

        EnumMap<PostEchoGroup, List<RecordedSpinState>> groupedStates = new EnumMap<>(PostEchoGroup.class);
        for (PostEchoGroup g : PostEchoGroup.values()) {
            groupedStates.put(g, new ArrayList<>());
        }
        Map<String, List<RecordedSpinState>> signatureStates = new LinkedHashMap<>();
        Map<String, Double> signatureCounts = new LinkedHashMap<>();

        List<TesCard> baseDeck = deck.getMainDeck();
        for (int i = 0; i < openingTrials; i++) {
            List<TesCard> shuffled = new ArrayList<>(baseDeck);
            Collections.shuffle(shuffled, rng);

            TesGameState opening = new TesGameState();
            for (int j = 0; j < 7; j++) {
                opening.hand.add(shuffled.get(j));
            }
            for (int j = shuffled.size() - 1; j >= 7; j--) {
                opening.library.add(shuffled.get(j));
            }
            opening.sideboard.addAll(deck.getSideboard());
            opening.stormCount = 0;
            opening.landDropsRemaining = 1;
            opening.opponentLife = 20;

            SingleOpeningEvaluation eval = evaluateOpeningHand(opening, t1NoSpinSolver, rng);
            switch (eval.outcomeType) {
                case T1_DETERMINISTIC_WIN_NO_ECHO -> {
                    t1DetermWins++;
                    t1WinBreakdown.merge(eval.t1WinCategory, 1, Integer::sum);
                }
                case T1_DETERMINISTIC_ECHO_SPIN -> {
                    t1DetermEchoHands++;
                    for (RecordedSpinState rs : eval.spinStates) {
                        groupedStates.get(rs.group).add(rs);
                        signatureStates.computeIfAbsent(rs.boardSignature, k -> new ArrayList<>()).add(rs);
                        signatureCounts.merge(rs.boardSignature, rs.weight, Double::sum);
                    }
                }
                case T1_GAMBLE_ECHO_SPIN -> {
                    t1GambleEchoHands++;
                    for (RecordedSpinState rs : eval.spinStates) {
                        t1ExpectedGambleEchoSpins += rs.weight;
                        groupedStates.get(rs.group).add(rs);
                        signatureStates.computeIfAbsent(rs.boardSignature, k -> new ArrayList<>()).add(rs);
                        signatureCounts.merge(rs.boardSignature, rs.weight, Double::sum);
                    }
                }
                case NO_ECHO -> { }
            }
        }

        double totalExpectedEchoSpins = t1DetermEchoHands + t1ExpectedGambleEchoSpins;
        List<GroupSimulationStats> groupStats = new ArrayList<>();
        double weightedPostEchoWinSum = 0.0;

        for (PostEchoGroup group : PostEchoGroup.values()) {
            List<RecordedSpinState> samples = groupedStates.get(group);
            if (samples.isEmpty()) continue;

            BucketTotals totals = computeBucketTotals(samples);
            SimulationReport groupReport = simulateBucket(samples, totals, gamesPerGroup, postEchoSolver, rng);

            double share = totalExpectedEchoSpins > 0.0 ? totals.weightSum / totalExpectedEchoSpins : 0.0;
            weightedPostEchoWinSum += share * groupReport.getExpectedWinRate();
            groupStats.add(new GroupSimulationStats(
                    group,
                    totals.weightSum,
                    share,
                    totals.weightedStormSum / totals.weightSum,
                    groupReport
            ));
        }

        // Sort groups descending by share of Echo spins
        groupStats.sort((a, b) -> Double.compare(b.shareOfSpins, a.shareOfSpins));

        // Sort concrete signatures descending and simulate top 15 concrete states with gamesPerGroup each
        List<Map.Entry<String, Double>> sigEntries = new ArrayList<>(signatureCounts.entrySet());
        sigEntries.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<SignatureSimulationStats> topSignatureStats = new ArrayList<>();
        int maxTopSigs = Math.min(15, sigEntries.size());
        for (int i = 0; i < maxTopSigs; i++) {
            String sig = sigEntries.get(i).getKey();
            List<RecordedSpinState> samples = signatureStates.get(sig);
            BucketTotals totals = computeBucketTotals(samples);
            SimulationReport sigReport = simulateBucket(samples, totals, gamesPerGroup, postEchoSolver, rng);
            double share = totalExpectedEchoSpins > 0.0 ? totals.weightSum / totalExpectedEchoSpins : 0.0;
            topSignatureStats.add(new SignatureSimulationStats(sig, share, sigReport));
        }

        double combinedT1WinRate = (t1DetermWins + totalExpectedEchoSpins * weightedPostEchoWinSum) / openingTrials;
        long totalMs = (System.nanoTime() - startNs) / 1_000_000L;

        return new OpeningAnalysisReport(
                openingTrials,
                gamesPerGroup,
                t1DetermWins,
                t1WinBreakdown,
                t1DetermEchoHands,
                t1GambleEchoHands,
                t1ExpectedGambleEchoSpins,
                totalExpectedEchoSpins,
                groupStats,
                topSignatureStats,
                weightedPostEchoWinSum,
                combinedT1WinRate,
                totalMs
        );
    }

    private static final class BucketTotals {
        final double weightSum;
        final double weightedStormSum;
        final double[] cumulativeWeights;

        BucketTotals(double weightSum, double weightedStormSum, double[] cumulativeWeights) {
            this.weightSum = weightSum;
            this.weightedStormSum = weightedStormSum;
            this.cumulativeWeights = cumulativeWeights;
        }
    }

    private BucketTotals computeBucketTotals(List<RecordedSpinState> samples) {
        double weightSum = 0.0;
        double weightedStormSum = 0.0;
        double[] cumulative = new double[samples.size()];
        for (int i = 0; i < samples.size(); i++) {
            RecordedSpinState rs = samples.get(i);
            weightSum += rs.weight;
            weightedStormSum += rs.weight * rs.postEchoTemplate.stormCount;
            cumulative[i] = weightSum;
        }
        return new BucketTotals(weightSum, weightedStormSum, cumulative);
    }

    private SimulationReport simulateBucket(List<RecordedSpinState> samples, BucketTotals totals,
                                            int games, TesEchoSolver postEchoSolver, Random rng) {
        long start = System.nanoTime();
        double winSum = 0.0;
        int detWins = 0;
        double partialWins = 0.0;
        EnumMap<WinCategory, Double> catSums = new EnumMap<>(WinCategory.class);

        for (int g = 0; g < games; g++) {
            RecordedSpinState picked = pickWeighted(samples, totals.cumulativeWeights, totals.weightSum, rng);
            TesGameState simState = picked.postEchoTemplate.copy();
            Collections.shuffle(simState.library, rng);
            simState.drawCards(7);

            SolveResult res = postEchoSolver.solve(simState);
            double p = res.getWinProbability();
            winSum += p;
            if (p >= 1.0 - 1e-9) {
                detWins++;
            } else if (p > 0.0) {
                partialWins += p;
            }
            catSums.merge(res.getCategory(), p, Double::sum);
        }

        EnumMap<WinCategory, Double> catRates = new EnumMap<>(WinCategory.class);
        for (Map.Entry<WinCategory, Double> entry : catSums.entrySet()) {
            catRates.put(entry.getKey(), entry.getValue() / games);
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        return new SimulationReport(
                games,
                winSum / games,
                detWins / (double) games,
                partialWins / games,
                catRates,
                elapsedMs
        );
    }

    public SingleOpeningEvaluation evaluateOpeningHand(TesGameState opening, TesEchoSolver t1NoSpinSolver, Random rng) {
        // 1. Check T1 deterministic win without spinning Echo (prioritized over spinning)
        SolveResult t1Win = t1NoSpinSolver.solve(opening.copy());
        if (t1Win.getWinProbability() >= 1.0 - 1e-9) {
            return new SingleOpeningEvaluation(OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO, t1Win.getCategory(), List.of());
        }

        // 2. Check deterministic Echo spins:
        //    (a) Echo + LED in hand (and check if 1-LED zero-resource hand should upgrade via Gamble -> Extra LED / Dark Ritual)
        if (opening.hand.contains(TesCard.ECHO_OF_EONS) && opening.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            if (countCard(opening.hand, TesCard.LIONS_EYE_DIAMOND) == 1 && opening.hand.contains(TesCard.GAMBLE)) {
                List<RecordedSpinState> upgraded = trySequenceEchoPlusLedWithGambleUpgrade(opening);
                if (!upgraded.isEmpty()) {
                    return new SingleOpeningEvaluation(OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN, null, upgraded);
                }
            }
            TesGameState postEcho = sequenceEchoPlusLed(opening, false);
            return new SingleOpeningEvaluation(
                    OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                    null,
                    List.of(recordState(postEcho, 1.0))
            );
        }

        //    (b) Gamble + LED in hand (+ {R} to cast Gamble) -> 100% Echo spin
        if (opening.hand.contains(TesCard.GAMBLE) && opening.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            TesGameState postEcho = trySequenceGamblePlusLedEcho(opening);
            if (postEcho != null) {
                return new SingleOpeningEvaluation(
                        OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                        null,
                        List.of(recordState(postEcho, 1.0))
                );
            }
        }

        //    (c) Burning Wish + LED in hand with Echo of Eons in sideboard (+ {1}{R} to cast Wish)
        if (opening.sideboard.contains(TesCard.ECHO_OF_EONS)
                && opening.hand.contains(TesCard.BURNING_WISH)
                && opening.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            TesGameState postEcho = trySequenceBurningWishPlusLedEcho(opening);
            if (postEcho != null) {
                return new SingleOpeningEvaluation(
                        OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                        null,
                        List.of(recordState(postEcho, 1.0))
                );
            }
        }

        //    (d) Beseech the Mirror + LED in hand (+ {1}{B}{B}{B} to cast Beseech) -> Echo + LED
        if (opening.hand.contains(TesCard.BESEECH_THE_MIRROR) && opening.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            TesGameState postEcho = trySequenceBeseechPlusLedEcho(opening);
            if (postEcho != null) {
                return new SingleOpeningEvaluation(
                        OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                        null,
                        List.of(recordState(postEcho, 1.0))
                );
            }
        }

        //    (e) Hardcast Echo of Eons ({4}{U}{U})
        if (opening.hand.contains(TesCard.ECHO_OF_EONS)) {
            TesGameState postEcho = trySequenceHardcastEcho(opening);
            if (postEcho != null) {
                return new SingleOpeningEvaluation(
                        OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                        null,
                        List.of(recordState(postEcho, 1.0))
                );
            }
        }

        //    (f) Runehorn Hellkite + LED in hand (+ {5}{R}) -> discard hand, exile Hellkite, draw 7 leaving GY intact
        if (opening.hand.contains(TesCard.RUNEHORN_HELLKITE) && opening.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            TesGameState postSpin = trySequenceHellkitePlusLedSpin(opening);
            if (postSpin != null) {
                return new SingleOpeningEvaluation(
                        OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                        null,
                        List.of(recordState(postSpin, 1.0))
                );
            }
        }

        // 3. Probabilistic Echo / Hellkite spin via Gamble
        if (opening.hand.contains(TesCard.ECHO_OF_EONS) && opening.hand.contains(TesCard.GAMBLE)) {
            List<RecordedSpinState> gambleStates = trySequenceEchoPlusGambleForLed(opening);
            if (!gambleStates.isEmpty()) {
                return new SingleOpeningEvaluation(OpeningOutcomeType.T1_GAMBLE_ECHO_SPIN, null, gambleStates);
            }
        }
        if (opening.hand.contains(TesCard.RUNEHORN_HELLKITE) && opening.hand.contains(TesCard.GAMBLE)) {
            List<RecordedSpinState> hkStates = trySequenceHellkitePlusGamble(opening);
            if (!hkStates.isEmpty()) {
                return new SingleOpeningEvaluation(OpeningOutcomeType.T1_GAMBLE_ECHO_SPIN, null, hkStates);
            }
        }

        return new SingleOpeningEvaluation(OpeningOutcomeType.NO_ECHO, null, List.of());
    }

    private int countCard(List<TesCard> cards, TesCard target) {
        int n = 0;
        for (TesCard c : cards) {
            if (c == target) n++;
        }
        return n;
    }

    private void crackLedsAndPayOpeningEchoFlashback(TesGameState state) {
        state.crackLionsEyeDiamond(MagicColor.BLUE);
        while (state.lionsEyeDiamonds > 0) {
            boolean preferBlack = state.landDropsRemaining > 0
                    || state.red > 0
                    || state.badlandsUntapped > 0
                    || state.taigaUntapped > 0;
            state.crackLionsEyeDiamond(preferBlack ? MagicColor.BLACK : MagicColor.RED);
        }
        if (state.blue >= 3 && (state.black >= 3 || state.red >= 3)) {
            state.blue -= 2;
            if (state.black >= 3) {
                state.black--;
            } else {
                state.red--;
            }
        } else {
            state.tryPay(0, 0, 1, 0, 2, false, false);
        }
    }

    private List<RecordedSpinState> trySequenceEchoPlusLedWithGambleUpgrade(TesGameState opening) {
        TesGameState prep = opening.copy();
        deployPreGambleManaAndArtifacts(prep, TesCard.GAMBLE, TesCard.ECHO_OF_EONS);
        if (prep.lionsEyeDiamonds != 1) {
            return List.of();
        }

        boolean canPayWithoutPetal = prep.canPay(0, 1, 0, 0, 0, false, true);
        boolean canPayWithPetal = canPayWithoutPetal || prep.canPay(0, 1, 0, 0, 0, true, true);
        if (!canPayWithPetal) {
            return List.of();
        }

        int postTutorHandSize = prep.hand.size(); // removing GAMBLE (-1) and adding target (+1)
        if (canPayWithoutPetal ? postTutorHandSize < 2 : postTutorHandSize < 3) {
            return List.of();
        }

        if (!prep.tryPay(0, 1, 0, 0, 0, true, true)) {
            return List.of();
        }
        prep.hand.remove(TesCard.GAMBLE);
        prep.onSpellCastResolvedTriggers();
        prep.moveToGraveyard(TesCard.GAMBLE);

        TesCard target = null;
        if (prep.library.contains(TesCard.LIONS_EYE_DIAMOND)) {
            target = TesCard.LIONS_EYE_DIAMOND;
        } else if (prep.library.contains(TesCard.DARK_RITUAL) && prep.canPay(1, 0, 0, 0, 0, false, true)) {
            target = TesCard.DARK_RITUAL;
        }
        if (target == null) {
            return List.of();
        }

        prep.library.remove(target);
        prep.hand.add(target);
        int handSize = prep.hand.size();
        if (handSize < 2) {
            return List.of();
        }

        Map<TesCard, Integer> counts = new LinkedHashMap<>();
        for (TesCard c : prep.hand) {
            counts.merge(c, 1, Integer::sum);
        }

        Map<String, RecordedSpinState> merged = new LinkedHashMap<>();
        for (Map.Entry<TesCard, Integer> entry : counts.entrySet()) {
            TesCard discard = entry.getKey();
            double prob = entry.getValue() / (double) handSize;
            TesGameState branch = prep.copy();
            branch.hand.remove(discard);
            branch.moveToGraveyard(discard);

            playOptimalOpeningLand(branch, false, false);
            deployOpeningZeroManaArtifacts(branch, branch.graveyard.contains(TesCard.ECHO_OF_EONS) ? null : TesCard.ECHO_OF_EONS);
            castOpeningDarkRituals(branch);
            deployOpeningOneManaArtifacts(branch);
            crackLedsAndPayOpeningEchoFlashback(branch);
            branch.graveyard.remove(TesCard.ECHO_OF_EONS);
            branch.onSpellCastResolvedTriggers();
            branch.exile.add(TesCard.ECHO_OF_EONS);
            branch.commitAnyManaToColor(MagicColor.BLACK);
            branch.library.addAll(branch.hand);
            branch.library.addAll(branch.graveyard);
            branch.hand.clear();
            branch.graveyard.clear();

            String mergeKey = branch.stormCount + "|" + branch.black + "," + branch.red + "," + branch.blue
                    + "," + branch.anyMana + "|" + buildBoardSignature(branch) + "|" + branch.exile.size();
            RecordedSpinState existing = merged.get(mergeKey);
            if (existing == null) {
                merged.put(mergeKey, recordState(branch, prob));
            } else {
                merged.put(mergeKey, new RecordedSpinState(
                        existing.postEchoTemplate, existing.weight + prob, existing.group, existing.boardSignature));
            }
        }
        return new ArrayList<>(merged.values());
    }

    private List<RecordedSpinState> trySequenceHellkitePlusGamble(TesGameState opening) {
        TesGameState prep = opening.copy();
        deployPreGambleManaAndArtifacts(prep, TesCard.GAMBLE, TesCard.RUNEHORN_HELLKITE);
        if (!prep.tryPay(0, 1, 0, 0, 0, true, true)) {
            return List.of();
        }
        if (prep.lionsEyeDiamonds > 0) {
            if (prep.library.contains(TesCard.DARK_RITUAL)) {
                List<RecordedSpinState> ritualRes = simulateHellkiteGambleTarget(prep, TesCard.DARK_RITUAL);
                if (!ritualRes.isEmpty()) {
                    return ritualRes;
                }
            }
            if (prep.library.contains(TesCard.LIONS_EYE_DIAMOND)) {
                return simulateHellkiteGambleTarget(prep, TesCard.LIONS_EYE_DIAMOND);
            }
            return List.of();
        }
        if (prep.library.contains(TesCard.LIONS_EYE_DIAMOND)) {
            return simulateHellkiteGambleTarget(prep, TesCard.LIONS_EYE_DIAMOND);
        }
        return List.of();
    }

    private List<RecordedSpinState> simulateHellkiteGambleTarget(TesGameState paidPrep, TesCard target) {
        TesGameState prep = paidPrep.copy();
        prep.hand.remove(TesCard.GAMBLE);
        prep.onSpellCastResolvedTriggers();
        prep.moveToGraveyard(TesCard.GAMBLE);
        if (!prep.library.remove(target)) {
            return List.of();
        }
        prep.hand.add(target);

        int handSize = prep.hand.size();
        if (handSize == 0) {
            return List.of();
        }
        Map<TesCard, Integer> counts = new LinkedHashMap<>();
        for (TesCard c : prep.hand) {
            counts.merge(c, 1, Integer::sum);
        }
        List<RecordedSpinState> outcomes = new ArrayList<>();
        for (Map.Entry<TesCard, Integer> entry : counts.entrySet()) {
            TesCard discard = entry.getKey();
            double prob = entry.getValue() / (double) handSize;
            TesGameState branch = prep.copy();
            branch.hand.remove(discard);
            branch.moveToGraveyard(discard);

            playOptimalOpeningLand(branch, false, !branch.hand.contains(TesCard.DARK_RITUAL));
            deployOpeningZeroManaArtifacts(branch,
                    branch.graveyard.contains(TesCard.RUNEHORN_HELLKITE) ? null : TesCard.RUNEHORN_HELLKITE);
            castOpeningDarkRituals(branch);
            deployOpeningOneManaArtifactsForHellkite(branch);
            TesGameState done = finishHellkiteLedSpin(branch);
            if (done != null) {
                outcomes.add(recordState(done, prob));
            }
        }
        return outcomes;
    }

    private TesGameState sequenceEchoPlusLed(TesGameState opening, boolean alreadyHasEchoInGy) {
        TesGameState state = opening.copy();
        playOptimalOpeningLand(state, false, false);
        deployOpeningZeroManaArtifacts(state, alreadyHasEchoInGy ? null : TesCard.ECHO_OF_EONS);
        castOpeningDarkRituals(state);
        deployOpeningOneManaArtifacts(state);

        // Crack LEDs -> BBU/RRU if 2+ LEDs, else {U}{U}{U} and Flashback {2}{U}
        crackLedsAndPayOpeningEchoFlashback(state);
        state.graveyard.remove(TesCard.ECHO_OF_EONS);
        state.onSpellCastResolvedTriggers(); // Echo cast
        state.exile.add(TesCard.ECHO_OF_EONS);
        state.commitAnyManaToColor(MagicColor.BLACK);
        state.library.addAll(state.hand);
        state.library.addAll(state.graveyard);
        state.hand.clear();
        state.graveyard.clear();
        return state;
    }

    private TesGameState trySequenceGamblePlusLedEcho(TesGameState opening) {
        TesGameState state = opening.copy();
        if (!payRedForPreEchoGamble(state)) {
            return null;
        }
        state.hand.remove(TesCard.GAMBLE);
        state.onSpellCastResolvedTriggers();
        state.moveToGraveyard(TesCard.GAMBLE);

        // Deploy remaining land, 0-mana artifacts & castable Dark Rituals; tutor Echo (or Hellkite fallback)
        boolean hasMdEcho = state.library.contains(TesCard.ECHO_OF_EONS);
        playOptimalOpeningLand(state, false, !hasMdEcho && !state.hand.contains(TesCard.DARK_RITUAL));
        deployOpeningZeroManaArtifacts(state, null);
        castOpeningDarkRituals(state);

        if (hasMdEcho && state.library.contains(TesCard.ECHO_OF_EONS)) {
            deployOpeningOneManaArtifacts(state);
            state.library.remove(TesCard.ECHO_OF_EONS);
            state.hand.add(TesCard.ECHO_OF_EONS);

            // Regardless of which card Gamble discards (Echo or another card), crack LEDs and Flashback Echo
            if (!state.hand.isEmpty()) {
                TesCard discarded = state.hand.remove(0);
                state.moveToGraveyard(discarded);
            }
            crackLedsAndPayOpeningEchoFlashback(state);
            state.graveyard.remove(TesCard.ECHO_OF_EONS);
            state.onSpellCastResolvedTriggers();
            state.exile.add(TesCard.ECHO_OF_EONS);
            state.commitAnyManaToColor(MagicColor.BLACK);
            state.library.addAll(state.hand);
            state.library.addAll(state.graveyard);
            state.hand.clear();
            state.graveyard.clear();
            return state;
        }

        if (state.library.contains(TesCard.RUNEHORN_HELLKITE)) {
            deployOpeningOneManaArtifactsForHellkite(state);
            state.library.remove(TesCard.RUNEHORN_HELLKITE);
            state.hand.add(TesCard.RUNEHORN_HELLKITE);
            if (!state.hand.isEmpty()) {
                TesCard discarded = state.hand.get(0);
                if (discarded == TesCard.RUNEHORN_HELLKITE && state.hand.size() > 1) {
                    discarded = state.hand.get(1);
                }
                state.hand.remove(discarded);
                state.moveToGraveyard(discarded);
            }
            return finishHellkiteLedSpin(state);
        }

        return null;
    }

    private TesGameState trySequenceBurningWishPlusLedEcho(TesGameState opening) {
        TesGameState state = opening.copy();
        playOptimalOpeningLand(state, false, true);
        deployOpeningZeroManaArtifacts(state, TesCard.BURNING_WISH);
        castOpeningDarkRituals(state);

        if (state.lionsEyeDiamonds <= 0 || !state.tryPay(0, 1, 0, 0, 1, true, true)) {
            return null;
        }
        state.hand.remove(TesCard.BURNING_WISH);
        state.onSpellCastResolvedTriggers();
        state.exile.add(TesCard.BURNING_WISH);
        state.sideboard.remove(TesCard.ECHO_OF_EONS);
        state.hand.add(TesCard.ECHO_OF_EONS);

        deployOpeningOneManaArtifacts(state);

        if (state.lionsEyeDiamonds <= 0) {
            return null;
        }
        crackLedsAndPayOpeningEchoFlashback(state);
        state.graveyard.remove(TesCard.ECHO_OF_EONS);
        state.onSpellCastResolvedTriggers();
        state.exile.add(TesCard.ECHO_OF_EONS);
        state.commitAnyManaToColor(MagicColor.BLACK);
        state.library.addAll(state.hand);
        state.library.addAll(state.graveyard);
        state.hand.clear();
        state.graveyard.clear();
        return state;
    }

    /**
     * Deploys {1}-mana artifacts (Pyrite Spellbomb / Giant's Boulder) pre-Echo only when
     * doing so either unlocks Mox Opal Metalcraft (free refund) or we have >= 2 non-LED mana
     * so at least 1 mana remains post-Echo (matching the k >= 2 empirical crossover).
     */
    private void deployOpeningOneManaArtifacts(TesGameState state) {
        boolean deployed;
        do {
            deployed = false;
            boolean completesMetalcraft = state.moxOpalOnBoard == 1 && !state.moxOpalTapped
                    && state.getArtifactCount() == 2 && state.canPay(0, 0, 0, 0, 1, false, true);
            boolean hasExcessMana = state.canPay(0, 0, 0, 0, 2, true, true)
                    || (state.getTotalFloatingMana() >= 2 && state.canPay(0, 0, 0, 0, 1, false, true));
            if (!completesMetalcraft && !hasExcessMana) {
                break;
            }
            for (TesCard art : List.of(TesCard.PYRITE_SPELLBOMB, TesCard.GIANTS_BOULDER)) {
                if (state.hand.contains(art) && state.tryPay(0, 0, 0, 0, 1, false, true)) {
                    state.hand.remove(art);
                    state.onSpellCastResolvedTriggers();
                    if (art == TesCard.PYRITE_SPELLBOMB) {
                        state.pyriteSpellbombs++;
                    } else {
                        state.giantsBoulderUntapped++;
                        state.scryTwo();
                    }
                    deployed = true;
                    break;
                }
            }
        } while (deployed);
    }

    private TesGameState trySequenceBeseechPlusLedEcho(TesGameState opening) {
        TesGameState state = opening.copy();
        playOptimalOpeningLand(state, true, false);
        deployOpeningZeroManaArtifacts(state, TesCard.BESEECH_THE_MIRROR);
        castOpeningDarkRituals(state);

        if (state.lionsEyeDiamonds <= 0 || !state.canPay(3, 0, 0, 0, 1, true, true)) {
            return null;
        }
        if (state.library.contains(TesCard.ECHO_OF_EONS)) {
            state.tryPay(3, 0, 0, 0, 1, true, true);
            state.hand.remove(TesCard.BESEECH_THE_MIRROR);
            state.onSpellCastResolvedTriggers();
            state.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);
            state.library.remove(TesCard.ECHO_OF_EONS);
            state.hand.add(TesCard.ECHO_OF_EONS);

            if (state.lionsEyeDiamonds <= 0) {
                return null;
            }
            crackLedsAndPayOpeningEchoFlashback(state);
            state.graveyard.remove(TesCard.ECHO_OF_EONS);
            state.onSpellCastResolvedTriggers();
            state.exile.add(TesCard.ECHO_OF_EONS);
            state.commitAnyManaToColor(MagicColor.BLACK);
            state.library.addAll(state.hand);
            state.library.addAll(state.graveyard);
            state.hand.clear();
            state.graveyard.clear();
            return state;
        }
        if (state.library.contains(TesCard.RUNEHORN_HELLKITE)) {
            state.tryPay(3, 0, 0, 0, 1, true, true);
            state.hand.remove(TesCard.BESEECH_THE_MIRROR);
            state.onSpellCastResolvedTriggers();
            state.moveToGraveyard(TesCard.BESEECH_THE_MIRROR);
            state.library.remove(TesCard.RUNEHORN_HELLKITE);
            state.hand.add(TesCard.RUNEHORN_HELLKITE);
            return finishHellkiteLedSpin(state);
        }
        return null;
    }

    private TesGameState trySequenceHellkitePlusLedSpin(TesGameState opening) {
        TesGameState state = opening.copy();
        playOptimalOpeningLand(state, false, !opening.hand.contains(TesCard.DARK_RITUAL));
        deployOpeningZeroManaArtifacts(state, TesCard.RUNEHORN_HELLKITE);
        castOpeningDarkRituals(state);
        deployOpeningOneManaArtifactsForHellkite(state);
        return finishHellkiteLedSpin(state);
    }

    private void deployOpeningOneManaArtifactsForHellkite(TesGameState state) {
        boolean deployed;
        do {
            deployed = false;
            boolean completesMetalcraft = state.moxOpalOnBoard == 1 && !state.moxOpalTapped
                    && state.getArtifactCount() == 2 && state.canPay(0, 0, 0, 0, 1, false, true);
            boolean hasExcessAboveHellkite = false;
            if (!completesMetalcraft && state.canPay(0, 0, 0, 0, 1, false, true)) {
                TesGameState probe = state.copy();
                probe.tryPay(0, 0, 0, 0, 1, false, true);
                while (probe.lionsEyeDiamonds > 0) {
                    probe.crackLionsEyeDiamond(MagicColor.RED);
                }
                hasExcessAboveHellkite = probe.canPay(0, 1, 0, 0, 6, true, true);
            }
            if (!completesMetalcraft && !hasExcessAboveHellkite) {
                break;
            }
            for (TesCard art : List.of(TesCard.PYRITE_SPELLBOMB, TesCard.GIANTS_BOULDER)) {
                if (state.hand.contains(art) && state.tryPay(0, 0, 0, 0, 1, false, true)) {
                    state.hand.remove(art);
                    state.onSpellCastResolvedTriggers();
                    if (art == TesCard.PYRITE_SPELLBOMB) {
                        state.pyriteSpellbombs++;
                    } else {
                        state.giantsBoulderUntapped++;
                        state.scryTwo();
                    }
                    deployed = true;
                    break;
                }
            }
        } while (deployed);
    }

    private TesGameState finishHellkiteLedSpin(TesGameState state) {
        if (!state.graveyard.contains(TesCard.RUNEHORN_HELLKITE)) {
            if (state.hand.contains(TesCard.RUNEHORN_HELLKITE) && state.lionsEyeDiamonds > 0) {
                state.crackLionsEyeDiamond(MagicColor.RED);
            } else {
                return null;
            }
        }
        while (state.lionsEyeDiamonds > 0 && !state.canPay(0, 1, 0, 0, 5, true, true)) {
            state.crackLionsEyeDiamond(MagicColor.RED);
        }
        if (!state.tryPay(0, 1, 0, 0, 5, true, true)) {
            return null;
        }
        if (!state.graveyard.remove(TesCard.RUNEHORN_HELLKITE)) {
            return null;
        }
        state.exile.add(TesCard.RUNEHORN_HELLKITE);
        for (TesCard c : state.hand) {
            state.moveToGraveyard(c);
        }
        state.hand.clear();
        state.commitAnyManaToColor(MagicColor.BLACK);
        return state;
    }

    private TesGameState trySequenceHardcastEcho(TesGameState opening) {
        TesGameState state = opening.copy();
        playOptimalOpeningLand(state, false, false);
        deployOpeningZeroManaArtifacts(state, TesCard.ECHO_OF_EONS);
        castOpeningDarkRituals(state);

        if (!state.tryPay(0, 0, 2, 0, 4, true, true)) {
            return null;
        }
        state.hand.remove(TesCard.ECHO_OF_EONS);
        state.onSpellCastResolvedTriggers();
        state.commitAnyManaToColor(MagicColor.BLACK);
        state.library.addAll(state.hand);
        state.library.addAll(state.graveyard);
        state.hand.clear();
        state.graveyard.clear();
        state.moveToGraveyard(TesCard.ECHO_OF_EONS); // Hardcast Echo resolves into GY
        return state;
    }

    private List<RecordedSpinState> trySequenceEchoPlusGambleForLed(TesGameState opening) {
        TesGameState prep = opening.copy();
        deployPreGambleManaAndArtifacts(prep, TesCard.GAMBLE, TesCard.ECHO_OF_EONS);
        if (!prep.tryPay(0, 1, 0, 0, 0, true, true)) {
            return List.of();
        }
        prep.hand.remove(TesCard.GAMBLE);
        prep.onSpellCastResolvedTriggers();
        prep.moveToGraveyard(TesCard.GAMBLE);
        prep.library.remove(TesCard.LIONS_EYE_DIAMOND);
        prep.hand.add(TesCard.LIONS_EYE_DIAMOND);

        int handSize = prep.hand.size();
        if (handSize == 0) {
            return List.of();
        }

        // Group identical discard outcomes and keep those that can still cast/flashback Echo
        Map<TesCard, Integer> counts = new LinkedHashMap<>();
        for (TesCard c : prep.hand) {
            counts.merge(c, 1, Integer::sum);
        }

        List<RecordedSpinState> outcomes = new ArrayList<>();
        for (Map.Entry<TesCard, Integer> entry : counts.entrySet()) {
            TesCard discard = entry.getKey();
            double prob = entry.getValue() / (double) handSize;
            TesGameState branch = prep.copy();
            branch.hand.remove(discard);
            branch.moveToGraveyard(discard);

            if (branch.hand.contains(TesCard.ECHO_OF_EONS) && branch.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
                playOptimalOpeningLand(branch, false, false);
                deployOpeningZeroManaArtifacts(branch, TesCard.ECHO_OF_EONS);
                castOpeningDarkRituals(branch);
                deployOpeningOneManaArtifacts(branch);
                crackLedsAndPayOpeningEchoFlashback(branch);
                branch.graveyard.remove(TesCard.ECHO_OF_EONS);
                branch.onSpellCastResolvedTriggers();
                branch.exile.add(TesCard.ECHO_OF_EONS);
                branch.commitAnyManaToColor(MagicColor.BLACK);
                branch.library.addAll(branch.hand);
                branch.library.addAll(branch.graveyard);
                branch.hand.clear();
                branch.graveyard.clear();
                outcomes.add(recordState(branch, prob));
            } else if (branch.graveyard.contains(TesCard.ECHO_OF_EONS) && branch.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
                playOptimalOpeningLand(branch, false, false);
                deployOpeningZeroManaArtifacts(branch, null);
                castOpeningDarkRituals(branch);
                deployOpeningOneManaArtifacts(branch);
                crackLedsAndPayOpeningEchoFlashback(branch);
                branch.graveyard.remove(TesCard.ECHO_OF_EONS);
                branch.onSpellCastResolvedTriggers();
                branch.exile.add(TesCard.ECHO_OF_EONS);
                branch.commitAnyManaToColor(MagicColor.BLACK);
                branch.library.addAll(branch.hand);
                branch.library.addAll(branch.graveyard);
                branch.hand.clear();
                branch.graveyard.clear();
                outcomes.add(recordState(branch, prob));
            } else if (branch.graveyard.contains(TesCard.ECHO_OF_EONS) && branch.canPay(0, 0, 1, 0, 2, true, true)) {
                playOptimalOpeningLand(branch, false, false);
                deployOpeningZeroManaArtifacts(branch, null);
                castOpeningDarkRituals(branch);
                if (branch.tryPay(0, 0, 1, 0, 2, true, true)) {
                    branch.graveyard.remove(TesCard.ECHO_OF_EONS);
                    branch.onSpellCastResolvedTriggers();
                    branch.exile.add(TesCard.ECHO_OF_EONS);
                    branch.commitAnyManaToColor(MagicColor.BLACK);
                    branch.library.addAll(branch.hand);
                    branch.library.addAll(branch.graveyard);
                    branch.hand.clear();
                    branch.graveyard.clear();
                    outcomes.add(recordState(branch, prob));
                }
            }
        }
        return outcomes;
    }

    private boolean payRedForPreEchoGamble(TesGameState state) {
        if (state.canPay(0, 1, 0, 0, 0, false, true)) {
            return state.tryPay(0, 1, 0, 0, 0, false, true);
        }
        // Try Simian Spirit Guide before committing land drop / artifacts
        if (state.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            state.exileSimianSpiritGuideFromHand();
            return state.tryPay(0, 1, 0, 0, 0, false, true);
        }
        // Always play Mox Diamond before a land drop when a land is available
        while (state.hand.contains(TesCard.MOX_DIAMOND)) {
            TesCard discardLand = TesGameState.pickBestLandToDiscardForMoxDiamond(state.hand);
            if (discardLand == null) {
                break;
            }
            state.castMoxDiamond(false, discardLand);
            if (state.tryPay(0, 1, 0, 0, 0, false, true)) {
                return true;
            }
        }
        // Try playing a red-producing land/fetch
        if (state.landDropsRemaining > 0) {
            List<TesCard> redLands = List.of(
                    TesCard.BADLANDS, TesCard.TAIGA, TesCard.VOLCANIC_ISLAND, TesCard.SCALDING_TARN,
                    TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS, TesCard.POLLUTED_DELTA,
                    TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS);
            for (TesCard land : redLands) {
                if (state.hand.contains(land)) {
                    state.playLand(land, false, null);
                    if (state.tryPay(0, 1, 0, 0, 0, false, true)) {
                        return true;
                    }
                    break;
                }
            }
        }
        // Deploy 0-mana non-LED artifacts first if needed for Chrome Mox(R) or Metalcraft Mox Opal
        if (state.hand.contains(TesCard.CHROME_MOX)) {
            TesCard redImprint = findOpeningRedImprint(state.hand);
            if (redImprint != null) {
                state.castChromeMox(false, redImprint);
                if (state.tryPay(0, 1, 0, 0, 0, false, true)) {
                    return true;
                }
            }
        }
        // Try Mox Opal Metalcraft (deploy LED/Petal/Chrome Mox first)
        if (state.hand.contains(TesCard.MOX_OPAL)) {
            while (state.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
                state.castLionsEyeDiamond(false);
            }
            if (state.hand.contains(TesCard.LOTUS_PETAL) && state.getArtifactCount() < 2) {
                state.castLotusPetal(false);
            }
            if (state.hand.contains(TesCard.CHROME_MOX) && state.getArtifactCount() < 2) {
                state.castChromeMox(false, findOpeningImprint(state.hand, null));
            }
            if (state.getArtifactCount() >= 2) {
                state.castMoxOpal(false);
                if (state.tryPay(0, 1, 0, 0, 0, false, true)) {
                    return true;
                }
            }
        }
        // Finally use a Lotus Petal if available
        if (state.hand.contains(TesCard.LOTUS_PETAL)) {
            state.castLotusPetal(false);
            return state.tryPay(0, 1, 0, 0, 0, true, true);
        }
        return false;
    }

    private void playOptimalOpeningLand(TesGameState state, boolean preferBlack, boolean preferRed) {
        while (state.hand.contains(TesCard.MOX_DIAMOND)) {
            TesCard discardLand = TesGameState.pickBestLandToDiscardForMoxDiamond(state.hand);
            if (discardLand == null) {
                break;
            }
            state.castMoxDiamond(false, discardLand);
        }
        if (state.landDropsRemaining <= 0) return;
        List<TesCard> order;
        if (preferRed || (!preferBlack && !state.hand.contains(TesCard.DARK_RITUAL)
                && state.hand.contains(TesCard.RITE_OF_FLAME))) {
            order = List.of(TesCard.BADLANDS, TesCard.TAIGA, TesCard.VOLCANIC_ISLAND, TesCard.SCALDING_TARN,
                    TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS, TesCard.POLLUTED_DELTA,
                    TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS, TesCard.UNDERGROUND_SEA,
                    TesCard.BAYOU, TesCard.TROPICAL_ISLAND, TesCard.URZAS_SAGA, TesCard.RAUCOUS_THEATER);
        } else if (preferBlack || state.hand.contains(TesCard.DARK_RITUAL)) {
            order = List.of(TesCard.UNDERGROUND_SEA, TesCard.BADLANDS, TesCard.BAYOU, TesCard.SCALDING_TARN,
                    TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS, TesCard.POLLUTED_DELTA,
                    TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS, TesCard.VOLCANIC_ISLAND,
                    TesCard.TAIGA, TesCard.TROPICAL_ISLAND, TesCard.URZAS_SAGA, TesCard.RAUCOUS_THEATER);
        } else {
            // Keep fetchlands / duals untapped for maximum post-Echo color flexibility
            order = List.of(TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS,
                    TesCard.POLLUTED_DELTA, TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS,
                    TesCard.UNDERGROUND_SEA, TesCard.BADLANDS, TesCard.BAYOU, TesCard.VOLCANIC_ISLAND,
                    TesCard.TAIGA, TesCard.TROPICAL_ISLAND, TesCard.URZAS_SAGA, TesCard.RAUCOUS_THEATER);
        }
        for (TesCard land : order) {
            if (state.hand.contains(land)) {
                state.playLand(land, false, null);
                return;
            }
        }
    }

    private void deployOpeningZeroManaArtifacts(TesGameState state, TesCard keepInHandCard) {
        while (state.hand.contains(TesCard.LOTUS_PETAL)) {
            state.castLotusPetal(false);
        }
        while (state.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            state.castLionsEyeDiamond(false);
        }
        while (state.hand.contains(TesCard.MOX_DIAMOND)) {
            TesCard discardLand = TesGameState.pickBestLandToDiscardForMoxDiamond(state.hand);
            state.castMoxDiamond(false, discardLand);
        }
        while (state.hand.contains(TesCard.CHROME_MOX)) {
            TesCard imprint = findOpeningImprint(state.hand, keepInHandCard);
            state.castChromeMox(false, imprint);
        }
        while (state.hand.contains(TesCard.MOX_OPAL)) {
            if (state.moxOpalOnBoard == 1 && state.hasMetalcraft()) {
                // Tap first Mox Opal for {B} before Legend rule replaces it
                state.moxOpalTapped = true;
                state.black++;
            }
            state.castMoxOpal(false);
        }
        while (state.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            state.exileSimianSpiritGuideFromHand();
        }
    }

    private void castOpeningDarkRituals(TesGameState state) {
        while (state.hand.contains(TesCard.DARK_RITUAL)) {
            // Prefer tapping duals/fetch/Chrome Mox/Metalcraft Opal without consuming Lotus Petal
            if (state.canPay(1, 0, 0, 0, 0, false, true)) {
                state.tryPay(1, 0, 0, 0, 0, false, true);
                state.hand.remove(TesCard.DARK_RITUAL);
                state.onSpellCastResolvedTriggers();
                state.moveToGraveyard(TesCard.DARK_RITUAL);
                state.black += 3;
            } else if (state.lotusPetals > 0 && state.canPay(1, 0, 0, 0, 0, true, true)) {
                // Trading a Petal (1 mana) for Dark Ritual (+3 {B}) + storm is net +2 mana
                state.tryPay(1, 0, 0, 0, 0, true, true);
                state.hand.remove(TesCard.DARK_RITUAL);
                state.onSpellCastResolvedTriggers();
                state.moveToGraveyard(TesCard.DARK_RITUAL);
                state.black += 3;
            } else {
                break;
            }
        }
        while (state.hand.contains(TesCard.RITE_OF_FLAME)) {
            if (state.canPay(0, 1, 0, 0, 0, false, true)) {
                int ritesInGy = countCard(state.graveyard, TesCard.RITE_OF_FLAME);
                state.tryPay(0, 1, 0, 0, 0, false, true);
                state.hand.remove(TesCard.RITE_OF_FLAME);
                state.onSpellCastResolvedTriggers();
                state.moveToGraveyard(TesCard.RITE_OF_FLAME);
                state.red += 2 + ritesInGy;
            } else if (state.lotusPetals > 0 && state.canPay(0, 1, 0, 0, 0, true, true)) {
                int ritesInGy = countCard(state.graveyard, TesCard.RITE_OF_FLAME);
                state.tryPay(0, 1, 0, 0, 0, true, true);
                state.hand.remove(TesCard.RITE_OF_FLAME);
                state.onSpellCastResolvedTriggers();
                state.moveToGraveyard(TesCard.RITE_OF_FLAME);
                state.red += 2 + ritesInGy;
            } else {
                break;
            }
        }
    }

    private TesCard findOpeningRedImprint(List<TesCard> hand) {
        for (TesCard c : List.of(TesCard.HEXING_SQUELCHER, TesCard.RUNEHORN_HELLKITE,
                TesCard.SONG_OF_CREATION, TesCard.BURNING_WISH)) {
            if (hand.contains(c)) return c;
        }
        int gambles = 0;
        for (TesCard c : hand) if (c == TesCard.GAMBLE) gambles++;
        return gambles >= 2 ? TesCard.GAMBLE : null;
    }

    private void deployPreGambleManaAndArtifacts(TesGameState state, TesCard keepGambleCard, TesCard keepEngineCard) {
        playOptimalOpeningLand(state, state.hand.contains(TesCard.DARK_RITUAL), !state.hand.contains(TesCard.DARK_RITUAL));
        while (state.hand.contains(TesCard.LIONS_EYE_DIAMOND)) {
            state.castLionsEyeDiamond(false);
        }
        while (state.hand.contains(TesCard.MOX_DIAMOND)) {
            TesCard discardLand = TesGameState.pickBestLandToDiscardForMoxDiamond(state.hand);
            state.castMoxDiamond(false, discardLand);
        }
        while (state.hand.contains(TesCard.LOTUS_PETAL)) {
            state.castLotusPetal(false);
        }
        while (state.hand.contains(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            state.exileSimianSpiritGuideFromHand();
        }
        while (state.hand.contains(TesCard.CHROME_MOX)) {
            TesCard imprint = findPreGambleImprint(state.hand, keepGambleCard, keepEngineCard);
            if (imprint == null) {
                break; // Hold unimprinted Chrome Mox in hand as discard padding
            }
            state.castChromeMox(false, imprint);
        }
        while (state.hand.contains(TesCard.MOX_OPAL)
                && state.moxOpalOnBoard == 0
                && (state.getArtifactCount() >= 2 || state.hand.size() >= 5)) {
            state.castMoxOpal(false);
        }
        boolean redWasPayable = state.canPay(0, 1, 0, 0, 0, true, true);
        while (state.hand.contains(TesCard.DARK_RITUAL) && state.canPay(1, 0, 0, 0, 0, false, true)) {
            TesGameState probe = state.copy();
            if (probe.tryPay(1, 0, 0, 0, 0, false, true)) {
                probe.hand.remove(TesCard.DARK_RITUAL);
                probe.onSpellCastResolvedTriggers();
                probe.moveToGraveyard(TesCard.DARK_RITUAL);
                probe.black += 3;
                if (!redWasPayable || probe.canPay(0, 1, 0, 0, 0, true, true)) {
                    state.tryPay(1, 0, 0, 0, 0, false, true);
                    state.hand.remove(TesCard.DARK_RITUAL);
                    state.onSpellCastResolvedTriggers();
                    state.moveToGraveyard(TesCard.DARK_RITUAL);
                    state.black += 3;
                    continue;
                }
            }
            break;
        }
        while (state.hand.contains(TesCard.RITE_OF_FLAME) && state.canPay(0, 1, 0, 0, 0, true, true)) {
            int ritesInGy = countCard(state.graveyard, TesCard.RITE_OF_FLAME);
            state.tryPay(0, 1, 0, 0, 0, true, true);
            state.hand.remove(TesCard.RITE_OF_FLAME);
            state.onSpellCastResolvedTriggers();
            state.moveToGraveyard(TesCard.RITE_OF_FLAME);
            state.red += 2 + ritesInGy;
        }
    }

    private TesCard findPreGambleImprint(List<TesCard> hand, TesCard keepGambleCard, TesCard keepEngineCard) {
        List<TesCard> order = List.of(
                TesCard.HEXING_SQUELCHER,
                TesCard.GAEAS_WILL,
                TesCard.VEIL_OF_SUMMER,
                TesCard.MALEVOLENT_RUMBLE,
                TesCard.SONG_OF_CREATION,
                TesCard.BURNING_WISH,
                TesCard.RUNEHORN_HELLKITE,
                TesCard.GAMBLE,
                TesCard.BESEECH_THE_MIRROR,
                TesCard.DARK_RITUAL,
                TesCard.RITE_OF_FLAME,
                TesCard.ECHO_OF_EONS
        );
        for (TesCard c : order) {
            if (!c.isChromeMoxImprintable() || !hand.contains(c)) continue;
            if ((c == keepGambleCard || c == keepEngineCard) && countCard(hand, c) < 2) continue;
            if ((c == TesCard.DARK_RITUAL || c == TesCard.RITE_OF_FLAME) && countCard(hand, c) < 2) continue;
            return c;
        }
        return null;
    }

    private TesCard findOpeningImprint(List<TesCard> hand, TesCard keepInHandCard) {
        List<TesCard> order = List.of(
                TesCard.HEXING_SQUELCHER,
                TesCard.GAEAS_WILL,
                TesCard.VEIL_OF_SUMMER,
                TesCard.MALEVOLENT_RUMBLE,
                TesCard.SONG_OF_CREATION,
                TesCard.GAMBLE,
                TesCard.BURNING_WISH,
                TesCard.RUNEHORN_HELLKITE,
                TesCard.DARK_RITUAL,
                TesCard.RITE_OF_FLAME,
                TesCard.BESEECH_THE_MIRROR,
                TesCard.ECHO_OF_EONS
        );
        for (TesCard c : order) {
            if (!c.isChromeMoxImprintable()) continue;
            if (c == keepInHandCard) {
                int count = 0;
                for (TesCard h : hand) if (h == c) count++;
                if (count < 2) continue;
            }
            if (hand.contains(c)) return c;
        }
        return null;
    }

    private RecordedSpinState recordState(TesGameState postEcho, double weight) {
        PostEchoGroup group = classifyPostEchoGroup(postEcho);
        String sig = buildBoardSignature(postEcho);
        return new RecordedSpinState(postEcho, weight, group, sig);
    }

    public static PostEchoGroup classifyPostEchoGroup(TesGameState s) {
        if (s.black >= 2 || s.red >= 1) {
            return PostEchoGroup.RITUAL_FLOATING_MANA;
        }
        int arts = s.getArtifactCount();
        boolean hasLandDrop = s.landDropsRemaining > 0;
        if (hasLandDrop) {
            return arts == 0 ? PostEchoGroup.NO_LAND_DROP_OR_EMPTY : PostEchoGroup.NO_LAND_WITH_ARTIFACTS;
        }
        if (arts >= 2) {
            return PostEchoGroup.ANY_LAND_2PLUS_ARTS;
        }
        boolean hasUntappedLand = (s.undergroundSeaUntapped + s.badlandsUntapped + s.taigaUntapped
                + s.tropicalIslandUntapped + s.volcanicIslandUntapped + s.bayouUntapped + s.urzasSagaUntapped
                + s.scaldingTarnUntapped + s.bloodstainedMireUntapped + s.verdantCatacombsUntapped
                + s.pollutedDeltaUntapped + s.mistyRainforestUntapped + s.woodedFoothillsUntapped) > 0;
        if (arts == 1) {
            return hasUntappedLand ? PostEchoGroup.UNTAPPED_LAND_1_ART : PostEchoGroup.TAPPED_LAND_1_ART;
        }
        return hasUntappedLand ? PostEchoGroup.UNTAPPED_LAND_0_ARTS : PostEchoGroup.TAPPED_LAND_0_ARTS;
    }

    private String buildBoardSignature(TesGameState s) {
        List<String> parts = new ArrayList<>();
        if (s.landDropsRemaining > 0) {
            parts.add("LandDrop");
        } else {
            if (s.undergroundSeaUntapped > 0) parts.add("Sea(U)");
            if (s.undergroundSeaTapped > 0) parts.add("Sea(T)");
            if (s.badlandsUntapped > 0) parts.add("Badlands(U)");
            if (s.badlandsTapped > 0) parts.add("Badlands(T)");
            if (s.taigaUntapped > 0) parts.add("Taiga(U)");
            if (s.taigaTapped > 0) parts.add("Taiga(T)");
            if (s.bayouUntapped > 0) parts.add("Bayou(U)");
            if (s.bayouTapped > 0) parts.add("Bayou(T)");
            if (s.volcanicIslandUntapped > 0) parts.add("Volc(U)");
            if (s.volcanicIslandTapped > 0) parts.add("Volc(T)");
            if (s.tropicalIslandUntapped > 0) parts.add("Trop(U)");
            if (s.tropicalIslandTapped > 0) parts.add("Trop(T)");
            if (s.urzasSagaUntapped > 0) parts.add("Saga(U)");
            if (s.urzasSagaTapped > 0) parts.add("Saga(T)");
            if (s.raucousTheaterTapped > 0) parts.add("Theater(T)");
            if (s.scaldingTarnUntapped + s.bloodstainedMireUntapped + s.verdantCatacombsUntapped
                    + s.pollutedDeltaUntapped + s.mistyRainforestUntapped + s.woodedFoothillsUntapped > 0) {
                parts.add("Fetch(U)");
            }
        }
        if (s.lotusPetals > 0) parts.add("Petal*" + s.lotusPetals);
        if (s.lionsEyeDiamonds > 0) parts.add("LED*" + s.lionsEyeDiamonds);
        if (s.moxOpalOnBoard > 0) parts.add(s.moxOpalTapped ? "Opal(T)" : "Opal(U)");
        if (s.moxDiamondUntapped > 0) parts.add("Diamond(U)*" + s.moxDiamondUntapped);
        if (s.moxDiamondTapped > 0) parts.add("Diamond(T)*" + s.moxDiamondTapped);
        if (!s.chromeMoxUntappedMasks.isEmpty()) parts.add("Chrome(U)*" + s.chromeMoxUntappedMasks.size());
        if (s.chromeMoxTappedCount > 0) parts.add("Chrome(T)*" + s.chromeMoxTappedCount);
        if (s.getTotalFloatingMana() > 0) {
            parts.add(String.format("Mana(B=%d,R=%d,U=%d,C=%d)", s.black, s.red, s.blue, s.colorless));
        }
        parts.add("S0=" + s.stormCount);
        return String.join(" + ", parts);
    }

    private RecordedSpinState pickWeighted(List<RecordedSpinState> list, double[] cumulative, double total, Random rng) {
        if (list.size() == 1) return list.get(0);
        double r = rng.nextDouble() * total;
        int lo = 0, hi = list.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (cumulative[mid] < r) lo = mid + 1;
            else hi = mid;
        }
        return list.get(lo);
    }
}
