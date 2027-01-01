package iostar.vn.web;

import iostar.vn.config.HybridProperties;
import iostar.vn.inventory.QrCodeService;
import iostar.vn.payment.PaymentTransaction;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.payment.SimulatorVnpayGateway;
import iostar.vn.payment.VnpayService;
import iostar.vn.payment.VnpaySignatureUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Controller
@ConditionalOnProperty(prefix = "agritrace.vnpay", name = "mode", havingValue = "simulator", matchIfMissing = false)
@RequiredArgsConstructor
public class VnpaySimulatorController {

	private static final DateTimeFormatter VNP_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

	private final PaymentTransactionRepository paymentTransactionRepository;
	private final VnpayService vnpayService;
	private final SimulatorVnpayGateway simulatorVnpayGateway;
	private final QrCodeService qrCodeService;
	private final HybridProperties hybridProperties;
	private final Clock clock;

	@GetMapping({ "/sandbox/vnpay/pay", "/thanh-toan/vnpay-sim" })
	public String sandboxPage(@RequestParam Map<String, String> params, Model model) {
		String txnRef = params.get("vnp_TxnRef");
		if (txnRef == null || txnRef.isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu mã giao dịch vnp_TxnRef");
		}
		PaymentTransaction txn = paymentTransactionRepository.findByTxnRefWithOrder(txnRef.trim())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch VNPay"));

		model.addAttribute("txn", txn);
		model.addAttribute("order", txn.getOrder());
		model.addAttribute("params", params);
		model.addAttribute("signatureValid", VnpaySignatureUtil.verifyParams(params, hybridProperties.getVnpay().getHashSecret()));
		return "storefront/vnpay-sandbox";
	}

	@GetMapping(value = "/sandbox/vnpay/qr.png", produces = MediaType.IMAGE_PNG_VALUE)
	public ResponseEntity<byte[]> qrPng(
			@RequestParam String txnRef,
			@RequestParam(defaultValue = "220") int size,
			HttpServletRequest request
	) {
		PaymentTransaction txn = paymentTransactionRepository.findByTxnRefWithOrder(txnRef.trim())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch VNPay"));
		String base = request.getScheme() + "://" + request.getServerName()
				+ ((request.getServerPort() == 80 || request.getServerPort() == 443) ? "" : ":" + request.getServerPort())
				+ request.getContextPath();
		String confirmUrl = base + "/sandbox/vnpay/mobile-confirm?txnRef="
				+ UriUtils.encodeQueryParam(txn.getTxnRef(), StandardCharsets.UTF_8);
		int clamped = Math.max(120, Math.min(512, size));
		byte[] png = qrCodeService.generateRawQrPng(confirmUrl, clamped);
		return ResponseEntity.ok()
				.contentType(MediaType.IMAGE_PNG)
				.cacheControl(CacheControl.noStore())
				.body(png);
	}

	@GetMapping("/sandbox/vnpay/mobile-confirm")
	public String mobileConfirmPage(@RequestParam String txnRef, Model model) {
		PaymentTransaction txn = paymentTransactionRepository.findByTxnRefWithOrder(txnRef.trim())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch VNPay"));
		model.addAttribute("txn", txn);
		model.addAttribute("order", txn.getOrder());
		return "storefront/vnpay-mobile-confirm";
	}

	@PostMapping("/sandbox/vnpay/mobile-confirm")
	public String mobileConfirmPay(
			@RequestParam String txnRef,
			@RequestParam(defaultValue = "PAY") String decision,
			Model model
	) {
		PaymentTransaction txn = paymentTransactionRepository.findByTxnRefWithOrder(txnRef.trim())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch VNPay"));
		if (txn.getStatus() == PaymentTransactionStatus.INITIATED) {
			boolean pay = "PAY".equalsIgnoreCase(decision);
			Map<String, String> cb = buildSignedCallback(txn, pay ? "00" : "24", pay ? "00" : "02");
			vnpayService.handleIpnCallback(cb);
			txn = paymentTransactionRepository.findByTxnRefWithOrder(txnRef.trim()).orElse(txn);
		}
		model.addAttribute("txn", txn);
		model.addAttribute("order", txn.getOrder());
		model.addAttribute("confirmed", true);
		return "storefront/vnpay-mobile-confirm";
	}

	@GetMapping("/sandbox/vnpay/status")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> checkStatus(@RequestParam String txnRef) {
		PaymentTransaction txn = paymentTransactionRepository.findByTxnRefWithOrder(txnRef.trim())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch VNPay"));
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("txnRef", txn.getTxnRef());
		body.put("status", txn.getStatus().name());
		if (txn.getStatus() == PaymentTransactionStatus.PAID) {
			Map<String, String> cb = buildSignedCallback(txn, "00", "00");
			body.put("returnUrl", "/payment/vnpay/return?" + VnpaySignatureUtil.buildQueryString(cb));
		} else if (txn.getStatus() == PaymentTransactionStatus.FAILED
				|| txn.getStatus() == PaymentTransactionStatus.EXPIRED) {
			Map<String, String> cb = buildSignedCallback(txn, "24", "02");
			body.put("returnUrl", "/payment/vnpay/return?" + VnpaySignatureUtil.buildQueryString(cb));
		}
		return ResponseEntity.ok(body);
	}

	@PostMapping("/sandbox/vnpay/action")
	public String executeAction(
			@RequestParam String txnRef,
			@RequestParam String action,
			@RequestParam(required = false, defaultValue = "SIM_NETWORK_ERROR") String faultType,
			RedirectAttributes redirectAttributes
	) {
		PaymentTransaction txn = paymentTransactionRepository.findByTxnRefWithOrder(txnRef.trim())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch VNPay"));
		String orderCode = txn.getOrder().getOrderCode();

		return switch (action) {
			case "SUCCESS_IPN_AND_RETURN" -> {
				Map<String, String> cb = buildSignedCallback(txn, "00", "00");
				vnpayService.handleIpnCallback(cb);
				yield "redirect:/payment/vnpay/return?" + VnpaySignatureUtil.buildQueryString(cb);
			}
			case "SUCCESS_DELAYED_IPN" -> {
				// Return URL alone must stay read-only -> UI shows "Đang xác minh thanh toán"
				simulatorVnpayGateway.setSimulatedOutcome(txn.getTxnRef(), "SIM_PAID");
				Map<String, String> cb = buildSignedCallback(txn, "00", "00");
				yield "redirect:/payment/vnpay/return?" + VnpaySignatureUtil.buildQueryString(cb);
			}
			case "CUSTOMER_CANCEL" -> {
				Map<String, String> cb = buildSignedCallback(txn, "24", "02");
				vnpayService.handleIpnCallback(cb);
				yield "redirect:/payment/vnpay/return?" + VnpaySignatureUtil.buildQueryString(cb);
			}
			case "ABANDON_FOR_QUERYDR" -> {
				simulatorVnpayGateway.setSimulatedOutcome(txn.getTxnRef(), "SIM_UNPAID");
				redirectAttributes.addFlashAttribute("infoMessage",
						"Đã mô phỏng bỏ dở thanh toán. Giao dịch vẫn đang INITIATED để kiểm thử QueryDR.");
				yield "redirect:/tai-khoan/don-hang/" + orderCode;
			}
			case "SIM_QUERYDR_FAULT" -> {
				String mode = "SIM_AMOUNT_MISMATCH".equalsIgnoreCase(faultType)
						? "SIM_AMOUNT_MISMATCH"
						: "SIM_NETWORK_ERROR";
				simulatorVnpayGateway.setSimulatedOutcome(txn.getTxnRef(), mode);
				redirectAttributes.addFlashAttribute("errorMessage",
						"Đã cấu hình lỗi QueryDR (" + mode + ") cho giao dịch " + txn.getTxnRef()
								+ ". Vui lòng mở /admin/doi-soat để chạy QueryDR đối soát.");
				yield "redirect:/tai-khoan/don-hang/" + orderCode;
			}
			default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hành động mô phỏng không hợp lệ");
		};
	}

	private Map<String, String> buildSignedCallback(
			PaymentTransaction txn,
			String responseCode,
			String transactionStatus
	) {
		Map<String, String> params = new LinkedHashMap<>();
		params.put("vnp_TmnCode", hybridProperties.getVnpay().getTmnCode());
		params.put("vnp_Amount", String.valueOf(txn.getAmountVnd() * 100L));
		params.put("vnp_BankCode", "NCB");
		params.put("vnp_OrderInfo", "Thanh toan don hang " + txn.getOrder().getOrderCode());
		params.put("vnp_ResponseCode", responseCode);
		params.put("vnp_TransactionStatus", transactionStatus);
		params.put("vnp_TxnRef", txn.getTxnRef());
		params.put("vnp_TransactionNo", "SIM" + System.currentTimeMillis());
		params.put("vnp_PayDate", LocalDateTime.now(clock).format(VNP_DATE_FORMAT));
		String signature = VnpaySignatureUtil.signParams(params, hybridProperties.getVnpay().getHashSecret());
		params.put("vnp_SecureHash", signature);
		return params;
	}
}
