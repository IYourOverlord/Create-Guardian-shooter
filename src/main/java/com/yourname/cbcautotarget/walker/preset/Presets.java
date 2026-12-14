package com.yourname.cbcautotarget.walker.preset;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.walker.core.FreeGait;
import com.yourname.cbcautotarget.walker.core.PresetFitter;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

@EventBusSubscriber(modid = "cbc_autotarget")
public final class Presets extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LogUtils.getLogger();
    private static volatile Map<String, PresetDef> all = Map.of();

    private Presets() {
        super(new Gson(), "walker/presets");
    }

    @SubscribeEvent
    public static void register(AddReloadListenerEvent event) {
        event.addListener(new Presets());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<String, PresetDef> next = new HashMap<>();
        files.forEach((id, json) -> {
            PresetDef.Result r = PresetDef.parse(json.toString());
            if (r.ok()) next.put(id.getPath(), r.preset());
            else LOG.warn("[walker] preset {} {}", id, r.errors());
        });
        all = Map.copyOf(next);
    }

    public static PresetDef pick(int legs, String wanted) {
        if (FreeGait.NAME.equals(wanted) && legs >= FreeGait.MIN_LEGS) return all.get("quad_crawl");
        PresetDef p = all.get(wanted);
        return p != null && p.legCount() == legs ? p : all.get(PresetFitter.defaultName(legs));
    }
}
