package iostar.vn.flashsale;

import iostar.vn.inventory.BatchStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FlashSaleCampaignRepository extends JpaRepository<FlashSaleCampaign, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT c FROM FlashSaleCampaign c WHERE c.id IN :ids ORDER BY c.id ASC")
	List<FlashSaleCampaign> findByIdInForUpdateOrderByIdAsc(@Param("ids") Collection<Long> ids);

	boolean existsByBatchIdAndActiveTrue(Long batchId);

	boolean existsByBatchIdAndActiveTrueAndIdNot(Long batchId, Long id);

	Optional<FlashSaleCampaign> findByBatchIdAndActiveTrue(Long batchId);

	record FlashSaleCheckoutRef(Long campaignId, Long batchId, Long skuId, long salePriceVnd) {
	}

	@Query("""
			SELECT new iostar.vn.flashsale.FlashSaleCampaignRepository$FlashSaleCheckoutRef(
				c.id, b.id, s.id, c.salePriceVnd
			)
			FROM FlashSaleCampaign c
			JOIN c.batch b
			JOIN b.sku s
			WHERE c.id = :id
			""")
	Optional<FlashSaleCheckoutRef> findCheckoutRefById(@Param("id") Long id);

	@Query("""
			SELECT c FROM FlashSaleCampaign c
			JOIN FETCH c.batch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE c.id = :id
			""")
	Optional<FlashSaleCampaign> findByIdWithDetails(@Param("id") Long id);

	@Query("""
			SELECT c FROM FlashSaleCampaign c
			JOIN FETCH c.batch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE c.active = true
			  AND c.startAt <= :now
			  AND c.endAt >= :now
			  AND b.status = :nearExpiryStatus
			ORDER BY c.endAt ASC, c.id ASC
			""")
	List<FlashSaleCampaign> findActiveWindowCampaigns(
			@Param("now") LocalDateTime now,
			@Param("nearExpiryStatus") BatchStatus nearExpiryStatus
	);

	@Query("""
			SELECT c FROM FlashSaleCampaign c
			JOIN FETCH c.batch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE c.active = true
			  AND c.startAt <= :now
			  AND c.endAt >= :now
			  AND b.status = :nearExpiryStatus
			  AND p.id = :productId
			ORDER BY c.salePriceVnd ASC, c.endAt ASC, c.id ASC
			""")
	List<FlashSaleCampaign> findActiveWindowCampaignsForProduct(
			@Param("productId") Long productId,
			@Param("now") LocalDateTime now,
			@Param("nearExpiryStatus") BatchStatus nearExpiryStatus
	);

	@Query("""
			SELECT c FROM FlashSaleCampaign c
			JOIN FETCH c.batch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			ORDER BY c.createdAt DESC, c.id DESC
			""")
	List<FlashSaleCampaign> findAllWithDetails();

	@Query("""
			SELECT COALESCE(SUM(c.quotaQty), 0)
			FROM FlashSaleCampaign c
			WHERE c.startAt < :endExclusive
			  AND c.endAt >= :start
			  AND (:categoryId IS NULL OR c.batch.sku.product.category.id = :categoryId)
			""")
	long sumQuotaOverlappingWindow(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);
}
