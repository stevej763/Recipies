package uk.recipes.recipe;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface RecipeRepository extends JpaRepository<Recipe, UUID> {

	/** Always look a recipe up with the household from the session, so another household's id is not found. */
	Optional<Recipe> findByIdAndHouseholdId(UUID id, UUID householdId);
}

interface TagRepository extends JpaRepository<Tag, UUID> {

	@Query("select t from Tag t where t.householdId = :household and lower(t.name) in :names")
	List<Tag> findByNames(@Param("household") UUID householdId, @Param("names") Collection<String> lowerCaseNames);
}
