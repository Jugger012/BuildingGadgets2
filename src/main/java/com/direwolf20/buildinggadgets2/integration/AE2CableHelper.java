package com.direwolf20.buildinggadgets2.integration;

import appeng.api.implementations.items.IFacadeItem;
import appeng.api.parts.IFacadeContainer;
import appeng.api.parts.IFacadePart;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.upgrades.IUpgradeableObject;
import appeng.util.SettingsFrom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

public class AE2CableHelper {
    public static final String AE2_CABLE_TAG_KEY = "bg2_ae2_cable";

    public static boolean isAE2CableTag(@Nullable CompoundTag tag) {
        return tag != null && tag.getBoolean(AE2_CABLE_TAG_KEY);
    }

    @Nullable
    public static CompoundTag captureCableBus(Level level, BlockPos pos) {
        IPartHost partHost = PartHelper.getPartHost(level, pos);
        if (partHost == null) return null;

        CompoundTag root = new CompoundTag();
        root.putBoolean(AE2_CABLE_TAG_KEY, true);

        ListTag partsList = new ListTag();
        Direction[] sides = new Direction[]{
                null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
        };

        for (Direction side : sides) {
            IPart part = partHost.getPart(side);
            if (part == null) continue;

            IPartItem<?> partItem = part.getPartItem();
            if (partItem == null) continue;
            ResourceLocation partId = IPartItem.getId(partItem);
            if (partId == null) continue;

            CompoundTag partTag = new CompoundTag();
            partTag.putString("side", side == null ? "center" : side.getName());
            partTag.putString("partId", partId.toString());

            CompoundTag settings = new CompoundTag();
            part.exportSettings(SettingsFrom.MEMORY_CARD, settings);
            if (!settings.isEmpty()) {
                partTag.put("settings", settings);
            }

            if (part instanceof IUpgradeableObject upgradeable) {
                IUpgradeInventory upgrades = upgradeable.getUpgrades();
                ListTag upgradesList = new ListTag();
                for (int i = 0; i < upgrades.size(); i++) {
                    ItemStack card = upgrades.getStackInSlot(i);
                    if (!card.isEmpty()) {
                        upgradesList.add(card.save(new CompoundTag()));
                    }
                }
                if (!upgradesList.isEmpty()) {
                    partTag.put("upgrades", upgradesList);
                }
            }

            partsList.add(partTag);
        }

        if (!partsList.isEmpty()) {
            root.put("parts", partsList);
        }

        IFacadeContainer facadeContainer = partHost.getFacadeContainer();
        ListTag facadesList = new ListTag();
        if (facadeContainer != null) {
            for (Direction dir : Direction.values()) {
                IFacadePart facade = facadeContainer.getFacade(dir);
                if (facade != null) {
                    ItemStack facadeStack = facade.getItemStack();
                    if (!facadeStack.isEmpty()) {
                        CompoundTag facadeTag = new CompoundTag();
                        facadeTag.putString("side", dir.getName());
                        facadeTag.put("item", facadeStack.save(new CompoundTag()));
                        facadesList.add(facadeTag);
                    }
                }
            }
        }

        if (!facadesList.isEmpty()) {
            root.put("facades", facadesList);
        }

        if (partsList.isEmpty() && facadesList.isEmpty()) {
            return null;
        }

        return root;
    }

    public static List<ItemStack> getNeededItemsForCable(CompoundTag tag) {
        List<ItemStack> needed = new ArrayList<>();
        if (!isAE2CableTag(tag)) return needed;

        ListTag partsList = tag.getList("parts", Tag.TAG_COMPOUND);
        for (int i = 0; i < partsList.size(); i++) {
            CompoundTag partTag = partsList.getCompound(i);
            ResourceLocation partId = ResourceLocation.tryParse(partTag.getString("partId"));
            if (partId != null) {
                IPartItem<?> partItem = IPartItem.byId(partId);
                if (partItem != null) {
                    addMerged(needed, new ItemStack(partItem.asItem()));
                }
            }
            if (partTag.contains("upgrades", Tag.TAG_LIST)) {
                ListTag upgradesList = partTag.getList("upgrades", Tag.TAG_COMPOUND);
                for (int j = 0; j < upgradesList.size(); j++) {
                    ItemStack card = ItemStack.of(upgradesList.getCompound(j));
                    if (!card.isEmpty()) {
                        addMerged(needed, card);
                    }
                }
            }
        }

        if (tag.contains("facades", Tag.TAG_LIST)) {
            ListTag facadesList = tag.getList("facades", Tag.TAG_COMPOUND);
            for (int i = 0; i < facadesList.size(); i++) {
                CompoundTag facadeTag = facadesList.getCompound(i);
                ItemStack facadeStack = ItemStack.of(facadeTag.getCompound("item"));
                if (!facadeStack.isEmpty()) {
                    addMerged(needed, facadeStack);
                }
            }
        }

        return needed;
    }

    private static void addMerged(List<ItemStack> list, ItemStack toAdd) {
        if (toAdd.isEmpty()) return;
        for (ItemStack existing : list) {
            if (ItemStack.isSameItem(existing, toAdd)) {
                existing.grow(toAdd.getCount());
                return;
            }
        }
        list.add(toAdd.copy());
    }

    public static void restoreCableBus(Level level, BlockPos pos, CompoundTag tag, @Nullable Player player) {
        if (!isAE2CableTag(tag)) return;

        IPartHost partHost = PartHelper.getPartHost(level, pos);
        if (partHost == null) {
            partHost = PartHelper.getOrPlacePartHost(level, pos, false, player);
        }
        if (partHost == null) return;

        ListTag partsList = tag.getList("parts", Tag.TAG_COMPOUND);

        // Pass 1: Place center cable first so attached parts can connect properly
        for (int i = 0; i < partsList.size(); i++) {
            CompoundTag partTag = partsList.getCompound(i);
            if ("center".equals(partTag.getString("side"))) {
                placePart(partHost, null, partTag, player);
            }
        }

        // Pass 2: Place all directional parts (buses, interfaces, pattern providers, etc.)
        for (int i = 0; i < partsList.size(); i++) {
            CompoundTag partTag = partsList.getCompound(i);
            String sideName = partTag.getString("side");
            if (!"center".equals(sideName)) {
                Direction side = Direction.byName(sideName);
                if (side != null) {
                    placePart(partHost, side, partTag, player);
                }
            }
        }

        // Pass 3: Place facades
        if (tag.contains("facades", Tag.TAG_LIST)) {
            IFacadeContainer facadeContainer = partHost.getFacadeContainer();
            if (facadeContainer != null) {
                ListTag facadesList = tag.getList("facades", Tag.TAG_COMPOUND);
                for (int i = 0; i < facadesList.size(); i++) {
                    CompoundTag facadeTag = facadesList.getCompound(i);
                    Direction dir = Direction.byName(facadeTag.getString("side"));
                    ItemStack facadeStack = ItemStack.of(facadeTag.getCompound("item"));
                    if (dir != null && !facadeStack.isEmpty() && facadeStack.getItem() instanceof IFacadeItem facadeItem) {
                        IFacadePart facadePart = facadeItem.createPartFromItemStack(facadeStack, dir);
                        if (facadePart != null) {
                            facadeContainer.addFacade(facadePart);
                        }
                    }
                }
            }
        }

        partHost.markForSave();
        partHost.markForUpdate();
    }

    private static void placePart(IPartHost partHost, @Nullable Direction side, CompoundTag partTag, @Nullable Player player) {
        ResourceLocation partId = ResourceLocation.tryParse(partTag.getString("partId"));
        if (partId == null) return;

        IPartItem<?> partItem = IPartItem.byId(partId);
        if (partItem == null) return;

        IPart placedPart = partHost.addPart(partItem, side, player);
        if (placedPart == null) return;

        // Install upgrade cards BEFORE importing settings so capacity/fuzzy/redstone settings apply properly
        if (placedPart instanceof IUpgradeableObject upgradeable && partTag.contains("upgrades", Tag.TAG_LIST)) {
            IUpgradeInventory upgrades = upgradeable.getUpgrades();
            ListTag upgradesList = partTag.getList("upgrades", Tag.TAG_COMPOUND);
            for (int i = 0; i < upgradesList.size(); i++) {
                ItemStack card = ItemStack.of(upgradesList.getCompound(i));
                if (!card.isEmpty()) {
                    upgrades.addItems(card);
                }
            }
        }

        // Import all part settings (filters, priority, redstone mode, fuzzy mode, custom name, etc.)
        if (partTag.contains("settings", Tag.TAG_COMPOUND)) {
            CompoundTag settings = partTag.getCompound("settings").copy();
            settings.remove("upgrades"); // Upgrades were already installed above
            placedPart.importSettings(SettingsFrom.MEMORY_CARD, settings, null);
        }
    }

    public static CompoundTag rotate90Degrees(CompoundTag tag) {
        if (!isAE2CableTag(tag)) return tag;

        CompoundTag rotated = tag.copy();
        if (rotated.contains("parts", Tag.TAG_LIST)) {
            ListTag partsList = rotated.getList("parts", Tag.TAG_COMPOUND);
            for (int i = 0; i < partsList.size(); i++) {
                CompoundTag partTag = partsList.getCompound(i);
                String sideName = partTag.getString("side");
                if (!"center".equals(sideName)) {
                    Direction dir = Direction.byName(sideName);
                    if (dir != null && dir.getAxis().isHorizontal()) {
                        partTag.putString("side", dir.getClockWise().getName());
                    }
                }
            }
        }

        if (rotated.contains("facades", Tag.TAG_LIST)) {
            ListTag facadesList = rotated.getList("facades", Tag.TAG_COMPOUND);
            for (int i = 0; i < facadesList.size(); i++) {
                CompoundTag facadeTag = facadesList.getCompound(i);
                Direction dir = Direction.byName(facadeTag.getString("side"));
                if (dir != null && dir.getAxis().isHorizontal()) {
                    facadeTag.putString("side", dir.getClockWise().getName());
                }
            }
        }

        return rotated;
    }
}
