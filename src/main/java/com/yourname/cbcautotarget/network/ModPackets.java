package com.yourname.cbcautotarget.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public class ModPackets {

    public static void register(IEventBus modBus) {
        modBus.addListener(ModPackets::onRegisterPayloads);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");

        r.playToServer(ToggleActivePacket.TYPE,        ToggleActivePacket.CODEC,        ToggleActivePacket::handle);
        r.playToServer(UpdateFilterPacket.TYPE,        UpdateFilterPacket.CODEC,        UpdateFilterPacket::handle);
        r.playToServer(UpdateWhitelistPacket.TYPE,     UpdateWhitelistPacket.CODEC,     UpdateWhitelistPacket::handle);
        r.playToServer(ToggleRotationAxisPacket.TYPE,  ToggleRotationAxisPacket.CODEC,  ToggleRotationAxisPacket::handle);
        r.playToServer(SetFireFrequencyPacket.TYPE,    SetFireFrequencyPacket.CODEC,    SetFireFrequencyPacket::handle);

        r.playToClient(HiddenBlocksPacket.TYPE, HiddenBlocksPacket.CODEC, HiddenBlocksPacket::handle);
        r.playToClient(SyncWhitelistPacket.TYPE, SyncWhitelistPacket.CODEC, SyncWhitelistPacket::handle);

        r.playToServer(ToggleCommanderPacket.TYPE,          ToggleCommanderPacket.CODEC,          ToggleCommanderPacket::handle);
        r.playToServer(UpdateCommanderFilterPacket.TYPE,    UpdateCommanderFilterPacket.CODEC,    UpdateCommanderFilterPacket::handle);
        r.playToServer(UpdateCommanderWhitelistPacket.TYPE, UpdateCommanderWhitelistPacket.CODEC, UpdateCommanderWhitelistPacket::handle);
        r.playToServer(UpdateCommanderKeyPacket.TYPE,       UpdateCommanderKeyPacket.CODEC,       UpdateCommanderKeyPacket::handle);

        r.playToClient(SyncCommanderDataPacket.TYPE, SyncCommanderDataPacket.CODEC, SyncCommanderDataPacket::handle);

        r.playToServer(SaveMachineSoulConfigPacket.TYPE, SaveMachineSoulConfigPacket.CODEC, SaveMachineSoulConfigPacket::handle);

        r.playToServer(ToggleMachineSoulSearchPacket.TYPE, ToggleMachineSoulSearchPacket.CODEC, ToggleMachineSoulSearchPacket::handle);

        r.playToServer(ToggleMachineSoulSubLevelOnlyPacket.TYPE, ToggleMachineSoulSubLevelOnlyPacket.CODEC, ToggleMachineSoulSubLevelOnlyPacket::handle);

        r.playToServer(ToggleMachineSoulGyroStabilizationPacket.TYPE, ToggleMachineSoulGyroStabilizationPacket.CODEC, ToggleMachineSoulGyroStabilizationPacket::handle);
        r.playToServer(ToggleMachineSoulWalkerPacket.TYPE, ToggleMachineSoulWalkerPacket.CODEC, ToggleMachineSoulWalkerPacket::handle);
        r.playToServer(ToggleMachineSoulSynaxisDestroyPacket.TYPE, ToggleMachineSoulSynaxisDestroyPacket.CODEC, ToggleMachineSoulSynaxisDestroyPacket::handle);
        r.playToServer(ToggleMachineSoulStructureDestroyPacket.TYPE, ToggleMachineSoulStructureDestroyPacket.CODEC, ToggleMachineSoulStructureDestroyPacket::handle);

        r.playToServer(ToggleMachineSoulCreativeLockPacket.TYPE, ToggleMachineSoulCreativeLockPacket.CODEC, ToggleMachineSoulCreativeLockPacket::handle);

        r.playToServer(ToggleMachineSoulTargetPlayersPacket.TYPE, ToggleMachineSoulTargetPlayersPacket.CODEC, ToggleMachineSoulTargetPlayersPacket::handle);

        r.playToServer(SwitchMachineSoulTabPacket.TYPE,    SwitchMachineSoulTabPacket.CODEC,    SwitchMachineSoulTabPacket::handle);
        r.playToServer(GoHomeMachineSoulPacket.TYPE,       GoHomeMachineSoulPacket.CODEC,       GoHomeMachineSoulPacket::handle);
        r.playToServer(SaveMachineSoulVisionPacket.TYPE,   SaveMachineSoulVisionPacket.CODEC,   SaveMachineSoulVisionPacket::handle);
        r.playToServer(SaveMachineSoulMovePacket.TYPE,     SaveMachineSoulMovePacket.CODEC,     SaveMachineSoulMovePacket::handle);
        r.playToServer(SaveMachineSoulActionPacket.TYPE,   SaveMachineSoulActionPacket.CODEC,   SaveMachineSoulActionPacket::handle);
        r.playToServer(BeginSoulDirectBindPacket.TYPE,     BeginSoulDirectBindPacket.CODEC,     BeginSoulDirectBindPacket::handle);

        r.playToClient(SyncMachineSoulStatusPacket.TYPE, SyncMachineSoulStatusPacket.CODEC, SyncMachineSoulStatusPacket::handle);

        r.playToServer(UpdateMachineSoulPlayerFilterPacket.TYPE, UpdateMachineSoulPlayerFilterPacket.CODEC, UpdateMachineSoulPlayerFilterPacket::handle);
        r.playToClient(SyncMachineSoulPlayerFilterPacket.TYPE,   SyncMachineSoulPlayerFilterPacket.CODEC,  SyncMachineSoulPlayerFilterPacket::handle);
        r.playToServer(UpdateMachineSoulCommanderFilterPacket.TYPE, UpdateMachineSoulCommanderFilterPacket.CODEC, UpdateMachineSoulCommanderFilterPacket::handle);
        r.playToClient(SyncMachineSoulCommanderFilterPacket.TYPE,   SyncMachineSoulCommanderFilterPacket.CODEC,  SyncMachineSoulCommanderFilterPacket::handle);
    }
}