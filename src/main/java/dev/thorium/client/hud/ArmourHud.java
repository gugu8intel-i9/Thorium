package dev.thorium.client.hud;

import dev.thorium.client.Lettering;
import dev.thorium.client.Setting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Worn armour and the held item, with how much is left of each. */
public final class ArmourHud extends HudItem {
  private static final EquipmentSlot[] SLOTS = {
    EquipmentSlot.HEAD,
    EquipmentSlot.CHEST,
    EquipmentSlot.LEGS,
    EquipmentSlot.FEET,
    EquipmentSlot.MAINHAND
  };
  private static final int ICON = 16;
  private static final int ROW = 17;
  private static final int TEXT = 28;
  private static final int GOOD = 0xFF8DF0A6;
  private static final int LOW = 0xFFFFD479;
  private static final int BAD = 0xFFFF8A8A;
  private final Setting.Toggle held = this.add(new Setting.Toggle("Held item", true));
  private final Setting.Choice amount =
      this.add(new Setting.Choice("Show", 0, "Uses left", "Percent", "Bar only"));
  private final Setting.Toggle across = this.add(new Setting.Toggle("Side by side", false));
  private List<ItemStack> items = List.of();

  /** On the right. */
  public ArmourHud() {
    super(
        new About("armour", "Armour", "Your armour and held item, with how much is left"),
        new Place(2, 1, 4, 50));
  }

  @Override
  protected void refresh(Minecraft mc, boolean preview) {
    List<ItemStack> found = new ArrayList<>(SLOTS.length);
    if (mc.player != null) {
      for (EquipmentSlot slot : SLOTS) {
        ItemStack stack =
            slot == EquipmentSlot.MAINHAND && !this.held.get()
                ? ItemStack.EMPTY
                : mc.player.getItemBySlot(slot);
        if (!stack.isEmpty()) {
          found.add(stack);
        }
      }
    }
    // Before the first world is loaded there are no items to show.
    if (preview && found.isEmpty() && mc.level != null) {
      found =
          List.of(
              new ItemStack(Items.DIAMOND_HELMET),
              new ItemStack(Items.DIAMOND_CHESTPLATE),
              new ItemStack(Items.DIAMOND_SWORD));
    }
    this.items = found;
  }

  @Override
  protected boolean visible(Minecraft mc) {
    return !this.items.isEmpty();
  }

  /** The editor leaves room for the usual ones when there is nothing to show. */
  private int count() {
    return this.items.isEmpty() ? 3 : this.items.size();
  }

  private int column() {
    return ICON + (this.amount.get() == 2 ? 0 : TEXT);
  }

  @Override
  public int width() {
    return 10 + this.column() * (this.across.get() ? this.count() : 1);
  }

  @Override
  public int height() {
    return 5 + ROW * (this.across.get() ? 1 : this.count());
  }

  @Override
  protected void draw(GuiGraphicsExtractor g, Minecraft mc) {
    this.pane(g, 8);
    int x = 5;
    int y = 3;
    for (ItemStack stack : this.items) {
      g.fakeItem(stack, x, y);
      g.itemDecorations(mc.font, stack, x, y);
      if (this.amount.get() != 2 && stack.isDamageableItem()) {
        int max = stack.getMaxDamage();
        int left = max - stack.getDamageValue();
        int percent = left * 100 / max;
        int colour = percent > 50 ? GOOD : percent > 20 ? LOW : BAD;
        String text = this.amount.get() == 0 ? String.valueOf(left) : percent + "%";
        Lettering.draw(g, x + ICON + 4, y + 4, this.line(text, colour));
      }
      if (this.across.get()) {
        x += this.column();
      } else {
        y += ROW;
      }
    }
  }
}
