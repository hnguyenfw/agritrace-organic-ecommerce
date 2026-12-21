package iostar.vn.payment;

import iostar.vn.config.HybridProperties;
import iostar.vn.order.Order;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(prefix = "agritrace.vnpay", name = "mode", havingValue = "simulator", matchIfMissing = true)
@RequiredArgsConstructor
public class SimulatorVnpayGateway implements VnpayGateway {

	private static final DateTimeFormatter VNP_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

	private final HybridProperties hybridProperties;
	private final Clock clock;

	private final Map<String, String> simulatedOutcomes = new ConcurrentHashMap<>();

	public void setSimulatedOutcome(String txnRef, String outcome) {
		if (txnRef == null || txnRef.isBlank()) {
			return;
		}
		if (outcome == null || outcome.isBlank()) {
			simulatedOutcomes.remove(txnRef.trim());
		} else {
			simulatedOutcomes.put(txnRef.trim(), outcome.trim().toUpperCase());
		}
	}

	public void clearSimulatedOutcomes() {
		simulatedOutcomes.clear();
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
		return baseUrl + "/thanh-toan/vnpay-sim?" + VnpaySignatureUtil.buildQueryString(params);
	}

	@Override
	public QueryDrResult queryTransaction(PaymentTransaction txn) {
		String outcome = resolveOutcome(txn);
		String payDate = LocalDateTime.now(clock).format(VNP_DATE_FORMAT);
		long expectedMinor = txn.getAmountVnd() * 100L;

		return switch (outcome) {
			case "SIM_NETWORK_ERROR" -> throw new VnpayNetworkException(
					"SIM_NETWORK_ERROR: simulated VNPay QueryDR network timeout for " + txn.getTxnRef());
			case "SIM_PAID" -> new QueryDrResult(
					true,
					"00",
					"00",
					expectedMinor,
					"SIM-" + txn.getTxnRef(),
					"NCB",
					payDate,
					"Simulator: transaction paid",
					"{\"sim\":\"SIM_PAID\",\"vnp_ResponseCode\":\"00\",\"vnp_TransactionStatus\":\"00\"}"
			);
			case "SIM_BAD_SIGNATURE" -> new QueryDrResult(
					false,
					"00",
					"00",
					expectedMinor,
					"SIM-" + txn.getTxnRef(),
					"NCB",
					payDate,
					"Simulator: invalid signature",
					"{\"sim\":\"SIM_BAD_SIGNATURE\"}"
			);
			case "SIM_AMOUNT_MISMATCH" -> new QueryDrResult(
					true,
					"00",
					"00",
					expectedMinor + 100L,
					"SIM-" + txn.getTxnRef(),
					"NCB",
					payDate,
					"Simulator: amount mismatch",
					"{\"sim\":\"SIM_AMOUNT_MISMATCH\"}"
			);
			default -> new QueryDrResult(
					true,
					"00",
					"01",
					expectedMinor,
					null,
					null,
					null,
					"Simulator: transaction unpaid",
					"{\"sim\":\"SIM_UNPAID\",\"vnp_ResponseCode\":\"00\",\"vnp_TransactionStatus\":\"01\"}"
			);
		};
	}

	private String resolveOutcome(PaymentTransaction txn) {
		String explicit = simulatedOutcomes.get(txn.getTxnRef());
		if (explicit != null) {
			return explicit;
		}
		String txnRef = txn.getTxnRef() != null ? txn.getTxnRef() : "";
		String recNote = txn.getReconciliationNote() != null ? txn.getReconciliationNote() : "";
		String orderNote = (txn.getOrder() != null && txn.getOrder().getNote() != null)
				? txn.getOrder().getNote() : "";
		String combined = (txnRef + " " + recNote + " " + orderNote).toUpperCase();

		if (combined.contains("SIM_NETWORK_ERROR")) {
			return "SIM_NETWORK_ERROR";
		}
		if (combined.contains("SIM_BAD_SIGNATURE")) {
			return "SIM_BAD_SIGNATURE";
		}
		if (combined.contains("SIM_AMOUNT_MISMATCH")) {
			return "SIM_AMOUNT_MISMATCH";
		}
		if (combined.contains("SIM_PAID")) {
			return "SIM_PAID";
		}
		return "SIM_UNPAID";
	}

	private static String stripTrailingSlash(String url) {
		if (url == null || url.isBlank()) {
			return "http://localhost:8080";
		}
		String trimmed = url.trim();
		return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
	}
}
