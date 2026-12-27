package hudcompassfaces.client;

import hudcompassfaces.mixin.AgeableListModelAccessor;
import hudcompassfaces.mixin.ModelPartAccessor;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Finds the part of a mob's model that carries its face, whatever kind of model the mob uses. */
public final class HeadFinder {
    record Named<T>(String name, T part, int depth) {}

    private HeadFinder() {}

    /** Head parts of a vanilla-style model, the main body for mobs without a head, or an empty list. */
    static List<ModelPart> find(Object modelOrRenderer, List<String> wanted) {
        List<Named<ModelPart>> all = new ArrayList<>();
        collect(modelOrRenderer, all, 0);
        if (!wanted.isEmpty()) {
            List<ModelPart> parts = new ArrayList<>();
            for (String name : wanted)
                all.stream().filter(n -> n.name.equals(name) && drawable(n.part)).findFirst().ifPresent(n -> parts.add(n.part));
            if (!parts.isEmpty()) return parts;
        }
        List<ModelPart> parts = new ArrayList<>();
        if (modelOrRenderer instanceof HumanoidModel<?> human) {
            // Many modded humanoids keep their hair or helmet in the hat layer.
            parts.add(human.head);
            parts.add(human.hat);
        } else if (modelOrRenderer instanceof HeadedModel headed) {
            parts.add(headed.getHead());
        } else if (modelOrRenderer instanceof AgeableListModel<?> list) {
            ((AgeableListModelAccessor) list).hudcompassfaces$headParts().forEach(parts::add);
        }
        parts.removeIf(p -> !drawable(p));
        if (!parts.isEmpty()) return parts;

        ModelPart best = best(all.stream().filter(n -> drawable(n.part)).toList());
        if (best == null) return List.of();
        parts.add(best);
        // Some models keep ears or a nose next to the head instead of inside it.
        List<ModelPart> inside = best.getAllParts().toList();
        for (Named<ModelPart> n : all)
            if (isFeature(n.name) && drawable(n.part) && !inside.contains(n.part) && !parts.contains(n.part)) parts.add(n.part);
        return parts;
    }

    private static boolean isFeature(String name) {
        for (String word : name.replaceAll("([a-z])([A-Z0-9])", "$1_$2").toLowerCase(Locale.ROOT).split("_"))
            if (word.matches("ears?|nose|beak|snout|horns?|muzzle|jaw|mouth|eyes?|antlers?|whiskers|tusks?")) return true;
        return false;
    }

    /**
     * Stops a mob's model and the extra layers on it (wool, clothes, markings) from drawing anything but the head,
     * so the game itself can draw the head exactly as it looks in the world. Returns a task that undoes it, or null
     * when the model has no head to keep.
     */
    static Runnable isolateHead(Object model, List<?> layers, IconSpec spec) {
        List<ModelPart> heads = find(model, spec.parts());
        if (heads.isEmpty()) return null;
        Map<ModelPart, Boolean> before = new IdentityHashMap<>();
        drawOnly(model, heads, spec.hide(), before);
        for (Object layer : layers) {
            for (Class<?> c = layer.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    try {
                        field.setAccessible(true);
                        if (field.get(layer) instanceof EntityModel<?> own && own != model) drawOnly(own, find(own, spec.parts()), spec.hide(), before);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return () -> before.forEach((part, skip) -> part.skipDraw = skip);
    }

    private static void drawOnly(Object model, List<ModelPart> heads, List<String> hide, Map<ModelPart, Boolean> before) {
        List<Named<ModelPart>> all = new ArrayList<>();
        collect(model, all, 0);
        Set<ModelPart> keep = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ModelPart head : heads) {
            head.getAllParts().forEach(keep::add);
            leftOut(head, hide).forEach(p -> p.getAllParts().forEach(keep::remove));
        }
        for (Named<ModelPart> n : all) {
            if (keep.contains(n.part)) continue;
            before.putIfAbsent(n.part, n.part.skipDraw);
            n.part.skipDraw = true;
        }
    }

    /** What the icon leaves out of a part: saddles, bridles, reins and anything the hints ask to hide. */
    static List<ModelPart> leftOut(ModelPart part, List<String> hide) {
        List<Named<ModelPart>> all = new ArrayList<>();
        addTree("", part, 0, all);
        return all.stream().filter(n -> hide.contains(n.name) || n.name.matches("(?i).*(saddle|bridle|reins).*")).map(Named::part).toList();
    }

    /** The model part with this name, or null. */
    static ModelPart named(Object modelOrRenderer, String name) {
        List<Named<ModelPart>> all = new ArrayList<>();
        collect(modelOrRenderer, all, 0);
        return all.stream().filter(n -> n.name.equals(name)).map(Named::part).findFirst().orElse(null);
    }

    /** The best named candidate: a head if there is one, otherwise the trunk without limbs. */
    static <T> T best(List<Named<T>> candidates) {
        Named<T> best = null;
        int bestScore = 0;
        for (Named<T> n : candidates) {
            int score = score(n.name.toLowerCase(Locale.ROOT));
            if (score == 0) continue;
            score = score * 100 - n.depth;
            if (score > bestScore) {
                best = n;
                bestScore = score;
            }
        }
        return best == null ? null : best.part;
    }

    private static int score(String name) {
        if (name.equals("head")) return 9;
        if (name.matches("(center|main|middle)_?head|head_?(parts|main|base|1)|bone_?head|h_head|bipedhead|armorhead")) return 8;
        if (name.contains("head") && !name.matches(".*(saddle|band|wear|gear|strap|bridle|less).*")) return 7;
        if (name.matches("face|skull")) return 6;
        if (name.equals("body")) return 3;
        if (name.matches("torso|main_?body")) return 2;
        return 0;
    }

    private static boolean drawable(ModelPart part) {
        return part.getAllParts().anyMatch(p -> !p.isEmpty());
    }

    private static void collect(Object owner, List<Named<ModelPart>> out, int nesting) {
        if (owner instanceof HierarchicalModel<?> tree) addTree("", tree.root(), 0, out);
        for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                Object value;
                try {
                    field.setAccessible(true);
                    value = field.get(owner);
                } catch (Exception e) {
                    continue;
                }
                String name = field.getName();
                if (value instanceof ModelPart part) addTree(name, part, 0, out);
                else if (value instanceof ModelPart[] parts) for (ModelPart p : parts) addTree(name, p, 0, out);
                else if (value instanceof Collection<?> parts) {
                    for (Object p : parts) if (p instanceof ModelPart part) addTree(name, part, 0, out);
                } else if (value instanceof EntityModel<?> model && nesting == 0 && !(owner instanceof EntityModel<?>)) {
                    collect(model, out, 1);
                }
            }
        }
    }

    private static void addTree(String name, ModelPart part, int depth, List<Named<ModelPart>> out) {
        if (part == null || depth > 20) return;
        out.add(new Named<>(name, part, depth));
        for (Map.Entry<String, ModelPart> child : ((ModelPartAccessor) (Object) part).hudcompassfaces$children().entrySet())
            addTree(child.getKey(), child.getValue(), depth + 1, out);
    }

    /**
     * GeckoLib support without a dependency: hides every bone outside the head and returns a task that undoes it.
     * Returns null when the renderer is not a GeckoLib one or no head bone is found.
     */
    static Runnable isolateGeckoHead(Object renderer, IconSpec spec) {
        try {
            Object model = call(renderer, "getGeoModel");
            Collection<?> bones = (Collection<?>) call(call(model, "getAnimationProcessor"), "getRegisteredBones");
            List<Named<Object>> named = new ArrayList<>();
            for (Object bone : bones) {
                int depth = 0;
                for (Object p = call(bone, "getParent"); p != null; p = call(p, "getParent")) depth++;
                named.add(new Named<>((String) call(bone, "getName"), bone, depth));
            }
            List<Object> heads = new ArrayList<>();
            for (String name : spec.parts()) named.stream().filter(n -> n.name.equals(name)).forEach(n -> heads.add(n.part));
            if (heads.isEmpty()) {
                Object head = best(named.stream().filter(n -> hasCubes(n.part)).toList());
                if (head == null) return null;
                heads.add(head);
            }

            List<Object> leftOut = named.stream().filter(n -> spec.hide().contains(n.name)).map(Named::part).toList();
            List<Runnable> undo = new ArrayList<>();
            for (Object bone : bones) {
                boolean hidden = (boolean) call(bone, "isHidden"), children = (boolean) call(bone, "isHidingChildren");
                undo.add(() -> hide(bone, hidden, children));
            }
            for (Object bone : bones) {
                if (hasAncestor(bone, leftOut::contains)) {
                    hide(bone, true, true);
                    continue;
                }
                boolean inHead = hasAncestor(bone, heads::contains);
                if (!inHead) hide(bone, true, heads.stream().noneMatch(h -> hasAncestor(h, a -> a == bone)));
            }
            return () -> undo.forEach(Runnable::run);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Puts every bone of a GeckoLib model back where the model file has it. */
    public static void restGeckoBones(Object model) {
        try {
            for (Object bone : (Collection<?>) call(call(model, "getAnimationProcessor"), "getRegisteredBones")) {
                Object rest = call(bone, "getInitialSnapshot");
                if (rest == null) continue;
                for (String axis : new String[]{"X", "Y", "Z"}) {
                    bone.getClass().getMethod("setRot" + axis, float.class).invoke(bone, call(rest, "getRot" + axis));
                    bone.getClass().getMethod("setPos" + axis, float.class).invoke(bone, call(rest, "getOffset" + axis));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Another GeckoLib version; the icon then shows the mob's current pose.
        }
    }

    private static boolean hasCubes(Object bone) {
        try {
            if (!((Collection<?>) call(bone, "getCubes")).isEmpty()) return true;
            for (Object child : (Collection<?>) call(bone, "getChildBones")) if (hasCubes(child)) return true;
        } catch (ReflectiveOperationException ignored) {
        }
        return false;
    }

    private static boolean hasAncestor(Object bone, Function<Object, Boolean> test) {
        try {
            for (Object b = bone; b != null; b = call(b, "getParent")) if (test.apply(b)) return true;
        } catch (ReflectiveOperationException ignored) {
        }
        return false;
    }

    private static void hide(Object bone, boolean self, boolean children) {
        try {
            bone.getClass().getMethod("setHidden", boolean.class).invoke(bone, self);
            bone.getClass().getMethod("setChildrenHidden", boolean.class).invoke(bone, children);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }
}
