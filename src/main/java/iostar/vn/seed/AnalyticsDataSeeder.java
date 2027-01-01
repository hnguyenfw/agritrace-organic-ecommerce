package iostar.vn.seed;

import iostar.vn.analytics.AnalyticsEvent;
import iostar.vn.analytics.AnalyticsEventRepository;
import iostar.vn.analytics.AnalyticsEventType;
import iostar.vn.blog.BlogPost;
import iostar.vn.blog.BlogPostRepository;
import iostar.vn.blog.BlogPostStatus;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.order.Order;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Idempotent seeder for simulated Marketing & Behavioral Analytics history.
 * Strictly seeds only for simulated orders (ORD-DEMO-* and LOAD-ORD-*),
 * never assigning fake UTM attribution to real customer orders.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AnalyticsDataSeeder {

	private static final String[][] CHANNELS = {
			{"google", "organic", null, "https://www.google.com/"},
			{"facebook", "cpc", "agritrace-fresh-2026", "https://www.facebook.com/"},
			{"direct", "none", null, null},
			{"zalo", "social", "zalo-oa-promo", "https://zalo.me/"},
			{"blog", "referral", "recipe-hub", "/blog"}
	};

	private static final String[] DEVICES = {"MOBILE", "MOBILE", "DESKTOP", "DESKTOP", "TABLET"};

	private final AnalyticsEventRepository eventRepository;
	private final OrderRepository orderRepository;
	private final ProductRepository productRepository;
	private final BlogPostRepository blogPostRepository;

	@Transactional
	public void seedIfEmpty() {
		if (eventRepository.existsBySimulatedTrue()) {
			return;
		}

		List<Order> simulatedOrders = orderRepository.findAll().stream()
				.filter(AnalyticsDataSeeder::isSimulatedOrder)
				.toList();
		if (simulatedOrders.isEmpty()) {
			return;
		}

		List<Product> products = productRepository.findAll();
		List<String> blogPaths = blogPostRepository.findAll().stream()
				.filter(p -> p.getStatus() == BlogPostStatus.PUBLISHED && p.getSlug() != null && !p.getSlug().isBlank())
				.map(p -> "/blog/" + p.getSlug())
				.toList();
		Random rng = new Random(20261231L);
		List<AnalyticsEvent> batch = new ArrayList<>(simulatedOrders.size() * 8);

		for (Order order : simulatedOrders) {
			String[] ch = pickChannel(rng);
			String device = DEVICES[rng.nextInt(DEVICES.length)];
			String sessionId = "sim-ord-" + order.getId();
			Long userId = order.getUser() != null ? order.getUser().getId() : null;
			Long productId = products.isEmpty() ? null : products.get(rng.nextInt(products.size())).getId();

			LocalDateTime baseTime = order.getCreatedAt();
			String entryPath = ("blog".equals(ch[0]) && !blogPaths.isEmpty())
					? pickWeightedBlogPath(blogPaths, rng)
					: "/";
			batch.add(buildEvent(AnalyticsEventType.PAGE_VIEW, sessionId, userId, null, null,
					entryPath, ch, device, baseTime.minusMinutes(25)));
			if (!"blog".equals(ch[0]) && !blogPaths.isEmpty() && rng.nextInt(100) < 12) {
				batch.add(buildEvent(AnalyticsEventType.PAGE_VIEW, sessionId, userId, null, null,
						pickWeightedBlogPath(blogPaths, rng), ch, device, baseTime.minusMinutes(21)));
			}
			batch.add(buildEvent(AnalyticsEventType.PRODUCT_VIEW, sessionId, userId, productId, null,
					"/san-pham", ch, device, baseTime.minusMinutes(18)));
			batch.add(buildEvent(AnalyticsEventType.ADD_TO_CART, sessionId, userId, productId, null,
					"/api/cart/items", ch, device, baseTime.minusMinutes(10)));
			batch.add(buildEvent(AnalyticsEventType.BEGIN_CHECKOUT, sessionId, userId, null, order.getId(),
					"/thanh-toan", ch, device, baseTime.minusMinutes(3)));

			if (order.getOrderStatus() == OrderStatus.COMPLETED) {
				LocalDateTime purchaseTime = order.getCompletedAt() != null ? order.getCompletedAt() : baseTime;
				batch.add(buildEvent(AnalyticsEventType.PURCHASE, sessionId, userId, null, order.getId(),
						"/tai-khoan/don-hang/" + order.getOrderCode(), ch, device, purchaseTime));
			}

			// Add realistic non-converting upper-funnel sessions anchored near the same date
			int extraBrowse = 2;
			for (int k = 0; k < extraBrowse; k++) {
				String[] bCh = pickChannel(rng);
				String bDev = DEVICES[rng.nextInt(DEVICES.length)];
				String bSid = "sim-vis-" + order.getId() + "-" + k;
				LocalDateTime t = baseTime.minusHours(1L + k * 2L);
				Long bProdId = products.isEmpty() ? null : products.get(rng.nextInt(products.size())).getId();

				String bEntryPath = ("blog".equals(bCh[0]) && !blogPaths.isEmpty())
						? pickWeightedBlogPath(blogPaths, rng)
						: "/";
				batch.add(buildEvent(AnalyticsEventType.PAGE_VIEW, bSid, null, null, null, bEntryPath, bCh, bDev, t));
				int depth = rng.nextInt(100);
				if (depth < 65) {
					batch.add(buildEvent(AnalyticsEventType.PRODUCT_VIEW, bSid, null, bProdId, null,
							"/san-pham", bCh, bDev, t.plusMinutes(2)));
					if (depth < 28) {
						batch.add(buildEvent(AnalyticsEventType.ADD_TO_CART, bSid, null, bProdId, null,
								"/api/cart/items", bCh, bDev, t.plusMinutes(5)));
						if (depth < 10) {
							batch.add(buildEvent(AnalyticsEventType.BEGIN_CHECKOUT, bSid, null, null, null,
									"/thanh-toan", bCh, bDev, t.plusMinutes(8)));
						}
					}
				}
			}
		}

		eventRepository.saveAll(batch);
		log.info("AnalyticsDataSeeder: seeded {} simulated analytics events for {} simulated orders.",
				batch.size(), simulatedOrders.size());
	}

	private static boolean isSimulatedOrder(Order order) {
		if (order == null || order.getOrderCode() == null) {
			return false;
		}
		String code = order.getOrderCode();
		return code.startsWith("ORD-DEMO-") || code.startsWith("LOAD-ORD-");
	}

	private static String[] pickChannel(Random rng) {
		int roll = rng.nextInt(100);
		if (roll < 32) {
			return CHANNELS[0]; // google / organic
		}
		if (roll < 58) {
			return CHANNELS[1]; // facebook / cpc
		}
		if (roll < 78) {
			return CHANNELS[2]; // direct / none
		}
		if (roll < 90) {
			return CHANNELS[3]; // zalo / social
		}
		return CHANNELS[4]; // blog / referral
	}

	private static String pickWeightedBlogPath(List<String> blogPaths, Random rng) {
		if (blogPaths.size() == 1) {
			return blogPaths.get(0);
		}
		int roll = rng.nextInt(100);
		if (roll < 35) {
			return blogPaths.get(0);
		}
		if (roll < 62 && blogPaths.size() > 1) {
			return blogPaths.get(1);
		}
		if (roll < 80 && blogPaths.size() > 2) {
			return blogPaths.get(2);
		}
		return blogPaths.get(rng.nextInt(blogPaths.size()));
	}

	private static AnalyticsEvent buildEvent(
			AnalyticsEventType type,
			String sessionId,
			Long userId,
			Long productId,
			Long orderId,
			String pagePath,
			String[] channel,
			String device,
			LocalDateTime createdAt
	) {
		return AnalyticsEvent.builder()
				.eventType(type)
				.sessionId(sessionId)
				.userId(userId)
				.productId(productId)
				.orderId(orderId)
				.pagePath(pagePath)
				.utmSource(channel[0])
				.utmMedium(channel[1])
				.utmCampaign(channel[2])
				.referrer(channel[3])
				.deviceType(device)
				.simulated(true)
				.createdAt(createdAt)
				.build();
	}
}
