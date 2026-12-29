package uk.recipes.auth;

import org.springframework.data.jpa.repository.JpaRepository;

interface HouseholdMemberRepository extends JpaRepository<HouseholdMember, HouseholdMember.Key> {
}
