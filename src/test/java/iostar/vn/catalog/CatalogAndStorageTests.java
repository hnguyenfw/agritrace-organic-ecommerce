package iostar.vn.catalog;

import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CatalogAndStorageTests {

	private static final byte[] VALID_PNG_BYTES = new byte[] {
			(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
			0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
			0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
			0x08, 0x02, 0x00, 0x00, 0x00, (byte) 0x90, 0x77, 0x53,
			(byte) 0xDE
	};

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private ProductImageRepository productImageRepository;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private StorageGateway storageGateway;

	@BeforeEach
	void setUp() {
		auditLogRepository.deleteAll();
		productSkuRepository.deleteAll();
		productImageRepository.deleteAll();
		productRepository.deleteAll();
		categoryRepository.deleteAll();
	}

	@Test
	void rejectsPathTraversalAndDisallowedFileTypes(@TempDir Path tempDir) throws IOException {
		Path storageRoot = tempDir.resolve("uploads");
		HybridProperties props = new HybridProperties();
		props.getStorage().setMode("local");
		props.getStorage().setLocalDir(storageRoot.toString());
		LocalStorageGateway gateway = new LocalStorageGateway(props);

		MockMultipartFile traversal = new MockMultipartFile(
				"file", "../evil.jsp", "application/octet-stream", "<% out.print(1); %>".getBytes(StandardCharsets.UTF_8));
		MockMultipartFile traversalBackslash = new MockMultipartFile(
				"file", "..\\evil.png", "image/png", VALID_PNG_BYTES);
		MockMultipartFile nullByte = new MockMultipartFile(
				"file", "good\0.png", "image/png", VALID_PNG_BYTES);
		MockMultipartFile svg = new MockMultipartFile(
				"file", "photo.svg", "image/svg+xml", "<svg/>".getBytes(StandardCharsets.UTF_8));
		MockMultipartFile spoofedPng = new MockMultipartFile(
				"file", "fake.png", "image/png", "not a png at all".getBytes(StandardCharsets.UTF_8));
		MockMultipartFile empty = new MockMultipartFile(
				"file", "empty.png", "image/png", new byte[0]);
		byte[] sixMb = new byte[6 * 1024 * 1024];
		System.arraycopy(VALID_PNG_BYTES, 0, sixMb, 0, VALID_PNG_BYTES.length);
		MockMultipartFile oversized = new MockMultipartFile(
				"file", "big.png", "image/png", sixMb);

		for (MockMultipartFile badFile : List.of(traversal, traversalBackslash, nullByte, svg, spoofedPng, empty, oversized)) {
			assertThatThrownBy(() -> gateway.upload(badFile, "products"))
					.isInstanceOf(BusinessException.class)
					.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
		}

		assertThatThrownBy(() -> gateway.upload(
				new MockMultipartFile("file", "ok.png", "image/png", VALID_PNG_BYTES), "../escape"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Verify zero files written outside (or inside) tempDir
		try (Stream<Path> walk = Files.walk(tempDir)) {
			assertThat(walk.filter(Files::isRegularFile).toList()).isEmpty();
		}
	}

	@Test
	void acceptsValidPngUnder5MbAndServesPath(@TempDir Path tempDir) throws IOException {
		HybridProperties props = new HybridProperties();
		props.getStorage().setMode("local");
		props.getStorage().setLocalDir(tempDir.toString());
		LocalStorageGateway gateway = new LocalStorageGateway(props);

		MockMultipartFile validPng = new MockMultipartFile("file", "rau-sach.png", "image/png", VALID_PNG_BYTES);
		String publicUrl = gateway.upload(validPng, "products");

		assertThat(publicUrl).matches("^/uploads/products/[0-9a-f\\-]{36}\\.png$");
		String filename = publicUrl.substring("/uploads/products/".length());
		Path stored = tempDir.resolve("products").resolve(filename);
		assertThat(stored).exists();
		assertThat(Files.readAllBytes(stored)).isEqualTo(VALID_PNG_BYTES);

		// Default active bean in test profile must be LocalStorageGateway
		assertThat(storageGateway).isInstanceOf(LocalStorageGateway.class);
	}

	@Test
	void searchStorefrontKeepsOutOfStockActiveProductsLastAndHidesInactive() {
		Category veg = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Rau củ hữu cơ", null, "Rau sạch mỗi ngày", null, 1, true),
				1L, "admin@agritrace.vn");

		Product outOfStockProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, veg.getId(), "Cải bó xôi Đà Lạt", null, "Tươi giòn", "Mô tả dài",
						"Đà Lạt", "Nông trại Xanh", "VietGAP",
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, true),
				List.of(), 1L, "admin@agritrace.vn");
		ProductSku outSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, outOfStockProduct.getId(), "CBX-500G", "500g", "gói", 35000L, 42000L, 500, true),
				1L, "admin@agritrace.vn");

		Product inStockProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, veg.getId(), "Cà chua bi hữu cơ", null, "Ngọt thanh", "Mô tả dài",
						"Đà Lạt", "Nông trại Nắng", "GlobalGAP",
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, false),
				List.of(), 1L, "admin@agritrace.vn");
		ProductSku inSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, inStockProduct.getId(), "CCB-500G", "500g", "hộp", 45000L, null, 500, true),
				1L, "admin@agritrace.vn");

		Product inactiveProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, veg.getId(), "Dưa leo ngừng bán", null, "Ngừng kinh doanh", "Mô tả",
						"Củ Chi", "Nông trại A", null,
						DeliveryGroup.FRESH, ProductStatus.INACTIVE, true),
				List.of(), 1L, "admin@agritrace.vn");
		ProductSku inactiveSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, inactiveProduct.getId(), "DL-1KG", "1kg", "kg", 25000L, null, 1000, true),
				1L, "admin@agritrace.vn");

		Map<Long, Integer> availableMap = Map.of(
				outSku.getId(), 0,
				inSku.getId(), 12,
				inactiveSku.getId(), 50
		);

		List<CatalogService.ProductCardView> results = catalogService.searchStorefront(
				null, null, DeliveryGroup.FRESH, null, null, false, availableMap);

		assertThat(results).hasSize(2);
		assertThat(results.get(0).productId()).isEqualTo(inStockProduct.getId());
		assertThat(results.get(0).outOfStock()).isFalse();
		assertThat(results.get(0).availableTotal()).isEqualTo(12);
		assertThat(results.get(0).stockLabel()).isEqualTo("Còn hàng");

		assertThat(results.get(1).productId()).isEqualTo(outOfStockProduct.getId());
		assertThat(results.get(1).outOfStock()).isTrue();
		assertThat(results.get(1).availableTotal()).isZero();
		assertThat(results.get(1).stockLabel()).isEqualTo("Tạm hết hàng");

		// inStockOnly=true excludes out-of-stock active product
		List<CatalogService.ProductCardView> inStockOnly = catalogService.searchStorefront(
				null, null, DeliveryGroup.FRESH, null, null, true, availableMap);
		assertThat(inStockOnly).extracting(CatalogService.ProductCardView::productId)
				.containsExactly(inStockProduct.getId());
	}

	@Test
	void saveCategoryAndProductGenerateUniqueVietnameseSlugs() {
		Category c1 = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Đặc sản Đà Lạt", null, null, null, 1, true),
				1L, "admin@agritrace.vn");
		Category c2 = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Đặc sản Đà Lạt", null, null, null, 2, true),
				1L, "admin@agritrace.vn");

		assertThat(c1.getSlug()).isEqualTo("dac-san-da-lat");
		assertThat(c2.getSlug()).isEqualTo("dac-san-da-lat-2");

		MockMultipartFile image = new MockMultipartFile("files", "dau-tay.png", "image/png", VALID_PNG_BYTES);
		Product p1 = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, c1.getId(), "Dâu tây Nhật Đà Lạt", null, "Thơm ngọt", "Mô tả",
						"Đà Lạt", "Vườn Dâu Xanh", "VietGAP",
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, true),
				List.of(image), 1L, "admin@agritrace.vn");
		Product p2 = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, c1.getId(), "Dâu tây Nhật Đà Lạt", null, "Thơm ngọt", "Mô tả",
						"Đà Lạt", "Vườn Dâu Đỏ", "VietGAP",
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, false),
				List.of(), 1L, "admin@agritrace.vn");

		assertThat(p1.getSlug()).isEqualTo("dau-tay-nhat-da-lat");
		assertThat(p2.getSlug()).isEqualTo("dau-tay-nhat-da-lat-2");
		assertThat(p1.getPrimaryImageUrl()).matches("^/uploads/products/[0-9a-f\\-]{36}\\.png$");
		assertThat(productImageRepository.findByProductIdOrderBySortOrderAscIdAsc(p1.getId())).hasSize(1);
		assertThat(catalogService.getProductDetailBySlug("dau-tay-nhat-da-lat").getId()).isEqualTo(p1.getId());
		assertThat(catalogService.listCategories(true)).hasSize(2);
		assertThat(auditLogRepository.count()).isEqualTo(4);
	}

	@Test
	void cloudinaryStorageGatewayValidatesConfigAndParsesSecureUrl() {
		HybridProperties props = new HybridProperties();
		props.getStorage().setMode("cloudinary");
		Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC);
		ObjectMapper mapper = new ObjectMapper();
		MockMultipartFile validPng = new MockMultipartFile("file", "cam.png", "image/png", VALID_PNG_BYTES);

		CloudinaryStorageGateway unconfigured = new CloudinaryStorageGateway(
				props, RestClient.builder().build(), mapper, fixedClock);
		assertThatThrownBy(() -> unconfigured.upload(validPng, "products"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR));

		props.getStorage().setCloudinaryCloudName("demo-cloud");
		props.getStorage().setCloudinaryApiKey("demo-key");
		props.getStorage().setCloudinaryApiSecret("demo-secret");

		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		server.expect(requestTo("https://api.cloudinary.com/v1_1/demo-cloud/image/upload"))
				.andExpect(method(org.springframework.http.HttpMethod.POST))
				.andRespond(withSuccess(
						"{\"secure_url\":\"https://res.cloudinary.com/demo-cloud/image/upload/v1/agritrace/products/cam.png\"}",
						org.springframework.http.MediaType.APPLICATION_JSON));

		CloudinaryStorageGateway configured = new CloudinaryStorageGateway(
				props, builder.build(), mapper, fixedClock);
		String url = configured.upload(validPng, "products");

		assertThat(url).isEqualTo("https://res.cloudinary.com/demo-cloud/image/upload/v1/agritrace/products/cam.png");
		server.verify();
	}
}
