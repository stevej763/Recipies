package uk.recipes.recipe;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "recipe")
class Recipe {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "household_id", nullable = false, updatable = false)
	private UUID householdId;

	@Column(nullable = false)
	private String title;

	private String description;

	@Column(name = "source_url")
	private String sourceUrl;

	private Integer servings;

	@Column(name = "prep_minutes")
	private Integer prepMinutes;

	@Column(name = "cook_minutes")
	private Integer cookMinutes;

	@Column(name = "archived_at")
	private Instant archivedAt;

	/** Set only through {@link RecipeService#setCover}, so editing the recipe never changes it. */
	@Column(name = "cover_photo_id", insertable = false, updatable = false)
	private UUID coverPhotoId;

	@Version
	private long version;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	private List<RecipeIngredient> ingredients = new ArrayList<>();

	@OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	private List<RecipeStep> steps = new ArrayList<>();

	@ManyToMany
	@JoinTable(name = "recipe_tag", joinColumns = @JoinColumn(name = "recipe_id"),
			inverseJoinColumns = @JoinColumn(name = "tag_id"))
	private Set<Tag> tags = new LinkedHashSet<>();

	protected Recipe() {
	}

	Recipe(UUID householdId) {
		this.householdId = householdId;
	}

	UUID getId() {
		return id;
	}

	UUID getHouseholdId() {
		return householdId;
	}

	String getTitle() {
		return title;
	}

	String getDescription() {
		return description;
	}

	String getSourceUrl() {
		return sourceUrl;
	}

	Integer getServings() {
		return servings;
	}

	Integer getPrepMinutes() {
		return prepMinutes;
	}

	Integer getCookMinutes() {
		return cookMinutes;
	}

	boolean isArchived() {
		return archivedAt != null;
	}

	UUID getCoverPhotoId() {
		return coverPhotoId;
	}

	long getVersion() {
		return version;
	}

	List<RecipeIngredient> getIngredients() {
		return ingredients;
	}

	List<RecipeStep> getSteps() {
		return steps;
	}

	Set<Tag> getTags() {
		return tags;
	}

	void setDetails(String title, String description, String sourceUrl, Integer servings, Integer prepMinutes,
			Integer cookMinutes, Instant now) {
		this.title = title;
		this.description = description;
		this.sourceUrl = sourceUrl;
		this.servings = servings;
		this.prepMinutes = prepMinutes;
		this.cookMinutes = cookMinutes;
		// Always changes the row, so the version goes up even when only the lines changed.
		this.updatedAt = now;
	}

	void replaceIngredients(List<RecipeIngredient> lines) {
		ingredients.clear();
		for (RecipeIngredient line : lines) {
			line.attachTo(this);
			ingredients.add(line);
		}
	}

	void replaceSteps(List<String> texts) {
		steps.clear();
		for (int i = 0; i < texts.size(); i++) {
			steps.add(new RecipeStep(this, i, texts.get(i)));
		}
	}

	void replaceTags(Set<Tag> newTags) {
		tags.clear();
		tags.addAll(newTags);
	}

	void archive(Instant now) {
		archivedAt = now;
		updatedAt = now;
	}

	void restore(Instant now) {
		archivedAt = null;
		updatedAt = now;
	}
}
