package iostar.vn.catalog;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductSkuRepository extends JpaRepository<ProductSku, Long> {

	List<ProductSku> findByProductIdOrderByIdAsc(Long productId);

	List<ProductSku> findByProductIdAndActiveTrueOrderByPriceVndAscIdAsc(Long productId);

	List<ProductSku> findByProductIdInAndActiveTrue(Collection<Long> productIds);

	Optional<ProductSku> findBySkuCode(String skuCode);

	boolean existsBySkuCode(String skuCode);

	boolean existsBySkuCodeAndIdNot(String skuCode, Long id);
}
