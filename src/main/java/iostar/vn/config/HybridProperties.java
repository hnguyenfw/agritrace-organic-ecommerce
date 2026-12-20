package iostar.vn.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "agritrace")
public class HybridProperties {

	private String baseUrl = "http://localhost:8080";
	private Vnpay vnpay = new Vnpay();
	private Ghn ghn = new Ghn();
	private Storage storage = new Storage();
	private Mail mail = new Mail();

	@Getter
	@Setter
	public static class Vnpay {
		private String mode = "simulator";
		private String tmnCode = "DEMO_TMN";
		private String hashSecret = "DEMO_SECRET_KEY_FOR_LOCAL_DEV_ONLY";
		private String payUrl = "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html";
		private String apiUrl = "https://sandbox.vnpayment.vn/merchant_webapi/api/transaction";
	}

	@Getter
	@Setter
	public static class Ghn {
		private String mode = "simulator";
		private String token = "";
		private String shopId = "";
		private String baseUrl = "https://dev-online-gateway.ghn.vn/shiip/public-api";
	}

	@Getter
	@Setter
	public static class Storage {
		private String mode = "local";
		private String localDir = "uploads";
		private String cloudinaryCloudName = "";
		private String cloudinaryApiKey = "";
		private String cloudinaryApiSecret = "";
	}

	@Getter
	@Setter
	public static class Mail {
		private String mode = "simulator";
		private String from = "no-reply@agritrace.vn";
	}
}
