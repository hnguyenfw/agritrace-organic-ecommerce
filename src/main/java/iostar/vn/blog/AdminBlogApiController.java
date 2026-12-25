package iostar.vn.blog;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/blog")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminBlogApiController {

	private final BlogService blogService;

	// --- Categories ---

	@GetMapping("/categories")
	public ApiResponse<List<BlogDtos.CategoryDto>> listCategories() {
		return ApiResponse.ok(blogService.listCategories(false));
	}

	@PostMapping("/categories")
	public ApiResponse<BlogDtos.CategoryDto> createCategory(
			@RequestBody BlogDtos.CategoryRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(blogService.createCategory(request, admin.getId(), admin.getEmail()));
	}

	@PutMapping("/categories/{id}")
	public ApiResponse<BlogDtos.CategoryDto> updateCategory(
			@PathVariable Long id,
			@RequestBody BlogDtos.CategoryRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(blogService.updateCategory(id, request, admin.getId(), admin.getEmail()));
	}

	@DeleteMapping("/categories/{id}")
	public ApiResponse<Void> deleteCategory(
			@PathVariable Long id,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		blogService.deleteCategory(id, admin.getId(), admin.getEmail());
		return ApiResponse.ok(null);
	}

	// --- Posts ---

	@GetMapping("/posts")
	public ApiResponse<BlogDtos.PostPageDto> listPosts(
			@RequestParam(required = false) BlogPostStatus status,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) BlogPostType postType,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size
	) {
		return ApiResponse.ok(blogService.listAdminPosts(status, categoryId, postType, page, size));
	}

	@GetMapping("/posts/{id}")
	public ApiResponse<BlogDtos.PostDetailDto> getPost(@PathVariable Long id) {
		return ApiResponse.ok(blogService.getAdminPost(id));
	}

	@PostMapping("/posts")
	public ApiResponse<BlogDtos.PostDetailDto> createPost(
			@RequestBody BlogDtos.PostRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(blogService.createPost(request, admin.getId(), admin.getEmail()));
	}

	@PutMapping("/posts/{id}")
	public ApiResponse<BlogDtos.PostDetailDto> updatePost(
			@PathVariable Long id,
			@RequestBody BlogDtos.PostRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(blogService.updatePost(id, request, admin.getId(), admin.getEmail()));
	}

	@PostMapping("/posts/{id}/publish")
	public ApiResponse<BlogDtos.PostDetailDto> publishPost(
			@PathVariable Long id,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(blogService.publishPost(id, admin.getId(), admin.getEmail()));
	}

	@PostMapping("/posts/{id}/archive")
	public ApiResponse<BlogDtos.PostDetailDto> archivePost(
			@PathVariable Long id,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(blogService.archivePost(id, admin.getId(), admin.getEmail()));
	}

	// --- Cover Image Upload (reuses StorageGateway) ---

	@PostMapping(value = "/upload-cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ApiResponse<Map<String, String>> uploadCover(
			@RequestParam("file") MultipartFile file,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		String url = blogService.uploadCoverImage(file, admin.getId(), admin.getEmail());
		return ApiResponse.ok(Map.of("url", url));
	}
}
