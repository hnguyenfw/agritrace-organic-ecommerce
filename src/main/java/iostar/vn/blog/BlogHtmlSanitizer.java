package iostar.vn.blog;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Simple, readable HTML & text sanitizer to prevent Stored XSS in blog content.
 */
public final class BlogHtmlSanitizer {

	private static final Pattern DANGEROUS_BLOCK_TAGS = Pattern.compile(
			"(?is)<\\s*(script|style|iframe|object|embed|form|svg|math|noscript)\\b[^>]*>.*?</\\s*\\1\\s*>"
	);
	private static final Pattern DANGEROUS_SINGLE_TAGS = Pattern.compile(
			"(?is)<\\s*/?\\s*(script|style|iframe|object|embed|form|input|button|textarea|select|svg|math|meta|link|base)\\b[^>]*>"
	);
	private static final Pattern EVENT_HANDLER_ATTR = Pattern.compile(
			"(?is)\\s+on[a-z]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)"
	);
	private static final Pattern DANGEROUS_PROTOCOL = Pattern.compile(
			"(?is)(href|src|action)\\s*=\\s*([\"']?)\\s*(?:javascript|vbscript|data\\s*:\\s*text/html)\\s*:"
	);
	private static final Pattern ALL_HTML_TAGS = Pattern.compile("(?s)<[^>]*>");

	private BlogHtmlSanitizer() {
	}

	public static String sanitizeHtml(String rawHtml) {
		if (rawHtml == null) {
			return null;
		}
		String clean = DANGEROUS_BLOCK_TAGS.matcher(rawHtml).replaceAll("");
		clean = DANGEROUS_SINGLE_TAGS.matcher(clean).replaceAll("");
		clean = EVENT_HANDLER_ATTR.matcher(clean).replaceAll("");
		clean = DANGEROUS_PROTOCOL.matcher(clean).replaceAll("$1=$2#blocked:");
		return clean.trim();
	}

	public static String sanitizePlainText(String rawText) {
		if (rawText == null) {
			return null;
		}
		String clean = DANGEROUS_BLOCK_TAGS.matcher(rawText).replaceAll("");
		clean = ALL_HTML_TAGS.matcher(clean).replaceAll("");
		clean = clean.trim();
		return clean.isEmpty() ? null : clean;
	}

	public static String sanitizeUrl(String rawUrl) {
		if (rawUrl == null || rawUrl.isBlank()) {
			return null;
		}
		String trimmed = rawUrl.trim();
		String lower = trimmed.toLowerCase(Locale.ROOT);
		if (lower.startsWith("http://") || lower.startsWith("https://") || trimmed.startsWith("/")) {
			return trimmed;
		}
		return null;
	}
}
