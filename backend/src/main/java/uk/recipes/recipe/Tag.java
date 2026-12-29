package uk.recipes.recipe;

import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "tag")
class Tag {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "household_id", nullable = false, updatable = false)
	private UUID householdId;

	@Column(nullable = false)
	private String name;

	protected Tag() {
	}

	Tag(UUID householdId, String name) {
		this.householdId = householdId;
		this.name = name;
	}

	UUID getId() {
		return id;
	}

	String getName() {
		return name;
	}
}
