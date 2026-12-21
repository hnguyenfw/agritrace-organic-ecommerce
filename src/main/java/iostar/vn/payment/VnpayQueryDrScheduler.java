package iostar.vn.payment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class VnpayQueryDrScheduler {

	private final VnpayService vnpayService;

	@Scheduled(fixedDelay = 60_000L)
	public void sweepPendingVnpayTransactions() {
		int processed = vnpayService.runQueryDrSweep(false);
		if (processed > 0) {
			log.info("[VnpayQueryDrScheduler] Processed {} initiated VNPay transaction(s)", processed);
		}
	}
}
