package hudcompassfaces.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Optional hints for one kind of mob, read from {@code assets/<namespace>/hudcompassfaces/<mob>.json}.
 * Everything left out is worked out automatically.
 *
 * @param parts model parts (or GeckoLib bones) to draw; empty means find the head, "*" means the whole mob
 * @param view  which side to look from
 * @param rotate extra rotation in degrees (x, y, z) per part, for example to open a mouth or a lid
 * @param keep  share of the height to keep, measured from the top; 0 means decide automatically
 */
public record IconSpec(List<String> parts, View view, Map<String, float[]> rotate, float keep) {
    public enum View { AUTO, FRONT, SIDE }

    public static final String WHOLE = "*";
    public static final IconSpec AUTO = new IconSpec(List.of(), View.AUTO, Map.of(), 0);
    public static final IconSpec WHOLE_SIDE = new IconSpec(List.of(WHOLE), View.SIDE, Map.of(), 0);

    public static IconSpec load(EntityType<?> type) throws IOException {
        ResourceLocation file = EntityType.getKey(type).withPath(p -> "hudcompassfaces/" + p + ".json");
        var resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) return AUTO;
        try (var reader = resource.get().openAsReader()) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            List<String> parts = new ArrayList<>();
            if (json.has("parts")) GsonHelper.getAsJsonArray(json, "parts").forEach(e -> parts.add(e.getAsString()));
            View view = View.valueOf(GsonHelper.getAsString(json, "view", "auto").toUpperCase(java.util.Locale.ROOT));
            Map<String, float[]> rotate = new HashMap<>();
            if (json.has("rotate")) for (var entry : GsonHelper.getAsJsonObject(json, "rotate").entrySet()) {
                var angles = entry.getValue().getAsJsonArray();
                rotate.put(entry.getKey(), new float[]{angles.get(0).getAsFloat(), angles.get(1).getAsFloat(), angles.get(2).getAsFloat()});
            }
            return new IconSpec(parts, view, rotate, GsonHelper.getAsFloat(json, "keep", 0));
        }
    }
}
