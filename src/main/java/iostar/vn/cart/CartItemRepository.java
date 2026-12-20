package iostar.vn.cart;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

	@Query("""
			SELECT c FROM CartItem c
			JOIN FETCH c.sku s
			JOIN FETCH s.product p
			JOIN FETCH p.category cat
			LEFT JOIN FETCH c.flashSaleCampaign fs
			LEFT JOIN FETCH fs.batch b
			WHERE c.user.id = :userId
			ORDER BY c.createdAt ASC, c.id ASC
			""")
	List<CartItem> findByUserIdOrderByCreatedAtAscIdAsc(@Param("userId") Long userId);

	@Query("""
			SELECT c FROM CartItem c
			JOIN FETCH c.user u
			JOIN FETCH c.sku s
			JOIN FETCH s.product p
			LEFT JOIN FETCH c.flashSaleCampaign fs
			LEFT JOIN FETCH fs.batch b
			WHERE c.id = :id
			""")
	Optional<CartItem> findByIdWithDetails(@Param("id") Long id);

	Optional<CartItem> findByUserIdAndLineKey(Long userId, String lineKey);

	@Query("SELECT COALESCE(SUM(c.quantity), 0) FROM CartItem c WHERE c.user.id = :userId")
	int sumQuantityByUserId(@Param("userId") Long userId);

	void deleteByUserId(Long userId);

	void deleteByUserIdAndLineKeyIn(Long userId, Collection<String> lineKeys);
}
