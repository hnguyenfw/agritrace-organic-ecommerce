package iostar.vn.payment;

import iostar.vn.config.HybridProperties;
import iostar.vn.order.Order;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Component
@ConditionalOnProperty(prefix = "agritrace.vnpay", name = "mode", havingValue = "sandbox")
public class SandboxVnpayGateway implements VnpayGateway {

	private static final DateTimeFormatter VNP_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

	private final HybridProperties hybridProperties;
	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	@Autowired
	public SandboxVnpayGateway(
			HybridProperties hybridProperties,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this(hybridProperties, RestClient.builder().build(), objectMapper, clock);
	}

	SandboxVnpayGateway(
			HybridProperties hybridProperties,
			RestClient restClient,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this.hybridProperties = hybridProperties;
		this.restClient = restClient;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Override
	public String buildPaymentUrl(PaymentTransaction txn, Order order, String clientIp) {
		String baseUrl = stripTrailingSlash(hybridProperties.getBaseUrl());
		Map<String, String> params = new LinkedHashMap<>();
		params.put("vnp_Version", "2.1.0");
		params.put("vnp_Command", "pay");
		params.put("vnp_TmnCode", hybridProperties.getVnpay().getTmnCode());
		params.put("vnp_Amount", String.valueOf(txn.getAmountVnd() * 100L));
		params.put("vnp_CurrCode", "VND");
		params.put("vnp_TxnRef", txn.getTxnRef());
		params.put("vnp_OrderInfo", "Thanh toan don hang " + order.getOrderCode());
		params.put("vnp_OrderType", "other");
		params.put("vnp_Locale", "vn");
		params.put("vnp_ReturnUrl", baseUrl + "/thanh-toan/vnpay-return");
		params.put("vnp_IpAddr", (clientIp != null && !clientIp.isBlank()) ? clientIp.trim() : "127.0.0.1");
		params.put("vnp_CreateDate", txn.getCreatedAt().format(VNP_DATE_FORMAT));
		params.put("vnp_ExpireDate", txn.getExpireAt().format(VNP_DATE_FORMAT));

		String signature = VnpaySignatureUtil.signParams(params, hybridProperties.getVnpay().getHashSecret());
		params.put("vnp_SecureHash", signature);
		return hybridProperties.getVnpay().getPayUrl() + "?" + VnpaySignatureUtil.buildQueryString(params);
	}

	@Override
	public QueryDrResult queryTransaction(PaymentTransaction txn) {
		String secret = hybridProperties.getVnpay().getHashSecret();
		String requestId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
		String version = "2.1.0";
		String command = "querydr";
		String tmnCode = hybridProperties.getVnpay().getTmnCode();
		String txnRef = txn.getTxnRef();
		String transactionDate = txn.getCreatedAt().format(VNP_DATE_FORMAT);
		String createDate = LocalDateTime.now(clock).format(VNP_DATE_FORMAT);
		String ipAddr = (txn.getClientIp() != null && !txn.getClientIp().isBlank()) ? txn.getClientIp() : "127.0.0.1";
		String orderInfo = "QueryDR " + txnRef;

		String hashData = String.join("|",
				requestId, version, command, tmnCode, txnRef, transactionDate, createDate, ipAddr, orderInfo);
		String secureHash = VnpaySignatureUtil.hmacSha512(secret, hashData);

		Map<String, String> payload = new LinkedHashMap<>();
		payload.put("vnp_RequestId", requestId);
		payload.put("vnp_Version", version);
		payload.put("vnp_Command", command);
		payload.put("vnp_TmnCode", tmnCode);
		payload.put("vnp_TxnRef", txnRef);
		payload.put("vnp_OrderInfo", orderInfo);
		payload.put("vnp_TransactionDate", transactionDate);
		payload.put("vnp_CreateDate", createDate);
		payload.put("vnp_IpAddr", ipAddr);
		payload.put("vnp_SecureHash", secureHash);

		String responseBody;
		JsonNode root;
		try {
			String jsonPayload = objectMapper.writeValueAsString(payload);
			responseBody = restClient.post()
					.uri(hybridProperties.getVnpay().getApiUrl())
					.contentType(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON)
					.body(jsonPayload)
					.retrieve()
					.body(String.class);
			if (responseBody == null || responseBody.isBlank()) {
				throw new VnpayNetworkException("VNPay sandbox QueryDR returned empty response");
			}
			root = objectMapper.readTree(responseBody);
		} catch (RestClientException | JacksonException ex) {
			throw new VnpayNetworkException("VNPay sandbox QueryDR request failed", ex);
		}

		String respId = root.path("vnp_ResponseId").asString("");
		String respCommand = root.path("vnp_Command").asString("");
		String respTmnCode = root.path("vnp_TmnCode").asString("");
		String respTxnRef = root.path("vnp_TxnRef").asString("");
		String respAmountStr = root.path("vnp_Amount").asString("");
		String respBankCode = root.path("vnp_BankCode").asString("");
		String respPayDate = root.path("vnp_PayDate").asString("");
		String respTxnNo = root.path("vnp_TransactionNo").asString("");
		String respTxnType = root.path("vnp_TransactionType").asString("");
		String respTxnStatus = root.path("vnp_TransactionStatus").asString("");
		String respOrderInfo = root.path("vnp_OrderInfo").asString("");
		String respPromoCode = root.path("vnp_PromotionCode").asString("");
		String respPromoAmount = root.path("vnp_PromotionAmount").asString("");
		String respCode = root.path("vnp_ResponseCode").asString("");
		String respMessage = root.path("vnp_Message").asString("");
		String respHash = root.path("vnp_SecureHash").asString("");

		String verifyData = String.join("|",
				respId, respCommand, respCode, respMessage, respTmnCode, respTxnRef,
				respAmountStr, respBankCode, respPayDate, respTxnNo, respTxnType,
				respTxnStatus, respOrderInfo, respPromoCode, respPromoAmount);
		boolean sigValid = !respHash.isBlank()
				&& VnpaySignatureUtil.constantTimeEqualsIgnoreCase(
						VnpaySignatureUtil.hmacSha512(secret, verifyData), respHash);

		Long amountMinor = null;
		if (!respAmountStr.isBlank()) {
			try {
				amountMinor = Long.parseLong(respAmountStr.trim());
			} catch (NumberFormatException ignored) {
				amountMinor = null;
			}
		}

		return new QueryDrResult(
				sigValid,
				respCode,
				respTxnStatus,
				amountMinor,
				respTxnNo.isBlank() ? null : respTxnNo,
				respBankCode.isBlank() ? null : respBankCode,
				respPayDate.isBlank() ? null : respPayDate,
				respMessage,
				truncate(responseBody, 4000)
		);
	}

	private static String stripTrailingSlash(String url) {
		if (url == null || url.isBlank()) {
			return "http://localhost:8080";
		}
		String trimmed = url.trim();
		return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
	}

	private static String truncate(String value, int maxLength) {
		return value.length() <= maxLength ? value : value.substring(0, maxLength);
	}
}
