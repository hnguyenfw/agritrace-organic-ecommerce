package iostar.vn.web;

import iostar.vn.analytics.AnalyticsTrackingService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.blog.BlogDtos;
import iostar.vn.blog.BlogService;
import iostar.vn.blog.TechnicalSeoService;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductImage;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.ApiResponse;
import iostar.vn.common.BusinessException;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductSupplyService;
import iostar.vn.order.FefoOrderService;
import iostar.vn.postpurchase.PostPurchaseDtos;
import iostar.vn.postpurchase.ReviewService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class StorefrontCatalogController {

	private final CatalogService catalogService;
	private final ProductRepository productRepository;
	private final ProductSkuRepository productSkuRepository;
	private final InventoryService inventoryService;
	private final ProductSupplyService productSupplyService;
	private final FlashSaleService flashSaleService;
	private final FefoOrderService fefoOrderService;
	private final BlogService blogService;
	private final TechnicalSeoService technicalSeoService;
	private final AnalyticsTrackingService analyticsTrackingService;
	private final ReviewService reviewService;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	@GetMapping("/")
	public String home(Model model) {
		List<Category> categories = catalogService.listCategories(true);
		List<CatalogService.ProductCardView> allCards = loadProductCards(null, null, null, null, null, false);
		List<CatalogService.ProductCardView> featuredCards = allCards.stream().limit(10).toList();
		List<FlashSaleCampaign> flashSales = flashSaleService.findActiveCampaignsForStorefront()
				.stream().limit(5).toList();
		BlogDtos.PostPageDto latestPostsPage = blogService.listPublicPosts(null, null, 0, 3);

		model.addAttribute("categories", categories);
		model.addAttribute("featuredProducts", featuredCards);
		model.addAttribute("skuMetaMap", buildSkuMetaMap(featuredCards));
		model.addAttribute("flashSales", flashSales);
		model.addAttribute("flashSaleService", flashSaleService);
		model.addAttribute("latestBlogPosts", latestPostsPage.items());
		return "storefront/home";
	}

	@GetMapping("/san-pham")
	public String catalog(
			@RequestParam(required = false) String q,
			@RequestParam(required = false) String category,
			@RequestParam(required = false) DeliveryGroup group,
			@RequestParam(required = false) Long minPrice,
			@RequestParam(required = false) Long maxPrice,
			@RequestParam(required = false, defaultValue = "false") boolean inStockOnly,
			Model model
	) {
		List<Category> categories = catalogService.listCategories(true);
		List<CatalogService.ProductCardView> products = loadProductCards(
				q, category, group, minPrice, maxPrice, inStockOnly);

		model.addAttribute("categories", categories);
		model.addAttribute("products", products);
		model.addAttribute("q", q);
		model.addAttribute("selectedCategory", category);
		model.addAttribute("selectedGroup", group);
		model.addAttribute("minPrice", minPrice);
		model.addAttribute("maxPrice", maxPrice);
		model.addAttribute("inStockOnly", inStockOnly);
		model.addAttribute("deliveryGroups", DeliveryGroup.values());
		return "storefront/catalog";
	}

	@GetMapping("/danh-muc/{slug}")
	public String categoryPage(@PathVariable String slug, Model model) {
		List<Category> categories = catalogService.listCategories(true);
		Category matched = categories.stream()
				.filter(c -> c.getSlug().equalsIgnoreCase(slug))
				.findFirst()
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy danh mục"));

		List<CatalogService.ProductCardView> products = loadProductCards(null, matched.getSlug(), null, null, null, false);
		model.addAttribute("categories", categories);
		model.addAttribute("currentCategory", matched);
		model.addAttribute("selectedCategory", matched.getSlug());
		model.addAttribute("products", products);
		model.addAttribute("inStockOnly", false);
		model.addAttribute("deliveryGroups", DeliveryGroup.values());
		return "storefront/catalog";
	}

	@GetMapping("/san-pham/{slug}")
	public String productDetail(
			@PathVariable String slug,
			@AuthenticationPrincipal CustomUserDetails principal,
			HttpServletRequest servletRequest,
			Model model
	) {
		Product product;
		try {
			product = catalogService.getProductDetailBySlug(slug);
		} catch (BusinessException ex) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, ex.getMessage());
		}

		// Task 3 deferred note: return 404 when product is inactive or its category is inactive
		if (product.getStatus() != ProductStatus.ACTIVE || !product.getCategory().isActive()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sản phẩm không còn được kinh doanh");
		}

		List<ProductImage> images = catalogService.listProductImages(product.getId());
		List<ProductSku> skus = catalogService.listProductSkus(product.getId(), true);
		List<Long> skuIds = skus.stream().map(ProductSku::getId).toList();
		Map<Long, Integer> regularAvailableMap = inventoryService.getRegularAvailableMapForSkus(skuIds);
		List<FlashSaleCampaign> flashSales = flashSaleService.findActiveCampaignsForProduct(product.getId());

		Map<Long, List<ProductSupplyService.SkuFarmSupplyView>> supplyBySku =
				productSupplyService.getSupplyBySkuForProduct(product);
		List<ProductSupplyService.SkuFarmSupplyView> initialSupplyFarms = skus.isEmpty()
				? List.of()
				: supplyBySku.getOrDefault(skus.get(0).getId(), List.of());
		Map<Long, List<ProductSupplyService.BatchCertView>> traceBatchesBySku =
				productSupplyService.getTraceBatchesBySkuForProduct(product);
		List<ProductSupplyService.BatchCertView> initialTraceBatches = skus.isEmpty()
				? List.of()
				: traceBatchesBySku.getOrDefault(skus.get(0).getId(), List.of());

		PostPurchaseDtos.PublicReviewPageDto reviewSummary =
				reviewService.listPublicProductReviews(product.getId(), 0, 5);
		ProductSku defaultSku = skus.isEmpty() ? null : skus.get(0);
		int defaultSkuAvailable = defaultSku == null
				? 0
				: regularAvailableMap.getOrDefault(defaultSku.getId(), 0);
		BlogDtos.SeoMetadataDto productSeo = technicalSeoService.buildProductSeo(
				product, images, defaultSku, defaultSkuAvailable, reviewSummary);
		String jsonLdScript = serializeJsonLd(productSeo);

		analyticsTrackingService.trackProductView(
				servletRequest,
				principal != null ? principal.getId() : null,
				product.getId());

		model.addAttribute("pageTitle", productSeo.title());
		model.addAttribute("seo", productSeo);
		model.addAttribute("jsonLdScript", jsonLdScript);
		model.addAttribute("product", product);
		model.addAttribute("images", images);
		model.addAttribute("skus", skus);
		model.addAttribute("regularAvailableMap", regularAvailableMap);
		model.addAttribute("flashSales", flashSales);
		model.addAttribute("flashSaleService", flashSaleService);
		model.addAttribute("initialSupplyFarms", initialSupplyFarms);
		model.addAttribute("supplyBySkuJson", toJson(supplyBySku));
		model.addAttribute("initialTraceBatches", initialTraceBatches);
		model.addAttribute("traceBatchesBySkuJson", toJson(traceBatchesBySku));
		model.addAttribute("reviewSummary", reviewSummary);
		return "storefront/product-detail";
	}

	@GetMapping("/api/products/{id}/availability")
	@ResponseBody
	public ResponseEntity<ApiResponse<Map<String, Object>>> productAvailability(
			@PathVariable Long id,
			@AuthenticationPrincipal CustomUserDetails principal
	) {
		Product product = productRepository.findByIdWithCategory(id).orElse(null);
		if (product == null || product.getStatus() != ProductStatus.ACTIVE || !product.getCategory().isActive()) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND)
					.body(ApiResponse.error("PRODUCT_NOT_FOUND", "Sản phẩm không còn được kinh doanh"));
		}

		List<ProductSku> skus = catalogService.listProductSkus(id, true);
		List<Long> skuIds = skus.stream().map(ProductSku::getId).toList();
		Map<Long, Integer> regularMap = inventoryService.getRegularAvailableMapForSkus(skuIds);
		List<FlashSaleCampaign> activeFlash = flashSaleService.findActiveCampaignsForProduct(id);

		Long userId = principal != null ? principal.getId() : null;
		Map<Long, List<Map<String, Object>>> flashBySku = new LinkedHashMap<>();
		for (FlashSaleCampaign c : activeFlash) {
			Long skuId = c.getBatch().getSku().getId();
			int saleAvailable = flashSaleService.getSaleAvailable(c, c.getBatch());
			int alreadyBought = userId != null ? fefoOrderService.countUserFlashSaleQty(userId, c.getId()) : 0;
			int userRemaining = Math.max(0, c.getMaxQtyPerUser() - alreadyBought);
			int selectableMore = Math.max(0, Math.min(saleAvailable, userRemaining));

			Map<String, Object> fsItem = new LinkedHashMap<>();
			fsItem.put("campaignId", c.getId());
			fsItem.put("title", c.getTitle());
			fsItem.put("batchCode", c.getBatch().getBatchCode());
			fsItem.put("expiryDate", c.getBatch().getExpiryDate() != null ? c.getBatch().getExpiryDate().toString() : "");
			fsItem.put("discountPercent", c.getDiscountPercent());
			fsItem.put("salePriceVnd", c.getSalePriceVnd());
			fsItem.put("saleAvailable", saleAvailable);
			fsItem.put("maxQtyPerUser", c.getMaxQtyPerUser());
			fsItem.put("alreadyBought", alreadyBought);
			fsItem.put("selectableMore", selectableMore);
			fsItem.put("endAt", c.getEndAt() != null ? c.getEndAt().toString() : "");
			flashBySku.computeIfAbsent(skuId, ignored -> new ArrayList<>()).add(fsItem);
		}

		List<Map<String, Object>> skuViews = new ArrayList<>();
		for (ProductSku sku : skus) {
			Map<String, Object> sv = new LinkedHashMap<>();
			sv.put("skuId", sku.getId());
			sv.put("skuCode", sku.getSkuCode());
			sv.put("variantName", sku.getVariantName());
			sv.put("unit", sku.getUnit());
			sv.put("priceVnd", sku.getPriceVnd());
			sv.put("compareAtPriceVnd", sku.getCompareAtPriceVnd());
			sv.put("weightGrams", sku.getWeightGrams());
			sv.put("regularAvailable", regularMap.getOrDefault(sku.getId(), 0));
			sv.put("flashSales", flashBySku.getOrDefault(sku.getId(), List.of()));
			skuViews.add(sv);
		}

		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("productId", id);
		payload.put("asOf", LocalDate.now(clock).toString());
		payload.put("skus", skuViews);
		return ResponseEntity.ok(ApiResponse.ok(payload));
	}

	private List<CatalogService.ProductCardView> loadProductCards(
			String q,
			String categorySlug,
			DeliveryGroup group,
			Long minPrice,
			Long maxPrice,
			boolean inStockOnly
	) {
		List<ProductSku> activeSkus = productSkuRepository.findAll().stream()
				.filter(ProductSku::isActive)
				.toList();
		List<Long> allSkuIds = activeSkus.stream()
				.map(ProductSku::getId)
				.toList();
		List<Long> allProductIds = activeSkus.stream()
				.map(s -> s.getProduct().getId())
				.distinct()
				.toList();
		Map<Long, Integer> availableMap = allSkuIds.isEmpty()
				? Map.of()
				: inventoryService.getRegularAvailableMapForSkus(allSkuIds);
		Map<Long, String> supplyFarmLabelMap = allProductIds.isEmpty()
				? Map.of()
				: productSupplyService.getSupplyFarmLabelMap(allProductIds);
		return catalogService.searchStorefront(
				q, categorySlug, group, minPrice, maxPrice, inStockOnly, availableMap, supplyFarmLabelMap);
	}

	private Map<Long, ProductCardSkuMeta> buildSkuMetaMap(List<CatalogService.ProductCardView> cards) {
		Map<Long, ProductCardSkuMeta> result = new LinkedHashMap<>();
		if (cards == null || cards.isEmpty()) {
			return result;
		}
		List<ProductSku> activeSkus = productSkuRepository.findAll().stream()
				.filter(ProductSku::isActive)
				.toList();
		List<Long> skuIds = activeSkus.stream().map(ProductSku::getId).toList();
		Map<Long, Integer> availableMap = skuIds.isEmpty()
				? Map.of()
				: inventoryService.getRegularAvailableMapForSkus(skuIds);

		Map<Long, List<ProductSku>> skusByProduct = new LinkedHashMap<>();
		for (ProductSku sku : activeSkus) {
			Long productId = sku.getProduct().getId();
			skusByProduct.computeIfAbsent(productId, ignored -> new ArrayList<>()).add(sku);
		}

		for (CatalogService.ProductCardView card : cards) {
			List<ProductSku> productSkus = skusByProduct.getOrDefault(card.productId(), List.of());
			int count = productSkus.size();
			if (count == 1) {
				ProductSku only = productSkus.get(0);
				int stock = availableMap.getOrDefault(only.getId(), 0);
				String summary = only.getVariantName();
				if (only.getUnit() != null && !only.getUnit().isBlank()) {
					summary = summary + " · " + only.getUnit();
				}
				result.put(card.productId(), new ProductCardSkuMeta(
						1,
						summary,
						stock > 0 ? only.getId() : null,
						only.getVariantName(),
						only.getUnit(),
						only.getPriceVnd(),
						only.getWeightGrams()
				));
			} else if (count > 1) {
				result.put(card.productId(), new ProductCardSkuMeta(
						count,
						count + " quy cách đóng gói",
						null,
						null,
						null,
						null,
						null
				));
			} else {
				result.put(card.productId(), new ProductCardSkuMeta(
						0,
						"Đang cập nhật quy cách",
						null,
						null,
						null,
						null,
						null
				));
			}
		}
		return result;
	}

	private String serializeJsonLd(BlogDtos.SeoMetadataDto seo) {
		if (seo == null || seo.jsonLd() == null || seo.jsonLd().isEmpty()) {
			return null;
		}
		try {
			return objectMapper.writeValueAsString(seo.jsonLd()).replace("</", "<\\/");
		} catch (Exception ex) {
			return null;
		}
	}

	private String toJson(Object value) {
		try {
			return objectMapper.writeValueAsString(value);
		} catch (Exception ex) {
			return "{}";
		}
	}

	public record ProductCardSkuMeta(
			int activeSkuCount,
			String variantSummary,
			Long quickAddSkuId,
			String variantName,
			String unit,
			Long priceVnd,
			Integer weightGrams
	) {
	}
}
