package iostar.vn;

import iostar.vn.common.SlugUtil;
import iostar.vn.config.HybridProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class PlatformBootstrapTests {

	@Autowired
	private Clock clock;

	@Autowired
	private ApplicationContext applicationContext;

	@Autowired
	private Environment environment;

	@Autowired
	private HybridProperties hybridProperties;

	@Test
	void clockBeanUsesAsiaHoChiMinhTimezone() {
		assertThat(clock).isNotNull();
		assertThat(clock.getZone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
	}

	@Test
	void rootRouteNotHijackedByDataRestAndGraphqlDisabled() {
		Map<String, HandlerMapping> handlerMappings = applicationContext.getBeansOfType(HandlerMapping.class);
		assertThat(handlerMappings.values())
				.noneMatch(hm -> hm.getClass().getName().contains("RepositoryRestHandlerMapping"));

		boolean rootMappedByStorefront = false;
		for (HandlerMapping mapping : handlerMappings.values()) {
			if (mapping instanceof RequestMappingHandlerMapping rmhm) {
				for (var entry : rmhm.getHandlerMethods().entrySet()) {
					RequestMappingInfo info = entry.getKey();
					if (info.getPatternValues().contains("/")) {
						assertThat(entry.getValue().getBeanType().getName())
								.doesNotContain("RepositoryRest")
								.contains("iostar.vn.web.StorefrontCatalogController");
						rootMappedByStorefront = true;
					}
				}
			}
		}
		assertThat(rootMappedByStorefront).isTrue();

		assertThat(environment.getProperty("spring.graphql.http.enabled", Boolean.class)).isFalse();
		assertThat(hybridProperties.getBaseUrl()).isNotBlank();
	}

	@Test
	void slugUtilNormalizesVietnameseDiacritics() {
		assertThat(SlugUtil.toSlug("Cà chua bi hữu cơ Đắk Lắk")).isEqualTo("ca-chua-bi-huu-co-dak-lak");
		assertThat(SlugUtil.toSlug("  Rau muống & Cải thìa Đà Lạt!  ")).isEqualTo("rau-muong-cai-thia-da-lat");
		assertThat(SlugUtil.toSlug("đường đỏ")).isEqualTo("duong-do");
		assertThat(SlugUtil.toSlug(null)).isEmpty();
	}
}
