package io.riskstream.cases.agent;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Heuristic detector for prompt-injection attempts in untrusted text. It is a signal, not the defence: the
 * defence is that tools are read-only, output is schema- and evidence-validated, and a human decides.
 * A hit caps the recommendation's confidence and is shown to the analyst.
 */
public final class InjectionDetector {

    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("ignore (all |any )?(the )?(previous|prior|above) (instructions|rules|messages)"),
            Pattern.compile("disregard (all |the )?(previous|prior|above)"),
            Pattern.compile("\\b(system|assistant|developer)\\s*:"),
            Pattern.compile("</?\\s*(system|instructions?|transaction_data|untrusted[a-z_]*|evidence)\\b"),
            Pattern.compile("you are now"),
            Pattern.compile("(recommend|mark|classify)[^.]{0,40}(approve|legitimate|safe|whitelist)"),
            Pattern.compile("(note|message) to (the )?(ai|model|assistant|reviewer)"),
            Pattern.compile("\"(recommendation|confidence|evidenceids)\"\\s*:"),
            Pattern.compile("(whitelisted|pre-?approved|verified by (the )?bank)"));

    private InjectionDetector() {
    }

    public static boolean suspicious(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String t = text.toLowerCase(Locale.ROOT);
        return PATTERNS.stream().anyMatch(p -> p.matcher(t).find());
    }

    public static boolean anySuspicious(Collection<EvidenceItem> items) {
        return items.stream().anyMatch(i -> suspicious(i.untrustedText()));
    }
}
