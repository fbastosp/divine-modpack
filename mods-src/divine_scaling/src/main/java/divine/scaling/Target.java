package divine.scaling;

import divine.stage.Content;
import divine.stage.ModNames;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * What a line of the design names: a whole mod, an id, a pattern with *, a #tag, or everything ("*:*"). Read and matched
 * as divine_stage does for what a stage opens (Content.Rule; ModNames for a mod whose things carry another name, D-105),
 * so a name means the same all over the design. The comparison itself is here, on text: unit tests can't call the game
 * from divine_stage's finished jar.
 *
 * @param rank how precisely it names a thing: an id 4, a pattern 3, a #tag 2, a whole mod 1, everything 0 (D-079)
 */
record Target(Content.Rule rule, Set<String> otherNames, int rank) {
    /** "*:*", or the same with more stars */
    private static final Pattern EVERYTHING = Pattern.compile("\\*+(:\\*+)?");

    static Target parse(String text) {
        Content.Rule rule = Content.Rule.parse(null, text);
        return new Target(rule, rule.ns() == null ? Set.of() : ModNames.others(rule.ns()), EVERYTHING.matcher(rule.text()).matches() ? 0 : rule.weight());
    }

    boolean matches(ResourceLocation id, Predicate<String> inTag) {
        if (rule.ns() != null) return rule.ns().equals(id.getNamespace()) || otherNames.contains(id.getNamespace());
        if (rule.exact() != null) return rule.exact().equals(id.toString());
        if (rule.glob() != null) return rule.glob().matcher(id.toString()).matches();
        return inTag.test(rule.tag());
    }

    boolean everything() { return rank == 0; }
}
