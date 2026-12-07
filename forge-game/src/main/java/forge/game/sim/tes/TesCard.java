package forge.game.sim.tes;

import forge.card.CardRules;
import forge.card.CardTypeView;
import forge.card.MagicColor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Catalog of cards used in The EPIC Storm (TES) Monte Carlo simulations.
 * Each card loads and verifies its authoritative rules metadata from Forge's
 * {@code cardsfolder} scripts via {@link CardRules#fromScript(Iterable)}.
 */
public enum TesCard {
    // Core Storm / Tutors / Draw Engines
    BURNING_WISH("Burning Wish"),
    BESEECH_THE_MIRROR("Beseech the Mirror"),
    GAMBLE("Gamble"),
    TENDRILS_OF_AGONY("Tendrils of Agony"),
    ECHO_OF_EONS("Echo of Eons"),
    GAEAS_WILL("Gaea's Will"),
    SONG_OF_CREATION("Song of Creation"),
    PEER_INTO_THE_ABYSS("Peer into the Abyss"),
    EMPTY_THE_WARRENS("Empty the Warrens"),
    WISHCLAW_TALISMAN("Wishclaw Talisman"),

    // Fast Mana & Rituals
    LIONS_EYE_DIAMOND("Lion's Eye Diamond"),
    LOTUS_PETAL("Lotus Petal"),
    MOX_OPAL("Mox Opal"),
    MOX_DIAMOND("Mox Diamond"),
    CHROME_MOX("Chrome Mox"),
    DARK_RITUAL("Dark Ritual"),
    CABAL_RITUAL("Cabal Ritual"),
    RITE_OF_FLAME("Rite of Flame"),
    SIMIAN_SPIRIT_GUIDE("Simian Spirit Guide"),

    // Utility / Protection / Cantrips / Alternate Respin / Artifacts
    VEIL_OF_SUMMER("Veil of Summer"),
    HEXING_SQUELCHER("Hexing Squelcher"),
    RUNEHORN_HELLKITE("Runehorn Hellkite"),
    GIANTS_BOULDER("Giant's Boulder"),
    PYRITE_SPELLBOMB("Pyrite Spellbomb"),
    BOOMERANG_BASICS("Boomerang Basics"),
    CAVE_IN("Cave-In"),
    THOUGHTSEIZE("Thoughtseize"),
    HAYWIRE_MITE("Haywire Mite"),
    PONDER("Ponder"),
    BRAINSTORM("Brainstorm"),
    MALEVOLENT_RUMBLE("Malevolent Rumble"),
    MISHRAS_BAUBLE("Mishra's Bauble"),
    VEXING_BAUBLE("Vexing Bauble"),

    // Lands
    UNDERGROUND_SEA("Underground Sea"),
    BADLANDS("Badlands"),
    TAIGA("Taiga"),
    TROPICAL_ISLAND("Tropical Island"),
    VOLCANIC_ISLAND("Volcanic Island"),
    BAYOU("Bayou"),
    RAUCOUS_THEATER("Raucous Theater"),
    URZAS_SAGA("Urza's Saga"),
    SCALDING_TARN("Scalding Tarn"),
    BLOODSTAINED_MIRE("Bloodstained Mire"),
    VERDANT_CATACOMBS("Verdant Catacombs"),
    POLLUTED_DELTA("Polluted Delta"),
    MISTY_RAINFOREST("Misty Rainforest"),
    WOODED_FOOTHILLS("Wooded Foothills"),
    BOSEIJU_WHO_ENDURES("Boseiju, Who Endures");

    private static final Map<String, TesCard> BY_NAME = new HashMap<>();
    private static volatile Path cardsFolderRoot;

    static {
        for (TesCard card : values()) {
            BY_NAME.put(normalizeLookupKey(card.cardName), card);
        }
    }

    private final String cardName;
    private final CardRules rules;
    private final int manaValue;
    private final boolean artifact;
    private final boolean enchantment;
    private final boolean land;
    private final boolean legendary;
    private final boolean sorcery;
    private final boolean instant;
    private final boolean creature;
    private final byte colorMask;

    TesCard(String cardName) {
        this.cardName = cardName;
        this.rules = loadCardRules(cardName);
        this.manaValue = rules.getManaCost().getCMC();
        CardTypeView type = rules.getType();
        this.artifact = type.isArtifact();
        this.enchantment = type.isEnchantment();
        this.land = type.isLand();
        this.legendary = type.isLegendary();
        this.sorcery = type.isSorcery();
        this.instant = type.isInstant();
        this.creature = type.isCreature();
        this.colorMask = rules.getColor().getColor();
    }

    public String getCardName() {
        return cardName;
    }

    public CardRules getRules() {
        return rules;
    }

    public int getManaValue() {
        return manaValue;
    }

    public boolean isArtifact() {
        return artifact;
    }

    public boolean isEnchantment() {
        return enchantment;
    }

    public boolean isLand() {
        return land;
    }

    public boolean isLegendary() {
        return legendary;
    }

    public boolean isSorcery() {
        return sorcery;
    }

    public boolean isInstant() {
        return instant;
    }

    public boolean isCreature() {
        return creature;
    }

    public boolean isPermanent() {
        return rules.getType().isPermanent();
    }

    public byte getColorMask() {
        return colorMask;
    }

    /**
     * Chrome Mox Imprint rule: "exile a nonartifact, nonland card from your hand."
     * Imprinting a colorless card yields no mana colors, so an imprintable card
     * with mana production must also have at least one color bit set.
     */
    public boolean isChromeMoxImprintable() {
        return !artifact && !land && colorMask != MagicColor.COLORLESS;
    }

    /**
     * Bargain rule: "sacrifice an artifact, enchantment, or token."
     * Note that Urza's Saga is an Enchantment Land and Song of Creation is an Enchantment.
     */
    public boolean isBargainFodder() {
        return artifact || enchantment;
    }

    public boolean isFetchland() {
        return this == SCALDING_TARN
                || this == BLOODSTAINED_MIRE
                || this == VERDANT_CATACOMBS
                || this == POLLUTED_DELTA
                || this == MISTY_RAINFOREST
                || this == WOODED_FOOTHILLS;
    }

    public boolean isZeroManaArtifact() {
        return artifact && manaValue == 0;
    }

    public static TesCard fromName(String name) {
        if (name == null) {
            return null;
        }
        return BY_NAME.get(normalizeLookupKey(name));
    }

    private static String normalizeLookupKey(String name) {
        return name.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[',]", "")
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_|_$", "");
    }

    private static Path resolveCardsFolder() {
        Path root = cardsFolderRoot;
        if (root != null) {
            return root;
        }
        List<Path> candidates = List.of(
                Paths.get("forge-gui", "res", "cardsfolder"),
                Paths.get("..", "forge-gui", "res", "cardsfolder"),
                Paths.get("res", "cardsfolder")
        );
        for (Path candidate : candidates) {
            if (Files.isDirectory(candidate)) {
                cardsFolderRoot = candidate;
                return candidate;
            }
        }
        throw new IllegalStateException("Could not locate forge-gui/res/cardsfolder from working directory: "
                + Paths.get("").toAbsolutePath());
    }

    private static CardRules loadCardRules(String cardName) {
        String normalized = normalizeLookupKey(cardName);
        String folder = normalized.substring(0, 1);
        Path scriptPath = resolveCardsFolder().resolve(folder).resolve(normalized + ".txt");
        if (!Files.isRegularFile(scriptPath)) {
            throw new IllegalStateException("Missing Forge card script for '" + cardName + "' at " + scriptPath);
        }
        try {
            List<String> lines = Files.readAllLines(scriptPath);
            CardRules loaded = CardRules.fromScript(lines);
            if (loaded == null) {
                throw new IllegalStateException("Failed to parse CardRules from " + scriptPath);
            }
            return loaded;
        } catch (IOException e) {
            throw new IllegalStateException("Failed reading Forge card script " + scriptPath, e);
        }
    }
}
