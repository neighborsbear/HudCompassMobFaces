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
 * @param hide  model parts (or bones) to leave out, together with everything attached to them
 * @param view  which side to look from
 * @param rotate extra rotation in degrees (x, y, z) per part, for example to open a mouth or a lid
 * @param move extra offset in texture pixels (x, y down, z back) per part
 * @param keep  share of the height to keep, measured from the top; 0 means decide automatically
 * @param length share of the length to keep in a side view, measured from the front; 0 means all of it
 */
public record IconSpec(List<String> parts, List<String> hide, View view, Map<String, float[]> rotate, Map<String, float[]> move, float keep, float length) {
    public enum View { AUTO, FRONT, SIDE }

    public static final String WHOLE = "*";
    public static final IconSpec AUTO = new IconSpec(List.of(), List.of(), View.AUTO, Map.of(), Map.of(), 0, 0);
    public static final IconSpec WHOLE_SIDE = new IconSpec(List.of(WHOLE), List.of(), View.SIDE, Map.of(), Map.of(), 0, 0);

    public static IconSpec load(EntityType<?> type) throws IOException {
        ResourceLocation file = EntityType.getKey(type).withPath(p -> "hudcompassfaces/" + p + ".json");
        var resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) return AUTO;
        try (var reader = resource.get().openAsReader()) {
            return parse(JsonParser.parseReader(reader).getAsJsonObject());
        }
    }

    static IconSpec parse(JsonObject json) {
        View view = View.valueOf(GsonHelper.getAsString(json, "view", "auto").toUpperCase(java.util.Locale.ROOT));
        return new IconSpec(names(json, "parts"), names(json, "hide"), view, vectors(json, "rotate"), vectors(json, "move"), GsonHelper.getAsFloat(json, "keep", 0),
                GsonHelper.getAsFloat(json, "length", 0));
    }

    private static Map<String, float[]> vectors(JsonObject json, String key) {
        Map<String, float[]> parts = new HashMap<>();
        if (json.has(key)) for (var entry : GsonHelper.getAsJsonObject(json, key).entrySet()) {
            var xyz = entry.getValue().getAsJsonArray();
            parts.put(entry.getKey(), new float[]{xyz.get(0).getAsFloat(), xyz.get(1).getAsFloat(), xyz.get(2).getAsFloat()});
        }
        return parts;
    }

    private static List<String> names(JsonObject json, String key) {
        List<String> names = new ArrayList<>();
        if (json.has(key)) GsonHelper.getAsJsonArray(json, key).forEach(e -> names.add(e.getAsString()));
        return names;
    }
}
