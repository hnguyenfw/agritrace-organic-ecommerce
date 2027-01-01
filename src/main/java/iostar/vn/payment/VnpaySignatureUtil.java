package iostar.vn.payment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public final class VnpaySignatureUtil {

	private static final String HMAC_SHA512 = "HmacSHA512";

	private VnpaySignatureUtil() {
	}

	public static String hmacSha512(String key, String data) {
		if (key == null || data == null) {
			throw new IllegalArgumentException("HMAC key and data must not be null");
		}
		try {
			Mac mac = Mac.getInstance(HMAC_SHA512);
			SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_SHA512);
			mac.init(secretKey);
			byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(raw);
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Failed to compute HmacSHA512 signature", ex);
		}
	}

	public static String signParams(Map<String, String> params, String secret) {
		String hashData = buildHashData(params);
		return hmacSha512(secret, hashData);
	}

	public static boolean verifyParams(Map<String, String> params, String secret) {
		if (params == null || secret == null || secret.isBlank()) {
			return false;
		}
		String receivedHash = params.get("vnp_SecureHash");
		if (receivedHash == null || receivedHash.isBlank()) {
			return false;
		}
		String expectedHash = signParams(params, secret);
		return constantTimeEqualsIgnoreCase(expectedHash, receivedHash);
	}

	public static boolean constantTimeEqualsIgnoreCase(String expected, String actual) {
		if (expected == null || actual == null) {
			return false;
		}
		return MessageDigest.isEqual(
				expected.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
				actual.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
		);
	}

	public static String buildHashData(Map<String, String> params) {
		Map<String, String> sorted = filterAndSort(params);
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, String> entry : sorted.entrySet()) {
			if (sb.length() > 0) {
				sb.append('&');
			}
			sb.append(entry.getKey())
					.append('=')
					.append(URLEncoder.encode(entry.getValue(), StandardCharsets.US_ASCII));
		}
		return sb.toString();
	}

	public static String buildQueryString(Map<String, String> params) {
		Map<String, String> sorted = new TreeMap<>();
		if (params != null) {
			for (Map.Entry<String, String> entry : params.entrySet()) {
				String key = entry.getKey();
				String value = entry.getValue();
				if (key != null && value != null && !value.isBlank()) {
					sorted.put(key, value);
				}
			}
		}
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, String> entry : sorted.entrySet()) {
			if (sb.length() > 0) {
				sb.append('&');
			}
			sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.US_ASCII))
					.append('=')
					.append(URLEncoder.encode(entry.getValue(), StandardCharsets.US_ASCII));
		}
		return sb.toString();
	}

	private static Map<String, String> filterAndSort(Map<String, String> params) {
		Map<String, String> sorted = new TreeMap<>();
		if (params == null) {
			return sorted;
		}
		for (Map.Entry<String, String> entry : params.entrySet()) {
			String key = entry.getKey();
			String value = entry.getValue();
			if (key == null || value == null || value.isBlank()) {
				continue;
			}
			if ("vnp_SecureHash".equalsIgnoreCase(key) || "vnp_SecureHashType".equalsIgnoreCase(key)) {
				continue;
			}
			sorted.put(key, value);
		}
		return sorted;
	}
}
