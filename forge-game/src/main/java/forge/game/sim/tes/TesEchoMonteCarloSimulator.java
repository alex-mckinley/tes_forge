package forge.game.sim.tes;

import forge.game.sim.tes.TesDeckLoader.ParsedDeck;
import forge.game.sim.tes.TesEchoSolver.SolveResult;
import forge.game.sim.tes.TesEchoSolver.WinCategory;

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
 * Monte Carlo simulator for post-Echo of Eons win percentages in Legacy TES.
 * Samples shuffled 7-card post-Echo hands from a decklist and evaluates optimal
 * Tendrils of Agony winning probabilities across direct lines, Gaea's Will loops,
 * Song of Creation, Peer into the Abyss, re-spins, and Gamble expectimax trees.
 */
public final class TesEchoMonteCarloSimulator {

    public static final class ScenarioConfig {
        public int trials = 25000;
        public long seed = 42L;
        public int initialStorm = 3;
        public boolean landDropAvailable = false;
        public int opponentLife = 20;
        public final List<TesCard> initialBattlefield = new ArrayList<>();
        public final List<TesCard> initialTappedBattlefield = new ArrayList<>(List.of(TesCard.UNDERGROUND_SEA));
        public final List<TesCard> initialExile = new ArrayList<>(List.of(TesCard.ECHO_OF_EONS));
        public int initialFloatingB = 0;
        public int initialFloatingR = 0;
        public int initialFloatingU = 0;
        public int initialFloatingG = 0;
        public int initialFloatingC = 0;
        public int initialFloatingAny = 0;

        public ScenarioConfig copy() {
            ScenarioConfig c = new ScenarioConfig();
            c.trials = this.trials;
            c.seed = this.seed;
            c.initialStorm = this.initialStorm;
            c.landDropAvailable = this.landDropAvailable;
            c.opponentLife = this.opponentLife;
            c.initialBattlefield.clear();
            c.initialBattlefield.addAll(this.initialBattlefield);
            c.initialTappedBattlefield.clear();
            c.initialTappedBattlefield.addAll(this.initialTappedBattlefield);
            c.initialExile.clear();
            c.initialExile.addAll(this.initialExile);
            c.initialFloatingB = this.initialFloatingB;
            c.initialFloatingR = this.initialFloatingR;
            c.initialFloatingU = this.initialFloatingU;
            c.initialFloatingG = this.initialFloatingG;
            c.initialFloatingC = this.initialFloatingC;
            c.initialFloatingAny = this.initialFloatingAny;
            return c;
        }
    }

    public static final class SimulationReport {
        private final int trials;
        private final double expectedWinRate;
        private final double deterministicWinRate;
        private final double gamblePartialWinRate;
        private final Map<WinCategory, Double> categoryWinContributions;
        private final long elapsedMillis;

        public SimulationReport(int trials,
                                double expectedWinRate,
                                double deterministicWinRate,
                                double gamblePartialWinRate,
                                Map<WinCategory, Double> categoryWinContributions,
                                long elapsedMillis) {
            this.trials = trials;
            this.expectedWinRate = expectedWinRate;
            this.deterministicWinRate = deterministicWinRate;
            this.gamblePartialWinRate = gamblePartialWinRate;
            this.categoryWinContributions = Collections.unmodifiableMap(categoryWinContributions);
            this.elapsedMillis = elapsedMillis;
        }

        public int getTrials() {
            return trials;
        }

        public double getExpectedWinRate() {
            return expectedWinRate;
        }

        public double getDeterministicWinRate() {
            return deterministicWinRate;
        }

        public double getGamblePartialWinRate() {
            return gamblePartialWinRate;
        }

        public Map<WinCategory, Double> getCategoryWinContributions() {
            return categoryWinContributions;
        }

        public long getElapsedMillis() {
            return elapsedMillis;
        }

        public String formatSummary(ScenarioConfig cfg) {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US,
                    "=== TES Echo of Eons Monte Carlo (trials=%d, storm0=%d, landDrop=%s, oppLife=%d, time=%d ms) ===%n",
                    trials, cfg.initialStorm, cfg.landDropAvailable, cfg.opponentLife, elapsedMillis));
            sb.append(String.format(Locale.US,
                    "Total Expected Tendrils Win%%: %.2f%% (Deterministic: %.2f%%, Partial/Gamble: %.2f%%)%n",
                    expectedWinRate * 100.0, deterministicWinRate * 100.0, gamblePartialWinRate * 100.0));
            sb.append("Breakdown by Winning Line:\n");
            for (WinCategory cat : WinCategory.values()) {
                if (cat == WinCategory.LOSS) continue;
                double pct = categoryWinContributions.getOrDefault(cat, 0.0) * 100.0;
                if (pct > 0.001) {
                    sb.append(String.format(Locale.US, "  %-36s : %6.2f%%%n", cat.getDisplayName(), pct));
                }
            }
            return sb.toString();
        }
    }

    public SimulationReport run(ParsedDeck deck, ScenarioConfig config) {
        long startNs = System.nanoTime();
        List<TesCard> remainingPool = new ArrayList<>(deck.getMainDeck());
        for (TesCard c : config.initialBattlefield) {
            if (!remainingPool.remove(c)) {
                throw new IllegalArgumentException("Initial battlefield card not available in maindeck: " + c);
            }
        }
        for (TesCard c : config.initialTappedBattlefield) {
            if (!remainingPool.remove(c)) {
                throw new IllegalArgumentException("Initial tapped battlefield card not available in maindeck: " + c);
            }
        }
        for (TesCard c : config.initialExile) {
            if (!remainingPool.remove(c)) {
                throw new IllegalArgumentException("Initial exile card not available in maindeck: " + c);
            }
        }

        if (remainingPool.size() < 7) {
            throw new IllegalArgumentException("Remaining library pool has fewer than 7 cards: " + remainingPool.size());
        }

        Random deckRng = new Random(config.seed);

        double totalWinProb = 0.0;
        int deterministicWins = 0;
        double partialWins = 0.0;
        EnumMap<WinCategory, Double> categorySums = new EnumMap<>(WinCategory.class);
        for (WinCategory c : WinCategory.values()) {
            categorySums.put(c, 0.0);
        }

        for (int t = 0; t < config.trials; t++) {
            List<TesCard> shuffled = new ArrayList<>(remainingPool);
            Collections.shuffle(shuffled, deckRng);
            TesEchoSolver solver = new TesEchoSolver(new Random(config.seed ^ (1000003L * (t + 1))));

            TesGameState state = new TesGameState();
            for (int i = 0; i < 7; i++) {
                state.hand.add(shuffled.get(i));
            }
            for (int i = shuffled.size() - 1; i >= 7; i--) {
                state.library.add(shuffled.get(i));
            }
            state.exile.addAll(config.initialExile);
            state.sideboard.addAll(deck.getSideboard());
            for (TesCard perm : config.initialBattlefield) {
                state.addInitialPermanent(perm, false);
            }
            for (TesCard perm : config.initialTappedBattlefield) {
                state.addInitialPermanent(perm, true);
            }
            state.black = config.initialFloatingB;
            state.red = config.initialFloatingR;
            state.blue = config.initialFloatingU;
            state.green = config.initialFloatingG;
            state.colorless = config.initialFloatingC;
            state.anyMana = config.initialFloatingAny;
            state.stormCount = config.initialStorm;
            state.landDropsRemaining = config.landDropAvailable ? 1 : 0;
            state.opponentLife = config.opponentLife;

            SolveResult res = solver.solve(state);
            double p = res.getWinProbability();
            totalWinProb += p;
            if (p >= 1.0 - 1e-9) {
                deterministicWins++;
            } else if (p > 0.0) {
                partialWins += p;
            }
            categorySums.put(res.getCategory(), categorySums.get(res.getCategory()) + p);
        }

        EnumMap<WinCategory, Double> categoryRates = new EnumMap<>(WinCategory.class);
        for (Map.Entry<WinCategory, Double> entry : categorySums.entrySet()) {
            categoryRates.put(entry.getKey(), entry.getValue() / config.trials);
        }

        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        return new SimulationReport(
                config.trials,
                totalWinProb / config.trials,
                deterministicWins / (double) config.trials,
                partialWins / config.trials,
                categoryRates,
                elapsedMs
        );
    }

    public static void main(String[] args) {
        ScenarioConfig config = new ScenarioConfig();
        Path deckPath = null;
        boolean runSweep = true;
        boolean openingHandsMode = false;
        int groupGames = 25000;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--deck".equals(arg) && i + 1 < args.length) {
                deckPath = Paths.get(args[++i]);
            } else if ("--trials".equals(arg) && i + 1 < args.length) {
                config.trials = Integer.parseInt(args[++i]);
                groupGames = config.trials;
            } else if ("--group-games".equals(arg) && i + 1 < args.length) {
                groupGames = Integer.parseInt(args[++i]);
            } else if ("--opening-hands".equals(arg)) {
                openingHandsMode = true;
            } else if ("--storm".equals(arg) && i + 1 < args.length) {
                config.initialStorm = Integer.parseInt(args[++i]);
            } else if ("--land-drop".equals(arg) && i + 1 < args.length) {
                config.landDropAvailable = Boolean.parseBoolean(args[++i]);
            } else if ("--opponent-life".equals(arg) && i + 1 < args.length) {
                config.opponentLife = Integer.parseInt(args[++i]);
            } else if ("--seed".equals(arg) && i + 1 < args.length) {
                config.seed = Long.parseLong(args[++i]);
            } else if ("--board".equals(arg) && i + 1 < args.length) {
                config.initialBattlefield.clear();
                parseCardsInto(args[++i], config.initialBattlefield);
            } else if ("--tapped-board".equals(arg) && i + 1 < args.length) {
                config.initialTappedBattlefield.clear();
                parseCardsInto(args[++i], config.initialTappedBattlefield);
            } else if ("--exile".equals(arg) && i + 1 < args.length) {
                config.initialExile.clear();
                parseCardsInto(args[++i], config.initialExile);
            } else if ("--no-sweep".equals(arg)) {
                runSweep = false;
            }
        }

        ParsedDeck deck = deckPath != null
                ? TesDeckLoader.loadFromFile(deckPath)
                : TesDeckLoader.loadDefaultDeck();

        if (openingHandsMode) {
            TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();
            TesOpeningHandEchoAnalyzer.OpeningAnalysisReport rep = analyzer.analyze(deck, config.trials, groupGames, config.seed);
            System.out.print(rep.formatReport());
            return;
        }

        TesEchoMonteCarloSimulator sim = new TesEchoMonteCarloSimulator();
        SimulationReport primary = sim.run(deck, config);
        System.out.print(primary.formatSummary(config));

        if (runSweep) {
            System.out.println("\n=== Sensitivity Sweep (Initial Storm 1..5 x Land Drop False/True) ===");
            System.out.println(String.format(Locale.US, "%-8s | %-10s | %-11s | %-13s | %-11s",
                    "Storm0", "LandDrop", "Total Win%", "Determ Win%", "Gamble%"));
            System.out.println("---------+------------+-------------+---------------+------------");
            for (boolean landDrop : new boolean[]{false, true}) {
                for (int storm = 1; storm <= 5; storm++) {
                    ScenarioConfig sweepCfg = config.copy();
                    sweepCfg.initialStorm = storm;
                    sweepCfg.landDropAvailable = landDrop;
                    SimulationReport rep = sim.run(deck, sweepCfg);
                    System.out.println(String.format(Locale.US, "%-8d | %-10s | %10.2f%% | %12.2f%% | %10.2f%%",
                            storm, landDrop,
                            rep.getExpectedWinRate() * 100.0,
                            rep.getDeterministicWinRate() * 100.0,
                            rep.getGamblePartialWinRate() * 100.0));
                }
            }
        }
    }

    private static void parseCardsInto(String csv, List<TesCard> target) {
        if (csv == null || csv.trim().isEmpty()) return;
        for (String token : csv.split(",")) {
            TesCard c = TesCard.fromName(token.trim());
            if (c == null) {
                throw new IllegalArgumentException("Unknown card name in CLI flag: " + token);
            }
            target.add(c);
        }
    }
}
