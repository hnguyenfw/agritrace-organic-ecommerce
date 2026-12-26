package iostar.vn.support;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.stereotype.Component;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class SupportCsrfValidator {

	private final XorCsrfTokenRequestAttributeHandler csrfTokenHandler = new XorCsrfTokenRequestAttributeHandler();

	public boolean isValid(CsrfToken expectedToken, String providedToken) {
		if (expectedToken == null
				|| expectedToken.getToken() == null
				|| expectedToken.getToken().isBlank()
				|| providedToken == null
				|| providedToken.isBlank()) {
			return false;
		}

		String expectedHeader = expectedToken.getHeaderName();
		HttpServletRequest proxyRequest = (HttpServletRequest) Proxy.newProxyInstance(
				HttpServletRequest.class.getClassLoader(),
				new Class<?>[] { HttpServletRequest.class },
				(proxy, method, args) -> {
					String name = method.getName();
					if ("getHeader".equals(name)
							&& args != null
							&& args.length == 1
							&& expectedHeader != null
							&& expectedHeader.equalsIgnoreCase(String.valueOf(args[0]))) {
						return providedToken;
					}
					if ("getParameter".equals(name)) {
						return null;
					}
					return defaultValue(method.getReturnType());
				}
		);

		String resolved;
		try {
			resolved = csrfTokenHandler.resolveCsrfTokenValue(proxyRequest, expectedToken);
		} catch (IllegalArgumentException ex) {
			return false;
		}
		if (resolved == null) {
			return false;
		}

		return MessageDigest.isEqual(
				expectedToken.getToken().getBytes(StandardCharsets.UTF_8),
				resolved.getBytes(StandardCharsets.UTF_8)
		);
	}

	private static Object defaultValue(Class<?> returnType) {
		if (!returnType.isPrimitive()) {
			return null;
		}
		if (returnType == boolean.class) {
			return false;
		}
		if (returnType == byte.class) {
			return (byte) 0;
		}
		if (returnType == short.class) {
			return (short) 0;
		}
		if (returnType == char.class) {
			return '\0';
		}
		if (returnType == int.class) {
			return 0;
		}
		if (returnType == long.class) {
			return 0L;
		}
		if (returnType == float.class) {
			return 0f;
		}
		if (returnType == double.class) {
			return 0d;
		}
		return null;
	}
}
