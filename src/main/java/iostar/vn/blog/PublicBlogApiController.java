package iostar.vn.blog;

import iostar.vn.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/blog")
@RequiredArgsConstructor
public class PublicBlogApiController {

	private final BlogService blogService;

	@GetMapping("/categories")
	public ApiResponse<List<BlogDtos.CategoryDto>> listActiveCategories() {
		return ApiResponse.ok(blogService.listCategories(true));
	}

	@GetMapping("/posts")
	public ApiResponse<BlogDtos.PostPageDto> listPublicPosts(
			@RequestParam(required = false) String categorySlug,
			@RequestParam(required = false) BlogPostType postType,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size
	) {
		return ApiResponse.ok(blogService.listPublicPosts(categorySlug, postType, page, size));
	}

	@GetMapping("/posts/{slug}")
	public ApiResponse<BlogDtos.PostDetailDto> getPublicPost(@PathVariable String slug) {
		return ApiResponse.ok(blogService.getPublicPostBySlug(slug));
	}

	@GetMapping("/products/{productId}/posts")
	public ApiResponse<List<BlogDtos.PostSummaryDto>> listPublicPostsByProduct(@PathVariable Long productId) {
		return ApiResponse.ok(blogService.listPublicPostsByProduct(productId));
	}
}
