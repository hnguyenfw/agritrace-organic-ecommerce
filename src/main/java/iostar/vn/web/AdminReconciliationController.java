package iostar.vn.web;

import iostar.vn.common.BusinessException;
import iostar.vn.payment.PaymentTransaction;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.payment.VnpayService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/admin/doi-soat")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminReconciliationController {

	private final PaymentTransactionRepository paymentTransactionRepository;
	private final VnpayService vnpayService;

	@GetMapping
	@Transactional(readOnly = true)
	public String list(@RequestParam(required = false) PaymentTransactionStatus status, Model model) {
		List<PaymentTransaction> allTxns = paymentTransactionRepository.findAllByOrderByCreatedAtDescIdDesc();
		for (PaymentTransaction t : allTxns) {
			t.getOrder().getOrderCode();
		}

		long needsReconcileCount = allTxns.stream()
				.filter(t -> t.getStatus() == PaymentTransactionStatus.NEEDS_RECONCILIATION).count();
		long refundPendingCount = allTxns.stream()
				.filter(t -> t.getStatus() == PaymentTransactionStatus.REFUND_PENDING).count();
		long initiatedCount = allTxns.stream()
				.filter(t -> t.getStatus() == PaymentTransactionStatus.INITIATED).count();

		List<PaymentTransaction> filtered = status == null
				? allTxns
				: allTxns.stream().filter(t -> t.getStatus() == status).toList();

		model.addAttribute("transactions", filtered);
		model.addAttribute("selectedStatus", status);
		model.addAttribute("statuses", PaymentTransactionStatus.values());
		model.addAttribute("allCount", allTxns.size());
		model.addAttribute("needsReconcileCount", needsReconcileCount);
		model.addAttribute("refundPendingCount", refundPendingCount);
		model.addAttribute("initiatedCount", initiatedCount);
		return "admin/reconciliation";
	}

	@PostMapping("/querydr-sweep")
	public String runSweep(RedirectAttributes redirectAttributes) {
		try {
			int processed = vnpayService.runQueryDrSweep(true);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã chạy quét QueryDR ngay — xử lý " + processed + " giao dịch INITIATED.");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/doi-soat";
	}

	@PostMapping("/{txnId}/retry-querydr")
	public String retrySingle(@PathVariable Long txnId, RedirectAttributes redirectAttributes) {
		try {
			PaymentTransaction updated = vnpayService.manualQueryDr(txnId, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã gọi lại QueryDR cho giao dịch " + updated.getTxnRef()
							+ " — trạng thái hiện tại: " + updated.getStatus().getDisplayName());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/doi-soat";
	}

	@PostMapping("/{txnId}/refund")
	public String simulateRefund(
			@PathVariable Long txnId,
			@RequestParam String reason,
			RedirectAttributes redirectAttributes
	) {
		try {
			PaymentTransaction refunded = vnpayService.simulateRefund(
					txnId, reason, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("warningMessage",
					"Đã hoàn tiền mô phỏng cho giao dịch " + refunded.getTxnRef()
							+ " (Mã hoàn: " + refunded.getRefundRef() + ").");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/doi-soat";
	}
}
