package dev.smartmending;

import dev.smartmending.core.Item;
import dev.smartmending.core.Port;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;

/** The only class that touches the game. */
class MinecraftPort implements Port {
    private static final class Key {
        private final ItemStack stack;
        Key(ItemStack s) { stack = s.copy(); stack.setDamage(0); }
        @Override public boolean equals(Object o) {
            return o instanceof Key k && ItemStack.areItemsAndComponentsEqual(stack, k.stack);
        }
        @Override public int hashCode() { return stack.getItem().hashCode(); }
    }

    private static ClientPlayerEntity player() { return MinecraftClient.getInstance().player; }

    @Override public Item get(int slot) {
        ItemStack s = player().playerScreenHandler.getSlot(slot).getStack();
        if (s.isEmpty()) return null;
        var enchants = s.getEnchantments().getEnchantments();
        return new Item(new Key(s), s.getDamage(), s.getMaxDamage(),
                enchants.stream().anyMatch(e -> e.matchesKey(Enchantments.MENDING)),
                enchants.stream().anyMatch(e -> e.matchesKey(Enchantments.BINDING_CURSE)));
    }

    @Override public int bottles() {
        int n = 0;
        for (int i = 9; i <= 45; i++) { // main, hotbar, offhand
            ItemStack s = player().playerScreenHandler.getSlot(i).getStack();
            if (s.isOf(Items.EXPERIENCE_BOTTLE)) n += s.getCount();
        }
        return n;
    }

    @Override public boolean holdingBottle() {
        return player().getMainHandStack().isOf(Items.EXPERIENCE_BOTTLE)
                || player().getOffHandStack().isOf(Items.EXPERIENCE_BOTTLE);
    }

    @Override public boolean canAct() {
        return MinecraftClient.getInstance().currentScreen == null
                && player().currentScreenHandler == player().playerScreenHandler
                && player().currentScreenHandler.getCursorStack().isEmpty();
    }

    @Override public void move(int from, int to) {
        var manager = MinecraftClient.getInstance().interactionManager;
        int sync = player().playerScreenHandler.syncId;
        manager.clickSlot(sync, from, 0, SlotActionType.PICKUP, player());
        manager.clickSlot(sync, to, 0, SlotActionType.PICKUP, player());
    }

    @Override public void say(String message, boolean status) {
        player().sendMessage(Text.literal(message), status);
    }
}
