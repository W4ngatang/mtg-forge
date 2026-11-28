package forge.web;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import forge.StaticData;
import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;

/**
 * The basic lands a player brings to the Basic Land Game: one printing of each basic, ten copies of it,
 * so every land of a type has the same art and each player picks their own. A printing is named the way
 * Scryfall names it ("lea:286": Scryfall's set code and collector number), which the browser's picker
 * shows art for.
 */
final class Basics {
    static final String[] NAMES = { "Plains", "Island", "Swamp", "Mountain", "Forest" };
    static final int COPIES = 10;

    private static Map<String, Map<String, PaperCard>> printings;

    private Basics() {
    }

    /** Each basic's printings Forge has, by Scryfall key, newest set first. */
    static synchronized Map<String, Map<String, PaperCard>> printings() {
        if (printings == null) {
            Map<String, Map<String, PaperCard>> all = new LinkedHashMap<>();
            for (String name : NAMES) {
                List<PaperCard> cards = new ArrayList<>(StaticData.instance().getCommonCards().getAllCards(name));
                cards.sort((a, b) -> {
                    CardEdition ea = edition(a), eb = edition(b);
                    if (ea == null || eb == null) {
                        return ea == null ? (eb == null ? 0 : 1) : -1;
                    }
                    return eb.getDate().compareTo(ea.getDate());
                });
                Map<String, PaperCard> byKey = new LinkedHashMap<>();
                for (PaperCard c : cards) {
                    String key = key(c);
                    if (key != null) {
                        byKey.putIfAbsent(key, c);
                    }
                }
                all.put(name, Collections.unmodifiableMap(byKey));
            }
            printings = Collections.unmodifiableMap(all);
        }
        return printings;
    }

    private static CardEdition edition(PaperCard c) {
        return StaticData.instance().getEditions().get(c.getEdition());
    }

    /** "set:number" as Scryfall names this printing, or null when it can't be named. */
    static String key(PaperCard c) {
        CardEdition e = edition(c);
        String num = c.getCollectorNumber();
        if (e == null || e.getScryfallCode() == null || num == null || num.isEmpty() || num.equals(PaperCard.NO_COLLECTOR_NUMBER)) {
            return null;
        }
        return e.getScryfallCode().toLowerCase() + ":" + num.toLowerCase();
    }

    /** For the picker: each basic's printings as Scryfall keys. */
    static JsonObject json() {
        JsonObject o = new JsonObject();
        printings().forEach((name, byKey) -> {
            JsonArray a = new JsonArray();
            byKey.keySet().forEach(a::add);
            o.add(name, a);
        });
        return o;
    }

    /** A player's picks ({"Plains": "lea:286", ...}); a basic without a valid pick gets a random printing. */
    static Map<String, PaperCard> choose(JsonElement picks) {
        Map<String, PaperCard> out = new LinkedHashMap<>();
        JsonObject o = picks != null && picks.isJsonObject() ? picks.getAsJsonObject() : new JsonObject();
        for (String name : NAMES) {
            Map<String, PaperCard> byKey = printings().get(name);
            JsonElement e = o.get(name);
            PaperCard pick = e != null && e.isJsonPrimitive() ? byKey.get(e.getAsString().toLowerCase()) : null;
            if (pick == null && !byKey.isEmpty()) {
                List<PaperCard> any = new ArrayList<>(byKey.values());
                pick = any.get(ThreadLocalRandom.current().nextInt(any.size()));
            }
            if (pick == null) { // no printing Scryfall can name: any of Forge's will do
                pick = StaticData.instance().getCommonCards().getCard(name);
            }
            out.put(name, pick);
        }
        return out;
    }

    /** The Basic Land Game deck: ten of each chosen basic, and the format's card in the command zone. */
    static Deck deck(Map<String, PaperCard> picks) {
        Deck deck = new Deck("Basic lands");
        CardPool main = deck.getMain();
        for (PaperCard c : picks.values()) {
            main.add(c, COPIES);
        }
        deck.getOrCreate(DeckSection.Avatar).add(StaticData.instance().getVariantCards().getCard("Basic Land Game"), 1);
        return deck;
    }
}
