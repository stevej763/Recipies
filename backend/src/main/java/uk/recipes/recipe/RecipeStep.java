package uk.recipes.recipe;

import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "recipe_step")
class RecipeStep {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "recipe_id")
	private Recipe recipe;

	@Column(nullable = false)
	private int position;

	@Column(nullable = false)
	private String text;

	protected RecipeStep() {
	}

	RecipeStep(Recipe recipe, int position, String text) {
		this.recipe = recipe;
		this.position = position;
		this.text = text;
	}

	String getText() {
		return text;
	}
}
