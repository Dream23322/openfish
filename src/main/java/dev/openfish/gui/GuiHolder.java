package dev.openfish.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class GuiHolder implements InventoryHolder {
    private final GuiType type;
    private final String arg;
    private Inventory inventory;

    public GuiHolder(GuiType type, String arg) {
        this.type = type;
        this.arg = arg == null ? "" : arg;
    }

    public GuiType type() {
        return type;
    }

    public String arg() {
        return arg;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }
}
