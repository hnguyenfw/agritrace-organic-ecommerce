package iostar.vn.web;

import iostar.vn.blog.BlogDtos;
import iostar.vn.blog.BlogPostStatus;
import iostar.vn.blog.BlogPostType;
import iostar.vn.blog.BlogService;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequestMapping("/admin/blog")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminBlogViewController {

	private final BlogService blogService;
	private final ProductRepository productRepository;

	@GetMapping
	public String blogManagement(
			@RequestParam(required = false) BlogPostStatus status,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) BlogPostType postType,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size,
			Model model
	) {
		populateCommonModel(status, categoryId, postType, page, size, model);
		model.addAttribute("editingPost", null);
		return "admin/blog";
	}

	@GetMapping("/{id}")
	public String editBlogPost(
			@PathVariable Long id,
			@RequestParam(required = false) BlogPostStatus status,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) BlogPostType postType,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size,
			Model model
	) {
		try {
			model.addAttribute("editingPost", blogService.getAdminPost(id));
		} catch (BusinessException ex) {
			throw new ResponseStatusException(ex.getStatus(), ex.getMessage(), ex);
		}
		populateCommonModel(status, categoryId, postType, page, size, model);
		return "admin/blog";
	}

	@GetMapping("/{id}/preview")
	public String previewBlogPost(@PathVariable Long id, Model model) {
		BlogDtos.PostDetailDto post;
		try {
			post = blogService.getAdminPost(id);
		} catch (BusinessException ex) {
			throw new ResponseStatusException(ex.getStatus(), ex.getMessage(), ex);
		}
		model.addAttribute("pageTitle", "[Xem trước] " + post.title());
		model.addAttribute("post", post);
		model.addAttribute("recipe", post.recipeData());
		model.addAttribute("relatedProducts", post.relatedProducts());
		model.addAttribute("categories", blogService.listCategories(true));
		model.addAttribute("isPreview", true);
		return "storefront/blog-detail";
	}

	private void populateCommonModel(
			BlogPostStatus status,
			Long categoryId,
			BlogPostType postType,
			Integer page,
			Integer size,
			Model model
	) {
		model.addAttribute("pageTitle", "Quản lý Blog & Công thức");
		model.addAttribute("categories", blogService.listCategories(false));
		model.addAttribute("postPage", blogService.listAdminPosts(status, categoryId, postType, page, size));
		model.addAttribute("products", productRepository.findAllWithCategory());
		model.addAttribute("statuses", BlogPostStatus.values());
		model.addAttribute("postTypes", BlogPostType.values());
		model.addAttribute("selectedStatus", status);
		model.addAttribute("selectedCategoryId", categoryId);
		model.addAttribute("selectedPostType", postType);
	}
}
