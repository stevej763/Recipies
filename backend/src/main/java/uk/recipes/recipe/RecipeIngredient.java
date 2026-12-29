package uk.recipes.recipe;

import java.math.BigDecimal;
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
import uk.recipes.ingredient.ParsedLine;

@Entity
@Table(name = "recipe_ingredient")
class RecipeIngredient {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "recipe_id")
	private Recipe recipe;

	@Column(nullable = false)
	private int position;

	private String section;

	@Column(name = "raw_text", nullable = false)
	private String rawText;

	@Column(name = "ingredient_id")
	private UUID ingredientId;

	private String name;

	@Column(precision = 12, scale = 4)
	private BigDecimal quantity;

	@Column(name = "quantity_max", precision = 12, scale = 4)
	private BigDecimal quantityMax;

	private String unit;

	private String preparation;

	@Column(nullable = false)
	private boolean optional;

	@Column(name = "needs_check", nullable = false)
	private boolean needsCheck;

	protected RecipeIngredient() {
	}

	RecipeIngredient(int position, String section, ParsedLine line, UUID ingredientId) {
		this.position = position;
		this.section = section;
		this.rawText = line.rawText();
		this.ingredientId = ingredientId;
		this.name = line.name();
		this.quantity = line.quantity();
		this.quantityMax = line.quantityMax();
		this.unit = line.unit();
		this.preparation = line.preparation();
		this.optional = line.optional();
		this.needsCheck = line.needsCheck();
	}

	void attachTo(Recipe recipe) {
		this.recipe = recipe;
	}

	UUID getId() {
		return id;
	}

	String getSection() {
		return section;
	}

	String getRawText() {
		return rawText;
	}

	UUID getIngredientId() {
		return ingredientId;
	}

	String getName() {
		return name;
	}

	BigDecimal getQuantity() {
		return quantity;
	}

	BigDecimal getQuantityMax() {
		return quantityMax;
	}

	String getUnit() {
		return unit;
	}

	String getPreparation() {
		return preparation;
	}

	boolean isOptional() {
		return optional;
	}

	boolean isNeedsCheck() {
		return needsCheck;
	}
}
