package iostar.vn.seed;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.blog.BlogCategory;
import iostar.vn.blog.BlogCategoryRepository;
import iostar.vn.blog.BlogPost;
import iostar.vn.blog.BlogPostProduct;
import iostar.vn.blog.BlogPostProductRepository;
import iostar.vn.blog.BlogPostRepository;
import iostar.vn.blog.BlogPostStatus;
import iostar.vn.blog.BlogPostType;
import iostar.vn.blog.RecipeData;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.order.AllocationStatus;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocation;
import iostar.vn.order.OrderBatchAllocationRepository;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderItemRepository;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.postpurchase.ComplaintBatch;
import iostar.vn.postpurchase.ComplaintBatchRepository;
import iostar.vn.postpurchase.ComplaintStatus;
import iostar.vn.postpurchase.OrderComplaint;
import iostar.vn.postpurchase.OrderComplaintRepository;
import iostar.vn.postpurchase.ProductReview;
import iostar.vn.postpurchase.ProductReviewRepository;
import iostar.vn.postpurchase.ReviewStatus;
import iostar.vn.shipping.DeliveryMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Idempotent seeder for Blog/Recipe and Post-Purchase (Reviews & Complaints) demo data.
 * Ensures a fresh database has complete sample data across all storefront and admin modules.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BlogAndPostPurchaseSeeder {

	private final UserRepository userRepository;
	private final ProductRepository productRepository;
	private final ProductSkuRepository productSkuRepository;
	private final OrderRepository orderRepository;
	private final OrderItemRepository orderItemRepository;
	private final OrderBatchAllocationRepository allocationRepository;

	private final BlogCategoryRepository blogCategoryRepository;
	private final BlogPostRepository blogPostRepository;
	private final BlogPostProductRepository blogPostProductRepository;

	private final ProductReviewRepository reviewRepository;
	private final OrderComplaintRepository complaintRepository;
	private final ComplaintBatchRepository complaintBatchRepository;

	private final Clock clock;

	@Transactional
	public void seedIfEmpty() {
		seedBlogIfEmpty();
		seedPostPurchaseIfEmpty();
	}

	@Transactional
	public void seedBlogIfEmpty() {
		if (blogCategoryRepository.count() > 0 || blogPostRepository.count() > 0) {
			return;
		}
		User admin = userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL).orElse(null);
		if (admin == null) {
			return;
		}

		LocalDateTime now = LocalDateTime.now(clock);

		BlogCategory catRecipe = saveBlogCategory(
				"Công thức nấu ăn", "cong-thuc-nau-an",
				"Gợi ý những món ngon từ nông sản tươi, dễ nấu, đậm vị Việt cho bữa cơm mỗi ngày.", now);
		BlogCategory catKnowledge = saveBlogCategory(
				"Kiến thức nông sản", "kien-thuc-nong-san",
				"Tìm hiểu đặc điểm, mùa vụ và giá trị dinh dưỡng của các loại nông sản Việt.", now);
		BlogCategory catFarm = saveBlogCategory(
				"Chuyện nông trại", "chuyen-nong-trai",
				"Gặp gỡ những người nông dân và khám phá hành trình tạo nên nông sản sạch.", now);
		BlogCategory catStorage = saveBlogCategory(
				"Bảo quản thực phẩm", "bao-quan-thuc-pham",
				"Cách lưu trữ, giữ tươi lâu và hạn chế lãng phí thực phẩm trong gia đình.", now);

		List<Product> allProducts = productRepository.findAll();

		BlogPost r1 = saveBlogPost(
				admin, catRecipe, BlogPostType.RECIPE,
				"Gỏi xoài cát Chu tôm tươi chua ngọt",
				"goi-xoai-cat-chu-tom-tuoi-chua-ngot",
				"Món gỏi xoài thanh mát, giòn sần sật, hòa quyện vị chua dịu của xoài và nước mắm chua ngọt.",
				"Gỏi xoài là lựa chọn lý tưởng cho bữa cơm gia đình những ngày nắng nóng, sử dụng xoài cát Chu Cao Lãnh đạt chuẩn truy xuất QR.",
				DataSeeder.IMG_MANGO, "Gỏi xoài cát Chu tôm tươi",
				RecipeData.builder()
						.servings(3)
						.prepTimeMinutes(15)
						.cookTimeMinutes(10)
						.ingredients(List.of(
								"Xoài cát Chu chín tới — 2 quả (500g)",
								"Tôm tươi — 200g",
								"Rau răm, ngò rí — 40g",
								"Đậu phộng rang — 3 muỗng canh",
								"Nước mắm ngon, đường, nước cốt chanh — mỗi loại 2 muỗng canh"))
						.instructions(List.of(
								"Sơ chế nguyên liệu: Xoài gọt vỏ bào sợi; tôm luộc chín 3–4 phút, bóc vỏ.",
								"Pha nước trộn: Khuấy tan nước mắm, đường và nước cốt chanh cho vừa vị.",
								"Trộn gỏi: Cho xoài, tôm, rau thơm vào tô lớn, rưới nước trộn nhẹ tay và rắc đậu phộng."))
						.build(),
				now.minusDays(2)
		);
		linkProductsByKeyword(r1, allProducts, List.of("xoai", "chanh", "rau"));

		BlogPost r2 = saveBlogPost(
				admin, catRecipe, BlogPostType.RECIPE,
				"Salad dâu tây Đà Lạt và xà lách thủy canh",
				"salad-dau-tay-da-lat-xa-lach-thuy-canh",
				"Món salad tươi giòn, ít dầu mỡ, giàu vitamin C cho bữa sáng lành mạnh.",
				"Kết hợp dâu tây Đà Lạt chín mọng cùng xà lách thủy canh giòn mát và sốt dầu giấm mật ong dịu nhẹ.",
				DataSeeder.IMG_STRAWBERRY, "Salad dâu tây Đà Lạt",
				RecipeData.builder()
						.servings(2)
						.prepTimeMinutes(10)
						.cookTimeMinutes(5)
						.ingredients(List.of(
								"Dâu tây Đà Lạt — 200g",
								"Xà lách thủy canh — 1 gói (250g)",
								"Cà chua bi — 100g",
								"Dầu ô liu — 2 muỗng canh",
								"Mật ong hoa cà phê — 1 muỗng cà phê"))
						.instructions(List.of(
								"Rửa sạch rau xà lách, dâu tây và cà chua bi, để ráo hoàn toàn.",
								"Cắt đôi dâu tây và cà chua bi; khuấy đều dầu ô liu, mật ong và chút muối.",
								"Xếp rau ra đĩa, rưới sốt ngay trước khi dùng để giữ độ giòn."))
						.build(),
				now.minusDays(4)
		);
		linkProductsByKeyword(r2, allProducts, List.of("dau-tay", "xa-lach", "ca-chua"));

		BlogPost r3 = saveBlogPost(
				admin, catRecipe, BlogPostType.RECIPE,
				"Cơm gạo ST25 nấu lá dứa thơm dẻo chuẩn vị",
				"com-gao-st25-nau-la-dua-thom-deo",
				"Bí quyết canh tỷ lệ nước chuẩn giúp hạt cơm ST25 chín mềm, dẻo thơm tự nhiên.",
				"Gạo ST25 Sóc Trăng nổi tiếng hạt dài, thơm nhẹ mùi lá dứa; chỉ cần vo nhẹ tay và canh đúng lượng nước là có nồi cơm hoàn hảo.",
				DataSeeder.IMG_RICE, "Cơm gạo ST25 Sóc Trăng",
				RecipeData.builder()
						.servings(4)
						.prepTimeMinutes(5)
						.cookTimeMinutes(25)
						.ingredients(List.of(
								"Gạo ST25 Sóc Trăng — 2 chén (350g)",
								"Nước lọc — 2,2 chén",
								"Lá dứa tươi — 2 lá"))
						.instructions(List.of(
								"Vo gạo nhẹ tay 1–2 lần để giữ lớp cám giàu dinh dưỡng.",
								"Đổ nước theo tỷ lệ 1 gạo : 1,1 nước, đặt lá dứa lên trên.",
								"Sau khi nồi bật giữ ấm, ủ thêm 10 phút rồi xới nhẹ."))
						.build(),
				now.minusDays(6)
		);
		linkProductsByKeyword(r3, allProducts, List.of("gao-st25", "gao-lut"));

		BlogPost a1 = saveBlogPost(
				admin, catFarm, BlogPostType.ARTICLE,
				"Một ngày ở nông trại rau hữu cơ Đà Lạt",
				"mot-ngay-o-nong-trai-rau-huu-co-da-lat",
				"Theo chân kỹ sư nông nghiệp ghi nhật ký canh tác và thu hoạch rau tươi trước bình minh.",
				"Mỗi lô rau tại nông trại liên kết AgriTrace đều được ghi nhận nhật ký chăm sóc, ngày thu hoạch và gắn mã QR riêng trước khi vận chuyển về kho trung tâm TP.HCM.",
				DataSeeder.IMG_LETTUCE, "Nông trại rau hữu cơ Đà Lạt",
				null, now.minusDays(3)
		);
		linkProductsByKeyword(a1, allProducts, List.of("xa-lach", "bap-cai"));

		BlogPost a2 = saveBlogPost(
				admin, catKnowledge, BlogPostType.ARTICLE,
				"Hiểu đúng về nguyên tắc xuất kho FEFO cho nông sản tươi",
				"hieu-dung-ve-nguyen-tac-fefo-nong-san-tuoi",
				"Vì sao FEFO kết hợp Flash Sale cận hạn giúp vừa bảo vệ chất lượng vừa giảm lãng phí thực phẩm.",
				"Khác với FIFO thông thường, FEFO ưu tiên xuất các lô còn an toàn nhưng có hạn sử dụng gần nhất. Những lô bước vào khung cận hạn được tách sang Flash Sale minh bạch.",
				DataSeeder.IMG_DRAGONFRUIT, "Minh họa quản lý lô FEFO",
				null, now.minusDays(5)
		);
		linkProductsByKeyword(a2, allProducts, List.of("thanh-long", "xoai"));

		BlogPost a3 = saveBlogPost(
				admin, catStorage, BlogPostType.ARTICLE,
				"5 mẹo bảo quản rau ăn lá giòn tươi suốt tuần trong tủ lạnh",
				"5-meo-bao-quan-rau-an-la-gion-tuoi",
				"Giữ độ ẩm vừa phải và tránh đọng nước là chìa khóa giúp rau xanh không bị úng lá.",
				"Hãy làm ráo rau hoàn toàn trước khi cho vào hộp có lót giấy thấm ẩm, duy trì nhiệt độ ngăn mát 3–5°C và tách riêng rau ăn lá với các loại trái cây sinh khí ethylene.",
				DataSeeder.IMG_SPINACH, "Bảo quản rau ăn lá",
				null, now.minusDays(7)
		);
		linkProductsByKeyword(a3, allProducts, List.of("cai", "xa-lach"));

		log.info("BlogAndPostPurchaseSeeder: seeded 4 blog categories and 6 published blog/recipe posts.");
	}

	@Transactional
	public void seedPostPurchaseIfEmpty() {
		if (reviewRepository.count() > 0 || complaintRepository.count() > 0) {
			return;
		}
		User admin = userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL).orElse(null);
		User demoCustomer = userRepository.findByEmailIgnoreCase(DataSeeder.USER_EMAIL).orElse(null);
		if (admin == null || demoCustomer == null) {
			return;
		}

		LocalDateTime now = LocalDateTime.now(clock);

		// Pick recent COMPLETED orders (prioritizing demoCustomer so customer login immediately sees rich data)
		List<Order> completedOrders = new ArrayList<>();
		for (Order o : orderRepository.findByUserIdOrderByCreatedAtDescIdDesc(demoCustomer.getId())) {
			if (o.getOrderStatus() == OrderStatus.COMPLETED) {
				completedOrders.add(o);
			}
		}
		for (Order o : orderRepository.findAll()) {
			if (o.getOrderStatus() == OrderStatus.COMPLETED && !o.getUser().getId().equals(demoCustomer.getId())) {
				completedOrders.add(o);
			}
		}
		if (completedOrders.isEmpty()) {
			return;
		}

		// Refresh completedAt of up to 2 demoCustomer orders so complaint window (48h/7d) is active for live demo
		int refreshed = 0;
		for (Order o : completedOrders) {
			if (o.getUser().getId().equals(demoCustomer.getId()) && refreshed < 2) {
				o.setCompletedAt(now.minusHours(3));
				o.setDeliveredAt(now.minusHours(3));
				orderRepository.save(o);
				refreshed++;
			}
		}

		List<Long> orderIds = completedOrders.stream().map(Order::getId).toList();
		List<OrderItem> candidateItems = orderItemRepository.findByOrderIdInWithProduct(orderIds);
		if (candidateItems.isEmpty()) {
			return;
		}

		// Seed VISIBLE reviews per product + 1 HIDDEN + 1 DELETED demo review (respecting UNIQUE(customer_id, product_id))
		List<String> positiveReviewTemplates = List.of(
				"Nông sản rất tươi, đóng gói cẩn thận và giao hàng đúng hẹn.",
				"Chất lượng đúng mô tả, quét mã QR truy xuất được rõ lô hàng và nông trại.",
				"Hương vị tự nhiên, gia đình mình rất yên tâm sử dụng mỗi ngày.",
				"Giao nhanh trong ngày, sản phẩm giữ nguyên độ tươi ngon như vừa thu hoạch.",
				"Đóng gói sạch sẽ, thông tin ngày thu hoạch và hạn sử dụng rõ ràng.",
				"Đã mua nhiều lần ở AgriTrace, chất lượng ổn định và rất đáng tin cậy."
		);
		int[] sampleRatings = { 5, 5, 4, 5, 5, 4 };

		Set<String> seenCustomerProduct = new HashSet<>();
		Map<Long, Integer> visibleCountByProduct = new HashMap<>();
		boolean seededHidden = false;
		boolean seededDeleted = false;
		int reviewCount = 0;
		List<OrderItem> itemsWithIssued = new ArrayList<>();

		for (OrderItem item : candidateItems) {
			List<OrderBatchAllocation> issued = allocationRepository.findByOrderItemIdOrderByIdAsc(item.getId())
					.stream()
					.filter(a -> a.getStatus() == AllocationStatus.ISSUED)
					.toList();
			if (!issued.isEmpty()) {
				itemsWithIssued.add(item);
			}

			User owner = item.getOrder().getUser();
			Product product = item.getSku().getProduct();
			int currentVisible = visibleCountByProduct.getOrDefault(product.getId(), 0);
			if (currentVisible >= 4 && seededHidden && seededDeleted) {
				continue;
			}
			String key = owner.getId() + ":" + product.getId();
			if (!seenCustomerProduct.add(key)) {
				continue;
			}

			LocalDateTime reviewTime = now.minusHours(2L + (reviewCount * 3L));
			ProductReview.ProductReviewBuilder rb = ProductReview.builder()
					.customer(owner)
					.product(product)
					.orderItem(item)
					.editCount(0)
					.createdAt(reviewTime)
					.updatedAt(reviewTime);

			if (reviewCount >= 2 && !seededHidden) {
				rb.rating(3)
						.content("Sản phẩm tạm ổn nhưng cần đóng gói chắc hơn.")
						.status(ReviewStatus.HIDDEN)
						.hiddenReason("Nội dung chưa phù hợp quy chuẩn cộng đồng")
						.hiddenBy(admin)
						.hiddenAt(now.minusHours(1));
				seededHidden = true;
			} else if (reviewCount >= 3 && !seededDeleted) {
				rb.rating(4)
						.content("Hàng tươi sạch, sẽ ủng hộ tiếp.")
						.status(ReviewStatus.DELETED);
				seededDeleted = true;
			} else {
				int idx = reviewCount % positiveReviewTemplates.size();
				rb.rating(sampleRatings[idx])
						.content(positiveReviewTemplates.get(idx))
						.status(ReviewStatus.VISIBLE);
				visibleCountByProduct.put(product.getId(), currentVisible + 1);
			}
			reviewRepository.save(rb.build());
			reviewCount++;
		}

		// Ensure every active product has up to 3 VISIBLE customer reviews
		List<User> customers = userRepository.findAll().stream()
				.filter(u -> u.getRole() == Role.ROLE_USER && !u.isLocked())
				.toList();
		if (!customers.isEmpty()) {
			List<Product> activeProducts = productRepository.findAll().stream()
					.filter(p -> p.getStatus() == ProductStatus.ACTIVE)
					.toList();
			int targetPerProduct = Math.min(3, customers.size());
			int syntheticSeq = 1;

			for (Product product : activeProducts) {
				int currentVisible = visibleCountByProduct.getOrDefault(product.getId(), 0);
				if (currentVisible >= targetPerProduct) {
					continue;
				}
				List<ProductSku> skus = productSkuRepository.findByProductIdAndActiveTrueOrderByPriceVndAscIdAsc(product.getId());
				if (skus.isEmpty()) {
					continue;
				}
				ProductSku sku = skus.get(0);

				for (int cIdx = 0; cIdx < customers.size() && currentVisible < targetPerProduct; cIdx++) {
					User customer = customers.get((product.getId().intValue() + cIdx) % customers.size());
					String key = customer.getId() + ":" + product.getId();
					if (!seenCustomerProduct.add(key)) {
						continue;
					}

					LocalDateTime orderTime = now.minusDays(2L + (syntheticSeq % 14)).minusHours(syntheticSeq % 8);
					String orderCode = "AT-REV-" + String.format("%05d", syntheticSeq++);
					Order order = Order.builder()
							.orderCode(orderCode)
							.user(customer)
							.idempotencyKey("IDEM-" + orderCode)
							.cartHash("HASH-" + orderCode)
							.orderStatus(OrderStatus.COMPLETED)
							.paymentMethod(PaymentMethod.COD)
							.paymentStatus(PaymentStatus.PAID)
							.deliveryMode(product.getDeliveryGroup() == DeliveryGroup.FRESH
									? DeliveryMode.FRESH_SAME_DAY : DeliveryMode.STANDARD_GHN)
							.shipmentStatus(ShipmentStatus.DELIVERED)
							.recipientName(customer.getFullName())
							.recipientPhone(customer.getPhone() != null ? customer.getPhone() : "0901000999")
							.provinceId(202)
							.provinceName("TP. Hồ Chí Minh")
							.districtId(1454)
							.districtName("Quận 1")
							.wardCode("21201")
							.wardName("Phường Bến Nghé")
							.addressLine("12 Nguyễn Huệ")
							.containsFresh(product.getDeliveryGroup() == DeliveryGroup.FRESH)
							.totalWeightGrams(sku.getWeightGrams())
							.subtotalVnd(sku.getPriceVnd())
							.shippingFeeVnd(0)
							.totalAmountVnd(sku.getPriceVnd())
							.carrierLabel("AgriTrace Express")
							.paidAt(orderTime.plusHours(1))
							.confirmedAt(orderTime.plusMinutes(20))
							.packingStartedAt(orderTime.plusHours(1))
							.shippedAt(orderTime.plusHours(2))
							.deliveredAt(orderTime.plusHours(5))
							.completedAt(orderTime.plusHours(6))
							.stockDeducted(true)
							.stockReleased(false)
							.createdAt(orderTime)
							.updatedAt(orderTime.plusHours(6))
							.build();

					OrderItem orderItem = OrderItem.builder()
							.order(order)
							.sku(sku)
							.saleType(SaleType.REGULAR)
							.lineKey("REV:" + sku.getId())
							.productNameSnapshot(product.getName())
							.skuCodeSnapshot(sku.getSkuCode())
							.variantNameSnapshot(sku.getVariantName())
							.unitSnapshot(sku.getUnit())
							.deliveryGroupSnapshot(product.getDeliveryGroup())
							.weightGramsSnapshot(sku.getWeightGrams())
							.quantity(1)
							.unitPriceVnd(sku.getPriceVnd())
							.lineTotalVnd(sku.getPriceVnd())
							.build();
					order.getItems().add(orderItem);
					Order savedOrder = orderRepository.save(order);
					OrderItem savedItem = savedOrder.getItems().get(0);

					int tplIdx = (product.getId().intValue() + currentVisible + reviewCount) % positiveReviewTemplates.size();
					LocalDateTime reviewTime = orderTime.plusHours(8);
					reviewRepository.save(ProductReview.builder()
							.customer(customer)
							.product(product)
							.orderItem(savedItem)
							.rating(sampleRatings[tplIdx])
							.content(positiveReviewTemplates.get(tplIdx))
							.status(ReviewStatus.VISIBLE)
							.editCount(0)
							.createdAt(reviewTime)
							.updatedAt(reviewTime)
							.build());

					currentVisible++;
					reviewCount++;
				}
				visibleCountByProduct.put(product.getId(), currentVisible);
			}
		}

		// Seed up to 3 complaints covering IN_REVIEW, OPEN, RESOLVED linked to real ISSUED allocations
		int complaintCount = 0;
		for (OrderItem item : itemsWithIssued) {
			if (complaintCount >= 3) {
				break;
			}
			List<OrderBatchAllocation> issued = allocationRepository.findByOrderItemIdOrderByIdAsc(item.getId())
					.stream()
					.filter(a -> a.getStatus() == AllocationStatus.ISSUED)
					.toList();
			if (issued.isEmpty()) {
				continue;
			}

			OrderComplaint.OrderComplaintBuilder cb = OrderComplaint.builder()
					.complaintCode("KN-SEED-00" + (complaintCount + 1))
					.orderItem(item)
					.createdAt(now.minusHours(2 + complaintCount))
					.updatedAt(now.minusHours(1));

			if (complaintCount == 0) {
				cb.reason("Sản phẩm bị hư hỏng / dập nát")
						.description("Một phần sản phẩm bị dập nhẹ vỏ trong quá trình vận chuyển.")
						.status(ComplaintStatus.IN_REVIEW)
						.adminNote("AgriTrace đã tiếp nhận khiếu nại và đang kiểm tra lô hàng xuất kho.")
						.handledBy(admin);
			} else if (complaintCount == 1) {
				cb.reason("Thiếu số lượng so với đơn hàng")
						.description("Đơn hàng đặt đủ định lượng nhưng kiểm đếm thực tế bị thiếu nhẹ.")
						.status(ComplaintStatus.OPEN);
			} else {
				cb.reason("Sản phẩm có dấu hiệu hết hạn / kém tươi")
						.description("Một vài lá rau bị héo nhẹ ở mép túi khi nhận.")
						.status(ComplaintStatus.RESOLVED)
						.adminNote("AgriTrace đã xác minh lô hàng và gửi bù sản phẩm mới cho quý khách.")
						.handledBy(admin)
						.resolvedAt(now.minusMinutes(30));
			}

			OrderComplaint saved = complaintRepository.save(cb.build());
			for (OrderBatchAllocation alloc : issued) {
				complaintBatchRepository.save(ComplaintBatch.of(saved, alloc));
			}
			complaintCount++;
		}

		log.info("BlogAndPostPurchaseSeeder: seeded {} reviews and {} complaints.", reviewCount, complaintCount);
	}

	private BlogCategory saveBlogCategory(String name, String slug, String description, LocalDateTime now) {
		return blogCategoryRepository.save(BlogCategory.builder()
				.name(name)
				.slug(slug)
				.description(description)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private BlogPost saveBlogPost(
			User author,
			BlogCategory category,
			BlogPostType type,
			String title,
			String slug,
			String excerpt,
			String content,
			String coverUrl,
			String coverAlt,
			RecipeData recipeData,
			LocalDateTime publishedAt
	) {
		return blogPostRepository.save(BlogPost.builder()
				.author(author)
				.category(category)
				.postType(type)
				.title(title)
				.slug(slug)
				.excerpt(excerpt)
				.content(content)
				.coverImageUrl(coverUrl)
				.coverImageAlt(coverAlt)
				.recipeData(recipeData)
				.status(BlogPostStatus.PUBLISHED)
				.seoTitle(title + " | AgriTrace")
				.metaDescription(excerpt)
				.createdAt(publishedAt)
				.updatedAt(publishedAt)
				.publishedAt(publishedAt)
				.build());
	}

	private void linkProductsByKeyword(BlogPost post, List<Product> products, List<String> slugKeywords) {
		int order = 0;
		Set<Long> linkedIds = new HashSet<>();
		for (String kw : slugKeywords) {
			for (Product p : products) {
				if (linkedIds.size() >= 3) {
					return;
				}
				if (p.getSlug() != null && p.getSlug().contains(kw) && linkedIds.add(p.getId())) {
					blogPostProductRepository.save(BlogPostProduct.builder()
							.post(post)
							.product(p)
							.displayOrder(order++)
							.build());
					break;
				}
			}
		}
	}
}
