package iostar.vn.blog;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Structured JSON payload stored in {@code blog_posts.recipe_data} for {@link BlogPostType#RECIPE}.
 * Plain Java object (not a JPA entity); publish validation is enforced by BE-03.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class RecipeData {

	private Integer servings;
	private Integer prepTimeMinutes;
	private Integer cookTimeMinutes;

	@Builder.Default
	private List<String> ingredients = new ArrayList<>();

	@Builder.Default
	private List<String> instructions = new ArrayList<>();

	public Integer totalTimeMinutes() {
		if (prepTimeMinutes == null && cookTimeMinutes == null) {
			return null;
		}
		int prep = prepTimeMinutes != null ? prepTimeMinutes : 0;
		int cook = cookTimeMinutes != null ? cookTimeMinutes : 0;
		return prep + cook;
	}
}
