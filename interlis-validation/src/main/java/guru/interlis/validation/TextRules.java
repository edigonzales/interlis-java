package guru.interlis.validation;

import guru.interlis.model.LanguageVersion;
import guru.interlis.model.TextKind;

import java.nio.charset.Charset;
import java.nio.charset.UnsupportedCharsetException;
import java.util.Optional;

final class TextRules {
    // Non-ASCII entries in Annex B (2.3) and Annex D (2.4).
    private static final String REPERTOIRE_23 = "§«»ÄÆÇÈÉÑÖÜàáâäæçèéêëìíîïñòóôõöùúûü€";
    private static final String REPERTOIRE_24 = "£§«»ÀÁÂÃÄÅÆÇÈÉÊËÌÍÎÏÐÑÒÓÔÕÖØÙÚÛÜÝÞßàáâãäåæçèéêëìíîïðñòóôõöøùúûüýþÿ€";

    private TextRules() { }

    static RepertoireResult repertoire(String value, TextKind kind, LanguageVersion language,
                                       Optional<String> charset) {
        var characters = value.codePoints().iterator();
        var defaults = language == LanguageVersion.ILI24 ? REPERTOIRE_24 : REPERTOIRE_23;
        boolean standard = true;
        while (characters.hasNext()) {
            int cp = characters.nextInt();
            if (Character.isISOControl(cp)) {
                if (kind != TextKind.MTEXT || cp != 9 && cp != 10 && cp != 13) {
                    return RepertoireResult.REJECTED;
                }
            } else if (cp >= 0xD800 && cp <= 0xDFFF) {
                return RepertoireResult.REJECTED;
            } else if (!(cp >= 32 && cp <= 126) && defaults.indexOf(cp) < 0) {
                standard = false;
            }
        }
        if (charset.isEmpty()) {
            // An extension repertoire can be agreed externally; the neutral stream
            // carries no such agreement. Keep the Annex fallback's uncertainty visible.
            return standard ? RepertoireResult.ACCEPTED : RepertoireResult.UNKNOWN;
        }
        try {
            // The model declares a processing repertoire, not an exclusive transfer repertoire.
            return Charset.forName(charset.orElseThrow()).newEncoder().canEncode(value)
                    ? RepertoireResult.ACCEPTED : RepertoireResult.UNKNOWN;
        } catch (UnsupportedCharsetException | java.nio.charset.IllegalCharsetNameException unsupported) {
            return RepertoireResult.UNKNOWN;
        }
    }

    enum RepertoireResult { ACCEPTED, REJECTED, UNKNOWN }
}
