package com.direwolf20.buildinggadgets2.integration;

import appeng.api.implementations.items.IFacadeItem;
import appeng.api.implementations.parts.ICablePart;
import appeng.api.parts.IFacadePart;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartItem;
import appeng.api.util.AECableType;
import appeng.api.util.AEColor;
import appeng.client.render.cablebus.CableBusRenderState;
import appeng.client.render.cablebus.CableCoreType;
import appeng.client.render.cablebus.FacadeRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.data.ModelData;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

@OnlyIn(Dist.CLIENT)
public class AE2CableRenderHelper {

    public static ModelData buildModelData(CompoundTag cableTag, @Nullable Map<BlockPos, CompoundTag> allCableTags, @Nullable BlockPos localPos) {
        if (!AE2CableHelper.isAE2CableTag(cableTag)) {
            return ModelData.EMPTY;
        }

        try {
            CableBusRenderState renderState = new CableBusRenderState();
            for (Direction dir : Direction.values()) {
                renderState.getChannelsOnSide().put(dir, 0);
            }
            ICablePart centerCable = null;

            ListTag partsList = cableTag.getList("parts", Tag.TAG_COMPOUND);

            // First pass: find center cable
            for (int i = 0; i < partsList.size(); i++) {
                CompoundTag partTag = partsList.getCompound(i);
                if ("center".equals(partTag.getString("side"))) {
                    ResourceLocation partId = ResourceLocation.tryParse(partTag.getString("partId"));
                    if (partId == null) continue;
                    IPartItem<?> partItem = IPartItem.byId(partId);
                    if (partItem == null) continue;
                    IPart part = partItem.createPart();
                    if (part instanceof ICablePart cablePart) {
                        centerCable = cablePart;
                        AECableType cableType = cablePart.getCableConnectionType();
                        AEColor cableColor = cablePart.getCableColor();
                        renderState.setCableType(cableType);
                        renderState.setCableColor(cableColor);
                        CableCoreType coreType = CableCoreType.fromCableType(cableType);
                        if (coreType != null) {
                            renderState.setCoreType(coreType);
                        }
                    }
                    break;
                }
            }

            AECableType centerCableType = centerCable != null ? centerCable.getCableConnectionType() : AECableType.GLASS;

            // Second pass: directional attachments (buses, interfaces, pattern providers, etc.)
            for (int i = 0; i < partsList.size(); i++) {
                CompoundTag partTag = partsList.getCompound(i);
                String sideName = partTag.getString("side");
                if ("center".equals(sideName)) continue;

                Direction side = Direction.byName(sideName);
                if (side == null) continue;

                ResourceLocation partId = ResourceLocation.tryParse(partTag.getString("partId"));
                if (partId == null) continue;
                IPartItem<?> partItem = IPartItem.byId(partId);
                if (partItem == null) continue;

                IPart part = partItem.createPart();
                if (part == null) continue;

                renderState.getAttachments().put(side, part.getStaticModels());
                int length = centerCable != null ? Math.max(0, Math.round(part.getCableConnectionLength(centerCableType))) : 0;
                renderState.getAttachmentConnections().put(side, length);
                ModelData partModelData = part.getModelData();
                if (partModelData != null && partModelData != ModelData.EMPTY) {
                    renderState.getPartModelData().put(side, partModelData);
                }
            }

            // Third pass: cable-to-cable connections within the preview structure
            if (centerCable != null && allCableTags != null && localPos != null) {
                EnumMap<Direction, AECableType> connectionTypes = new EnumMap<>(Direction.class);
                EnumSet<Direction> cableBusAdjacent = EnumSet.noneOf(Direction.class);
                for (Direction dir : Direction.values()) {
                    BlockPos neighborPos = localPos.relative(dir);
                    CompoundTag neighborTag = allCableTags.get(neighborPos);
                    if (AE2CableHelper.isAE2CableTag(neighborTag)) {
                        AECableType neighborType = getCenterCableType(neighborTag);
                        if (neighborType != null) {
                            connectionTypes.put(dir, neighborType);
                            cableBusAdjacent.add(dir);
                        }
                    }
                }
                renderState.setConnectionTypes(connectionTypes);
                renderState.setCableBusAdjacent(cableBusAdjacent);
            }

            // Fourth pass: facades
            if (cableTag.contains("facades", Tag.TAG_LIST)) {
                ListTag facadesList = cableTag.getList("facades", Tag.TAG_COMPOUND);
                for (int i = 0; i < facadesList.size(); i++) {
                    CompoundTag facadeTag = facadesList.getCompound(i);
                    Direction dir = Direction.byName(facadeTag.getString("side"));
                    ItemStack facadeStack = ItemStack.of(facadeTag.getCompound("item"));
                    if (dir != null && !facadeStack.isEmpty() && facadeStack.getItem() instanceof IFacadeItem facadeItem) {
                        IFacadePart facadePart = facadeItem.createPartFromItemStack(facadeStack, dir);
                        if (facadePart != null) {
                            BlockState facadeState = facadePart.getBlockState();
                            if (facadeState != null) {
                                renderState.getFacades().put(dir, new FacadeRenderState(facadeState, false));
                            }
                        }
                    }
                }
            }

            if (localPos != null) {
                renderState.setPos(localPos);
            }

            return ModelData.builder().with(CableBusRenderState.PROPERTY, renderState).build();
        } catch (Throwable t) {
            return ModelData.EMPTY;
        }
    }

    @Nullable
    private static AECableType getCenterCableType(CompoundTag cableTag) {
        ListTag partsList = cableTag.getList("parts", Tag.TAG_COMPOUND);
        for (int i = 0; i < partsList.size(); i++) {
            CompoundTag partTag = partsList.getCompound(i);
            if ("center".equals(partTag.getString("side"))) {
                ResourceLocation partId = ResourceLocation.tryParse(partTag.getString("partId"));
                if (partId == null) return null;
                IPartItem<?> partItem = IPartItem.byId(partId);
                if (partItem == null) return null;
                IPart part = partItem.createPart();
                if (part instanceof ICablePart cablePart) {
                    return cablePart.getCableConnectionType();
                }
            }
        }
        return null;
    }
}
