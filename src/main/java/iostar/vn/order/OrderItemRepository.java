package iostar.vn.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

	@Query("""
			select oi
			from OrderItem oi
			join fetch oi.order o
			join fetch o.user u
			join fetch oi.sku s
			join fetch s.product p
			where oi.id = :id
			""")
	Optional<OrderItem> findByIdWithOrderAndProduct(@Param("id") Long id);

	@Query("""
			select oi
			from OrderItem oi
			join fetch oi.order o
			join fetch oi.sku s
			join fetch s.product p
			where o.id in :orderIds
			order by oi.id asc
			""")
	List<OrderItem> findByOrderIdInWithProduct(@Param("orderIds") Collection<Long> orderIds);
}
