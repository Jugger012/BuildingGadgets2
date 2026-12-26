package com.direwolf20.buildinggadgets2.common.network.packets;

import com.direwolf20.buildinggadgets2.common.events.ServerTickHandler;
import com.direwolf20.buildinggadgets2.common.network.PacketHandler;
import com.direwolf20.buildinggadgets2.common.worlddata.BG2Data;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

public class PacketRequestCopyData {
    private UUID gadgetUUID;
    private UUID copyUUID;

    public PacketRequestCopyData(UUID gadgetUUID, UUID copyUUID) {
        this.gadgetUUID = gadgetUUID;
        this.copyUUID = copyUUID;
    }

    public static PacketRequestCopyData decode(FriendlyByteBuf buf) {
        return new PacketRequestCopyData(buf.readUUID(), buf.readUUID());
    }

    public static void encode(PacketRequestCopyData message, FriendlyByteBuf buf) {
        buf.writeUUID(message.gadgetUUID);
        buf.writeUUID(message.copyUUID);
    }

    public static void handle(PacketRequestCopyData message, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            ServerPlayer sender = context.get().getSender();
            if (sender == null) {
                return;
            }
            //No longer testing these, since we can call it from the Template Manager
            /*ItemStack gadget = BaseGadget.getGadget(sender);
            if (gadget.isEmpty() || !(gadget.getItem() instanceof GadgetCopyPaste || gadget.getItem() instanceof GadgetCutPaste)) {
                return;
            }
            if (!GadgetNBT.getUUID(gadget).equals(message.gadgetUUID)) //This should almost never happen but lets confirm?
                return;*/

            if (ServerTickHandler.gadgetWorking(message.gadgetUUID)) { //Todo Cut and Paste gadget only
                //System.out.println("Gadget still working!");
                return; //If the gadget is mid cut, don't sync data
            }

            BG2Data bg2Data = BG2Data.get(Objects.requireNonNull(sender.level().getServer()).overworld());
            CompoundTag tag = bg2Data.getCopyPasteListAsNBTMap(message.gadgetUUID, false);
            if (com.direwolf20.buildinggadgets2.integration.AE2Integration.isLoaded()) {
                java.util.ArrayList<com.direwolf20.buildinggadgets2.util.datatypes.TagPos> teMap = bg2Data.peekTEMap(message.gadgetUUID);
                if (teMap != null && !teMap.isEmpty()) {
                    net.minecraft.nbt.ListTag teList = new net.minecraft.nbt.ListTag();
                    for (com.direwolf20.buildinggadgets2.util.datatypes.TagPos tagPos : teMap) {
                        if (tagPos.tag != null && com.direwolf20.buildinggadgets2.integration.AE2CableHelper.isAE2CableTag(tagPos.tag)) {
                            // Send only visual fields (parts side/partId and facades) to keep packets tiny
                            CompoundTag lightTag = new CompoundTag();
                            lightTag.putBoolean(com.direwolf20.buildinggadgets2.integration.AE2CableHelper.AE2_CABLE_TAG_KEY, true);
                            if (tagPos.tag.contains("parts", net.minecraft.nbt.Tag.TAG_LIST)) {
                                net.minecraft.nbt.ListTag srcParts = tagPos.tag.getList("parts", net.minecraft.nbt.Tag.TAG_COMPOUND);
                                net.minecraft.nbt.ListTag dstParts = new net.minecraft.nbt.ListTag();
                                for (int i = 0; i < srcParts.size(); i++) {
                                    CompoundTag sp = srcParts.getCompound(i);
                                    CompoundTag dp = new CompoundTag();
                                    dp.putString("side", sp.getString("side"));
                                    dp.putString("partId", sp.getString("partId"));
                                    dstParts.add(dp);
                                }
                                lightTag.put("parts", dstParts);
                            }
                            if (tagPos.tag.contains("facades", net.minecraft.nbt.Tag.TAG_LIST)) {
                                lightTag.put("facades", tagPos.tag.getList("facades", net.minecraft.nbt.Tag.TAG_COMPOUND).copy());
                            }
                            CompoundTag entry = new CompoundTag();
                            entry.put("tedata", lightTag);
                            entry.put("blockpos", net.minecraft.nbt.NbtUtils.writeBlockPos(tagPos.pos));
                            teList.add(entry);
                        }
                    }
                    if (!teList.isEmpty()) {
                        tag.put("bg2_te_data", teList);
                    }
                }
            }
            PacketHandler.sendTo(new PacketSendCopyData(message.gadgetUUID, message.copyUUID, tag), sender);
        });

        context.get().setPacketHandled(true);
    }
}
