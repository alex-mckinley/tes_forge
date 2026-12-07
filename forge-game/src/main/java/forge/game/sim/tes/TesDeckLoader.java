package forge.game.sim.tes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses TES maindeck and sideboard lists from plain-text MTGO/Moxfield exports
 * or Forge {@code .dck} files into {@link TesCard} lists.
 */
public final class TesDeckLoader {

    public static final String DEFAULT_TES_DECKLIST = String.join("\n",
            "4 Burning Wish",
            "4 Lion's Eye Diamond",
            "4 Lotus Petal",
            "4 Dark Ritual",
            "4 Mox Opal",
            "1 Underground Sea",
            "3 Beseech the Mirror",
            "1 Gaea's Will",
            "1 Tendrils of Agony",
            "4 Chrome Mox",
            "1 Song of Creation",
            "4 Echo of Eons",
            "2 Veil of Summer",
            "1 Scalding Tarn",
            "1 Badlands",
            "4 Gamble",
            "1 Raucous Theater",
            "1 Taiga",
            "1 Runehorn Hellkite",
            "1 Bloodstained Mire",
            "4 Hexing Squelcher",
            "4 Urza's Saga",
            "2 Giant's Boulder",
            "2 Verdant Catacombs",
            "1 Pyrite Spellbomb",
            "",
            "1 Empty the Warrens",
            "1 Tendrils of Agony",
            "1 Beseech the Mirror",
            "1 Thoughtseize",
            "4 Boomerang Basics",
            "1 Peer into the Abyss",
            "3 Boseiju, Who Endures",
            "1 Haywire Mite",
            "2 Veil of Summer"
    );

    private static final Pattern CARD_LINE_PATTERN = Pattern.compile("^(\\d+)\\s*[xX]?\\s+(.+)$");

    private TesDeckLoader() {
    }

    public static final class ParsedDeck {
        private final List<TesCard> mainDeck;
        private final List<TesCard> sideboard;

        public ParsedDeck(List<TesCard> mainDeck, List<TesCard> sideboard) {
            this.mainDeck = Collections.unmodifiableList(new ArrayList<>(mainDeck));
            this.sideboard = Collections.unmodifiableList(new ArrayList<>(sideboard));
        }

        public List<TesCard> getMainDeck() {
            return mainDeck;
        }

        public List<TesCard> getSideboard() {
            return sideboard;
        }
    }

    public static ParsedDeck loadDefaultDeck() {
        return parseDecklist(DEFAULT_TES_DECKLIST);
    }

    public static ParsedDeck loadFromFile(Path path) {
        try {
            return parseDecklist(Files.readString(path));
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read decklist file: " + path, e);
        }
    }

    public static ParsedDeck parseDecklist(String text) {
        List<TesCard> main = new ArrayList<>();
        List<TesCard> sideboard = new ArrayList<>();

        boolean inSideboard = false;
        boolean sawMainCard = false;
        boolean sawExplicitSideboardHeader = false;
        boolean ignoreSection = false;

        String[] lines = text.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                if (sawMainCard && !sawExplicitSideboardHeader && sideboard.isEmpty()) {
                    inSideboard = true;
                }
                continue;
            }
            if (line.startsWith("//") || line.startsWith("#")) {
                continue;
            }

            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.equals("[main]") || lower.equals("main") || lower.equals("maindeck") || lower.equals("deck")) {
                inSideboard = false;
                ignoreSection = false;
                continue;
            }
            if (lower.equals("[sideboard]") || lower.equals("sideboard") || lower.equals("sideboard:")) {
                inSideboard = true;
                sawExplicitSideboardHeader = true;
                ignoreSection = false;
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                // Skip non-card Forge .dck headers such as [metadata]
                ignoreSection = true;
                continue;
            }
            if (ignoreSection) {
                continue;
            }

            if (lower.startsWith("sb:")) {
                inSideboard = true;
                sawExplicitSideboardHeader = true;
                line = line.substring(3).trim();
            }

            Matcher matcher = CARD_LINE_PATTERN.matcher(line);
            if (!matcher.matches()) {
                throw new IllegalArgumentException("Unrecognized decklist line: '" + rawLine + "'");
            }

            int count = Integer.parseInt(matcher.group(1));
            String cardNamePart = matcher.group(2).trim();
            int pipeIdx = cardNamePart.indexOf('|');
            if (pipeIdx >= 0) {
                cardNamePart = cardNamePart.substring(0, pipeIdx).trim();
            }

            TesCard card = TesCard.fromName(cardNamePart);
            if (card == null) {
                throw new IllegalArgumentException("Unknown card in TES decklist: '" + cardNamePart + "'");
            }

            List<TesCard> target = inSideboard ? sideboard : main;
            for (int i = 0; i < count; i++) {
                target.add(card);
            }
            if (!inSideboard) {
                sawMainCard = true;
            }
        }

        return new ParsedDeck(main, sideboard);
    }
}
