package iostar.vn.blog;

import iostar.vn.auth.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Entity
@Table(
		name = "blog_posts",
		uniqueConstraints = @UniqueConstraint(name = "uk_blog_posts_slug", columnNames = "slug"),
		indexes = {
				@Index(name = "idx_blog_posts_status_published", columnList = "status, published_at"),
				@Index(name = "idx_blog_posts_cat_status_pub", columnList = "category_id, status, published_at"),
				@Index(name = "idx_blog_posts_author", columnList = "author_id")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BlogPost {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "author_id", nullable = false)
	private User author;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "category_id", nullable = false)
	private BlogCategory category;

	@Column(name = "title", nullable = false, length = 255)
	private String title;

	@Column(name = "slug", nullable = false, length = 255)
	private String slug;

	@Column(name = "excerpt", length = 500)
	private String excerpt;

	@Column(name = "content", nullable = false, columnDefinition = "LONGTEXT")
	private String content;

	@Column(name = "cover_image_url", length = 500)
	private String coverImageUrl;

	@Column(name = "cover_image_alt", length = 255)
	private String coverImageAlt;

	@Enumerated(EnumType.STRING)
	@Column(name = "post_type", nullable = false, length = 20)
	@Builder.Default
	private BlogPostType postType = BlogPostType.ARTICLE;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "recipe_data", columnDefinition = "JSON")
	private RecipeData recipeData;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	@Builder.Default
	private BlogPostStatus status = BlogPostStatus.DRAFT;

	@Column(name = "seo_title", length = 255)
	private String seoTitle;

	@Column(name = "meta_description", length = 320)
	private String metaDescription;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@Column(name = "published_at")
	private LocalDateTime publishedAt;
}
