package net.runelite.host;

import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.events.GrandExchangeOfferChanged;
import net.runelite.client.eventbus.EventBus;

/**
 * Grand Exchange offers from the game's slot objects (docs/offsets.md "GE offers"), whose state and type are the
 * server's status: its low three bits and its bit 3. As on desktop, GrandExchangeOfferChanged is posted for every slot
 * packet with the offer as that packet left it (Native.geUpdates), so a slot sent twice in a cycle is told twice: the
 * Grand Exchange plugin keeps a trade on the status 3 before the 5. What a login sends waits until the player is in.
 */
final class GeOffers {
    private GeOffers() {}

    static final class Offer implements GrandExchangeOffer {
        final int state, type, item, total, done;
        final long price, spent;

        Offer(long[] r, int at) {
            state = (int) r[at];
            type = (int) r[at + 1];
            item = (int) r[at + 2];
            price = r[at + 3];
            total = (int) r[at + 4];
            done = (int) r[at + 5];
            spent = r[at + 6];
        }

        Offer() {
            state = 0; type = 0; item = 0; total = 0; done = 0; price = 0; spent = 0;
        }

        @Override public int getQuantitySold() { return done; }
        @Override public int getItemId() { return item; }
        @Override public int getTotalQuantity() { return total; }
        @Override public long getPrice() { return price; }
        @Override public long getSpent() { return spent; }

        /** As RuneLite's injected client reads the status: 4 (aborting) and 5 are finished, any other but 0 is open. */
        @Override
        public GrandExchangeOfferState getState() {
            boolean buy = type == 0;
            if (state == 0) return GrandExchangeOfferState.EMPTY;
            if (state != 4 && state != 5) return buy ? GrandExchangeOfferState.BUYING : GrandExchangeOfferState.SELLING;
            if (done < total) return buy ? GrandExchangeOfferState.CANCELLED_BUY : GrandExchangeOfferState.CANCELLED_SELL;
            return buy ? GrandExchangeOfferState.BOUGHT : GrandExchangeOfferState.SOLD;
        }
    }

    private static final Offer EMPTY = new Offer();

    static GrandExchangeOffer[] read() {
        long[] r = Native.geOffers();
        GrandExchangeOffer[] out = new GrandExchangeOffer[8];
        for (int i = 0; i < 8; i++) out[i] = r != null && r[7 * i] >= 0 ? new Offer(r, 7 * i) : EMPTY;
        return out;
    }

    /** Once per cycle while logged in. */
    static void poll(EventBus bus) {
        long[] sent = Native.geUpdates();
        for (int at = 0; sent != null && at < sent.length; at += 8) {
            GrandExchangeOfferChanged e = new GrandExchangeOfferChanged();
            e.setSlot((int) sent[at]);
            e.setOffer(new Offer(sent, at + 1));
            bus.post(e);
        }
    }

    /** At the login screen: what an ended session sent and nobody was told goes. */
    static void drop() { Native.geUpdates(); }
}
