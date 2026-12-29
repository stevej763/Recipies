package uk.recipes.auth;

import java.io.Serializable;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "household_member")
class HouseholdMember {

	@Embeddable
	record Key(@Column(name = "household_id") UUID householdId, @Column(name = "user_id") UUID userId)
			implements Serializable {
	}

	@EmbeddedId
	private Key key;

	@Column(nullable = false)
	private String role;

	protected HouseholdMember() {
	}

	HouseholdMember(UUID householdId, UUID userId, String role) {
		this.key = new Key(householdId, userId);
		this.role = role;
	}
}
