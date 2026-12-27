package local.virtualores.client;

import local.virtualores.OreKind;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.LevelStem;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Dimension IDs and actual build-height ranges from the selected creation context. */
public record PreviewDimension(String id, String label, int minY, int maxY) {
    public static String label(String id) {
        return switch(id) {
            case "minecraft:overworld" -> "Верхний мир";
            case "minecraft:the_nether" -> "Незер";
            case "minecraft:the_end" -> "Энд";
            case OreKind.UNASSIGNED -> "Не определено";
            default -> id;
        };
    }
    public static List<PreviewDimension> discover(Registry<LevelStem> dimensions) {
        List<PreviewDimension> result=new ArrayList<>();
        dimensions.entrySet().forEach(e -> {
            var type=e.getValue().type().value();
            String id=e.getKey().location().toString();
            result.add(new PreviewDimension(id,label(id),type.minY(),type.minY()+type.height()-1));
        });
        result.sort(Comparator.comparingInt((PreviewDimension d) -> switch(d.id) {
            case "minecraft:overworld" -> 0; case "minecraft:the_nether" -> 1; case "minecraft:the_end" -> 2; default -> 3;
        }).thenComparing(PreviewDimension::id));
        result.add(new PreviewDimension(OreKind.UNASSIGNED,label(OreKind.UNASSIGNED),-64,319));
        return result;
    }
}
