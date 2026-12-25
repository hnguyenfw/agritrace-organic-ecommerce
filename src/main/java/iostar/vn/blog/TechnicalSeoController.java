package iostar.vn.blog;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TechnicalSeoController {

	private final TechnicalSeoService technicalSeoService;

	@GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
	public String sitemapXml() {
		return technicalSeoService.buildSitemapXml();
	}

	@GetMapping(value = "/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
	public String robotsTxt() {
		return technicalSeoService.buildRobotsTxt();
	}
}
