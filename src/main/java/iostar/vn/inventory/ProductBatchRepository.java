package iostar.vn.inventory;

import iostar.vn.catalog.DeliveryGroup;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductBatchRepository extends JpaRepository<ProductBatch, Long> {

	record BatchAlertRow(
			Long batchId,
			String batchCode,
			String productName,
			String skuCode,
			String variantName,
			LocalDate expiryDate,
			int onHandQty,
			int reservedQty
	) {
	}

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT b FROM ProductBatch b WHERE b.id IN :ids ORDER BY b.id ASC")
	List<ProductBatch> findByIdInForUpdateOrderByIdAsc(@Param("ids") Collection<Long> ids);

	Optional<ProductBatch> findByQrToken(String qrToken);

	Optional<ProductBatch> findByBatchCode(String batchCode);

	boolean existsByBatchCode(String batchCode);

	boolean existsByQrToken(String qrToken);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			JOIN FETCH p.category
			WHERE b.id = :id
			""")
	Optional<ProductBatch> findByIdWithDetails(@Param("id") Long id);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			JOIN FETCH p.category
			WHERE b.qrToken = :token OR b.batchCode = :token
			""")
	Optional<ProductBatch> findByQrTokenOrBatchCodeWithDetails(@Param("token") String token);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE b.sku.id = :skuId
			  AND b.status = :status
			  AND b.onHandQty > b.reservedQty
			ORDER BY b.expiryDate ASC, b.id ASC
			""")
	List<ProductBatch> findAvailableBySkuIdAndStatus(
			@Param("skuId") Long skuId,
			@Param("status") BatchStatus status
	);

	@Query("""
			SELECT b.id FROM ProductBatch b
			WHERE b.sku.id IN :skuIds
			  AND b.status = :status
			  AND b.onHandQty > b.reservedQty
			ORDER BY b.id ASC
			""")
	List<Long> findAvailableIdsBySkuIdsAndStatus(
			@Param("skuIds") Collection<Long> skuIds,
			@Param("status") BatchStatus status
	);

	@Query("""
			SELECT b.id FROM ProductBatch b
			WHERE b.sku.id = :skuId
			  AND b.id <> :excludeBatchId
			  AND b.status IN :statuses
			  AND b.onHandQty > b.reservedQty
			ORDER BY b.id ASC
			""")
	List<Long> findReplacementCandidateIdsBySkuId(
			@Param("skuId") Long skuId,
			@Param("excludeBatchId") Long excludeBatchId,
			@Param("statuses") Collection<BatchStatus> statuses
	);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE b.sku.id IN :skuIds
			  AND b.status = :status
			  AND b.onHandQty > b.reservedQty
			ORDER BY b.expiryDate ASC, b.id ASC
			""")
	List<ProductBatch> findAvailableBySkuIdsAndStatus(
			@Param("skuIds") Collection<Long> skuIds,
			@Param("status") BatchStatus status
	);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE p.id IN :productIds
			  AND s.active = true
			  AND f.active = true
			  AND b.status = :status
			  AND b.onHandQty > b.reservedQty
			ORDER BY b.expiryDate ASC, b.id ASC
			""")
	List<ProductBatch> findSellableRegularBatchesByProductIds(
			@Param("productIds") Collection<Long> productIds,
			@Param("status") BatchStatus status
	);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE p.id = :productId
			  AND b.status IN :statuses
			  AND b.onHandQty > b.reservedQty
			ORDER BY b.expiryDate ASC, b.id ASC
			""")
	List<ProductBatch> findActiveSupplyByProductId(
			@Param("productId") Long productId,
			@Param("statuses") Collection<BatchStatus> statuses
	);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			WHERE b.status NOT IN :excludedStatuses
			""")
	List<ProductBatch> findAllNotInStatusesWithProduct(@Param("excludedStatuses") Collection<BatchStatus> excludedStatuses);

	@Query("""
			SELECT b FROM ProductBatch b
			JOIN FETCH b.farm f
			JOIN FETCH b.sku s
			JOIN FETCH s.product p
			ORDER BY b.expiryDate ASC, b.id DESC
			""")
	List<ProductBatch> findAllWithDetails();

	@Query("""
			SELECT COALESCE(SUM(b.receivedQty), 0)
			FROM ProductBatch b
			WHERE b.createdAt >= :start
			  AND b.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR b.sku.product.category.id = :categoryId)
			""")
	long sumReceivedQtyBetween(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT
				COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled) THEN (b.onHandQty - b.reservedQty) ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled) THEN b.onHandQty ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled)
				                   AND b.onHandQty > 0
				                   AND b.expiryDate >= :today
				                   AND ((p.deliveryGroup = :fresh AND b.expiryDate <= :freshCutoff)
				                     OR (p.deliveryGroup <> :fresh AND b.expiryDate <= :standardCutoff))
				                  THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled)
				                   AND b.onHandQty > 0
				                   AND b.expiryDate < :today
				                  THEN 1 ELSE 0 END), 0)
			FROM ProductBatch b
			JOIN b.sku s
			JOIN s.product p
			WHERE (:categoryId IS NULL OR p.category.id = :categoryId)
			""")
	List<Object[]> aggregateInventorySnapshot(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("fresh") DeliveryGroup fresh,
			@Param("today") LocalDate today,
			@Param("freshCutoff") LocalDate freshCutoff,
			@Param("standardCutoff") LocalDate standardCutoff,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT
				COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled)
				                   AND b.onHandQty > 0
				                   AND ((p.deliveryGroup = :fresh AND b.expiryDate > :freshCutoff)
				                     OR (p.deliveryGroup <> :fresh AND b.expiryDate > :standardCutoff))
				                  THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled)
				                   AND b.onHandQty > 0
				                   AND b.expiryDate >= :today
				                   AND ((p.deliveryGroup = :fresh AND b.expiryDate <= :freshCutoff)
				                     OR (p.deliveryGroup <> :fresh AND b.expiryDate <= :standardCutoff))
				                  THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled)
				                   AND b.onHandQty > 0
				                   AND b.expiryDate < :today
				                  THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.status = :disposed THEN 1 ELSE 0 END), 0)
			FROM ProductBatch b
			JOIN b.sku s
			JOIN s.product p
			WHERE (:categoryId IS NULL OR p.category.id = :categoryId)
			""")
	List<Object[]> aggregateBatchStatusCounts(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("fresh") DeliveryGroup fresh,
			@Param("today") LocalDate today,
			@Param("freshCutoff") LocalDate freshCutoff,
			@Param("standardCutoff") LocalDate standardCutoff,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT new iostar.vn.inventory.ProductBatchRepository$BatchAlertRow(
				b.id, b.batchCode, p.name, s.skuCode, s.variantName, b.expiryDate, b.onHandQty, b.reservedQty
			)
			FROM ProductBatch b
			JOIN b.sku s
			JOIN s.product p
			WHERE b.status NOT IN (:disposed, :recalled)
			  AND b.onHandQty > 0
			  AND b.expiryDate >= :today
			  AND ((p.deliveryGroup = :fresh AND b.expiryDate <= :freshCutoff)
			    OR (p.deliveryGroup <> :fresh AND b.expiryDate <= :standardCutoff))
			  AND NOT EXISTS (
			      SELECT c.id FROM FlashSaleCampaign c
			      WHERE c.batch = b
			        AND c.active = true
			        AND c.endAt >= :now
			  )
			ORDER BY b.expiryDate ASC, b.id ASC
			""")
	List<BatchAlertRow> findTopNearExpiryWithoutActiveFlashSale(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("fresh") DeliveryGroup fresh,
			@Param("today") LocalDate today,
			@Param("freshCutoff") LocalDate freshCutoff,
			@Param("standardCutoff") LocalDate standardCutoff,
			@Param("now") LocalDateTime now,
			Pageable pageable
	);

	@Query("""
			SELECT new iostar.vn.inventory.ProductBatchRepository$BatchAlertRow(
				b.id, b.batchCode, p.name, s.skuCode, s.variantName, b.expiryDate, b.onHandQty, b.reservedQty
			)
			FROM ProductBatch b
			JOIN b.sku s
			JOIN s.product p
			WHERE b.status NOT IN (:disposed, :recalled)
			  AND b.onHandQty > 0
			  AND b.expiryDate < :today
			ORDER BY b.expiryDate ASC, b.id ASC
			""")
	List<BatchAlertRow> findTopExpiredUndisposed(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("today") LocalDate today,
			Pageable pageable
	);

	@Query("""
			SELECT COUNT(b.id)
			FROM ProductBatch b
			JOIN b.sku s
			JOIN s.product p
			WHERE b.status NOT IN (:disposed, :recalled)
			  AND b.onHandQty > 0
			  AND b.expiryDate >= :today
			  AND ((p.deliveryGroup = :fresh AND b.expiryDate <= :freshCutoff)
			    OR (p.deliveryGroup <> :fresh AND b.expiryDate <= :standardCutoff))
			  AND NOT EXISTS (
			      SELECT c.id FROM FlashSaleCampaign c
			      WHERE c.batch = b
			        AND c.active = true
			        AND c.endAt >= :now
			  )
			""")
	long countNearExpiryWithoutActiveFlashSale(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("fresh") DeliveryGroup fresh,
			@Param("today") LocalDate today,
			@Param("freshCutoff") LocalDate freshCutoff,
			@Param("standardCutoff") LocalDate standardCutoff,
			@Param("now") LocalDateTime now
	);

	@Query("""
			SELECT COUNT(b.id)
			FROM ProductBatch b
			WHERE b.status NOT IN (:disposed, :recalled)
			  AND b.onHandQty > 0
			  AND b.expiryDate < :today
			""")
	long countExpiredUndisposed(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("today") LocalDate today
	);

	long countByStatus(BatchStatus status);

	@Query("""
			SELECT b.status, COUNT(b.id), COALESCE(SUM(b.onHandQty), 0), COALESCE(SUM(b.onHandQty - b.reservedQty), 0)
			FROM ProductBatch b
			JOIN b.sku s
			JOIN s.product p
			WHERE (:categoryId IS NULL OR p.category.id = :categoryId)
			  AND (:deliveryGroup IS NULL OR p.deliveryGroup = :deliveryGroup)
			GROUP BY b.status
			""")
	List<Object[]> aggregateLifecycleByBatchStatus(
			@Param("categoryId") Long categoryId,
			@Param("deliveryGroup") DeliveryGroup deliveryGroup
	);

	@Query("""
			SELECT
				COALESCE(SUM(CASE WHEN b.expiryDate < :today THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.expiryDate >= :today AND b.expiryDate <= :day2 THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.expiryDate > :day2 AND b.expiryDate <= :day7 THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.expiryDate > :day7 AND b.expiryDate <= :day30 THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN b.expiryDate > :day30 THEN 1 ELSE 0 END), 0)
			FROM ProductBatch b
			JOIN b.sku s
			JOIN s.product p
			WHERE b.status NOT IN (:disposed, :recalled)
			  AND b.onHandQty > 0
			  AND (:categoryId IS NULL OR p.category.id = :categoryId)
			  AND (:deliveryGroup IS NULL OR p.deliveryGroup = :deliveryGroup)
			""")
	List<Object[]> aggregateExpiryAgingBuckets(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("today") LocalDate today,
			@Param("day2") LocalDate day2,
			@Param("day7") LocalDate day7,
			@Param("day30") LocalDate day30,
			@Param("categoryId") Long categoryId,
			@Param("deliveryGroup") DeliveryGroup deliveryGroup
	);

	@Query("""
			SELECT f.province,
			       COUNT(DISTINCT f.id),
			       SUM(CASE WHEN b.status NOT IN (:disposed, :recalled) AND b.onHandQty > 0 THEN 1 ELSE 0 END),
			       COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled) THEN b.onHandQty ELSE 0 END), 0),
			       COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled) THEN (b.onHandQty - b.reservedQty) ELSE 0 END), 0),
			       COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled)
			                          AND b.onHandQty > 0
			                          AND b.expiryDate >= :today
			                          AND ((p.deliveryGroup = :fresh AND b.expiryDate <= :freshCutoff)
			                            OR (p.deliveryGroup <> :fresh AND b.expiryDate <= :standardCutoff))
			                         THEN 1 ELSE 0 END), 0),
			       COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled)
			                          AND b.onHandQty > 0
			                          AND b.expiryDate < :today
			                         THEN 1 ELSE 0 END), 0)
			FROM ProductBatch b
			JOIN b.farm f
			JOIN b.sku s
			JOIN s.product p
			WHERE (:categoryId IS NULL OR p.category.id = :categoryId)
			GROUP BY f.province
			ORDER BY COALESCE(SUM(CASE WHEN b.status NOT IN (:disposed, :recalled) THEN b.onHandQty ELSE 0 END), 0) DESC
			""")
	List<Object[]> aggregateSupplyByFarmProvince(
			@Param("disposed") BatchStatus disposed,
			@Param("recalled") BatchStatus recalled,
			@Param("fresh") DeliveryGroup fresh,
			@Param("today") LocalDate today,
			@Param("freshCutoff") LocalDate freshCutoff,
			@Param("standardCutoff") LocalDate standardCutoff,
			@Param("categoryId") Long categoryId
	);
}
