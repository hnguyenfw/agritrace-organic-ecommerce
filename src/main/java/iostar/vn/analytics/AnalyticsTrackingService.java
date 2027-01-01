package iostar.vn.analytics;

import iostar.vn.order.Order;
import iostar.vn.order.OrderStatus;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AnalyticsTrackingService {

	public static final String ATTR_VISITOR_SESSION_ID = "AT_VISITOR_SESSION_ID";
	public static final String ATTR_UTM_SOURCE = "AT_UTM_SOURCE";
	public static final String ATTR_UTM_MEDIUM = "AT_UTM_MEDIUM";
	public static final String ATTR_UTM_CAMPAIGN = "AT_UTM_CAMPAIGN";
	public static final String ATTR_REFERRER = "AT_REFERRER";
	private static final String COOKIE_VISITOR_ID = "at_vid";
	private static final String COOKIE_UTM = "at_utm";
	private static final String REQ_ATTR_ATTRIBUTION = "AT_RESOLVED_ATTRIBUTION";

	private final AnalyticsEventRepository eventRepository;
	private final Clock clock;

	public record SessionAttribution(
			String sessionId,
			String utmSource,
			String utmMedium,
			String utmCampaign,
			String referrer,
			String deviceType
	) {
	}

	public SessionAttribution resolveAttribution(HttpServletRequest request) {
		return resolveAttribution(request, null);
	}

	public SessionAttribution resolveAttribution(HttpServletRequest request, HttpServletResponse response) {
		Object cached = request.getAttribute(REQ_ATTR_ATTRIBUTION);
		if (cached instanceof SessionAttribution attr) {
			return attr;
		}

		// Never force-create an HttpSession for anonymous guests
		HttpSession session = request.getSession(false);

		String visitorSessionId = session != null ? (String) session.getAttribute(ATTR_VISITOR_SESSION_ID) : null;
		if (isBlank(visitorSessionId)) {
			visitorSessionId = readCookie(request, COOKIE_VISITOR_ID);
		}
		if (isBlank(visitorSessionId)) {
			visitorSessionId = UUID.randomUUID().toString();
		}
		if (session != null) {
			session.setAttribute(ATTR_VISITOR_SESSION_ID, visitorSessionId);
		} else if (response != null) {
			writeCookie(response, COOKIE_VISITOR_ID, visitorSessionId, 86400);
		}

		String paramSource = cleanParam(request.getParameter("utm_source"), 80);
		String paramMedium = cleanParam(request.getParameter("utm_medium"), 80);
		String paramCampaign = cleanParam(request.getParameter("utm_campaign"), 120);
		String headerReferer = cleanReferer(request.getHeader("Referer"));

		String currentSource = session != null ? (String) session.getAttribute(ATTR_UTM_SOURCE) : null;
		String currentMedium = session != null ? (String) session.getAttribute(ATTR_UTM_MEDIUM) : null;
		String currentCampaign = session != null ? (String) session.getAttribute(ATTR_UTM_CAMPAIGN) : null;
		String currentReferrer = session != null ? (String) session.getAttribute(ATTR_REFERRER) : null;

		if (isBlank(currentSource)) {
			String[] cookieUtm = parseUtmCookie(readCookie(request, COOKIE_UTM));
			if (cookieUtm != null) {
				currentSource = cookieUtm[0];
				currentMedium = cookieUtm[1];
				currentCampaign = cookieUtm[2];
			}
		}

		boolean utmChanged = false;
		// Last Non-Direct Attribution within session
		if (paramSource != null) {
			currentSource = paramSource.toLowerCase(Locale.ROOT);
			currentMedium = paramMedium != null ? paramMedium.toLowerCase(Locale.ROOT) : "none";
			currentCampaign = paramCampaign;
			if (headerReferer != null) {
				currentReferrer = headerReferer;
			}
			utmChanged = true;
		} else if (isBlank(currentSource) || "direct".equalsIgnoreCase(currentSource)) {
			String[] inferred = inferSourceFromReferer(headerReferer, request.getServerName());
			if (inferred != null) {
				currentSource = inferred[0];
				currentMedium = inferred[1];
				currentCampaign = null;
				currentReferrer = headerReferer;
				utmChanged = true;
			} else if (isBlank(currentSource)) {
				currentSource = "direct";
				currentMedium = "none";
				currentCampaign = null;
			}
		}

		if (session != null) {
			saveAttributionToSession(session, currentSource, currentMedium, currentCampaign, currentReferrer);
		} else if (response != null && utmChanged && !"direct".equalsIgnoreCase(currentSource)) {
			writeCookie(response, COOKIE_UTM, encodeUtmCookie(currentSource, currentMedium, currentCampaign), 86400);
		}

		SessionAttribution resolved = new SessionAttribution(
				visitorSessionId,
				currentSource,
				isBlank(currentMedium) ? "none" : currentMedium,
				currentCampaign,
				currentReferrer,
				detectDeviceType(request.getHeader("User-Agent"))
		);
		request.setAttribute(REQ_ATTR_ATTRIBUTION, resolved);
		return resolved;
	}

	@Transactional
	public void trackPageView(HttpServletRequest request, HttpServletResponse response, Long userId) {
		try {
			SessionAttribution attr = resolveAttribution(request, response);
			saveEvent(AnalyticsEventType.PAGE_VIEW, attr, userId, null, null, trimLength(request.getRequestURI(), 255));
		} catch (Exception ex) {
			log.debug("Skip PAGE_VIEW tracking error: {}", ex.getMessage());
		}
	}

	@Transactional
	public void trackPageView(HttpServletRequest request, Long userId) {
		trackPageView(request, null, userId);
	}

	@Transactional
	public void trackProductView(HttpServletRequest request, Long userId, Long productId) {
		if (productId == null) {
			return;
		}
		try {
			SessionAttribution attr = resolveAttribution(request);
			saveEvent(AnalyticsEventType.PRODUCT_VIEW, attr, userId, productId, null,
					trimLength(request.getRequestURI(), 255));
		} catch (Exception ex) {
			log.debug("Skip PRODUCT_VIEW tracking error: {}", ex.getMessage());
		}
	}

	@Transactional
	public void trackAddToCart(HttpServletRequest request, Long userId, Long productId) {
		if (productId == null) {
			return;
		}
		try {
			SessionAttribution attr = resolveAttribution(request);
			saveEvent(AnalyticsEventType.ADD_TO_CART, attr, userId, productId, null, "/api/cart/items");
		} catch (Exception ex) {
			log.debug("Skip ADD_TO_CART tracking error: {}", ex.getMessage());
		}
	}

	@Transactional
	public void trackBeginCheckout(HttpServletRequest request, Long userId) {
		try {
			SessionAttribution attr = resolveAttribution(request);
			saveEvent(AnalyticsEventType.BEGIN_CHECKOUT, attr, userId, null, null, "/thanh-toan");
		} catch (Exception ex) {
			log.debug("Skip BEGIN_CHECKOUT tracking error: {}", ex.getMessage());
		}
	}

	/**
	 * Links a newly placed order to an unlinked BEGIN_CHECKOUT event in the current session,
	 * or creates a dedicated BEGIN_CHECKOUT row if the session already linked an earlier order.
	 */
	@Transactional
	public void linkOrderToCheckout(HttpServletRequest request, Long userId, Long orderId) {
		if (orderId == null) {
			return;
		}
		try {
			SessionAttribution attr = resolveAttribution(request);
			AnalyticsEvent unlinked = eventRepository
					.findFirstByEventTypeAndSessionIdAndOrderIdIsNullOrderByCreatedAtDescIdDesc(
							AnalyticsEventType.BEGIN_CHECKOUT, attr.sessionId())
					.orElse(null);

			if (unlinked != null) {
				unlinked.setOrderId(orderId);
				if (unlinked.getUserId() == null && userId != null) {
					unlinked.setUserId(userId);
				}
				eventRepository.save(unlinked);
			} else {
				saveEvent(AnalyticsEventType.BEGIN_CHECKOUT, attr, userId, null, orderId, "/thanh-toan");
			}
		} catch (Exception ex) {
			log.debug("Skip linkOrderToCheckout error: {}", ex.getMessage());
		}
	}

	/**
	 * Records PURCHASE at Backend when an order transitions to COMPLETED.
	 * Uses order.completedAt to stay 100% consistent with KPI-001 net revenue.
	 */
	@Transactional
	public void recordPurchaseIfCompleted(Order order) {
		if (order == null || order.getId() == null || order.getOrderStatus() != OrderStatus.COMPLETED) {
			return;
		}
		if (eventRepository.existsByEventTypeAndOrderId(AnalyticsEventType.PURCHASE, order.getId())) {
			return;
		}

		AnalyticsEvent checkoutEvent = eventRepository
				.findFirstByEventTypeAndOrderIdOrderByCreatedAtDescIdDesc(
						AnalyticsEventType.BEGIN_CHECKOUT, order.getId())
				.orElse(null);

		String sessionId = checkoutEvent != null ? checkoutEvent.getSessionId() : "order-" + order.getId();
		String utmSource = checkoutEvent != null ? checkoutEvent.getUtmSource() : "direct";
		String utmMedium = checkoutEvent != null ? checkoutEvent.getUtmMedium() : "none";
		String utmCampaign = checkoutEvent != null ? checkoutEvent.getUtmCampaign() : null;
		String referrer = checkoutEvent != null ? checkoutEvent.getReferrer() : null;
		String deviceType = checkoutEvent != null ? checkoutEvent.getDeviceType() : "DESKTOP";
		LocalDateTime eventTime = order.getCompletedAt() != null ? order.getCompletedAt() : LocalDateTime.now(clock);

		eventRepository.save(AnalyticsEvent.builder()
				.eventType(AnalyticsEventType.PURCHASE)
				.sessionId(sessionId)
				.userId(order.getUser() != null ? order.getUser().getId() : null)
				.orderId(order.getId())
				.pagePath("/tai-khoan/don-hang/" + order.getOrderCode())
				.utmSource(utmSource)
				.utmMedium(utmMedium)
				.utmCampaign(utmCampaign)
				.referrer(referrer)
				.deviceType(deviceType)
				.simulated(false)
				.createdAt(eventTime)
				.build());
	}

	private void saveEvent(
			AnalyticsEventType type,
			SessionAttribution attr,
			Long userId,
			Long productId,
			Long orderId,
			String pagePath
	) {
		eventRepository.save(AnalyticsEvent.builder()
				.eventType(type)
				.sessionId(attr.sessionId())
				.userId(userId)
				.productId(productId)
				.orderId(orderId)
				.pagePath(pagePath)
				.utmSource(attr.utmSource())
				.utmMedium(attr.utmMedium())
				.utmCampaign(attr.utmCampaign())
				.referrer(attr.referrer())
				.deviceType(attr.deviceType())
				.simulated(false)
				.createdAt(LocalDateTime.now(clock))
				.build());
	}

	private static void saveAttributionToSession(
			HttpSession session,
			String source,
			String medium,
			String campaign,
			String referrer
	) {
		session.setAttribute(ATTR_UTM_SOURCE, source);
		session.setAttribute(ATTR_UTM_MEDIUM, medium);
		session.setAttribute(ATTR_UTM_CAMPAIGN, campaign);
		session.setAttribute(ATTR_REFERRER, referrer);
	}

	private static String[] inferSourceFromReferer(String referer, String serverName) {
		if (isBlank(referer)) {
			return null;
		}
		try {
			URI uri = URI.create(referer);
			String host = uri.getHost();
			if (isBlank(host)) {
				return null;
			}
			String lowerHost = host.toLowerCase(Locale.ROOT);
			if (serverName != null && lowerHost.equalsIgnoreCase(serverName)) {
				String path = uri.getPath();
				if (path != null && path.startsWith("/blog")) {
					return new String[]{"blog", "referral"};
				}
				return null;
			}
			if (lowerHost.contains("google.")) {
				return new String[]{"google", "organic"};
			}
			if (lowerHost.contains("facebook.") || lowerHost.contains("fb.com") || lowerHost.contains("m.facebook")) {
				return new String[]{"facebook", "social"};
			}
			if (lowerHost.contains("zalo.")) {
				return new String[]{"zalo", "social"};
			}
			if (lowerHost.contains("tiktok.")) {
				return new String[]{"tiktok", "social"};
			}
			return new String[]{trimLength(lowerHost, 80), "referral"};
		} catch (Exception ex) {
			return null;
		}
	}

	private static String detectDeviceType(String userAgent) {
		if (isBlank(userAgent)) {
			return "DESKTOP";
		}
		String ua = userAgent.toLowerCase(Locale.ROOT);
		if (ua.contains("ipad") || ua.contains("tablet")) {
			return "TABLET";
		}
		if (ua.contains("mobile") || ua.contains("android") || ua.contains("iphone")) {
			return "MOBILE";
		}
		return "DESKTOP";
	}

	private static String cleanParam(String value, int maxLen) {
		if (isBlank(value)) {
			return null;
		}
		return trimLength(value.trim(), maxLen);
	}

	private static String cleanReferer(String value) {
		if (isBlank(value)) {
			return null;
		}
		return trimLength(value.trim(), 255);
	}

	private static String trimLength(String value, int maxLen) {
		if (value == null) {
			return null;
		}
		return value.length() <= maxLen ? value : value.substring(0, maxLen);
	}

	private static String readCookie(HttpServletRequest request, String name) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return null;
		}
		for (Cookie c : cookies) {
			if (name.equals(c.getName()) && !isBlank(c.getValue())) {
				return c.getValue();
			}
		}
		return null;
	}

	private static void writeCookie(HttpServletResponse response, String name, String value, int maxAgeSeconds) {
		if (isBlank(value)) {
			return;
		}
		Cookie cookie = new Cookie(name, value);
		cookie.setPath("/");
		cookie.setHttpOnly(true);
		cookie.setMaxAge(maxAgeSeconds);
		response.addCookie(cookie);
	}

	private static String encodeUtmCookie(String source, String medium, String campaign) {
		String s = URLEncoder.encode(source != null ? source : "direct", StandardCharsets.UTF_8);
		String m = URLEncoder.encode(medium != null ? medium : "none", StandardCharsets.UTF_8);
		String c = URLEncoder.encode(campaign != null ? campaign : "", StandardCharsets.UTF_8);
		return s + "|" + m + "|" + c;
	}

	private static String[] parseUtmCookie(String raw) {
		if (isBlank(raw)) {
			return null;
		}
		String[] parts = raw.split("\\|", -1);
		if (parts.length < 2) {
			return null;
		}
		String source = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
		String medium = URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
		String campaign = parts.length >= 3 ? URLDecoder.decode(parts[2], StandardCharsets.UTF_8) : null;
		if (isBlank(source)) {
			return null;
		}
		return new String[]{
				trimLength(source, 80),
				isBlank(medium) ? "none" : trimLength(medium, 80),
				isBlank(campaign) ? null : trimLength(campaign, 120)
		};
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
