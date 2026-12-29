package uk.recipes.auth;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface HouseholdRepository extends JpaRepository<Household, UUID> {
}
