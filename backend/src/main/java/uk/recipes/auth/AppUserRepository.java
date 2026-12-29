package uk.recipes.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AppUserRepository extends JpaRepository<AppUser, UUID> {

	@Query("select u from AppUser u where lower(u.email) = lower(:email)")
	Optional<AppUser> findByEmail(String email);

	@Query("select count(u) > 0 from AppUser u where lower(u.email) = lower(:email)")
	boolean existsByEmail(String email);

	/** A user belongs to exactly one household for now; sharing can add more later. */
	@Query(value = "select household_id from household_member where user_id = :userId order by household_id limit 1",
			nativeQuery = true)
	Optional<UUID> findHouseholdId(UUID userId);
}
