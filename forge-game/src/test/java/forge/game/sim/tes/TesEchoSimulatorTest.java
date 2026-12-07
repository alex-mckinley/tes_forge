package forge.game.sim.tes;

import forge.card.MagicColor;
import forge.game.sim.tes.TesDeckLoader.ParsedDeck;
import forge.game.sim.tes.TesEchoMonteCarloSimulator.ScenarioConfig;
import forge.game.sim.tes.TesEchoMonteCarloSimulator.SimulationReport;
import forge.game.sim.tes.TesEchoSolver.SolveResult;
import forge.game.sim.tes.TesEchoSolver.WinCategory;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Unit and integration tests for the TES Echo of Eons Monte Carlo simulator
 * and MTG rules constraints (Mox Opal Legend Rule & Metalcraft, Chrome Mox Imprint,
 * Bargain, Burning Wish + LED, Gaea's Will, Pyrite Spellbomb, and Gamble expectimax).
 */
public class TesEchoSimulatorTest {

    @Test
    public void testDecklistAndForgeCardRulesLoading() {
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        Assert.assertEquals(deck.getMainDeck().size(), 60, "Maindeck should contain 60 cards");
        Assert.assertEquals(deck.getSideboard().size(), 15, "Sideboard should contain 15 cards");

        // Verify key CardRules properties loaded from Forge scripts
        Assert.assertTrue(TesCard.URZAS_SAGA.isLand());
        Assert.assertTrue(TesCard.URZAS_SAGA.isEnchantment());
        Assert.assertTrue(TesCard.URZAS_SAGA.isBargainFodder());
        Assert.assertFalse(TesCard.URZAS_SAGA.isChromeMoxImprintable());

        Assert.assertTrue(TesCard.MOX_OPAL.isArtifact());
        Assert.assertTrue(TesCard.MOX_OPAL.isLegendary());
        Assert.assertFalse(TesCard.MOX_OPAL.isChromeMoxImprintable());

        Assert.assertTrue(TesCard.SONG_OF_CREATION.isEnchantment());
        Assert.assertEquals(TesCard.SONG_OF_CREATION.getManaValue(), 4);
        Assert.assertEquals(TesCard.SONG_OF_CREATION.getColorMask(),
                (byte) (MagicColor.GREEN | MagicColor.BLUE | MagicColor.RED));
        Assert.assertTrue(TesCard.SONG_OF_CREATION.isChromeMoxImprintable());
        Assert.assertTrue(TesCard.SONG_OF_CREATION.isBargainFodder());

        Assert.assertEquals(TesCard.GAEAS_WILL.getManaValue(), 0);
        Assert.assertEquals(TesCard.GAEAS_WILL.getColorMask(), MagicColor.GREEN);
        Assert.assertTrue(TesCard.GAEAS_WILL.isChromeMoxImprintable());

        Assert.assertTrue(TesCard.BURNING_WISH.isSorcery());
        Assert.assertFalse(TesCard.VEIL_OF_SUMMER.isSorcery());
        Assert.assertFalse(TesCard.HAYWIRE_MITE.isSorcery());
        Assert.assertFalse(TesCard.BOSEIJU_WHO_ENDURES.isSorcery());
    }

    @Test
    public void testMoxOpalMetalcraftAndLegendRule() {
        // Case A: 2 Mox Opals + 1 Lotus Petal cannot reach Metalcraft because Legend Rule
        // keeps only 1 Mox Opal on the battlefield (total 2 artifacts).
        TesGameState stateA = new TesGameState();
        stateA.hand.addAll(List.of(TesCard.MOX_OPAL, TesCard.MOX_OPAL, TesCard.LOTUS_PETAL));
        stateA.castLotusPetal(false);
        stateA.castMoxOpal(false);
        stateA.castMoxOpal(false);

        Assert.assertEquals(stateA.moxOpalOnBoard, 1, "Legend rule allows only 1 Mox Opal on board");
        Assert.assertEquals(stateA.graveyard.size(), 1, "Duplicate Mox Opal goes to graveyard via Legend rule");
        Assert.assertEquals(stateA.getArtifactCount(), 2, "Only 1 Opal + 1 Petal = 2 artifacts");
        Assert.assertFalse(stateA.hasMetalcraft(), "Metalcraft must be inactive with 2 artifacts");
        Assert.assertFalse(stateA.canPay(1, 0, 0, 0, 1, true, true), "Should only have Petal (1 mana), not 2");

        // Case B: 1 Mox Opal + 2 Lotus Petals + 1 Chrome Mox + 1 Mox Opal in hand
        // Tap Opal #1, cast Opal #2 (Legend rule sends #1 to GY), tap Opal #2, sac 2 Petals = 4 mana + 4 storm
        TesGameState stateB = new TesGameState();
        stateB.addInitialPermanent(TesCard.MOX_OPAL, false);
        stateB.addInitialPermanent(TesCard.LOTUS_PETAL, false);
        stateB.addInitialPermanent(TesCard.LOTUS_PETAL, false);
        stateB.hand.add(TesCard.MOX_OPAL);
        stateB.castMoxOpal(false);

        Assert.assertEquals(stateB.moxOpalOnBoard, 1);
        Assert.assertFalse(stateB.moxOpalTapped, "New Mox Opal enters untapped");
        Assert.assertEquals(stateB.anyMana, 1, "Old Metalcraft Mox Opal should tap for 1 mana before Legend Rule");
        Assert.assertTrue(stateB.hasMetalcraft());
        Assert.assertTrue(stateB.canPay(3, 0, 0, 0, 1, true, true), "Should produce 4 total mana (2 Opals + 2 Petals)");

        // Case C: Tapping Mox Opal before sacrificing an artifact for Beseech Bargain
        TesGameState stateC = new TesGameState();
        stateC.addInitialPermanent(TesCard.MOX_OPAL, false);
        stateC.addInitialPermanent(TesCard.LOTUS_PETAL, false);
        stateC.addInitialPermanent(TesCard.CHROME_MOX, false); // unimprinted, 3 artifacts total
        stateC.black = 2; // Needs {1}{B}{B}{B}: 2B floating + Opal (1B) + Petal (1 generic) + sac Chrome Mox
        Assert.assertTrue(stateC.tryPay(3, 0, 0, 0, 1, true, true));
        Assert.assertTrue(stateC.sacrificeBestBargainFodder(true, true, true));
    }

    @Test
    public void testChromeMoxImprintRules() {
        Assert.assertFalse(TesCard.UNDERGROUND_SEA.isChromeMoxImprintable());
        Assert.assertFalse(TesCard.URZAS_SAGA.isChromeMoxImprintable());
        Assert.assertFalse(TesCard.LOTUS_PETAL.isChromeMoxImprintable());
        Assert.assertFalse(TesCard.MOX_OPAL.isChromeMoxImprintable());
        Assert.assertTrue(TesCard.SONG_OF_CREATION.isChromeMoxImprintable());
        Assert.assertTrue(TesCard.HEXING_SQUELCHER.isChromeMoxImprintable());

        // Imprinting Song of Creation lets Chrome Mox pay for {G}, {U}, or {R}
        TesGameState songImprint = new TesGameState();
        songImprint.hand.addAll(List.of(TesCard.CHROME_MOX, TesCard.SONG_OF_CREATION));
        songImprint.castChromeMox(false, TesCard.SONG_OF_CREATION);
        Assert.assertTrue(songImprint.exile.contains(TesCard.SONG_OF_CREATION));
        Assert.assertTrue(songImprint.canPay(0, 1, 0, 0, 0, false, false));
        Assert.assertTrue(songImprint.canPay(0, 0, 1, 0, 0, false, false));
        Assert.assertTrue(songImprint.canPay(0, 0, 0, 1, 0, false, false));
        Assert.assertFalse(songImprint.canPay(1, 0, 0, 0, 0, false, false));

        // Casting Chrome Mox unimprinted still adds +1 storm, +1 artifact (for Metalcraft) and Bargain fodder
        TesGameState unimprinted = new TesGameState();
        unimprinted.addInitialPermanent(TesCard.MOX_OPAL, false);
        unimprinted.addInitialPermanent(TesCard.LIONS_EYE_DIAMOND, false);
        unimprinted.hand.add(TesCard.CHROME_MOX);
        Assert.assertFalse(unimprinted.hasMetalcraft());
        unimprinted.castChromeMox(false, null);
        Assert.assertEquals(unimprinted.stormCount, 1);
        Assert.assertTrue(unimprinted.hasMetalcraft(), "Unimprinted Chrome Mox turns on Metalcraft");
        Assert.assertTrue(unimprinted.hasBargainFodder(false, false, false));
    }

    @Test
    public void testDeterministicKillScenarios() {
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        TesEchoSolver solver = new TesEchoSolver(new Random(1L));

        // Scenario 1: Direct Bargained Beseech -> Tendrils using Urza's Saga (Enchantment Land) tapped for {C} as Bargain fodder!
        TesGameState sagaBargain = new TesGameState();
        sagaBargain.library.addAll(deck.getMainDeck());
        sagaBargain.sideboard.addAll(deck.getSideboard());
        sagaBargain.stormCount = 8; // Beseech #9, Tendrils #10
        sagaBargain.landDropsRemaining = 1;
        sagaBargain.black = 3;
        sagaBargain.hand.addAll(List.of(TesCard.URZAS_SAGA, TesCard.BESEECH_THE_MIRROR));
        SolveResult r1 = solver.solve(sagaBargain);
        Assert.assertEquals(r1.getWinProbability(), 1.0, 1e-9);
        Assert.assertEquals(r1.getCategory(), WinCategory.DIRECT_BESEECH_TENDRILS);

        // Scenario 2: Burning Wish + LED priority hold -> Sideboard Tendrils
        TesGameState wishLed = new TesGameState();
        wishLed.library.addAll(deck.getMainDeck());
        wishLed.sideboard.addAll(deck.getSideboard());
        wishLed.stormCount = 7; // LED is artifact (already counted if cast), Dark Ritual + Burning Wish + Tendrils -> wait: cast LED (+1), Burning Wish (+1) => storm 9 before Tendrils
        wishLed.red = 1;
        wishLed.colorless = 2; // {1} for Wish + {1} leftover for {2}{B}{B} after LED cracks for {B}{B}{B}
        wishLed.hand.addAll(List.of(TesCard.LIONS_EYE_DIAMOND, TesCard.BURNING_WISH, TesCard.HEXING_SQUELCHER));
        SolveResult r2 = solver.solve(wishLed);
        Assert.assertEquals(r2.getWinProbability(), 1.0, 1e-9);
        Assert.assertEquals(r2.getCategory(), WinCategory.DIRECT_WISH_TENDRILS);

        // Scenario 3: Bargained Beseech + LED priority hold -> Gaea's Will -> replay GY for lethal Tendrils
        TesGameState gaeaLoop = new TesGameState();
        gaeaLoop.library.addAll(List.of(TesCard.GAEAS_WILL, TesCard.TENDRILS_OF_AGONY, TesCard.BURNING_WISH));
        gaeaLoop.sideboard.add(TesCard.TENDRILS_OF_AGONY);
        gaeaLoop.stormCount = 2;
        gaeaLoop.black = 3;
        gaeaLoop.colorless = 1;
        gaeaLoop.graveyard.addAll(List.of(TesCard.DARK_RITUAL, TesCard.LOTUS_PETAL, TesCard.MOX_OPAL));
        gaeaLoop.hand.addAll(List.of(TesCard.BESEECH_THE_MIRROR, TesCard.LIONS_EYE_DIAMOND, TesCard.CHROME_MOX, TesCard.DARK_RITUAL));
        SolveResult r3 = solver.solve(gaeaLoop);
        Assert.assertEquals(r3.getWinProbability(), 1.0, 1e-9);
        Assert.assertEquals(r3.getCategory(), WinCategory.GAEAS_WILL_LOOP);

        // Scenario 4: Pyrite Spellbomb deals 2 damage (opp 20 -> 18), making 9 total Tendrils copies (storm 8 before Tendrils) lethal
        TesGameState pyriteKill = new TesGameState();
        pyriteKill.library.add(TesCard.TENDRILS_OF_AGONY);
        pyriteKill.sideboard.add(TesCard.TENDRILS_OF_AGONY);
        pyriteKill.stormCount = 7; // +1 Spellbomb = 8, shock opp to 18, +1 Tendrils = 9 copies * 2 = 18 lethal!
        pyriteKill.black = 2;
        pyriteKill.red = 1;
        pyriteKill.colorless = 3;
        pyriteKill.hand.addAll(List.of(TesCard.PYRITE_SPELLBOMB, TesCard.TENDRILS_OF_AGONY));
        SolveResult r4 = solver.solve(pyriteKill);
        Assert.assertEquals(r4.getWinProbability(), 1.0, 1e-9);

        // Scenario 5: Gaea's Will active -> replay LED from graveyard + crack LED to pay {1}{B}{B}{B}
        // for Beseech the Mirror also in graveyard -> Tendrils of Agony
        TesGameState gaeaGyBeseech = new TesGameState();
        gaeaGyBeseech.gaeaWillActive = true;
        gaeaGyBeseech.library.add(TesCard.TENDRILS_OF_AGONY);
        gaeaGyBeseech.stormCount = 7; // +1 LED (8), +1 Beseech (9), +1 Tendrils (10 = lethal)
        gaeaGyBeseech.colorless = 1;
        gaeaGyBeseech.addInitialPermanent(TesCard.CHROME_MOX, true); // Bargain fodder
        gaeaGyBeseech.graveyard.addAll(List.of(TesCard.LIONS_EYE_DIAMOND, TesCard.BESEECH_THE_MIRROR));
        SolveResult r5 = solver.solve(gaeaGyBeseech);
        Assert.assertEquals(r5.getWinProbability(), 1.0, 1e-9);
        Assert.assertEquals(r5.getCategory(), WinCategory.DIRECT_BESEECH_TENDRILS);

        // Scenario 6: Beseech -> Song of Creation while holding LED in hand so LED triggers Song (+2 draws)
        // when Gaea's Will is not in library and storm is too low for direct Tendrils.
        TesGameState songHeld = new TesGameState();
        songHeld.library.addAll(List.of(
                TesCard.UNDERGROUND_SEA, TesCard.BADLANDS, TesCard.TAIGA,
                TesCard.TENDRILS_OF_AGONY,
                TesCard.BESEECH_THE_MIRROR, TesCard.BESEECH_THE_MIRROR,
                TesCard.DARK_RITUAL, TesCard.DARK_RITUAL,
                TesCard.LOTUS_PETAL, TesCard.LOTUS_PETAL,
                TesCard.MOX_OPAL, TesCard.MOX_OPAL,
                TesCard.SONG_OF_CREATION
        ));
        songHeld.sideboard.add(TesCard.TENDRILS_OF_AGONY);
        songHeld.stormCount = 2;
        songHeld.black = 3;
        songHeld.colorless = 1;
        songHeld.addInitialPermanent(TesCard.URZAS_SAGA, true); // Bargain fodder
        songHeld.hand.addAll(List.of(TesCard.BESEECH_THE_MIRROR, TesCard.LIONS_EYE_DIAMOND));
        SolveResult r6 = solver.solve(songHeld);
        Assert.assertEquals(r6.getWinProbability(), 1.0, 1e-9);
        Assert.assertEquals(r6.getCategory(), WinCategory.SONG_OF_CREATION_CHAIN);
    }

    @Test
    public void testGambleProbabilitiesAndOptimalHandPadding() {
        // Case A: Gamble + LED with Echo of Eons in library -> 100% Echo re-spin conversion,
        // leading to deterministic win when the remaining library/GY contains 7 cards post-Echo.
        TesGameState gambleEcho = new TesGameState();
        gambleEcho.library.addAll(List.of(
                TesCard.ECHO_OF_EONS,
                TesCard.DARK_RITUAL, TesCard.DARK_RITUAL,
                TesCard.BESEECH_THE_MIRROR, TesCard.LOTUS_PETAL,
                TesCard.TENDRILS_OF_AGONY
        ));
        gambleEcho.sideboard.add(TesCard.TENDRILS_OF_AGONY);
        gambleEcho.stormCount = 6;
        gambleEcho.red = 1;
        gambleEcho.hand.addAll(List.of(TesCard.GAMBLE, TesCard.LIONS_EYE_DIAMOND));

        // Verify Gamble -> Echo -> Flashback transitions reliably into a spin even with 0 floating blue mana
        TesEchoSolver solver = new TesEchoSolver(new Random(7L));
        SolveResult echoRes = solver.solve(gambleEcho);
        Assert.assertEquals(echoRes.getWinProbability(), 1.0, 1e-9,
                "Gamble + LED -> Echo re-spin should deterministically win when all 7 post-Echo cards are drawn");

        // Case B: Optimal hand padding before Gamble!
        // Board has Badlands (untapped) -> {R} to cast Gamble.
        // Hand has Gamble + Dark Ritual + 2 dead cards (Hexing Squelcher, Veil of Summer) + 3 lands (no land drop).
        // Need to tutor Tendrils of Agony from library (storm already 8 before Gamble -> 9 after Gamble, floating {2}{B}).
        // Wait: Dark Ritual already cast? No: Dark Ritual is NOT needed if floating {2}{B}{B}, wait:
        // Suppose floating = {2}{B}{B}{R}, storm = 8, library ONLY has Tendrils of Agony (no Echo, no Beseech).
        // Hand = [Gamble, Hexing Squelcher, Hexing Squelcher, Veil of Summer, Veil of Summer] (size 5 -> after cast size 4 -> +Tendrils = 5).
        // Keeping all 4 dead cards in hand gives 4/5 = 80% win probability vs 1/2 = 50% if 3 were discarded/played!
        TesGameState padded = new TesGameState();
        padded.library.add(TesCard.TENDRILS_OF_AGONY);
        padded.stormCount = 8; // Gamble is #9, Tendrils is #10
        padded.black = 2;
        padded.colorless = 2;
        padded.red = 1;
        padded.hand.addAll(List.of(
                TesCard.GAMBLE,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER,
                TesCard.VEIL_OF_SUMMER,
                TesCard.VEIL_OF_SUMMER
        ));
        SolveResult paddedRes = solver.solve(padded);
        Assert.assertEquals(paddedRes.getWinProbability(), 0.80, 1e-6,
                "Holding 4 non-essential cards in hand yields exact 4/5 = 80% Gamble win rate");
        Assert.assertEquals(paddedRes.getCategory(), WinCategory.GAMBLE_LINE);

        TesGameState unpadded = new TesGameState();
        unpadded.library.add(TesCard.TENDRILS_OF_AGONY);
        unpadded.stormCount = 8;
        unpadded.black = 2;
        unpadded.colorless = 2;
        unpadded.red = 1;
        unpadded.hand.add(TesCard.GAMBLE); // Only Gamble + tutored Tendrils => H=1, Tendrils discarded 100%!
        SolveResult unpaddedRes = solver.solve(unpadded);
        Assert.assertEquals(unpaddedRes.getWinProbability(), 0.0, 1e-6,
                "With empty hand post-Gamble, Tendrils is always discarded (0% win)");
    }

    @Test
    public void testMonteCarloSimulationRun() {
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        TesEchoMonteCarloSimulator sim = new TesEchoMonteCarloSimulator();

        ScenarioConfig noLandConfig = new ScenarioConfig();
        noLandConfig.trials = 2000;
        noLandConfig.seed = 12345L;
        noLandConfig.initialStorm = 3;
        noLandConfig.landDropAvailable = false;

        SimulationReport noLandReport = sim.run(deck, noLandConfig);
        Assert.assertEquals(noLandReport.getTrials(), 2000);
        Assert.assertTrue(noLandReport.getExpectedWinRate() > 0.10 && noLandReport.getExpectedWinRate() < 0.95,
                "Sanity check on post-Echo no-land-drop win percentage: " + noLandReport.getExpectedWinRate());
        Assert.assertTrue(noLandReport.getDeterministicWinRate() <= noLandReport.getExpectedWinRate());

        ScenarioConfig landConfig = new ScenarioConfig();
        landConfig.trials = 2000;
        landConfig.seed = 12345L;
        landConfig.initialStorm = 3;
        landConfig.landDropAvailable = true;

        SimulationReport landReport = sim.run(deck, landConfig);
        Assert.assertEquals(landReport.getTrials(), 2000);
        Assert.assertTrue(landReport.getExpectedWinRate() > 0.20,
                "Expected >20% post-Echo win rate with land drop available: " + landReport.getExpectedWinRate());
        Assert.assertTrue(landReport.getExpectedWinRate() > noLandReport.getExpectedWinRate(),
                "Land drop available should strictly improve post-Echo win rate");
    }

    @Test
    public void testOpeningHandEchoAnalysis() {
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        Random rng = new Random(1L);
        TesEchoSolver noSpinSolver = new TesEchoSolver(rng, 0, 0);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        // 1. Hand with deterministic T1 Tendrils kill must NOT spin Echo
        TesGameState t1Kill = new TesGameState();
        t1Kill.library.addAll(deck.getMainDeck());
        t1Kill.sideboard.addAll(deck.getSideboard());
        t1Kill.stormCount = 0;
        t1Kill.landDropsRemaining = 1;
        // Sea ({B}) -> DR ({B}{B}{B}) -> Petal + Chrome Mox + Mox Opal (3 artifacts -> Opal=B) + LED + Beseech -> Gaea's Will -> replay -> Tendrils
        //Wait: Sea+DR+Petal+Opal+LED+Beseech+Squelcher: Sea(B)->DR(BBB)+Petal(1)->Beseech(Bargain Opal, crack LED for BBB -> GY=[DR,Petal,Opal,LED,Beseech], Gaea's Will!)
        t1Kill.hand.addAll(List.of(
                TesCard.UNDERGROUND_SEA, TesCard.DARK_RITUAL, TesCard.LOTUS_PETAL,
                TesCard.MOX_OPAL, TesCard.LIONS_EYE_DIAMOND, TesCard.BESEECH_THE_MIRROR,
                TesCard.HEXING_SQUELCHER
        ));
        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation e1 = analyzer.evaluateOpeningHand(t1Kill, noSpinSolver, rng);
        Assert.assertEquals(e1.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_WIN_NO_ECHO,
                "T1 deterministic win should be prioritized over spinning Echo");

        // 2. Underground Sea + LED + Echo of Eons + 4 lands -> Deterministic Echo spin leaving untapped Sea, 0 floating, storm=2
        TesGameState echoSea = new TesGameState();
        echoSea.library.addAll(deck.getMainDeck());
        echoSea.sideboard.addAll(deck.getSideboard());
        echoSea.stormCount = 0;
        echoSea.landDropsRemaining = 1;
        echoSea.hand.addAll(List.of(
                TesCard.UNDERGROUND_SEA, TesCard.LIONS_EYE_DIAMOND, TesCard.ECHO_OF_EONS,
                TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS, TesCard.TAIGA
        ));
        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation e2 = analyzer.evaluateOpeningHand(echoSea, noSpinSolver, rng);
        Assert.assertEquals(e2.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN);
        TesGameState post2 = e2.spinStates.get(0).postEchoTemplate;
        Assert.assertEquals(post2.landDropsRemaining, 0);
        Assert.assertEquals(post2.stormCount, 2);
        Assert.assertEquals(post2.blue, 0);
        Assert.assertEquals(post2.undergroundSeaUntapped + post2.scaldingTarnUntapped
                + post2.bloodstainedMireUntapped + post2.verdantCatacombsUntapped, 1);

        // 3. Badlands + Gamble + LED + 4 Hexing Squelchers -> Deterministic Echo spin leaving tapped Badlands, storm=3
        TesGameState gambleLed = new TesGameState();
        gambleLed.library.addAll(deck.getMainDeck());
        gambleLed.sideboard.addAll(deck.getSideboard());
        gambleLed.stormCount = 0;
        gambleLed.landDropsRemaining = 1;
        gambleLed.hand.addAll(List.of(
                TesCard.BADLANDS, TesCard.GAMBLE, TesCard.LIONS_EYE_DIAMOND,
                TesCard.HEXING_SQUELCHER, TesCard.HEXING_SQUELCHER, TesCard.HEXING_SQUELCHER, TesCard.HEXING_SQUELCHER
        ));
        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation e3 = analyzer.evaluateOpeningHand(gambleLed, noSpinSolver, rng);
        Assert.assertEquals(e3.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN);
        TesGameState post3 = e3.spinStates.get(0).postEchoTemplate;
        Assert.assertEquals(post3.badlandsTapped, 1);
        Assert.assertEquals(post3.landDropsRemaining, 0);
        Assert.assertEquals(post3.stormCount, 3);
        Assert.assertEquals(post3.blue, 0);
    }

    @Test
    public void testExiledImprintAndSimianSpiritGuideNotShuffledByEcho() {
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        Random rng = new Random(1L);
        TesEchoSolver noSpinSolver = new TesEchoSolver(rng, 0, 0);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        // Opening hand with Chrome Mox (imprinting Hexing Squelcher), Simian Spirit Guide (exiled for {R}),
        // LED, Echo of Eons, and 3 lands. Neither the imprinted Squelcher nor SSG may be shuffled back by Echo!
        TesGameState state = new TesGameState();
        state.library.addAll(List.of(
                TesCard.BURNING_WISH, TesCard.BESEECH_THE_MIRROR, TesCard.DARK_RITUAL,
                TesCard.LOTUS_PETAL, TesCard.MOX_OPAL, TesCard.TENDRILS_OF_AGONY,
                TesCard.GAEAS_WILL, TesCard.VEIL_OF_SUMMER
        ));
        state.sideboard.addAll(deck.getSideboard());
        state.stormCount = 0;
        state.landDropsRemaining = 1;
        state.hand.addAll(List.of(
                TesCard.CHROME_MOX,
                TesCard.HEXING_SQUELCHER,
                TesCard.SIMIAN_SPIRIT_GUIDE,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.ECHO_OF_EONS,
                TesCard.UNDERGROUND_SEA,
                TesCard.BADLANDS
        ));

        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation eval = analyzer.evaluateOpeningHand(state, noSpinSolver, rng);
        Assert.assertEquals(eval.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN);
        TesGameState postEcho = eval.spinStates.get(0).postEchoTemplate;

        Assert.assertTrue(postEcho.exile.contains(TesCard.HEXING_SQUELCHER),
                "Chrome Mox imprint card must stay in exile after Echo resolves");
        Assert.assertTrue(postEcho.exile.contains(TesCard.SIMIAN_SPIRIT_GUIDE),
                "Simian Spirit Guide must stay in exile after Echo resolves");
        Assert.assertTrue(postEcho.exile.contains(TesCard.ECHO_OF_EONS),
                "Flashed-back Echo of Eons must stay in exile");
        Assert.assertFalse(postEcho.library.contains(TesCard.HEXING_SQUELCHER),
                "Imprinted Hexing Squelcher must NOT be shuffled back into library");
        Assert.assertFalse(postEcho.library.contains(TesCard.SIMIAN_SPIRIT_GUIDE),
                "Exiled Simian Spirit Guide must NOT be shuffled back into library");
        Assert.assertEquals(postEcho.red, 1, "Simian Spirit Guide should leave {R} floating across Echo");
        Assert.assertEquals(postEcho.stormCount, 3,
                "Chrome Mox (1) + LED (2) + Echo (3); Simian Spirit Guide must NOT add storm");
    }

    @Test
    public void testSideboardEchoViaBurningWishAndPreEchoSpellbomb() {
        ParsedDeck base = TesDeckLoader.loadDefaultDeck();
        List<TesCard> sbWithEcho = new ArrayList<>(base.getSideboard());
        sbWithEcho.remove(TesCard.BOOMERANG_BASICS);
        sbWithEcho.add(TesCard.ECHO_OF_EONS);
        Random rng = new Random(1L);
        TesEchoSolver noSpinSolver = new TesEchoSolver(rng, 0, 0);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        // Opening hand: Badlands + Dark Ritual + Pyrite Spellbomb + Burning Wish + LED + 2 lands
        // Sea/Badlands(B)->Dark Ritual(BBB) + Spellbomb({1}, leaves BB) -> Wish({1}{R}? Badlands tapped so Wish uses Chrome/Petal if available);
        // Test simple Badlands(R) + Lotus Petal({1}) + Burning Wish + LED + Pyrite Spellbomb? Wait: if 2+ mana left -> deploys Spellbomb!
        TesGameState state = new TesGameState();
        state.library.addAll(base.getMainDeck());
        state.sideboard.addAll(sbWithEcho);
        state.stormCount = 0;
        state.landDropsRemaining = 1;
        state.hand.addAll(List.of(
                TesCard.BADLANDS,
                TesCard.DARK_RITUAL,
                TesCard.LOTUS_PETAL,
                TesCard.PYRITE_SPELLBOMB,
                TesCard.BURNING_WISH,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.HEXING_SQUELCHER
        ));

        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation eval = analyzer.evaluateOpeningHand(state, noSpinSolver, rng);
        Assert.assertEquals(eval.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                "Burning Wish + LED with Echo in sideboard should spin deterministically");
        TesGameState post = eval.spinStates.get(0).postEchoTemplate;
        Assert.assertTrue(post.exile.contains(TesCard.BURNING_WISH));
        Assert.assertTrue(post.exile.contains(TesCard.ECHO_OF_EONS));
        Assert.assertEquals(post.pyriteSpellbombs, 1,
                "With >=2 mana remaining pre-Echo, Pyrite Spellbomb should be deployed onto battlefield before LED crack");
    }

    @Test
    public void testGambleToRunehornHellkiteDeterministicRespinAndWin() {
        TesEchoSolver solver = new TesEchoSolver(new Random(7L));
        TesGameState state = new TesGameState();
        state.badlandsUntapped = 1;
        state.undergroundSeaUntapped = 1;
        state.landDropsRemaining = 0;
        // Tendrils only exists in graveyard: only Gaea's Will after graveyard-preserving Hellkite spin can cast it
        state.graveyard.addAll(List.of(TesCard.DARK_RITUAL, TesCard.TENDRILS_OF_AGONY));
        state.hand.addAll(List.of(
                TesCard.DARK_RITUAL,
                TesCard.GAMBLE,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.HEXING_SQUELCHER
        ));
        state.library.addAll(List.of(
                TesCard.GAEAS_WILL,
                TesCard.RUNEHORN_HELLKITE,
                TesCard.LOTUS_PETAL,
                TesCard.LOTUS_PETAL,
                TesCard.LOTUS_PETAL,
                TesCard.LOTUS_PETAL,
                TesCard.MOX_OPAL,
                TesCard.MOX_OPAL,
                TesCard.BESEECH_THE_MIRROR
        ));

        TesEchoSolver.SolveResult res = solver.solve(state);
        Assert.assertEquals(res.getWinProbability(), 1.0, 1e-9,
                "Gamble -> Runehorn Hellkite with LED should deterministically respin, keep GY for Gaea's Will, and win");
        Assert.assertEquals(res.getCategory(), TesEchoSolver.WinCategory.GAMBLE_LINE);
    }

    @Test
    public void testOpeningHandRunehornHellkitePlusLedSpinPreservesGraveyard() {
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        Random rng = new Random(1L);
        TesEchoSolver noSpinSolver = new TesEchoSolver(rng, 0, 0);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        TesGameState state = new TesGameState();
        List<TesCard> handCards = List.of(
                TesCard.UNDERGROUND_SEA,
                TesCard.DARK_RITUAL,
                TesCard.LOTUS_PETAL,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.RUNEHORN_HELLKITE,
                TesCard.BADLANDS,
                TesCard.SCALDING_TARN
        );
        List<TesCard> remainingLib = new ArrayList<>(deck.getMainDeck());
        for (TesCard c : handCards) {
            remainingLib.remove(c);
        }
        int origLibrarySize = remainingLib.size();
        state.library.addAll(remainingLib);
        state.sideboard.addAll(deck.getSideboard());
        state.landDropsRemaining = 1;
        state.hand.addAll(handCards);

        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation eval = analyzer.evaluateOpeningHand(state, noSpinSolver, rng);
        Assert.assertEquals(eval.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN,
                "Runehorn Hellkite + LED + Dark Ritual + Sea should spin deterministically on T1");

        TesGameState post = eval.spinStates.get(0).postEchoTemplate;
        Assert.assertTrue(post.exile.contains(TesCard.RUNEHORN_HELLKITE),
                "Runehorn Hellkite must be exiled from graveyard to pay activation cost");
        Assert.assertFalse(post.graveyard.contains(TesCard.RUNEHORN_HELLKITE));
        Assert.assertTrue(post.graveyard.contains(TesCard.DARK_RITUAL),
                "Runehorn Hellkite must NOT shuffle graveyard into library");
        Assert.assertTrue(post.graveyard.contains(TesCard.LIONS_EYE_DIAMOND));
        Assert.assertTrue(post.graveyard.contains(TesCard.BADLANDS));
        Assert.assertTrue(post.graveyard.contains(TesCard.SCALDING_TARN));
        Assert.assertEquals(post.lotusPetals, 1,
                "Sea + Dark Ritual + LED provides {5}{R} exact, preserving Lotus Petal on battlefield");
        Assert.assertEquals(post.library.size(), origLibrarySize,
                "Library size must stay unchanged because Hellkite does not shuffle hand/GY back in");
    }

    @Test
    public void testDoubleLedEchoFloatsOptimalManaAndGambleForExtraLed() {
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        Random rng = new Random(1L);
        TesEchoSolver noSpinSolver = new TesEchoSolver(rng, 0, 0);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        // 1. Tapped land played (0 land drops left) + 2 LED + Echo -> cracks both LEDs and floats RRU
        TesGameState tappedCase = new TesGameState();
        List<TesCard> handTapped = List.of(
                TesCard.RAUCOUS_THEATER,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.ECHO_OF_EONS,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER
        );
        List<TesCard> libTapped = new ArrayList<>(deck.getMainDeck());
        tappedCase.hand.addAll(handTapped);
        tappedCase.library.addAll(libTapped);
        tappedCase.sideboard.addAll(deck.getSideboard());
        tappedCase.landDropsRemaining = 1;
        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation evTapped =
                analyzer.evaluateOpeningHand(tappedCase, noSpinSolver, rng);
        Assert.assertEquals(evTapped.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN);
        TesGameState postTapped = evTapped.spinStates.get(0).postEchoTemplate;
        Assert.assertEquals(postTapped.lionsEyeDiamonds, 0, "2nd LED should be cracked before Echo resolves");
        Assert.assertEquals(postTapped.red, 2, "Double LED with landDrop=0 should leave {R}{R}{U}");
        Assert.assertEquals(postTapped.blue, 1);

        // 2. No land in opener (landDrop=1 remaining) + 2 LED + Echo -> cracks both LEDs and floats BBU
        TesGameState landDropCase = new TesGameState();
        landDropCase.hand.addAll(List.of(
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.ECHO_OF_EONS,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER,
                TesCard.VEIL_OF_SUMMER,
                TesCard.TENDRILS_OF_AGONY
        ));
        landDropCase.library.addAll(deck.getMainDeck());
        landDropCase.sideboard.addAll(deck.getSideboard());
        landDropCase.landDropsRemaining = 1;
        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation evLandDrop =
                analyzer.evaluateOpeningHand(landDropCase, noSpinSolver, rng);
        TesGameState postLandDrop = evLandDrop.spinStates.get(0).postEchoTemplate;
        Assert.assertEquals(postLandDrop.lionsEyeDiamonds, 0);
        Assert.assertEquals(postLandDrop.black, 2, "Double LED with landDrop=1 should leave {B}{B}{U}");
        Assert.assertEquals(postLandDrop.blue, 1);

        // 3. Echo + 1 LED + Gamble + Badlands + 3 dead cards -> Gamble -> Extra LED (4/5 RRU S=4, 1/5 0-float S=3)
        TesGameState upgradeCase = new TesGameState();
        upgradeCase.hand.addAll(List.of(
                TesCard.ECHO_OF_EONS,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.GAMBLE,
                TesCard.BADLANDS,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER
        ));
        upgradeCase.library.addAll(deck.getMainDeck());
        upgradeCase.library.remove(TesCard.LIONS_EYE_DIAMOND);
        upgradeCase.sideboard.addAll(deck.getSideboard());
        upgradeCase.landDropsRemaining = 1;
        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation evUpgrade =
                analyzer.evaluateOpeningHand(upgradeCase, noSpinSolver, rng);
        Assert.assertEquals(evUpgrade.outcomeType, TesOpeningHandEchoAnalyzer.OpeningOutcomeType.T1_DETERMINISTIC_ECHO_SPIN);
        Assert.assertEquals(evUpgrade.spinStates.size(), 2, "Should merge into 2-LED (4/5) and 1-LED (1/5) spin outcomes");

        TesOpeningHandEchoAnalyzer.RecordedSpinState twoLedOutcome = null;
        TesOpeningHandEchoAnalyzer.RecordedSpinState oneLedOutcome = null;
        for (TesOpeningHandEchoAnalyzer.RecordedSpinState rs : evUpgrade.spinStates) {
            if (rs.postEchoTemplate.red == 2 && rs.postEchoTemplate.blue == 1) {
                twoLedOutcome = rs;
            } else if (rs.postEchoTemplate.red == 0 && rs.postEchoTemplate.blue == 0) {
                oneLedOutcome = rs;
            }
        }
        Assert.assertNotNull(twoLedOutcome, "Expected (H-1)/H = 0.80 2-LED spin outcome leaving RRU");
        Assert.assertNotNull(oneLedOutcome, "Expected 1/H = 0.20 1-LED fallback spin outcome");
        Assert.assertEquals(twoLedOutcome.weight, 0.80, 1e-6);
        Assert.assertEquals(twoLedOutcome.postEchoTemplate.stormCount, 4);
        Assert.assertEquals(oneLedOutcome.weight, 0.20, 1e-6);
        Assert.assertEquals(oneLedOutcome.postEchoTemplate.stormCount, 3);
    }

    @Test
    public void testMalevolentRumbleCantripAndEldraziSpawn() {
        Assert.assertTrue(TesCard.MALEVOLENT_RUMBLE.isSorcery());
        Assert.assertFalse(TesCard.MALEVOLENT_RUMBLE.isPermanent());
        Assert.assertTrue(TesCard.MALEVOLENT_RUMBLE.isChromeMoxImprintable());
        Assert.assertEquals(TesCard.MALEVOLENT_RUMBLE.getColorMask(), MagicColor.GREEN);
        Assert.assertEquals(TesCard.MALEVOLENT_RUMBLE.getManaValue(), 2);

        TesEchoSolver solver = new TesEchoSolver(new Random(1L));

        // Case 1: Eldrazi Spawn provides Bargain fodder for Beseech -> Tendrils
        TesGameState bargainSpawn = new TesGameState();
        bargainSpawn.stormCount = 7; // +1 Rumble (8), +1 Lotus Petal (9), +1 Beseech (10), +1 Tendrils (11)
        bargainSpawn.green = 1;
        bargainSpawn.black = 3;
        bargainSpawn.colorless = 2; // {1}{G} for Rumble, {1}{B}{B}{B} for Beseech
        bargainSpawn.hand.addAll(List.of(TesCard.MALEVOLENT_RUMBLE, TesCard.BESEECH_THE_MIRROR));
        // Bottom to top: Tendrils, then top 4 = [Echo of Eons, Veil of Summer, Lotus Petal, Hexing Squelcher]
        bargainSpawn.library.addAll(List.of(
                TesCard.TENDRILS_OF_AGONY,
                TesCard.ECHO_OF_EONS,
                TesCard.VEIL_OF_SUMMER,
                TesCard.LOTUS_PETAL,
                TesCard.HEXING_SQUELCHER
        ));
        SolveResult res1 = solver.solve(bargainSpawn);
        Assert.assertEquals(res1.getWinProbability(), 1.0, 1e-9,
                "Malevolent Rumble should create Eldrazi Spawn for Beseech Bargain + pick Lotus Petal for storm");
        Assert.assertEquals(res1.getCategory(), WinCategory.CANTRIP_DRAW_LINE);

        // Case 2: Rumble bins Echo of Eons into graveyard and puts LED into hand -> Echo Flashback win
        TesGameState echoMill = new TesGameState();
        echoMill.stormCount = 6;
        echoMill.green = 1;
        echoMill.colorless = 1;
        echoMill.hand.add(TesCard.MALEVOLENT_RUMBLE);
        echoMill.library.addAll(List.of(
                TesCard.DARK_RITUAL,
                TesCard.DARK_RITUAL,
                TesCard.DARK_RITUAL,
                TesCard.LOTUS_PETAL,
                TesCard.LOTUS_PETAL,
                TesCard.BESEECH_THE_MIRROR,
                TesCard.TENDRILS_OF_AGONY,
                TesCard.ECHO_OF_EONS,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.HEXING_SQUELCHER,
                TesCard.VEIL_OF_SUMMER
        ));
        SolveResult res2 = solver.solve(echoMill);
        Assert.assertEquals(res2.getWinProbability(), 1.0, 1e-9,
                "Malevolent Rumble should mill Echo of Eons and put LED into hand to Flashback Echo");
    }

    @Test
    public void testMoxDiamondPlayedBeforeLandDrop() {
        Assert.assertTrue(TesCard.MOX_DIAMOND.isArtifact());
        Assert.assertTrue(TesCard.MOX_DIAMOND.isZeroManaArtifact());
        Assert.assertFalse(TesCard.MOX_DIAMOND.isChromeMoxImprintable());

        // Case 1: Mox Diamond + 1 Land + Beseech + Tendrils: Diamond discards the land,
        // gives {B} + Bargain fodder + storm, and wins deterministically!
        TesGameState state = new TesGameState();
        state.stormCount = 7; // +1 Diamond (8), +1 Beseech (9), +1 Tendrils (10)
        state.landDropsRemaining = 1;
        state.black = 2;
        state.colorless = 1; // Needs 1 more {B} from Mox Diamond + Bargain fodder from Mox Diamond
        state.hand.addAll(List.of(TesCard.MOX_DIAMOND, TesCard.TAIGA, TesCard.BESEECH_THE_MIRROR));
        state.library.add(TesCard.TENDRILS_OF_AGONY);

        TesEchoSolver solver = new TesEchoSolver(new Random(1L));
        SolveResult res = solver.solve(state);
        Assert.assertEquals(res.getWinProbability(), 1.0, 1e-9,
                "Mox Diamond should discard Taiga for {B} + Bargain fodder to cast Bargained Beseech -> Tendrils");

        // Case 2: Opening hand Echo + LED + Mox Diamond + Badlands plays Diamond over land, keeping LandDrop=1
        ParsedDeck deck = TesDeckLoader.loadDefaultDeck();
        Random rng = new Random(1L);
        TesEchoSolver noSpinSolver = new TesEchoSolver(rng, 0, 0);
        TesOpeningHandEchoAnalyzer analyzer = new TesOpeningHandEchoAnalyzer();

        TesGameState opening = new TesGameState();
        opening.hand.addAll(List.of(
                TesCard.ECHO_OF_EONS,
                TesCard.LIONS_EYE_DIAMOND,
                TesCard.MOX_DIAMOND,
                TesCard.BADLANDS,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER,
                TesCard.HEXING_SQUELCHER
        ));
        opening.library.addAll(deck.getMainDeck());
        opening.sideboard.addAll(deck.getSideboard());
        opening.landDropsRemaining = 1;

        TesOpeningHandEchoAnalyzer.SingleOpeningEvaluation ev =
                analyzer.evaluateOpeningHand(opening, noSpinSolver, rng);
        TesGameState post = ev.spinStates.get(0).postEchoTemplate;
        Assert.assertEquals(post.moxDiamondUntapped, 1, "Mox Diamond should be on board instead of Badlands");
        Assert.assertEquals(post.badlandsUntapped + post.badlandsTapped, 0);
        Assert.assertEquals(post.landDropsRemaining, 1, "Land drop must remain available after playing Mox Diamond");
    }
}
