package iostar.vn.inventory;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class BatchStatusScheduler {

	private final InventoryService inventoryService;

	@Scheduled(cron = "5 0 0 * * *", zone = "Asia/Ho_Chi_Minh")
	public void runDailyStatusRefresh() {
		int updated = inventoryService.refreshAllBatchStatuses();
		if (updated > 0) {
			log.info("BatchStatusScheduler refreshed {} product batch(es)", updated);
		}
	}
}
