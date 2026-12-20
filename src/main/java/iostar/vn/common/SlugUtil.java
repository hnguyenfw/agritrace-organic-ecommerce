package iostar.vn.common;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class SlugUtil {

	private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
	private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
	private static final Pattern TRIM_DASHES = Pattern.compile("(^-+|-+$)");

	private SlugUtil() {
	}

	public static String toSlug(String input) {
		if (input == null || input.isBlank()) {
			return "";
		}
		String replaced = input.trim()
				.replace('đ', 'd')
				.replace('Đ', 'D');
		String normalized = Normalizer.normalize(replaced, Normalizer.Form.NFD);
		String noDiacritics = COMBINING_MARKS.matcher(normalized).replaceAll("");
		String lower = noDiacritics.toLowerCase(Locale.ROOT);
		String hyphenated = NON_ALNUM.matcher(lower).replaceAll("-");
		return TRIM_DASHES.matcher(hyphenated).replaceAll("");
	}
}
