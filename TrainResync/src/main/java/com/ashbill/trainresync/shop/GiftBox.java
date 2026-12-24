package com.ashbill.trainresync.shop;

import com.ashbill.trainresync.ItemPayout;
import com.ashbill.trainresync.sponsorship.PlayerSponsorship;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class GiftBox extends Item {
    enum Kind {
        NORMAL("normal", 250, 80, 95, 99),
        SR("sr", 1250, 0, 75, 95),
        SSR("ssr", 5000, 0, 0, 80);

        final String key;
        final int price;
        private final int r, sr, ssr;

        Kind(String key, int price, int r, int sr, int ssr) {
            this.key = key;
            this.price = price;
            this.r = r;
            this.sr = sr;
            this.ssr = ssr;
        }

        int tier(int roll) {
            if (roll < r) return 0;
            if (roll < sr) return 1;
            return roll < ssr ? 2 : 3;
        }

        int[] percentages() {
            return new int[]{r, sr - r, ssr - sr, 100 - ssr};
        }
    }

    static final class TenDrawGuarantee {
        private int position;
        private boolean allR;

        int apply(int tier) {
            if (position == 0) allR = true;
            if (tier != 0) allR = false;
            position = (position + 1) % 10;
            return position == 0 && allR ? 1 : tier;
        }
    }

    private final Kind kind;

    GiftBox(Kind kind) {
        super(new Properties());
        this.kind = kind;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var boxes = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            if (player.isSpectator() || PlayerSponsorship.waiting(server)) return InteractionResultHolder.fail(boxes);
            int count = boxes.getCount();
            byte[] tiers = new byte[count];
            int delivered = 0;
            var guarantee = new TenDrawGuarantee();
            for (int i = 0; i < count; i++) {
                int tier = guarantee.apply(kind.tier(level.random.nextInt(100)));
                var envelope = ServerShop.envelope(tier);
                if (!ItemPayout.drop(server, envelope)) {
                    if (i == 0) return InteractionResultHolder.fail(boxes);
                    break;
                }
                boxes.shrink(1);
                tiers[delivered++] = (byte) tier;
            }
            GiftBurst.send(server, this, tiers, delivered);
        }
        return InteractionResultHolder.sidedSuccess(boxes, level.isClientSide);
    }
}
