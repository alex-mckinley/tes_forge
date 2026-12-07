package forge.game.sim.tes;

import forge.card.MagicColor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Compact, cloneable game state for post-Echo TES decision search.
 * Enforces MTG rules for Mox Opal (Legend Rule + Metalcraft), Chrome Mox (Imprint),
 * Bargain (Artifact/Enchantment sacrifice), Lion's Eye Diamond, Gaea's Will exile
 * replacement, Song of Creation triggers, and dual/fetch land mana.
 */
public final class TesGameState {

    public final List<TesCard> hand;
    public final List<TesCard> library;
    public final List<TesCard> graveyard;
    public final List<TesCard> exile;
    public final List<TesCard> sideboard;

    // Battlefield artifacts
    public int lotusPetals;
    public int lionsEyeDiamonds;
    public int moxOpalOnBoard; // 0 or 1 (Legend Rule)
    public boolean moxOpalTapped;
    public int moxDiamondUntapped;
    public int moxDiamondTapped;
    public final List<Byte> chromeMoxUntappedMasks; // 0 if unimprinted, else color mask
    public final List<Byte> chromeMoxTappedMasks;
    public int chromeMoxTappedCount;
    public int giantsBoulderUntapped;
    public int giantsBoulderTapped;
    public int pyriteSpellbombs;
    public int haywireMites;
    public int wishclawTalismans;
    public int mishrasBaubles;
    public int vexingBaubles;

    // Battlefield lands & enchantments
    public int undergroundSeaUntapped;
    public int undergroundSeaTapped;
    public int badlandsUntapped;
    public int badlandsTapped;
    public int taigaUntapped;
    public int taigaTapped;
    public int tropicalIslandUntapped;
    public int tropicalIslandTapped;
    public int volcanicIslandUntapped;
    public int volcanicIslandTapped;
    public int bayouUntapped;
    public int bayouTapped;
    public int urzasSagaUntapped;
    public int urzasSagaTapped;
    public int raucousTheaterUntapped;
    public int raucousTheaterTapped;
    public int scaldingTarnUntapped;
    public int bloodstainedMireUntapped;
    public int verdantCatacombsUntapped;
    public int pollutedDeltaUntapped;
    public int mistyRainforestUntapped;
    public int woodedFoothillsUntapped;
    public int boseijuUntapped;
    public int boseijuTapped;
    public int songOfCreationOnBoard;
    public int eldraziSpawnTokens;

    // Floating mana pool
    public int black;
    public int red;
    public int blue;
    public int green;
    public int colorless;
    public int anyMana;

    // Turn & game flags
    public int stormCount;
    public int landDropsRemaining;
    public int opponentLife;
    public boolean gaeaWillActive;
    public boolean deckedOut;

    public TesGameState() {
        this.hand = new ArrayList<>();
        this.library = new ArrayList<>();
        this.graveyard = new ArrayList<>();
        this.exile = new ArrayList<>();
        this.sideboard = new ArrayList<>();
        this.chromeMoxUntappedMasks = new ArrayList<>();
        this.chromeMoxTappedMasks = new ArrayList<>();
        this.opponentLife = 20;
    }

    private TesGameState(TesGameState other) {
        this.hand = new ArrayList<>(other.hand);
        this.library = new ArrayList<>(other.library);
        this.graveyard = new ArrayList<>(other.graveyard);
        this.exile = new ArrayList<>(other.exile);
        this.sideboard = new ArrayList<>(other.sideboard);

        this.lotusPetals = other.lotusPetals;
        this.lionsEyeDiamonds = other.lionsEyeDiamonds;
        this.moxOpalOnBoard = other.moxOpalOnBoard;
        this.moxOpalTapped = other.moxOpalTapped;
        this.moxDiamondUntapped = other.moxDiamondUntapped;
        this.moxDiamondTapped = other.moxDiamondTapped;
        this.chromeMoxUntappedMasks = new ArrayList<>(other.chromeMoxUntappedMasks);
        this.chromeMoxTappedMasks = new ArrayList<>(other.chromeMoxTappedMasks);
        this.chromeMoxTappedCount = other.chromeMoxTappedCount;
        this.giantsBoulderUntapped = other.giantsBoulderUntapped;
        this.giantsBoulderTapped = other.giantsBoulderTapped;
        this.pyriteSpellbombs = other.pyriteSpellbombs;
        this.haywireMites = other.haywireMites;
        this.wishclawTalismans = other.wishclawTalismans;
        this.mishrasBaubles = other.mishrasBaubles;
        this.vexingBaubles = other.vexingBaubles;

        this.undergroundSeaUntapped = other.undergroundSeaUntapped;
        this.undergroundSeaTapped = other.undergroundSeaTapped;
        this.badlandsUntapped = other.badlandsUntapped;
        this.badlandsTapped = other.badlandsTapped;
        this.taigaUntapped = other.taigaUntapped;
        this.taigaTapped = other.taigaTapped;
        this.tropicalIslandUntapped = other.tropicalIslandUntapped;
        this.tropicalIslandTapped = other.tropicalIslandTapped;
        this.volcanicIslandUntapped = other.volcanicIslandUntapped;
        this.volcanicIslandTapped = other.volcanicIslandTapped;
        this.bayouUntapped = other.bayouUntapped;
        this.bayouTapped = other.bayouTapped;
        this.urzasSagaUntapped = other.urzasSagaUntapped;
        this.urzasSagaTapped = other.urzasSagaTapped;
        this.raucousTheaterUntapped = other.raucousTheaterUntapped;
        this.raucousTheaterTapped = other.raucousTheaterTapped;
        this.scaldingTarnUntapped = other.scaldingTarnUntapped;
        this.bloodstainedMireUntapped = other.bloodstainedMireUntapped;
        this.verdantCatacombsUntapped = other.verdantCatacombsUntapped;
        this.pollutedDeltaUntapped = other.pollutedDeltaUntapped;
        this.mistyRainforestUntapped = other.mistyRainforestUntapped;
        this.woodedFoothillsUntapped = other.woodedFoothillsUntapped;
        this.boseijuUntapped = other.boseijuUntapped;
        this.boseijuTapped = other.boseijuTapped;
        this.songOfCreationOnBoard = other.songOfCreationOnBoard;
        this.eldraziSpawnTokens = other.eldraziSpawnTokens;

        this.black = other.black;
        this.red = other.red;
        this.blue = other.blue;
        this.green = other.green;
        this.colorless = other.colorless;
        this.anyMana = other.anyMana;

        this.stormCount = other.stormCount;
        this.landDropsRemaining = other.landDropsRemaining;
        this.opponentLife = other.opponentLife;
        this.gaeaWillActive = other.gaeaWillActive;
        this.deckedOut = other.deckedOut;
    }

    public TesGameState copy() {
        return new TesGameState(this);
    }

    public int getArtifactCount() {
        return lotusPetals
                + lionsEyeDiamonds
                + moxOpalOnBoard
                + moxDiamondUntapped
                + moxDiamondTapped
                + chromeMoxUntappedMasks.size()
                + chromeMoxTappedCount
                + giantsBoulderUntapped
                + giantsBoulderTapped
                + pyriteSpellbombs
                + haywireMites
                + wishclawTalismans
                + mishrasBaubles
                + vexingBaubles;
    }

    public boolean hasMetalcraft() {
        return getArtifactCount() >= 3;
    }

    public int getTotalFloatingMana() {
        return black + red + blue + green + colorless + anyMana;
    }

    public void addMana(byte color, int amount) {
        switch (color) {
            case MagicColor.BLACK -> black += amount;
            case MagicColor.RED -> red += amount;
            case MagicColor.BLUE -> blue += amount;
            case MagicColor.GREEN -> green += amount;
            default -> colorless += amount;
        }
    }

    public void moveToGraveyard(TesCard card) {
        if (gaeaWillActive) {
            exile.add(card);
        } else {
            graveyard.add(card);
        }
    }

    public boolean drawCards(int count) {
        for (int i = 0; i < count; i++) {
            if (library.isEmpty()) {
                deckedOut = true;
                return false;
            }
            hand.add(library.remove(library.size() - 1));
        }
        return true;
    }

    /**
     * Places a permanent onto the battlefield from outside hand (e.g. initial setup).
     * Does not increment storm or trigger ETB/cast triggers except Legend Rule on Mox Opal.
     */
    public void addInitialPermanent(TesCard card, boolean tapped) {
        switch (card) {
            case LOTUS_PETAL -> lotusPetals++;
            case LIONS_EYE_DIAMOND -> lionsEyeDiamonds++;
            case MOX_OPAL -> {
                if (moxOpalOnBoard == 1) {
                    graveyard.add(TesCard.MOX_OPAL);
                }
                moxOpalOnBoard = 1;
                moxOpalTapped = tapped;
            }
            case MOX_DIAMOND -> {
                if (tapped) moxDiamondTapped++; else moxDiamondUntapped++;
            }
            case CHROME_MOX -> {
                if (tapped) {
                    chromeMoxTappedCount++;
                    chromeMoxTappedMasks.add(MagicColor.COLORLESS);
                } else {
                    chromeMoxUntappedMasks.add(MagicColor.COLORLESS);
                }
            }
            case GIANTS_BOULDER -> {
                if (tapped) {
                    giantsBoulderTapped++;
                } else {
                    giantsBoulderUntapped++;
                }
            }
            case PYRITE_SPELLBOMB -> pyriteSpellbombs++;
            case HAYWIRE_MITE -> haywireMites++;
            case WISHCLAW_TALISMAN -> wishclawTalismans++;
            case MISHRAS_BAUBLE -> mishrasBaubles++;
            case VEXING_BAUBLE -> vexingBaubles++;
            case UNDERGROUND_SEA -> {
                if (tapped) undergroundSeaTapped++; else undergroundSeaUntapped++;
            }
            case BADLANDS -> {
                if (tapped) badlandsTapped++; else badlandsUntapped++;
            }
            case TAIGA -> {
                if (tapped) taigaTapped++; else taigaUntapped++;
            }
            case TROPICAL_ISLAND -> {
                if (tapped) tropicalIslandTapped++; else tropicalIslandUntapped++;
            }
            case VOLCANIC_ISLAND -> {
                if (tapped) volcanicIslandTapped++; else volcanicIslandUntapped++;
            }
            case BAYOU -> {
                if (tapped) bayouTapped++; else bayouUntapped++;
            }
            case URZAS_SAGA -> {
                if (tapped) urzasSagaTapped++; else urzasSagaUntapped++;
            }
            case RAUCOUS_THEATER -> {
                if (tapped) raucousTheaterTapped++; else raucousTheaterUntapped++;
            }
            case SCALDING_TARN -> scaldingTarnUntapped++;
            case BLOODSTAINED_MIRE -> bloodstainedMireUntapped++;
            case VERDANT_CATACOMBS -> verdantCatacombsUntapped++;
            case POLLUTED_DELTA -> pollutedDeltaUntapped++;
            case MISTY_RAINFOREST -> mistyRainforestUntapped++;
            case WOODED_FOOTHILLS -> woodedFoothillsUntapped++;
            case BOSEIJU_WHO_ENDURES -> {
                if (tapped) boseijuTapped++; else boseijuUntapped++;
            }
            case SONG_OF_CREATION -> songOfCreationOnBoard++;
            default -> throw new IllegalArgumentException("Unsupported permanent card: " + card);
        }
    }

    public void onSpellCastResolvedTriggers() {
        stormCount++;
        if (songOfCreationOnBoard > 0) {
            drawCards(2 * songOfCreationOnBoard);
        }
    }

    /**
     * If Mox Opal is currently untapped and Metalcraft is active, taps it for 1 mana
     * of any color BEFORE an artifact sacrifice drops artifact count (or before Legend Rule).
     */
    public void tapMoxOpalIfMetalcraftUntapped() {
        if (moxOpalOnBoard == 1 && !moxOpalTapped && hasMetalcraft()) {
            moxOpalTapped = true;
            anyMana++;
        }
    }

    /**
     * Casts a Mox Opal from hand (or graveyard if Gaea's Will active) onto the battlefield.
     * Respects Legend Rule SBA and taps an existing Metalcraft Mox Opal beforehand if needed.
     */
    public void castMoxOpal(boolean fromGraveyard) {
        removeCardFromZone(TesCard.MOX_OPAL, fromGraveyard);
        onSpellCastResolvedTriggers();
        if (moxOpalOnBoard == 1) {
            tapMoxOpalIfMetalcraftUntapped();
            moveToGraveyard(TesCard.MOX_OPAL);
        }
        moxOpalOnBoard = 1;
        moxOpalTapped = false;
    }

    /**
     * Casts Chrome Mox and optionally imprints a nonartifact, nonland colored card from hand.
     */
    public void castChromeMox(boolean fromGraveyard, TesCard imprintFromHand) {
        removeCardFromZone(TesCard.CHROME_MOX, fromGraveyard);
        onSpellCastResolvedTriggers();
        if (imprintFromHand != null) {
            if (!imprintFromHand.isChromeMoxImprintable()) {
                throw new IllegalArgumentException("Cannot imprint " + imprintFromHand + " on Chrome Mox");
            }
            if (!hand.remove(imprintFromHand)) {
                throw new IllegalStateException("Imprint card not in hand: " + imprintFromHand);
            }
            exile.add(imprintFromHand);
            chromeMoxUntappedMasks.add(imprintFromHand.getColorMask());
        } else {
            chromeMoxUntappedMasks.add(MagicColor.COLORLESS);
        }
    }

    public void castLotusPetal(boolean fromGraveyard) {
        removeCardFromZone(TesCard.LOTUS_PETAL, fromGraveyard);
        onSpellCastResolvedTriggers();
        lotusPetals++;
    }

    /**
     * Casts Mox Diamond and optionally discards a land card from hand.
     * If a land is discarded, Mox Diamond enters untapped; otherwise it goes to the graveyard.
     */
    public void castMoxDiamond(boolean fromGraveyard, TesCard discardLand) {
        removeCardFromZone(TesCard.MOX_DIAMOND, fromGraveyard);
        onSpellCastResolvedTriggers();
        if (discardLand != null) {
            if (!discardLand.isLand() || !hand.remove(discardLand)) {
                throw new IllegalArgumentException("Invalid Mox Diamond land discard: " + discardLand);
            }
            moveToGraveyard(discardLand);
            moxDiamondUntapped++;
        } else {
            moveToGraveyard(TesCard.MOX_DIAMOND);
        }
    }

    public static TesCard pickBestLandToDiscardForMoxDiamond(List<TesCard> hand) {
        List<TesCard> discardOrder = List.of(
                TesCard.RAUCOUS_THEATER,
                TesCard.BOSEIJU_WHO_ENDURES,
                TesCard.URZAS_SAGA,
                TesCard.TAIGA,
                TesCard.BAYOU,
                TesCard.TROPICAL_ISLAND,
                TesCard.VOLCANIC_ISLAND,
                TesCard.BADLANDS,
                TesCard.UNDERGROUND_SEA,
                TesCard.VERDANT_CATACOMBS,
                TesCard.BLOODSTAINED_MIRE,
                TesCard.SCALDING_TARN,
                TesCard.MISTY_RAINFOREST,
                TesCard.POLLUTED_DELTA,
                TesCard.WOODED_FOOTHILLS
        );
        for (TesCard candidate : discardOrder) {
            if (hand.contains(candidate)) {
                return candidate;
            }
        }
        for (TesCard c : hand) {
            if (c.isLand()) {
                return c;
            }
        }
        return null;
    }

    public void castLionsEyeDiamond(boolean fromGraveyard) {
        removeCardFromZone(TesCard.LIONS_EYE_DIAMOND, fromGraveyard);
        onSpellCastResolvedTriggers();
        lionsEyeDiamonds++;
    }

    /**
     * Simian Spirit Guide mana ability: exile from hand to add {R}.
     * Does not increment storm count or trigger Song of Creation, and stays
     * in exile across Echo of Eons.
     */
    public void exileSimianSpiritGuideFromHand() {
        if (!hand.remove(TesCard.SIMIAN_SPIRIT_GUIDE)) {
            throw new IllegalStateException("Expected Simian Spirit Guide in hand");
        }
        exile.add(TesCard.SIMIAN_SPIRIT_GUIDE);
        red++;
    }

    public void sacrificeLotusPetal(byte chosenColor) {
        if (lotusPetals <= 0) {
            throw new IllegalStateException("No Lotus Petal to sacrifice");
        }
        if (getArtifactCount() == 3) {
            tapMoxOpalIfMetalcraftUntapped();
        }
        lotusPetals--;
        moveToGraveyard(TesCard.LOTUS_PETAL);
        addMana(chosenColor, 1);
    }

    public void crackLionsEyeDiamond(byte chosenColor) {
        if (lionsEyeDiamonds <= 0) {
            throw new IllegalStateException("No Lion's Eye Diamond to sacrifice");
        }
        if (getArtifactCount() == 3) {
            tapMoxOpalIfMetalcraftUntapped();
        }
        lionsEyeDiamonds--;
        moveToGraveyard(TesCard.LIONS_EYE_DIAMOND);
        for (TesCard c : hand) {
            moveToGraveyard(c);
        }
        hand.clear();
        addMana(chosenColor, 3);
    }

    public boolean playLand(TesCard land, boolean fromGraveyard, Random rng) {
        if (landDropsRemaining <= 0 || !land.isLand()) {
            return false;
        }
        removeCardFromZone(land, fromGraveyard);
        landDropsRemaining--;
        switch (land) {
            case UNDERGROUND_SEA -> undergroundSeaUntapped++;
            case BADLANDS -> badlandsUntapped++;
            case TAIGA -> taigaUntapped++;
            case TROPICAL_ISLAND -> tropicalIslandUntapped++;
            case VOLCANIC_ISLAND -> volcanicIslandUntapped++;
            case BAYOU -> bayouUntapped++;
            case URZAS_SAGA -> urzasSagaUntapped++;
            case RAUCOUS_THEATER -> {
                raucousTheaterTapped++;
                surveilOne();
            }
            case SCALDING_TARN -> scaldingTarnUntapped++;
            case BLOODSTAINED_MIRE -> bloodstainedMireUntapped++;
            case VERDANT_CATACOMBS -> verdantCatacombsUntapped++;
            case POLLUTED_DELTA -> pollutedDeltaUntapped++;
            case MISTY_RAINFOREST -> mistyRainforestUntapped++;
            case WOODED_FOOTHILLS -> woodedFoothillsUntapped++;
            case BOSEIJU_WHO_ENDURES -> boseijuUntapped++;
            default -> {
                return false;
            }
        }
        return true;
    }

    public void surveilOne() {
        if (library.isEmpty()) {
            return;
        }
        TesCard top = library.get(library.size() - 1);
        // Bin uncastable graveyard pieces or surplus lands/spells that help Threshold/Gaea's Will
        if (top == TesCard.ECHO_OF_EONS || top == TesCard.RUNEHORN_HELLKITE || top == TesCard.HEXING_SQUELCHER) {
            library.remove(library.size() - 1);
            moveToGraveyard(top);
        }
    }

    /**
     * Scry 2 (Giant's Boulder ETB): moves dead draws (unusable lands, Squelcher, Veil,
     * Gaea's Will, Runehorn Hellkite) from the top two cards to the bottom of the library.
     */
    public void scryTwo() {
        int inspectCount = Math.min(2, library.size());
        if (inspectCount == 0) {
            return;
        }
        List<TesCard> keepTop = new ArrayList<>(2);
        List<TesCard> sendBottom = new ArrayList<>(2);
        for (int i = 0; i < inspectCount; i++) {
            TesCard top = library.remove(library.size() - 1);
            boolean dead = (top.isLand() && landDropsRemaining == 0)
                    || top == TesCard.HEXING_SQUELCHER
                    || top == TesCard.VEIL_OF_SUMMER
                    || top == TesCard.GAEAS_WILL
                    || top == TesCard.RUNEHORN_HELLKITE;
            if (dead) {
                sendBottom.add(top);
            } else {
                keepTop.add(top);
            }
        }
        for (TesCard c : sendBottom) {
            library.add(0, c);
        }
        for (int i = keepTop.size() - 1; i >= 0; i--) {
            library.add(keepTop.get(i));
        }
    }

    public boolean hasBargainFodder(boolean allowSongOfCreation, boolean allowPetals, boolean allowLed) {
        if (urzasSagaTapped > 0 || urzasSagaUntapped > 0) return true;
        if (chromeMoxTappedCount > 0 || !chromeMoxUntappedMasks.isEmpty()) return true;
        if (moxOpalOnBoard > 0) return true;
        if (moxDiamondTapped > 0 || moxDiamondUntapped > 0) return true;
        if (giantsBoulderTapped > 0 || giantsBoulderUntapped > 0) return true;
        if (pyriteSpellbombs > 0 || haywireMites > 0 || wishclawTalismans > 0 || mishrasBaubles > 0 || vexingBaubles > 0
                || eldraziSpawnTokens > 0) {
            return true;
        }
        if (allowSongOfCreation && songOfCreationOnBoard > 0) return true;
        if (allowPetals && lotusPetals > 0) return true;
        if (allowLed && lionsEyeDiamonds > 0) return true;
        return false;
    }

    /**
     * Sacrifices the lowest-opportunity-cost Bargain permanent (artifact or enchantment).
     * Taps Mox Opal / Urza's Saga / Chrome Mox for mana first if doing so preserves mana.
     */
    public boolean sacrificeBestBargainFodder(boolean allowSongOfCreation, boolean allowPetals, boolean allowLed) {
        if (eldraziSpawnTokens > 0) {
            eldraziSpawnTokens--;
            return true;
        }
        if (chromeMoxTappedCount > 0) {
            chromeMoxTappedCount--;
            if (!chromeMoxTappedMasks.isEmpty()) {
                chromeMoxTappedMasks.remove(chromeMoxTappedMasks.size() - 1);
            }
            moveToGraveyard(TesCard.CHROME_MOX);
            return true;
        }
        if (moxOpalOnBoard > 0 && moxOpalTapped) {
            moxOpalOnBoard = 0;
            moxOpalTapped = false;
            moveToGraveyard(TesCard.MOX_OPAL);
            return true;
        }
        if (moxDiamondTapped > 0) {
            moxDiamondTapped--;
            moveToGraveyard(TesCard.MOX_DIAMOND);
            return true;
        }
        if (urzasSagaTapped > 0) {
            urzasSagaTapped--;
            moveToGraveyard(TesCard.URZAS_SAGA);
            return true;
        }
        if (giantsBoulderTapped > 0) {
            giantsBoulderTapped--;
            moveToGraveyard(TesCard.GIANTS_BOULDER);
            return true;
        }
        // Unimprinted Chrome Mox
        int unimprintedIdx = chromeMoxUntappedMasks.indexOf(MagicColor.COLORLESS);
        if (unimprintedIdx >= 0) {
            if (getArtifactCount() == 3) {
                tapMoxOpalIfMetalcraftUntapped();
            }
            chromeMoxUntappedMasks.remove(unimprintedIdx);
            moveToGraveyard(TesCard.CHROME_MOX);
            return true;
        }
        if (mishrasBaubles > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            mishrasBaubles--;
            moveToGraveyard(TesCard.MISHRAS_BAUBLE);
            return true;
        }
        if (vexingBaubles > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            vexingBaubles--;
            moveToGraveyard(TesCard.VEXING_BAUBLE);
            return true;
        }
        if (giantsBoulderUntapped > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            giantsBoulderUntapped--;
            moveToGraveyard(TesCard.GIANTS_BOULDER);
            return true;
        }
        if (haywireMites > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            haywireMites--;
            moveToGraveyard(TesCard.HAYWIRE_MITE);
            return true;
        }
        if (pyriteSpellbombs > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            pyriteSpellbombs--;
            moveToGraveyard(TesCard.PYRITE_SPELLBOMB);
            return true;
        }
        if (urzasSagaUntapped > 0) {
            urzasSagaUntapped--;
            colorless++; // Tap for {C} before sacrificing
            moveToGraveyard(TesCard.URZAS_SAGA);
            return true;
        }
        if (allowSongOfCreation && songOfCreationOnBoard > 0) {
            songOfCreationOnBoard--;
            moveToGraveyard(TesCard.SONG_OF_CREATION);
            return true;
        }
        if (moxOpalOnBoard > 0) {
            tapMoxOpalIfMetalcraftUntapped();
            moxOpalOnBoard = 0;
            moxOpalTapped = false;
            moveToGraveyard(TesCard.MOX_OPAL);
            return true;
        }
        if (moxDiamondUntapped > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            moxDiamondUntapped--;
            anyMana++;
            moveToGraveyard(TesCard.MOX_DIAMOND);
            return true;
        }
        if (!chromeMoxUntappedMasks.isEmpty()) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            byte mask = chromeMoxUntappedMasks.remove(chromeMoxUntappedMasks.size() - 1);
            addFirstColorFromMask(mask);
            moveToGraveyard(TesCard.CHROME_MOX);
            return true;
        }
        if (wishclawTalismans > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            wishclawTalismans--;
            moveToGraveyard(TesCard.WISHCLAW_TALISMAN);
            return true;
        }
        if (allowPetals && lotusPetals > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            lotusPetals--;
            moveToGraveyard(TesCard.LOTUS_PETAL);
            return true;
        }
        if (allowLed && lionsEyeDiamonds > 0) {
            if (getArtifactCount() == 3) tapMoxOpalIfMetalcraftUntapped();
            lionsEyeDiamonds--;
            moveToGraveyard(TesCard.LIONS_EYE_DIAMOND);
            return true;
        }
        return false;
    }

    private void addFirstColorFromMask(byte mask) {
        if ((mask & MagicColor.BLACK) != 0) black++;
        else if ((mask & MagicColor.RED) != 0) red++;
        else if ((mask & MagicColor.BLUE) != 0) blue++;
        else if ((mask & MagicColor.GREEN) != 0) green++;
        else if ((mask & MagicColor.WHITE) != 0) anyMana++;
    }

    public boolean canPay(int reqB, int reqR, int reqU, int reqG, int reqGeneric,
                          boolean allowSacrificePetals, boolean allowFetchlands) {
        TesGameState probe = this.copy();
        return probe.tryPay(reqB, reqR, reqU, reqG, reqGeneric, allowSacrificePetals, allowFetchlands);
    }

    /**
     * Exact mana payment solver: attempts to pay colored pips and generic cost using floating
     * mana, untapped lands, Chrome Moxes, Metalcraft Mox Opal, fetchlands (if allowed),
     * and Lotus Petals (if allowed). Mutates this state on success; leaves indeterminate on failure
     * (callers should check {@link #canPay} or work on a copy if failure must roll back).
     */
    public boolean tryPay(int reqB, int reqR, int reqU, int reqG, int reqGeneric,
                          boolean allowSacrificePetals, boolean allowFetchlands) {
        // 1. Spend specific floating colors directly up to need
        int useB = Math.min(black, reqB);
        black -= useB;
        reqB -= useB;

        int useR = Math.min(red, reqR);
        red -= useR;
        reqR -= useR;

        int useU = Math.min(blue, reqU);
        blue -= useU;
        reqU -= useU;

        int useG = Math.min(green, reqG);
        green -= useG;
        reqG -= useG;

        // 2. Recursively match remaining colored pips with flexible sources
        if (!payRemainingColoredPips(reqB, reqR, reqU, reqG, allowSacrificePetals, allowFetchlands)) {
            return false;
        }

        // 3. Pay generic cost from remaining floating mana and untapped board sources
        int remGeneric = reqGeneric;
        remGeneric = drainPoolForGeneric(remGeneric);
        if (remGeneric <= 0) return true;

        if (urzasSagaUntapped > 0) {
            int take = Math.min(urzasSagaUntapped, remGeneric);
            urzasSagaUntapped -= take;
            urzasSagaTapped += take;
            remGeneric -= take;
            if (remGeneric <= 0) return true;
        }
        if (eldraziSpawnTokens > 0) {
            int take = Math.min(eldraziSpawnTokens, remGeneric);
            eldraziSpawnTokens -= take;
            remGeneric -= take;
            if (remGeneric <= 0) return true;
        }
        if (moxOpalOnBoard == 1 && !moxOpalTapped && hasMetalcraft()) {
            moxOpalTapped = true;
            remGeneric--;
            if (remGeneric <= 0) return true;
        }
        if (moxDiamondUntapped > 0) {
            int take = Math.min(moxDiamondUntapped, remGeneric);
            moxDiamondUntapped -= take;
            moxDiamondTapped += take;
            remGeneric -= take;
            if (remGeneric <= 0) return true;
        }
        // Tap single-color / multi-color Chrome Moxes that still have color
        for (int i = chromeMoxUntappedMasks.size() - 1; i >= 0 && remGeneric > 0; i--) {
            if (chromeMoxUntappedMasks.get(i) != MagicColor.COLORLESS) {
                byte tappedMask = chromeMoxUntappedMasks.remove(i);
                chromeMoxTappedMasks.add(tappedMask);
                chromeMoxTappedCount++;
                remGeneric--;
            }
        }
        if (remGeneric <= 0) return true;

        remGeneric = tapLandsForGeneric(remGeneric);
        if (remGeneric <= 0) return true;

        if (allowFetchlands) {
            while (remGeneric > 0 && crackAnyFetchlandForGeneric()) {
                remGeneric--;
            }
            if (remGeneric <= 0) return true;
        }

        if (allowSacrificePetals) {
            while (remGeneric > 0 && lotusPetals > 0) {
                sacrificeLotusPetal(MagicColor.BLACK);
                remGeneric = drainPoolForGeneric(remGeneric);
            }
        }

        return remGeneric <= 0;
    }

    private int drainPoolForGeneric(int remGeneric) {
        if (remGeneric <= 0) return 0;
        int take = Math.min(colorless, remGeneric);
        colorless -= take;
        remGeneric -= take;

        take = Math.min(green, remGeneric);
        green -= take;
        remGeneric -= take;

        take = Math.min(blue, remGeneric);
        blue -= take;
        remGeneric -= take;

        take = Math.min(red, remGeneric);
        red -= take;
        remGeneric -= take;

        take = Math.min(black, remGeneric);
        black -= take;
        remGeneric -= take;

        take = Math.min(anyMana, remGeneric);
        anyMana -= take;
        remGeneric -= take;
        return remGeneric;
    }

    private int tapLandsForGeneric(int remGeneric) {
        while (remGeneric > 0 && raucousTheaterUntapped > 0) { raucousTheaterUntapped--; raucousTheaterTapped++; remGeneric--; }
        while (remGeneric > 0 && boseijuUntapped > 0) { boseijuUntapped--; boseijuTapped++; remGeneric--; }
        while (remGeneric > 0 && taigaUntapped > 0) { taigaUntapped--; taigaTapped++; remGeneric--; }
        while (remGeneric > 0 && tropicalIslandUntapped > 0) { tropicalIslandUntapped--; tropicalIslandTapped++; remGeneric--; }
        while (remGeneric > 0 && volcanicIslandUntapped > 0) { volcanicIslandUntapped--; volcanicIslandTapped++; remGeneric--; }
        while (remGeneric > 0 && bayouUntapped > 0) { bayouUntapped--; bayouTapped++; remGeneric--; }
        while (remGeneric > 0 && undergroundSeaUntapped > 0) { undergroundSeaUntapped--; undergroundSeaTapped++; remGeneric--; }
        while (remGeneric > 0 && badlandsUntapped > 0) { badlandsUntapped--; badlandsTapped++; remGeneric--; }
        return remGeneric;
    }

    private boolean payRemainingColoredPips(int reqB, int reqR, int reqU, int reqG,
                                            boolean allowSacrificePetals, boolean allowFetchlands) {
        if (reqB == 0 && reqR == 0 && reqU == 0 && reqG == 0) {
            return true;
        }
        // Pick most constrained color next
        byte targetColor = pickNextColor(reqB, reqR, reqU, reqG);
        int nextB = reqB - (targetColor == MagicColor.BLACK ? 1 : 0);
        int nextR = reqR - (targetColor == MagicColor.RED ? 1 : 0);
        int nextU = reqU - (targetColor == MagicColor.BLUE ? 1 : 0);
        int nextG = reqG - (targetColor == MagicColor.GREEN ? 1 : 0);

        // Try untapped lands producing targetColor
        List<LandSource> landCandidates = getUntappedLandsProducing(targetColor);
        for (LandSource src : landCandidates) {
            TesGameState branch = this.copy();
            branch.tapLandSource(src);
            if (branch.payRemainingColoredPips(nextB, nextR, nextU, nextG, allowSacrificePetals, allowFetchlands)) {
                copyStateFrom(branch);
                return true;
            }
        }

        // Try all distinct Chrome Mox masks that cover targetColor
        int triedMasks = 0;
        for (int i = 0; i < chromeMoxUntappedMasks.size(); i++) {
            byte mask = chromeMoxUntappedMasks.get(i);
            if ((mask & targetColor) != 0) {
                int bit = 1 << (mask & 0x1F);
                if ((triedMasks & bit) != 0) continue;
                triedMasks |= bit;
                TesGameState branch = this.copy();
                byte tappedMask = branch.chromeMoxUntappedMasks.remove(i);
                branch.chromeMoxTappedMasks.add(tappedMask);
                branch.chromeMoxTappedCount++;
                if (branch.payRemainingColoredPips(nextB, nextR, nextU, nextG, allowSacrificePetals, allowFetchlands)) {
                    copyStateFrom(branch);
                    return true;
                }
            }
        }

        // Try cracking a fetchland for an untapped dual producing targetColor
        if (allowFetchlands) {
            for (FetchSource fetch : getAvailableFetchesForColor(targetColor)) {
                TesGameState branch = this.copy();
                if (branch.crackFetchlandForDual(fetch.fetchCard, fetch.dualCard)) {
                    branch.tapSpecificUntappedDual(fetch.dualCard);
                    if (branch.payRemainingColoredPips(nextB, nextR, nextU, nextG, allowSacrificePetals, true)) {
                        copyStateFrom(branch);
                        return true;
                    }
                }
            }
        }

        // Try untapped Metalcraft Mox Opal
        if (moxOpalOnBoard == 1 && !moxOpalTapped && hasMetalcraft()) {
            TesGameState branch = this.copy();
            branch.moxOpalTapped = true;
            if (branch.payRemainingColoredPips(nextB, nextR, nextU, nextG, allowSacrificePetals, allowFetchlands)) {
                copyStateFrom(branch);
                return true;
            }
        }

        // Try untapped Mox Diamond
        if (moxDiamondUntapped > 0) {
            TesGameState branch = this.copy();
            branch.moxDiamondUntapped--;
            branch.moxDiamondTapped++;
            if (branch.payRemainingColoredPips(nextB, nextR, nextU, nextG, allowSacrificePetals, allowFetchlands)) {
                copyStateFrom(branch);
                return true;
            }
        }

        // Try floating anyMana
        if (anyMana > 0) {
            anyMana--;
            if (payRemainingColoredPips(nextB, nextR, nextU, nextG, allowSacrificePetals, allowFetchlands)) {
                return true;
            }
            anyMana++;
        }

        // Try Lotus Petal sacrifice
        if (allowSacrificePetals && lotusPetals > 0) {
            TesGameState branch = this.copy();
            branch.sacrificeLotusPetal(targetColor);
            // sacrificeLotusPetal added 1 to targetColor
            branch.addMana(targetColor, -1);
            if (branch.payRemainingColoredPips(nextB, nextR, nextU, nextG, true, allowFetchlands)) {
                copyStateFrom(branch);
                return true;
            }
        }

        // Finally try Giant's Boulder mana filter: {1}, {T} -> 1 mana of targetColor
        if (giantsBoulderUntapped > 0 && canFilterWithBoulder()) {
            TesGameState branch = this.copy();
            if (branch.filterManaWithBoulder(targetColor, allowSacrificePetals, allowFetchlands)) {
                branch.addMana(targetColor, -1);
                if (branch.payRemainingColoredPips(nextB, nextR, nextU, nextG, allowSacrificePetals, allowFetchlands)) {
                    copyStateFrom(branch);
                    return true;
                }
            }
        }

        return false;
    }

    private boolean canFilterWithBoulder() {
        return getTotalFloatingMana() > 0 || urzasSagaUntapped > 0
                || undergroundSeaUntapped > 0 || badlandsUntapped > 0 || taigaUntapped > 0
                || tropicalIslandUntapped > 0 || volcanicIslandUntapped > 0 || bayouUntapped > 0
                || boseijuUntapped > 0 || !chromeMoxUntappedMasks.isEmpty();
    }

    private boolean filterManaWithBoulder(byte targetColor, boolean allowSacrificePetals, boolean allowFetchlands) {
        if (giantsBoulderUntapped <= 0) return false;
        giantsBoulderUntapped--;
        giantsBoulderTapped++;
        if (tryPay(0, 0, 0, 0, 1, allowSacrificePetals, allowFetchlands)) {
            addMana(targetColor, 1);
            return true;
        }
        giantsBoulderUntapped++;
        giantsBoulderTapped--;
        return false;
    }

    private byte pickNextColor(int reqB, int reqR, int reqU, int reqG) {
        if (reqU > 0) return MagicColor.BLUE;
        if (reqG > 0) return MagicColor.GREEN;
        if (reqR > 0) return MagicColor.RED;
        return MagicColor.BLACK;
    }

    private enum LandSource {
        UNDERGROUND_SEA, BADLANDS, TAIGA, TROPICAL_ISLAND, VOLCANIC_ISLAND, BAYOU, RAUCOUS_THEATER, BOSEIJU
    }

    private List<LandSource> getUntappedLandsProducing(byte color) {
        List<LandSource> list = new ArrayList<>(4);
        switch (color) {
            case MagicColor.BLACK -> {
                if (raucousTheaterUntapped > 0) list.add(LandSource.RAUCOUS_THEATER);
                boolean preserveSeaForEcho = graveyard.contains(TesCard.ECHO_OF_EONS) && lionsEyeDiamonds == 0;
                if (preserveSeaForEcho) {
                    if (badlandsUntapped > 0) list.add(LandSource.BADLANDS);
                    if (undergroundSeaUntapped > 0) list.add(LandSource.UNDERGROUND_SEA);
                } else {
                    if (undergroundSeaUntapped > 0) list.add(LandSource.UNDERGROUND_SEA);
                    if (bayouUntapped > 0) list.add(LandSource.BAYOU);
                    if (badlandsUntapped > 0) list.add(LandSource.BADLANDS);
                }
                if (preserveSeaForEcho && bayouUntapped > 0) list.add(LandSource.BAYOU);
            }
            case MagicColor.RED -> {
                if (taigaUntapped > 0) list.add(LandSource.TAIGA);
                if (badlandsUntapped > 0) list.add(LandSource.BADLANDS);
                if (volcanicIslandUntapped > 0) list.add(LandSource.VOLCANIC_ISLAND);
                if (raucousTheaterUntapped > 0) list.add(LandSource.RAUCOUS_THEATER);
            }
            case MagicColor.BLUE -> {
                if (undergroundSeaUntapped > 0) list.add(LandSource.UNDERGROUND_SEA);
                if (tropicalIslandUntapped > 0) list.add(LandSource.TROPICAL_ISLAND);
                if (volcanicIslandUntapped > 0) list.add(LandSource.VOLCANIC_ISLAND);
            }
            case MagicColor.GREEN -> {
                if (boseijuUntapped > 0) list.add(LandSource.BOSEIJU);
                if (taigaUntapped > 0) list.add(LandSource.TAIGA);
                if (tropicalIslandUntapped > 0) list.add(LandSource.TROPICAL_ISLAND);
                if (bayouUntapped > 0) list.add(LandSource.BAYOU);
            }
            default -> { }
        }
        return list;
    }

    private void tapLandSource(LandSource src) {
        switch (src) {
            case UNDERGROUND_SEA -> { undergroundSeaUntapped--; undergroundSeaTapped++; }
            case BADLANDS -> { badlandsUntapped--; badlandsTapped++; }
            case TAIGA -> { taigaUntapped--; taigaTapped++; }
            case TROPICAL_ISLAND -> { tropicalIslandUntapped--; tropicalIslandTapped++; }
            case VOLCANIC_ISLAND -> { volcanicIslandUntapped--; volcanicIslandTapped++; }
            case BAYOU -> { bayouUntapped--; bayouTapped++; }
            case RAUCOUS_THEATER -> { raucousTheaterUntapped--; raucousTheaterTapped++; }
            case BOSEIJU -> { boseijuUntapped--; boseijuTapped++; }
        }
    }

    private void tapSpecificUntappedDual(TesCard dual) {
        switch (dual) {
            case UNDERGROUND_SEA -> { undergroundSeaUntapped--; undergroundSeaTapped++; }
            case BADLANDS -> { badlandsUntapped--; badlandsTapped++; }
            case TAIGA -> { taigaUntapped--; taigaTapped++; }
            case TROPICAL_ISLAND -> { tropicalIslandUntapped--; tropicalIslandTapped++; }
            case VOLCANIC_ISLAND -> { volcanicIslandUntapped--; volcanicIslandTapped++; }
            case BAYOU -> { bayouUntapped--; bayouTapped++; }
            default -> { }
        }
    }

    private static final class FetchSource {
        final TesCard fetchCard;
        final TesCard dualCard;

        FetchSource(TesCard fetchCard, TesCard dualCard) {
            this.fetchCard = fetchCard;
            this.dualCard = dualCard;
        }
    }

    private List<FetchSource> getAvailableFetchesForColor(byte color) {
        List<FetchSource> result = new ArrayList<>();
        List<TesCard> preferredDuals = switch (color) {
            case MagicColor.BLACK -> List.of(TesCard.UNDERGROUND_SEA, TesCard.BADLANDS, TesCard.BAYOU);
            case MagicColor.RED -> List.of(TesCard.BADLANDS, TesCard.TAIGA, TesCard.VOLCANIC_ISLAND);
            case MagicColor.BLUE -> List.of(TesCard.UNDERGROUND_SEA, TesCard.VOLCANIC_ISLAND, TesCard.TROPICAL_ISLAND);
            case MagicColor.GREEN -> List.of(TesCard.TAIGA, TesCard.TROPICAL_ISLAND, TesCard.BAYOU);
            default -> List.of();
        };
        for (TesCard dual : preferredDuals) {
            if (!library.contains(dual)) continue;
            if (scaldingTarnUntapped > 0 && canFetch(TesCard.SCALDING_TARN, dual)) {
                result.add(new FetchSource(TesCard.SCALDING_TARN, dual));
            }
            if (bloodstainedMireUntapped > 0 && canFetch(TesCard.BLOODSTAINED_MIRE, dual)) {
                result.add(new FetchSource(TesCard.BLOODSTAINED_MIRE, dual));
            }
            if (verdantCatacombsUntapped > 0 && canFetch(TesCard.VERDANT_CATACOMBS, dual)) {
                result.add(new FetchSource(TesCard.VERDANT_CATACOMBS, dual));
            }
            if (pollutedDeltaUntapped > 0 && canFetch(TesCard.POLLUTED_DELTA, dual)) {
                result.add(new FetchSource(TesCard.POLLUTED_DELTA, dual));
            }
            if (mistyRainforestUntapped > 0 && canFetch(TesCard.MISTY_RAINFOREST, dual)) {
                result.add(new FetchSource(TesCard.MISTY_RAINFOREST, dual));
            }
            if (woodedFoothillsUntapped > 0 && canFetch(TesCard.WOODED_FOOTHILLS, dual)) {
                result.add(new FetchSource(TesCard.WOODED_FOOTHILLS, dual));
            }
        }
        return result;
    }

    public static boolean canFetch(TesCard fetch, TesCard target) {
        boolean isIsland = target == TesCard.UNDERGROUND_SEA || target == TesCard.TROPICAL_ISLAND || target == TesCard.VOLCANIC_ISLAND;
        boolean isSwamp = target == TesCard.UNDERGROUND_SEA || target == TesCard.BADLANDS || target == TesCard.BAYOU || target == TesCard.RAUCOUS_THEATER;
        boolean isMountain = target == TesCard.BADLANDS || target == TesCard.TAIGA || target == TesCard.VOLCANIC_ISLAND || target == TesCard.RAUCOUS_THEATER;
        boolean isForest = target == TesCard.TAIGA || target == TesCard.TROPICAL_ISLAND || target == TesCard.BAYOU;
        return switch (fetch) {
            case SCALDING_TARN -> isIsland || isMountain;
            case BLOODSTAINED_MIRE -> isSwamp || isMountain;
            case VERDANT_CATACOMBS -> isSwamp || isForest;
            case POLLUTED_DELTA -> isIsland || isSwamp;
            case MISTY_RAINFOREST -> isForest || isIsland;
            case WOODED_FOOTHILLS -> isMountain || isForest;
            default -> false;
        };
    }

    public boolean crackFetchlandForDual(TesCard fetch, TesCard dual) {
        if (!library.contains(dual) || !canFetch(fetch, dual)) {
            return false;
        }
        switch (fetch) {
            case SCALDING_TARN -> { if (scaldingTarnUntapped <= 0) return false; scaldingTarnUntapped--; }
            case BLOODSTAINED_MIRE -> { if (bloodstainedMireUntapped <= 0) return false; bloodstainedMireUntapped--; }
            case VERDANT_CATACOMBS -> { if (verdantCatacombsUntapped <= 0) return false; verdantCatacombsUntapped--; }
            case POLLUTED_DELTA -> { if (pollutedDeltaUntapped <= 0) return false; pollutedDeltaUntapped--; }
            case MISTY_RAINFOREST -> { if (mistyRainforestUntapped <= 0) return false; mistyRainforestUntapped--; }
            case WOODED_FOOTHILLS -> { if (woodedFoothillsUntapped <= 0) return false; woodedFoothillsUntapped--; }
            default -> { return false; }
        }
        moveToGraveyard(fetch);
        library.remove(dual);
        switch (dual) {
            case UNDERGROUND_SEA -> undergroundSeaUntapped++;
            case BADLANDS -> badlandsUntapped++;
            case TAIGA -> taigaUntapped++;
            case TROPICAL_ISLAND -> tropicalIslandUntapped++;
            case VOLCANIC_ISLAND -> volcanicIslandUntapped++;
            case BAYOU -> bayouUntapped++;
            case RAUCOUS_THEATER -> {
                raucousTheaterTapped++;
                surveilOne();
            }
            default -> { return false; }
        }
        return true;
    }

    private boolean crackAnyFetchlandForGeneric() {
        List<TesCard> duals = List.of(
                TesCard.UNDERGROUND_SEA, TesCard.BADLANDS, TesCard.TAIGA,
                TesCard.VOLCANIC_ISLAND, TesCard.TROPICAL_ISLAND, TesCard.BAYOU);
        List<TesCard> fetches = List.of(
                TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE, TesCard.VERDANT_CATACOMBS,
                TesCard.POLLUTED_DELTA, TesCard.MISTY_RAINFOREST, TesCard.WOODED_FOOTHILLS);
        for (TesCard fetch : fetches) {
            if (getUntappedFetchCount(fetch) <= 0) continue;
            for (TesCard dual : duals) {
                if (library.contains(dual) && canFetch(fetch, dual)) {
                    crackFetchlandForDual(fetch, dual);
                    tapSpecificUntappedDual(dual);
                    return true;
                }
            }
        }
        return false;
    }

    public int getUntappedFetchCount(TesCard fetch) {
        return switch (fetch) {
            case SCALDING_TARN -> scaldingTarnUntapped;
            case BLOODSTAINED_MIRE -> bloodstainedMireUntapped;
            case VERDANT_CATACOMBS -> verdantCatacombsUntapped;
            case POLLUTED_DELTA -> pollutedDeltaUntapped;
            case MISTY_RAINFOREST -> mistyRainforestUntapped;
            case WOODED_FOOTHILLS -> woodedFoothillsUntapped;
            default -> 0;
        };
    }

    public boolean hasAnyFetchableUntappedDualInLibrary() {
        for (TesCard fetch : List.of(TesCard.SCALDING_TARN, TesCard.BLOODSTAINED_MIRE,
                TesCard.VERDANT_CATACOMBS, TesCard.POLLUTED_DELTA, TesCard.MISTY_RAINFOREST,
                TesCard.WOODED_FOOTHILLS)) {
            if (getUntappedFetchCount(fetch) <= 0) continue;
            for (TesCard dual : List.of(TesCard.UNDERGROUND_SEA, TesCard.BADLANDS, TesCard.TAIGA,
                    TesCard.VOLCANIC_ISLAND, TesCard.TROPICAL_ISLAND, TesCard.BAYOU)) {
                if (library.contains(dual) && canFetch(fetch, dual)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Converts any floating {@code anyMana} into a concrete color before crossing
     * a random-draw boundary (Echo of Eons / Gamble / Song draw).
     */
    public void commitAnyManaToColor(byte color) {
        if (anyMana > 0) {
            addMana(color, anyMana);
            anyMana = 0;
        }
    }

    public void shuffleHandAndGraveyardIntoLibrary(Random rng) {
        library.addAll(hand);
        library.addAll(graveyard);
        hand.clear();
        graveyard.clear();
        Collections.shuffle(library, rng);
    }

    public void removeCardFromZone(TesCard card, boolean fromGraveyard) {
        List<TesCard> zone = fromGraveyard ? graveyard : hand;
        if (!zone.remove(card)) {
            throw new IllegalStateException("Expected " + card + " in " + (fromGraveyard ? "graveyard" : "hand"));
        }
    }

    private void copyStateFrom(TesGameState other) {
        this.hand.clear();
        this.hand.addAll(other.hand);
        this.library.clear();
        this.library.addAll(other.library);
        this.graveyard.clear();
        this.graveyard.addAll(other.graveyard);
        this.exile.clear();
        this.exile.addAll(other.exile);
        this.sideboard.clear();
        this.sideboard.addAll(other.sideboard);

        this.lotusPetals = other.lotusPetals;
        this.lionsEyeDiamonds = other.lionsEyeDiamonds;
        this.moxOpalOnBoard = other.moxOpalOnBoard;
        this.moxOpalTapped = other.moxOpalTapped;
        this.moxDiamondUntapped = other.moxDiamondUntapped;
        this.moxDiamondTapped = other.moxDiamondTapped;
        this.chromeMoxUntappedMasks.clear();
        this.chromeMoxUntappedMasks.addAll(other.chromeMoxUntappedMasks);
        this.chromeMoxTappedMasks.clear();
        this.chromeMoxTappedMasks.addAll(other.chromeMoxTappedMasks);
        this.chromeMoxTappedCount = other.chromeMoxTappedCount;
        this.giantsBoulderUntapped = other.giantsBoulderUntapped;
        this.giantsBoulderTapped = other.giantsBoulderTapped;
        this.pyriteSpellbombs = other.pyriteSpellbombs;
        this.haywireMites = other.haywireMites;
        this.wishclawTalismans = other.wishclawTalismans;
        this.mishrasBaubles = other.mishrasBaubles;
        this.vexingBaubles = other.vexingBaubles;

        this.undergroundSeaUntapped = other.undergroundSeaUntapped;
        this.undergroundSeaTapped = other.undergroundSeaTapped;
        this.badlandsUntapped = other.badlandsUntapped;
        this.badlandsTapped = other.badlandsTapped;
        this.taigaUntapped = other.taigaUntapped;
        this.taigaTapped = other.taigaTapped;
        this.tropicalIslandUntapped = other.tropicalIslandUntapped;
        this.tropicalIslandTapped = other.tropicalIslandTapped;
        this.volcanicIslandUntapped = other.volcanicIslandUntapped;
        this.volcanicIslandTapped = other.volcanicIslandTapped;
        this.bayouUntapped = other.bayouUntapped;
        this.bayouTapped = other.bayouTapped;
        this.urzasSagaUntapped = other.urzasSagaUntapped;
        this.urzasSagaTapped = other.urzasSagaTapped;
        this.raucousTheaterUntapped = other.raucousTheaterUntapped;
        this.raucousTheaterTapped = other.raucousTheaterTapped;
        this.scaldingTarnUntapped = other.scaldingTarnUntapped;
        this.bloodstainedMireUntapped = other.bloodstainedMireUntapped;
        this.verdantCatacombsUntapped = other.verdantCatacombsUntapped;
        this.pollutedDeltaUntapped = other.pollutedDeltaUntapped;
        this.mistyRainforestUntapped = other.mistyRainforestUntapped;
        this.woodedFoothillsUntapped = other.woodedFoothillsUntapped;
        this.boseijuUntapped = other.boseijuUntapped;
        this.boseijuTapped = other.boseijuTapped;
        this.songOfCreationOnBoard = other.songOfCreationOnBoard;
        this.eldraziSpawnTokens = other.eldraziSpawnTokens;

        this.black = other.black;
        this.red = other.red;
        this.blue = other.blue;
        this.green = other.green;
        this.colorless = other.colorless;
        this.anyMana = other.anyMana;

        this.stormCount = other.stormCount;
        this.landDropsRemaining = other.landDropsRemaining;
        this.opponentLife = other.opponentLife;
        this.gaeaWillActive = other.gaeaWillActive;
        this.deckedOut = other.deckedOut;
    }

    /**
     * Advances to the next turn: empties floating mana, resets storm and Gaea's Will,
     * untaps all lands and mana artifacts, refreshes land drop, and optionally draws a card.
     */
    public void untapAndAdvanceTurn(boolean drawCard) {
        this.black = 0;
        this.red = 0;
        this.blue = 0;
        this.green = 0;
        this.colorless = 0;
        this.anyMana = 0;
        this.stormCount = 0;
        this.gaeaWillActive = false;
        this.landDropsRemaining = 1;

        this.moxOpalTapped = false;
        this.moxDiamondUntapped += this.moxDiamondTapped;
        this.moxDiamondTapped = 0;
        this.chromeMoxUntappedMasks.addAll(this.chromeMoxTappedMasks);
        this.chromeMoxTappedMasks.clear();
        this.chromeMoxTappedCount = 0;
        this.giantsBoulderUntapped += this.giantsBoulderTapped;
        this.giantsBoulderTapped = 0;

        this.undergroundSeaUntapped += this.undergroundSeaTapped;
        this.undergroundSeaTapped = 0;
        this.badlandsUntapped += this.badlandsTapped;
        this.badlandsTapped = 0;
        this.taigaUntapped += this.taigaTapped;
        this.taigaTapped = 0;
        this.tropicalIslandUntapped += this.tropicalIslandTapped;
        this.tropicalIslandTapped = 0;
        this.volcanicIslandUntapped += this.volcanicIslandTapped;
        this.volcanicIslandTapped = 0;
        this.bayouUntapped += this.bayouTapped;
        this.bayouTapped = 0;
        this.urzasSagaUntapped += this.urzasSagaTapped;
        this.urzasSagaTapped = 0;
        this.raucousTheaterUntapped += this.raucousTheaterTapped;
        this.raucousTheaterTapped = 0;
        this.boseijuUntapped += this.boseijuTapped;
        this.boseijuTapped = 0;

        if (drawCard) {
            drawCards(1);
        }
    }
}
