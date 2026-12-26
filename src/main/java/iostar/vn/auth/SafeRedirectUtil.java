package iostar.vn.auth;

import java.util.Locale;

public final class SafeRedirectUtil {

	private static final int MAX_LENGTH = 500;
	private static final String USER_FALLBACK = "/";
	private static final String ADMIN_FALLBACK = "/admin/dashboard";

	private SafeRedirectUtil() {
	}

	public static String sanitize(String rawNext) {
		if (rawNext == null || rawNext.length() > MAX_LENGTH) {
			return null;
		}
		for (int i = 0; i < rawNext.length(); i++) {
			char c = rawNext.charAt(i);
			if (c < 0x20 || c == 0x7F || c == '\\') {
				return null;
			}
		}
		String candidate = rawNext.trim();
		if (candidate.isEmpty() || !candidate.startsWith("/") || candidate.startsWith("//")) {
			return null;
		}
		String path = extractPath(candidate);
		if (isAuthPath(path)) {
			return null;
		}
		return candidate;
	}

	public static String sanitizeForRole(String rawNext, boolean isAdmin) {
		String fallback = isAdmin ? ADMIN_FALLBACK : USER_FALLBACK;
		String clean = sanitize(rawNext);
		if (clean == null) {
			return fallback;
		}
		String lowerPath = extractPath(clean).toLowerCase(Locale.ROOT);
		boolean isAdminPath = "/admin".equals(lowerPath) || lowerPath.startsWith("/admin/");
		if (isAdmin != isAdminPath) {
			return fallback;
		}
		return clean;
	}

	private static String extractPath(String target) {
		int end = target.length();
		for (int i = 0; i < target.length(); i++) {
			char c = target.charAt(i);
			if (c == '?' || c == '#' || c == ';') {
				end = i;
				break;
			}
		}
		return target.substring(0, end);
	}

	private static boolean isAuthPath(String path) {
		String lower = path.toLowerCase(Locale.ROOT);
		return "/dang-nhap".equals(lower)
				|| lower.startsWith("/dang-nhap/")
				|| "/dang-xuat".equals(lower)
				|| lower.startsWith("/dang-xuat/");
	}
}
