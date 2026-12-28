package hudcompassfaces.client;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class FacesConfig {
    public enum IconMode { HEAD_FIRST, FULL_BODY, OFF }

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<IconMode> ICON_MODE = B
            .comment("HEAD_FIRST: use the mob's head, or its whole body when no head is found.",
                    "FULL_BODY: always use the whole body.", "OFF: coloured dots only.")
            .translation("hudcompassfaces.config.iconMode").defineEnum("iconMode", IconMode.HEAD_FIRST);
    public static final ModConfigSpec.BooleanValue SHOW_HOSTILE = B
            .translation("hudcompassfaces.config.showHostile").define("showHostile", true);
    public static final ModConfigSpec.BooleanValue SHOW_PEACEFUL = B
            .translation("hudcompassfaces.config.showPeaceful").define("showPeaceful", true);
    public static final ModConfigSpec.BooleanValue SHOW_PLAYERS = B
            .comment("HUD Compass can also show players by itself when it is installed on the server.")
            .translation("hudcompassfaces.config.showPlayers").define("showPlayers", false);
    public static final ModConfigSpec.IntValue RANGE = B
            .comment("Distance in blocks.")
            .translation("hudcompassfaces.config.range").defineInRange("range", 48, 8, 256);
    public static final ModConfigSpec.IntValue MAX_ICONS = B
            .translation("hudcompassfaces.config.maxIcons").defineInRange("maxIcons", 16, 1, 100);
    public static final ModConfigSpec.IntValue FACE_SIZE = B
            .comment("Size of an ordinary 8 pixel wide face, such as a zombie's. Every other mob uses the same pixel size,",
                    "so mobs with more pixels look larger. Rounded so that pixels stay sharp.")
            .translation("hudcompassfaces.config.faceSize").defineInRange("faceSize", 4, 1, 16);
    public static final ModConfigSpec.IntValue BORDER = B
            .comment("Thickness of the border around icons. 0 turns it off.")
            .translation("hudcompassfaces.config.border").defineInRange("border", 1, 0, 4);
    public static final ModConfigSpec.ConfigValue<String> BORDER_COLOR = B
            .comment("Border colour as #RRGGBB.")
            .translation("hudcompassfaces.config.borderColor")
            .define("borderColor", "#000000", o -> o instanceof String c && c.matches("#[0-9a-fA-F]{6}"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> HIDDEN = B
            .comment("Entity ids that are never shown, for example \"minecraft:bat\".")
            .translation("hudcompassfaces.config.hidden")
            .defineListAllowEmpty("hidden", List.of("minecraft:bat"), () -> "minecraft:bat",
                    o -> o instanceof String s && ResourceLocation.tryParse(s) != null);

    public static final ModConfigSpec SPEC = B.build();

    private FacesConfig() {}

    /** In the byte order textures use: alpha, blue, green, red. */
    static int borderColor() {
        int rgb = Integer.parseInt(BORDER_COLOR.get().substring(1), 16);
        return 0xFF000000 | (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16 & 0xFF;
    }
}
