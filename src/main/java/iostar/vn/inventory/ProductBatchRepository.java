package iostar.vn.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductBatchRepository extends JpaRepository<ProductBatch, Long> {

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
}
